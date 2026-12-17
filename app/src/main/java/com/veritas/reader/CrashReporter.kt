package com.veritas.reader

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local-only crash capture. The app is distributed outside the Play Store, so there is no
 * console to surface crashes — without this, field failures are invisible. An uncaught
 * exception is written to a local file; on next launch the user is offered (never forced)
 * to share the report via any app. Nothing leaves the device without an explicit tap.
 */
object CrashReporter {
    private const val FILE_NAME = "last_crash_report.txt"

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val version = runCatching {
                    appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
                }.getOrNull() ?: "?"
                val report = buildString {
                    appendLine("Vern crash report")
                    appendLine("Version: $version")
                    appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} (Android ${android.os.Build.VERSION.RELEASE})")
                    appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
                    appendLine("Thread: ${thread.name}")
                    appendLine()
                    appendLine(android.util.Log.getStackTraceString(throwable))
                    // Host, status and time of the last requests only: no paths, no queries.
                    VernHttp.recentRequests().takeLast(10).takeIf { it.isNotEmpty() }?.let { lines ->
                        appendLine("Recent network:")
                        lines.forEach(::appendLine)
                    }
                }
                File(appContext.filesDir, FILE_NAME).writeText(DiagnosticRedactor.redact(report))
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private const val EXIT_PREFS = "vern_process_exits"
    private const val EXIT_SEEN = "last_seen_exit"
    private const val EXIT_HISTORY = "exit_history.txt"

    /**
     * Android keeps the reasons the app's process ended. Freezes ("not responding") and
     * low-memory kills never reach the crash handler, so they are read here, on a background
     * thread: the last ten are kept in [EXIT_HISTORY], and a freeze becomes a report that
     * the next start offers to share, as a crash does.
     */
    fun recordProcessExits(context: Context) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return
        val appContext = context.applicationContext
        Thread({
            runCatching {
                val manager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                val prefs = appContext.getSharedPreferences(EXIT_PREFS, Context.MODE_PRIVATE)
                val seen = prefs.getLong(EXIT_SEEN, 0L)
                val exits = manager.getHistoricalProcessExitReasons(appContext.packageName, 0, 10)
                    .filter { it.timestamp > seen }
                if (exits.isEmpty()) return@runCatching
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                val history = File(appContext.filesDir, EXIT_HISTORY)
                val lines = (runCatching { history.readLines() }.getOrDefault(emptyList()) +
                    exits.sortedBy { it.timestamp }.map { "${stamp.format(Date(it.timestamp))}  ${exitReason(it.reason)}  ${it.description.orEmpty()}" })
                    .takeLast(10)
                history.writeText(lines.joinToString("\n"))
                val freeze = exits.filter { it.reason == android.app.ApplicationExitInfo.REASON_ANR }.maxByOrNull { it.timestamp }
                val report = File(appContext.filesDir, FILE_NAME)
                if (freeze != null && !report.exists()) {
                    val trace = runCatching {
                        freeze.traceInputStream?.use { input -> String(input.readNBytesCompat(48 * 1024), Charsets.UTF_8) }
                    }.getOrNull().orEmpty()
                    val version = runCatching {
                        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
                    }.getOrNull() ?: "?"
                    report.writeText(DiagnosticRedactor.redact(buildString {
                        appendLine("Vern stopped responding")
                        appendLine("Version: $version")
                        appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} (Android ${android.os.Build.VERSION.RELEASE})")
                        appendLine("Time: ${stamp.format(Date(freeze.timestamp))}")
                        appendLine("Reason: ${freeze.description.orEmpty()}")
                        appendLine()
                        appendLine("Recent exits:")
                        lines.forEach { appendLine(it) }
                        appendLine()
                        appendLine(trace)
                    }))
                }
                prefs.edit().putLong(EXIT_SEEN, exits.maxOf { it.timestamp }).apply()
            }
        }, "VernExitRecorder").start()
    }

    private fun exitReason(reason: Int): String = when (reason) {
        android.app.ApplicationExitInfo.REASON_ANR -> "not responding"
        android.app.ApplicationExitInfo.REASON_CRASH, android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash"
        android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
        android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive resource use"
        android.app.ApplicationExitInfo.REASON_USER_REQUESTED, android.app.ApplicationExitInfo.REASON_USER_STOPPED -> "closed by user"
        android.app.ApplicationExitInfo.REASON_EXIT_SELF -> "exited"
        android.app.ApplicationExitInfo.REASON_SIGNALED -> "stopped by system"
        else -> "other ($reason)"
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (out.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read <= 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    /** Shows a report/dismiss dialog if the previous session crashed. Call from onCreate. */
    fun offerPendingReport(activity: Activity) {
        val file = File(activity.filesDir, FILE_NAME)
        if (!file.exists()) return
        val report = DiagnosticRedactor.redact(runCatching { file.readText() }.getOrNull().orEmpty())
        if (report.isBlank()) {
            file.delete()
            return
        }
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.crash_dialog_title))
            .setMessage(activity.getString(R.string.crash_dialog_message))
            .setPositiveButton(activity.getString(R.string.crash_dialog_send)) { _, _ ->
                file.delete()
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Vern crash report")
                    putExtra(Intent.EXTRA_TEXT, report)
                }
                runCatching {
                    activity.startActivity(
                        Intent.createChooser(send, activity.getString(R.string.crash_dialog_send))
                    )
                }
            }
            .setNegativeButton(activity.getString(R.string.crash_dialog_dismiss)) { _, _ ->
                file.delete()
            }
            .setCancelable(true)
            .setOnCancelListener { file.delete() }
            .show()
    }
}

package com.veritas.reader

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/** Reads a book again from its original file. The new text waits in a file until the reader says yes or no to it. */
class TextRefreshWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val repository = DocumentRepository(applicationContext)
        val document = inputData.getString(DOCUMENT)?.let(repository::findDocument)?.takeUnless { it.partial } ?: return@withContext Result.failure()
        try {
            setForeground(notification(document.title))
            val original = repository.originalFile(document)?.let(Uri::fromFile) ?: checkNotNull(repository.originalUri(document)) { "The original file is gone." }
            val previous = repository.readText(document)
            val fresh = importExtractionSlots.withPermit {
                DocumentExtractor.extractAgain(applicationContext, original, document, previous) { done, total -> setProgress(workDataOf(DONE to done, TOTAL to total)) }
            }
            // Opening a book makes the same repair, so without it an unchanged book would look changed.
            val text = DocumentTextRepairer.repairPseudoTables(fresh.text).trim()
            when (refreshOutcome(previous, text)) {
                RefreshOutcome.EMPTY -> Result.failure()
                RefreshOutcome.SAME -> {
                    // A book imported before layouts were kept gets them here; its text needs no answer.
                    repository.saveTableLayouts(document.id, fresh.tableLayouts)
                    Result.success(workDataOf(SAME to true))
                }
                RefreshOutcome.NEW -> {
                    WaitingText(applicationContext, document.id).write(text, fresh.pageCount, fresh.tableLayouts)
                    Result.success()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("TextRefresh", "Could not read the book again.", error)
            Result.failure()
        }
    }

    private fun notification(title: String): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel("import_channel", AppText.get(applicationContext, R.string.notif_channel_imports), NotificationManager.IMPORTANCE_LOW))
        val notification = NotificationCompat.Builder(applicationContext, "import_channel").setSmallIcon(R.drawable.ic_stat_veritas)
            .setContentTitle(title).setContentText(AppText.get(applicationContext, R.string.refresh_text_working)).setOngoing(true).build()
        val notificationId = (id.hashCode() and 0x3fffffff) * 2
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(notificationId, notification)
    }

    companion object {
        const val DOCUMENT = "documentId"
        const val DONE = "done"
        const val TOTAL = "total"
        const val SAME = "same"

        fun uniqueName(documentId: String) = "refresh-text-$documentId"

        fun enqueue(context: Context, documentId: String): androidx.work.Operation =
            WorkManager.getInstance(context).enqueueUniqueWork(uniqueName(documentId), ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<TextRefreshWorker>().setInputData(workDataOf(DOCUMENT to documentId)).build())
    }
}

internal data class RefreshedText(val text: String, val pageCount: Int, val tableLayouts: String)

/** The new text of a book that waits for the reader's answer. Its first line holds the number of pages and the layouts of the tables. */
internal class WaitingText(private val file: File) {
    constructor(context: Context, documentId: String) : this(File(File(context.cacheDir, "refresh"), "$documentId.txt"))

    fun write(text: String, pageCount: Int, tableLayouts: String) {
        file.parentFile?.mkdirs()
        val temporary = File(file.path + ".tmp")
        temporary.writeText("$pageCount $tableLayouts\n$text")
        check(temporary.renameTo(file)) { "Could not keep the new text." }
    }

    fun read(): RefreshedText? = file.takeIf { it.isFile }?.readText()?.let { all ->
        val first = all.substringBefore('\n')
        RefreshedText(all.substringAfter('\n'), first.substringBefore(' ').toIntOrNull() ?: 0, first.substringAfter(' ', ""))
    }
    fun discard() { file.delete() }
}

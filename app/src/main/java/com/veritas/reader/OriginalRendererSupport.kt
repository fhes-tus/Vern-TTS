package com.veritas.reader

import android.content.Context
import android.webkit.WebView

/** Why the simple view stands in for the real pages. */
internal enum class SimpleViewReason { WEBVIEW_MISSING, WEBVIEW_OLD, PAGE_FAILED, FILE_FAILED }

/** Whether this phone can show the real pages of a document. */
internal object OriginalRendererSupport {
    /** The first version with every part of the browser that the renderer uses. */
    const val MIN_VERSION = 98
    /** The kinds shown as real pages; the others keep the simple view. */
    val READY: Set<OriginalKind> = setOf(OriginalKind.PRESENTATION, OriginalKind.EPUB, OriginalKind.DOCX, OriginalKind.TEXT)

    private val crashes = mutableMapOf<String, Int>()
    /** How often the page process stopped for this book since the app started. */
    fun crashesOf(book: String): Int = crashes[book] ?: 0
    fun countCrash(book: String): Int = (crashesOf(book) + 1).also { crashes[book] = it }
    fun forgetCrashes(book: String) { crashes.remove(book) }

    /** Whether this reader looks at real pages at all: only then they are made ready before they are asked for. */
    fun wasUsed(context: Context): Boolean = context.getSharedPreferences("vern_original_view", Context.MODE_PRIVATE).getBoolean("used", false)
    fun use(context: Context) { if (!wasUsed(context)) context.getSharedPreferences("vern_original_view", Context.MODE_PRIVATE).edit().putBoolean("used", true).apply() }

    fun major(versionName: String?): Int? = versionName?.substringBefore('.')?.trim()?.toIntOrNull()

    fun reason(installed: Int?, crashes: Int, fileFailed: Boolean): SimpleViewReason? = when {
        installed == null -> SimpleViewReason.WEBVIEW_MISSING
        installed < MIN_VERSION -> SimpleViewReason.WEBVIEW_OLD
        crashes >= 2 -> SimpleViewReason.PAGE_FAILED
        fileFailed -> SimpleViewReason.FILE_FAILED
        else -> null
    }

    fun installedVersion(): Int? = runCatching { major(WebView.getCurrentWebViewPackage()?.versionName) }.getOrNull()

    /** The package that draws web pages on this phone, for its page in the Play Store. */
    fun packageName(context: Context): String = runCatching { WebView.getCurrentWebViewPackage()?.packageName }.getOrNull()
        ?.takeUnless { it == context.packageName } ?: "com.google.android.webview"
}

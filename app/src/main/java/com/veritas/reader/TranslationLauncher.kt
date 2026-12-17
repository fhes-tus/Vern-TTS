package com.veritas.reader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Sends book text to a translator or assistant the reader already uses. */
internal object TranslationLauncher {
    const val GOOGLE_LIMIT = 5_000
    private const val GOOGLE_PACKAGE = "com.google.android.apps.translate"
    private const val GOOGLE_LINK_LIMIT = 1_500
    private const val SHARE_LIMIT = 24_000

    /** A translator gets the book text alone: instructions would only be translated along with it. */
    fun openGoogle(context: Context, text: String, target: String): Boolean {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(GOOGLE_PACKAGE)
            .putExtra(Intent.EXTRA_TEXT, text.take(GOOGLE_LIMIT))
        if (runCatching { context.startActivity(send) }.isSuccess) return true
        val link = Uri.Builder().scheme("https").authority("translate.google.com").path("/")
            .appendQueryParameter("sl", "auto").appendQueryParameter("tl", if (target == "zh") "zh-CN" else target)
            .appendQueryParameter("op", "translate")
        if (text.length <= GOOGLE_LINK_LIMIT) link.appendQueryParameter("text", text)
        else AiPromptLauncher.copyTextToClipboard(context, "Vern translation", text)
        return runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, link.build())) }.isSuccess
    }

    /** [book] is the original file, sent when the whole book was chosen. */
    fun openAssistant(
        context: Context, assistant: AiAssistantOption, title: String, text: String, target: String, book: BookAttachment?
    ): Boolean {
        val installed = assistant.packageNames.firstOrNull { it.isNotBlank() && isPackageInstalled(context, it) }
        val choose = assistant.packageName.isBlank()
        val language = translationLanguageName(target)
        val rules = "Translate all of it, keep the paragraph breaks, and reply with only the translation."
        if (book != null && AiPromptLauncher.shareBookFile(
                context, book, "Translate the attached book, \"$title\", into $language. $rules", installed.orEmpty())) return true
        val prompt = "Translate the text below, from \"$title\", into $language. $rules\n\n$text"
        if (prompt.length > SHARE_LIMIT) {
            AiPromptLauncher.sharePreparedStudyPrompt(context, prompt, assistant)
            return true
        }
        if (installed == null && !choose) return AiPromptLauncher.openOnWeb(context, assistant, prompt)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, prompt)
        if (installed != null && runCatching { context.startActivity(Intent(send).setPackage(installed)) }.isSuccess) return true
        return runCatching { context.startActivity(Intent.createChooser(send, null)) }
            .onFailure { Toast.makeText(context, R.string.study_handoff_share_failed, Toast.LENGTH_LONG).show() }.isSuccess
    }
}

package com.veritas.reader

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File

/**
 * Books read where they are (owner, 21 December 2026): a file the reader adds from the phone's own storage is opened
 * from its place instead of being copied into Vern, so it does not take its space twice. Vern still keeps the text it
 * reads aloud and shows in Read, so Read and Listen keep working if the file later moves.
 *
 * A copy is still kept when the file sits where it may vanish without the reader meaning it to: other apps' own
 * folders (WhatsApp, Telegram and the like clear their media, or lose it with the account), app-private storage,
 * caches and trash folders; and whenever Vern cannot read the place directly (a file shared from another app, a
 * cloud provider, or no all-files access).
 */
internal object InPlaceOriginals {
    private val readable = setOf("pdf", "epub", "docx", "pptx", "txt", "md", "html", "rtf", "png", "jpg", "jpeg")

    /** Messaging and download apps whose folders are emptied by the app itself, or with the account. */
    private val volatileFolders = listOf(
        "whatsapp", "whatsapp business", "telegram", "telegram x", "signal", "viber", "messenger", "facebook", "instagram",
        "snapchat", "imo", "wechat", "line", "discord", "skype", "botim", "xender", "shareit"
    )

    /** True when [path] may disappear without the reader deleting it, so Vern should keep its own copy. */
    fun isVolatile(path: String): Boolean {
        val parts = path.replace('\\', '/').lowercase().split('/').filter { it.isNotBlank() }
        if (parts.any { it == "android" }) return true                  // Android/data, Android/media, Android/obb
        if (parts.any { it == ".trash" || it.startsWith(".trashed") || it == "cache" || it == ".cache" || it == "tmp" }) return true
        if (path.startsWith("/data/")) return true
        return parts.any { part -> volatileFolders.any { part == it || part.startsWith("$it ") || part.startsWith("$it.") } }
    }

    /** The file behind [uri] when Vern can keep reading it from its place; null means keep a copy. */
    fun fileFor(context: Context, uri: Uri): File? {
        val file = when {
            uri.scheme == "file" -> uri.path?.let(::File)
            uri.authority == "com.android.externalstorage.documents" && DocumentsContract.isDocumentUri(context, uri) -> {
                val id = DocumentsContract.getDocumentId(uri)
                val volume = id.substringBefore(':')
                val relative = id.substringAfter(':', "")
                if (relative.isBlank()) null
                else if (volume.equals("primary", ignoreCase = true)) File(Environment.getExternalStorageDirectory(), relative)
                else File("/storage/$volume", relative)
            }
            else -> null
        } ?: return null
        if (!allFilesAccess()) return null
        return file.takeIf {
            it.isAbsolute && it.isFile && it.canRead() && it.length() > 0 &&
                it.extension.lowercase() in readable && !isVolatile(it.absolutePath)
        }
    }

    private fun allFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    /** True for a book whose original is the reader's own file, which Vern must never delete or overwrite. */
    fun isInPlace(originalFileName: String): Boolean = originalFileName.startsWith("/")
}

package com.veritas.reader

import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.net.URI
import java.util.Locale

internal class PageAnswer(val mimeType: String, val body: InputStream?, val status: Int, val headers: Map<String, String>, val charset: String? = null)

/** The book behind a page: the whole file, or one part of it. */
internal interface BookFiles {
    fun whole(): InputStream
    fun part(path: String): InputStream?
}

/** Any original on the phone; its parts are the entries of its zip. */
internal class StoredBookFiles(private val file: File) : BookFiles {
    private val archive by lazy { OriginalArchiveEntries.open(file) }
    private val parts by lazy { archive?.imageMap { true }.orEmpty() }
    override fun whole(): InputStream = file.inputStream()
    override fun part(path: String): InputStream? = parts[path]?.let(::ByteArrayInputStream)
}

/**
 * Answers everything the page inside the WebView asks for, from the app and from the open book. Nothing else exists for that
 * page: no internet, no other files. [asset] opens a file of the app by its path.
 */
internal class OriginalPageServer(private val asset: (String) -> InputStream?, private val book: BookFiles) {
    fun answer(url: String): PageAnswer = try { found(url) ?: REFUSED() } catch (_: Exception) { REFUSED() }

    private fun found(url: String): PageAnswer? {
        val address = URI(url)
        if (address.scheme != "https" || address.rawAuthority != HOST) return null
        val path = address.path ?: return null
        if ('\\' in path || '\u0000' in path || path.split('/').any { it == ".." || it == "." }) return null
        return when {
            path == "/book" -> PageAnswer("application/octet-stream", book.whole(), 200, COMMON)
            path.startsWith("/app/") -> asset("original/" + path.removePrefix("/app/"))?.let { page(type(path), it, POLICY) }
            path.startsWith("/part/") -> book.part(path.removePrefix("/part/"))?.let { part(path, it, address.query == "as=html") }
            else -> null
        }
    }

    private fun page(type: String, body: InputStream, policy: String) =
        PageAnswer(type, body, 200, if ("html" in type) COMMON + ("Content-Security-Policy" to policy) else COMMON, if ("html" in type) "utf-8" else null)

    /** A page of the book. Many books name their XHTML ".html"; read as HTML, an empty <title/> would swallow the page. */
    private fun part(path: String, body: InputStream, asHtml: Boolean): PageAnswer {
        val type = type(path)
        if ("html" !in type) return PageAnswer(type, body, 200, COMMON)
        val bytes = body.use { it.readBytes() }
        val head = String(bytes, 0, minOf(bytes.size, 1024), Charsets.ISO_8859_1)
        val strict = !asHtml && (type != HTML || "http://www.w3.org/1999/xhtml" in head)
        val marked = head.startsWith("\u00EF\u00BB\u00BF")
        val charset = if (marked) "utf-8" else Regex("""(?:charset|encoding)\s*=\s*["']?([A-Za-z0-9_.:-]+)""").find(head)?.groupValues?.get(1)
            ?: if (bytes.size > 1 && (bytes[0].toInt() and 0xFF) >= 0xFE) "utf-16" else "utf-8"
        // Read as HTML, an empty <title/> is not closed and would swallow the page.
        val body = if (!asHtml) bytes else try { closed.replace(String(bytes, charset(charset)), "<$1$2></$1>").toByteArray(charset(charset)) } catch (_: Exception) { bytes }
        return PageAnswer(if (strict) XHTML else HTML, ByteArrayInputStream(body), 200, COMMON + ("Content-Security-Policy" to BOOK_POLICY), charset)
    }

    companion object {
        private const val HOST = "original.vern"
        const val ROOT = "https://$HOST"
        const val POLICY = "default-src 'none'; script-src 'self' 'wasm-unsafe-eval' blob:; worker-src 'self' blob:; connect-src 'self' blob: data:; " +
            "img-src 'self' blob: data:; font-src 'self' blob: data:; style-src 'self' 'unsafe-inline'; frame-src 'self'"
        /** Pages of a book run no scripts at all. */
        const val BOOK_POLICY = "default-src 'none'; img-src 'self' blob: data:; font-src 'self' blob: data:; style-src 'self' 'unsafe-inline'"
        private val closed = Regex("<(?!(?:area|base|br|col|embed|hr|img|input|link|meta|source|track|wbr)\\b)([a-zA-Z][A-Za-z0-9:_-]*)([^<>]*)/>", RegexOption.IGNORE_CASE)
        private const val HTML = "text/html"
        private const val XHTML = "application/xhtml+xml"
        private val COMMON = mapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff")
        private fun REFUSED() = PageAnswer("text/plain", null, 403, emptyMap())

        private val types = mapOf("html" to HTML, "htm" to HTML, "xhtml" to XHTML, "xht" to XHTML, "js" to "text/javascript", "mjs" to "text/javascript",
            "json" to "application/json", "wasm" to "application/wasm", "css" to "text/css", "svg" to "image/svg+xml", "png" to "image/png", "jpg" to "image/jpeg",
            "jpeg" to "image/jpeg", "gif" to "image/gif", "webp" to "image/webp", "bmp" to "image/bmp", "ttf" to "font/ttf", "otf" to "font/otf",
            "woff" to "font/woff", "woff2" to "font/woff2")
        private fun type(path: String) = types[path.substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.ROOT)] ?: "application/octet-stream"
    }
}

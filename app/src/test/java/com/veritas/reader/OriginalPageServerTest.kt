package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OriginalPageServerTest {
    private val asked = mutableListOf<String>()
    private val xhtml = "<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title/></head><body>One</body></html>"
    private val server = OriginalPageServer({ asked.add(it); "x".byteInputStream() }, object : BookFiles {
        override fun whole() = "whole".byteInputStream()
        override fun part(path: String) = mapOf("text/one.xhtml" to xhtml, "text/two.html" to xhtml, "plain.htm" to "<meta charset=\"windows-1252\">Hi",
            "a b/pic.png" to "png").getOrDefault(path, null)?.byteInputStream()
    })

    private fun type(url: String) = server.answer("https://original.vern$url").mimeType

    @Test
    fun filesOfTheAppComeWithTheirKind() {
        assertEquals("text/html", type("/app/page.html"))
        assertEquals("text/javascript", type("/app/renderer/pptx.mjs"))
        assertEquals("application/wasm", type("/app/renderer/pptx.wasm"))
        assertEquals(listOf("original/page.html", "original/renderer/pptx.mjs", "original/renderer/pptx.wasm"), asked)
    }

    @Test
    fun everythingElseIsRefusedWithoutABody() {
        listOf("https://original.vern/part/../../databases/x", "https://original.vern/part/%2e%2e/%2e%2e/databases/x", "https://original.vern/part/..%5cx",
            "https://original.vern/app/../../x", "https://example.com/a.png", "https://original.vern.example.com/app/page.html", "https://a@original.vern/app/page.html",
            "http://original.vern/app/page.html", "file:///sdcard/x", "content://media/1", "https://original.vern/other", "https://original.vern/part/missing", "not an address").forEach {
            val answer = server.answer(it)
            assertEquals(it, 403, answer.status)
            assertNull(it, answer.body)
        }
        assertTrue(asked.isEmpty())
    }

    @Test
    fun everyPageCarriesThePolicy() {
        assertEquals("default-src 'none'; script-src 'self' 'wasm-unsafe-eval' blob:; worker-src 'self' blob:; connect-src 'self' blob: data:; " +
            "img-src 'self' blob: data:; font-src 'self' blob: data:; style-src 'self' 'unsafe-inline'; frame-src 'self'",
            server.answer("https://original.vern/app/page.html").headers["Content-Security-Policy"])
        val book = server.answer("https://original.vern/part/text/one.xhtml").headers.getValue("Content-Security-Policy")
        assertTrue(book.startsWith("default-src 'none'") && "script-src" !in book)
    }

    @Test
    fun aPageOfTheBookIsReadAsItWasWritten() {
        assertEquals("application/xhtml+xml", type("/part/text/one.xhtml"))
        assertEquals("application/xhtml+xml", type("/part/text/two.html"))
        assertEquals("text/html", type("/part/text/one.xhtml?as=html"))
        assertTrue("<head><title></title></head>" in server.answer("https://original.vern/part/text/one.xhtml?as=html").body!!.reader().readText())
        assertEquals("text/html", type("/part/plain.htm"))
        assertEquals("windows-1252", server.answer("https://original.vern/part/plain.htm").charset)
        assertEquals("utf-8", server.answer("https://original.vern/part/text/one.xhtml").charset)
        assertEquals("image/png", type("/part/a%20b/pic.png"))
        assertEquals("whole", server.answer("https://original.vern/book").body!!.reader().readText())
    }
}

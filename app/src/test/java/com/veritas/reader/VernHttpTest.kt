package com.veritas.reader

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.FileNotFoundException
import java.net.InetSocketAddress
import java.net.URL
import java.util.zip.GZIPOutputStream

/** The shared client behaves like the connections Vern's callers were written for. */
class VernHttpTest {
    private lateinit var server: HttpServer
    private val base get() = "http://127.0.0.1:${server.address.port}"
    private var posts = 0

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/text") { exchange ->
            val bytes = "hello ${exchange.requestHeaders.getFirst("X-Test")}".toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/plain; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/echo") { exchange ->
            posts++
            val received = exchange.requestBody.readBytes()
            exchange.responseHeaders.add("X-Method", exchange.requestMethod)
            exchange.sendResponseHeaders(200, received.size.toLong())
            exchange.responseBody.use { it.write(received) }
        }
        server.createContext("/missing") { exchange ->
            val bytes = "nope".toByteArray()
            exchange.sendResponseHeaders(404, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/moved") { exchange ->
            exchange.responseHeaders.add("Location", "/text")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/zipped") { exchange ->
            exchange.responseHeaders.add("Content-Encoding", "gzip")
            exchange.sendResponseHeaders(200, 0)
            GZIPOutputStream(exchange.responseBody).use { it.write("unzipped".toByteArray()) }
        }
        server.start()
    }

    @After fun stop() = server.stop(0)

    @Test fun readsTextAndHeaders() {
        val connection = VernHttp.open(URL("$base/text")).apply { setRequestProperty("X-Test", "vern"); connectTimeout = 2000; readTimeout = 2000 }
        assertEquals(200, connection.responseCode)
        assertTrue(connection.contentType.startsWith("text/plain"))
        assertEquals(10L, connection.contentLengthLong)
        assertEquals("hello vern", connection.inputStream.bufferedReader().readText())
        connection.disconnect()
    }

    @Test fun sendsTheBodyOnce() {
        val connection = VernHttp.open(URL("$base/echo")).apply {
            requestMethod = "POST"; doOutput = true; setRequestProperty("Content-Type", "application/json")
        }
        connection.outputStream.use { it.write("{\"a\":1}".toByteArray()) }
        assertEquals(200, connection.responseCode)
        assertEquals("POST", connection.getHeaderField("X-Method"))
        assertEquals("{\"a\":1}", connection.inputStream.bufferedReader().readText())
        assertEquals(1, posts)
    }

    @Test fun errorsComeThroughTheErrorStream() {
        val connection = VernHttp.open(URL("$base/missing"))
        assertEquals(404, connection.responseCode)
        assertEquals("nope", connection.errorStream!!.bufferedReader().readText())
        try { connection.inputStream; throw AssertionError("expected an error") } catch (_: FileNotFoundException) {}
    }

    @Test fun redirectsAreLeftToTheCallerWhenAsked() {
        val manual = VernHttp.open(URL("$base/moved")).apply { instanceFollowRedirects = false }
        assertEquals(302, manual.responseCode)
        assertEquals("/text", manual.getHeaderField("Location"))
        val followed = VernHttp.open(URL("$base/moved"))
        assertEquals(200, followed.responseCode)
        assertEquals("$base/text", followed.url.toString())
        assertNull(followed.errorStream)
    }

    @Test fun compressedRepliesAreUnpacked() {
        val connection = VernHttp.open(URL("$base/zipped"))
        assertEquals("unzipped", connection.inputStream.bufferedReader().readText())
        assertEquals(-1L, connection.contentLengthLong)
    }

    @Test fun ipv4AddressesComeFirst() {
        val found = VernHttp.Ipv4FirstDns.lookup("localhost")
        assertTrue(found.isNotEmpty())
        val firstV6 = found.indexOfFirst { it !is java.net.Inet4Address }
        val lastV4 = found.indexOfLast { it is java.net.Inet4Address }
        assertTrue(firstV6 == -1 || lastV4 == -1 || lastV4 < firstV6)
    }

    @Test fun eachRequestLeavesOneShortLine() {
        VernHttp.open(URL("$base/text")).apply { responseCode; disconnect() }
        val line = VernHttp.recentRequests().last()
        assertTrue(line, line.contains("GET 127.0.0.1 200"))
        assertTrue(!line.contains("/text"))
    }
}

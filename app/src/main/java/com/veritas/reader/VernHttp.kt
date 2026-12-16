package com.veritas.reader

import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.dnsoverhttps.DnsOverHttps
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * One network client for every request Vern makes (16 December 2026).
 *
 * Before, thirteen places each opened their own connection with their own timeouts. Now they share
 * one client: connections are reused, at most a few requests run at once, and every request:
 *
 * - looks up the server's IPv4 address first. Some mobile networks give phones an IPv6 address that
 *   silently goes nowhere, so the first attempt hung until it timed out before IPv4 was tried. OkHttp
 *   also races the two (fast fallback), so a dead IPv6 route costs a quarter of a second, not seconds;
 * - falls back to secure DNS (Cloudflare, then Google) only when the phone's own lookup fails;
 * - retries a failed connection for reads, never for sends that may have reached the server (an AI
 *   question or a paid voice request must not be sent twice);
 * - leaves one short line in [recentRequests]: host, status and time, never the path or query.
 *
 * Callers keep using [HttpURLConnection]: [open] returns one backed by this client, so code and the
 * tests that hand in fake connections did not change.
 */
internal object VernHttp {
    private val log = ArrayDeque<String>()

    /** The last requests, newest last, for diagnostics: "12:04:31 GET api.example.com 200 412 ms IPv4". */
    fun recentRequests(): List<String> = synchronized(log) { log.toList() }

    private fun record(line: String) = synchronized(log) {
        log.addLast(line)
        while (log.size > 40) log.removeFirst()
    }

    private val bootstrap: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
    }

    private val secureDns: List<Dns> by lazy {
        fun provider(url: String, vararg hosts: String) = DnsOverHttps.Builder().client(bootstrap).url(url.toHttpUrl())
            .bootstrapDnsHosts(hosts.map { InetAddress.getByName(it) }).includeIPv6(false).build()
        listOf(
            provider("https://cloudflare-dns.com/dns-query", "1.1.1.1", "1.0.0.1"),
            provider("https://dns.google/dns-query", "8.8.8.8", "8.8.4.4"),
        )
    }

    /** The phone's own lookup with IPv4 first; secure DNS only when that lookup fails. */
    internal object Ipv4FirstDns : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val found = try {
                Dns.SYSTEM.lookup(hostname)
            } catch (failure: UnknownHostException) {
                secureDns.firstNotNullOfOrNull { dns -> runCatching { dns.lookup(hostname) }.getOrNull()?.takeIf { it.isNotEmpty() } }
                    ?: throw failure
            }
            return found.sortedBy { if (it is Inet4Address) 0 else 1 }
        }
    }

    private val logging = Interceptor { chain ->
        val request = chain.request()
        val started = System.nanoTime()
        val family = { chain.connection()?.route()?.socketAddress?.address?.let { if (it is Inet4Address) "IPv4" else "IPv6" }.orEmpty() }
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        try {
            chain.proceed(request).also { response ->
                record("$time ${request.method} ${request.url.host} ${response.code} ${(System.nanoTime() - started) / 1_000_000} ms ${family()}".trim())
            }
        } catch (failure: IOException) {
            record("$time ${request.method} ${request.url.host} ${failure.javaClass.simpleName} ${(System.nanoTime() - started) / 1_000_000} ms".trim())
            throw failure
        }
    }

    /** The shared client. Per-request timeouts come from [HttpURLConnection]'s own settings. */
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(Dispatcher().apply { maxRequests = 16; maxRequestsPerHost = 5 })
            .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
            .dns(Ipv4FirstDns)
            .fastFallback(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .addNetworkInterceptor(logging)
            .build()
    }

    /** A connection to [url] through the shared client, used exactly as Android's own would be. */
    fun open(url: URL): HttpURLConnection = Connection(url)

    private class Connection(url: URL) : HttpURLConnection(url) {
        private val headers = LinkedHashMap<String, MutableList<String>>(8)
        private var body: ByteArrayOutputStream? = null
        @Volatile private var call: Call? = null
        @Volatile private var response: Response? = null
        @Volatile private var closed = false

        init { instanceFollowRedirects = HttpURLConnection.getFollowRedirects() }

        override fun setRequestProperty(key: String, value: String?) {
            check(!connected) { "Already connected" }
            headers.keys.firstOrNull { it.equals(key, ignoreCase = true) }?.let(headers::remove)
            if (value != null) headers[key] = mutableListOf(value)
        }

        override fun addRequestProperty(key: String, value: String?) {
            check(!connected) { "Already connected" }
            if (value == null) return
            val existing = headers.keys.firstOrNull { it.equals(key, ignoreCase = true) }
            if (existing == null) headers[key] = mutableListOf(value) else headers.getValue(existing).add(value)
        }

        override fun getRequestProperty(key: String): String? =
            headers.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value?.lastOrNull()

        override fun getRequestProperties(): MutableMap<String, MutableList<String>> =
            headers.mapValuesTo(LinkedHashMap()) { it.value.toMutableList() }

        override fun getOutputStream(): OutputStream {
            check(response == null) { "The request was already sent." }
            doOutput = true
            if (method == "GET") method = "POST"
            return body ?: ByteArrayOutputStream().also { body = it }
        }

        override fun connect() {
            if (response != null) return
            if (closed) throw IOException("Canceled")
            val builder = Request.Builder().url(url)
            headers.forEach { (name, values) -> values.forEach { builder.addHeader(name, it) } }
            val type = getRequestProperty("Content-Type")?.toMediaTypeOrNull()
            val payload = body?.toByteArray()
            val requestBody = when {
                payload != null -> payload.toRequestBody(type)
                method in setOf("POST", "PUT", "PATCH") -> ByteArray(0).toRequestBody(type)
                else -> null
            }
            builder.method(method, requestBody)
            val safeToRepeat = method == "GET" || method == "HEAD"
            val tuned = client.newBuilder()
                .connectTimeout(connectTimeout.toLong(), TimeUnit.MILLISECONDS)
                .readTimeout(readTimeout.toLong(), TimeUnit.MILLISECONDS)
                .followRedirects(instanceFollowRedirects)
                .followSslRedirects(false)
                .retryOnConnectionFailure(safeToRepeat)
                .build()
            val started = tuned.newCall(builder.build())
            call = started
            connected = true
            if (closed) started.cancel()
            response = started.execute()
        }

        private fun answer(): Response { connect(); return requireNotNull(response) }

        override fun getResponseCode(): Int = answer().code
        override fun getResponseMessage(): String = answer().message
        override fun getURL(): URL = response?.request?.url?.toUrl() ?: super.getURL()

        override fun getInputStream(): InputStream {
            val reply = answer()
            if (reply.code >= 400) throw FileNotFoundException(reply.request.url.toString())
            return reply.body.byteStream()
        }

        override fun getErrorStream(): InputStream? {
            val reply = response ?: return null
            return if (reply.code >= 400) reply.body.byteStream() else null
        }

        private fun replyHeaders(): Headers? = runCatching { answer().headers }.getOrNull()

        override fun getHeaderField(name: String?): String? = name?.let { replyHeaders()?.get(it) }
        override fun getHeaderFieldKey(n: Int): String? = replyHeaders()?.let { if (n in 0 until it.size) it.name(n) else null }
        override fun getHeaderField(n: Int): String? = replyHeaders()?.let { if (n in 0 until it.size) it.value(n) else null }
        override fun getHeaderFields(): MutableMap<String, MutableList<String>> =
            replyHeaders()?.toMultimap()?.mapValuesTo(LinkedHashMap()) { it.value.toMutableList() } ?: mutableMapOf()
        override fun getContentLengthLong(): Long = getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
        override fun getContentLength(): Int = getContentLengthLong().let { if (it > Int.MAX_VALUE) -1 else it.toInt() }

        override fun disconnect() {
            closed = true
            call?.cancel()
            response?.close()
        }

        override fun usingProxy(): Boolean = false
    }
}

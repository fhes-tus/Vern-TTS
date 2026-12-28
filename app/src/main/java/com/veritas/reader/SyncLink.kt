package com.veritas.reader

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Why a talk with the PC ended. Each has its own words on the sync page. */
internal class SyncProblem(val why: Why, detail: String? = null) : IOException(detail ?: why.name) {
    enum class Why { NOT_FOUND, REMOVED, WRONG_CODE, CHANGED, BROKEN }
}

/** What a scanned or typed code says. A typed one has no address: the PC is then looked for on the network. */
internal data class SyncInvitation(val code: String, val addresses: List<String>, val port: Int) {
    companion object {
        fun read(text: String): SyncInvitation? {
            val parts = text.trim().split(' ')
            if (parts.size == 4 && parts[0] == "VERN1") return SyncInvitation(parts[1], parts[3].split(',').filter { it.isNotBlank() }, parts[2].toIntOrNull() ?: return null)
            val code = text.uppercase().filter { it.isLetterOrDigit() }
            return if (code.length == 12) SyncInvitation(code, emptyList(), SyncLink.PORT) else null
        }
    }
}

/** One sealed conversation with Vern on a PC. The same as `Sealed` in sync_link.rs, seen from the other end. */
internal class SyncLine(
    private val input: InputStream, private val output: OutputStream, key: ByteArray, ours: ByteArray, theirs: ByteArray, private val closing: Closeable? = null
) : Closeable {
    private val outgoing = direction(key, "phone", ours, theirs)
    private val incoming = direction(key, "pc", ours, theirs)
    private var sent = 0L
    private var received = 0L

    fun send(head: JSONObject, body: ByteArray = ByteArray(0)) {
        val text = head.toString().toByteArray()
        val start = ByteBuffer.allocate(4 + text.size).putInt(text.size).put(text).array()
        val size = start.size + body.size
        var at = 0
        while (at < size) {
            val piece = ByteArray(minOf(PIECE, size - at))
            for (i in 0 until piece.size.coerceAtMost((start.size - at).coerceAtLeast(0))) piece[i] = start[at + i]
            val head0 = (start.size - at).coerceIn(0, piece.size)
            if (at + piece.size > start.size) body.copyInto(piece, head0, at + head0 - start.size, at + piece.size - start.size)
            at += piece.size
            val last: Byte = if (at == size) 1 else 0
            val sealed = cipher(Cipher.ENCRYPT_MODE, outgoing, sent++, last).doFinal(piece)
            output.write(ByteBuffer.allocate(5).putInt(sealed.size).put(last).array())
            output.write(sealed)
        }
        output.flush()
    }

    /** The answer's head; its body goes to [body]. */
    fun receive(body: OutputStream): JSONObject {
        val data = DataInputStream(input)
        var head: JSONObject? = null
        val start = ByteArrayOutputStream()
        while (true) {
            val size = data.readInt()
            val last = data.readByte()
            if (size !in 16..PIECE + 16) throw SyncProblem(SyncProblem.Why.BROKEN)
            val piece = ByteArray(size).also(data::readFully)
            val plain = cipher(Cipher.DECRYPT_MODE, incoming, received++, last).doFinal(piece)
            if (head != null) body.write(plain) else {
                start.write(plain)
                val all = start.toByteArray()
                val length = if (all.size >= 4) ByteBuffer.wrap(all).int else Int.MAX_VALUE - 4
                if (length < 0) throw SyncProblem(SyncProblem.Why.BROKEN)
                if (all.size >= 4L + length) {
                    head = JSONObject(String(all, 4, length))
                    body.write(all, 4 + length, all.size - 4 - length)
                }
            }
            if (last == 1.toByte()) return head ?: throw SyncProblem(SyncProblem.Why.BROKEN)
        }
    }

    /** Asks for [head] and gives the answer's head; an error of the PC becomes a [SyncProblem]. */
    fun ask(head: JSONObject, body: ByteArray = ByteArray(0), answer: OutputStream = ByteArrayOutputStream()): JSONObject {
        send(head, body)
        val reply = receive(answer)
        reply.text("error")?.let { error ->
            throw SyncProblem(when (error) { "changed" -> SyncProblem.Why.CHANGED; "removed" -> SyncProblem.Why.REMOVED; else -> SyncProblem.Why.BROKEN }, error)
        }
        return reply
    }
    override fun close() { runCatching { closing?.close() } }

    companion object {
        const val PIECE = 1024 * 1024
        private fun direction(key: ByteArray, way: String, phone: ByteArray, pc: ByteArray): SecretKeySpec {
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }
            return SecretKeySpec(mac.doFinal(way.toByteArray() + phone + pc), "AES")
        }
        private fun cipher(mode: Int, key: SecretKeySpec, count: Long, last: Byte): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(128, ByteBuffer.allocate(12).putInt(0).putLong(count).array()))
            updateAAD(byteArrayOf(last))
        }
    }
}

/** Finds Vern on a PC in the same network and opens a line to it. */
internal object SyncLink {
    const val PORT = 47823
    private val HELLO = "VERN1".toByteArray()

    fun codeKey(code: String): ByteArray = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(PBEKeySpec(code.toCharArray(), "vern pairing".toByteArray(), 200_000, 256)).encoded

    /** Opens a line on [socket]. A [device] of zeros means this phone is being paired with [key] made from a code. */
    fun greet(socket: Socket, device: ByteArray, key: ByteArray): SyncLine {
        socket.soTimeout = 30_000
        socket.tcpNoDelay = true
        val ours = ByteArray(32).also(SecureRandom()::nextBytes)
        socket.getOutputStream().apply { write(HELLO + device + ours); flush() }
        val input = DataInputStream(socket.getInputStream().buffered())
        val answer = ByteArray(5).also(input::readFully)
        if (String(answer) == "GONE!") throw SyncProblem(SyncProblem.Why.REMOVED)
        if (!answer.contentEquals(HELLO)) throw SyncProblem(SyncProblem.Why.NOT_FOUND)
        val theirs = ByteArray(32).also(input::readFully)
        // The PC writes the whole joined library before it answers.
        socket.soTimeout = 180_000
        return SyncLine(input, socket.getOutputStream(), key, ours, theirs, socket)
    }

    /** The first PC that knows this phone: the ones that answer on the network, then where it was last time. */
    fun open(context: Context, device: ByteArray, key: ByteArray, addresses: List<String>, port: Int): Pair<SyncLine, InetSocketAddress> {
        val network = localNetwork(context)
        val asked = HashSet<InetSocketAddress>()
        var removed = false
        fun attempt(places: List<InetSocketAddress>): Pair<SyncLine, InetSocketAddress>? {
            for (place in places) if (asked.add(place)) {
                val socket = Socket()
                try {
                    // Wi-Fi without internet is not what Android sends by itself; a hotspot of this phone has no network of its own.
                    network?.takeUnless { isOwnHotspot(place.address) }?.bindSocket(socket)
                    socket.connect(place, 2_000)
                    return greet(socket, device, key) to place
                } catch (problem: Exception) {
                    runCatching { socket.close() }
                    if (problem is SyncProblem && problem.why == SyncProblem.Why.REMOVED) removed = true
                }
            }
            return null
        }
        attempt(search(network))?.let { return it }
        attempt(addresses.mapNotNull { runCatching { InetSocketAddress(InetAddress.getByName(it), port) }.getOrNull() })?.let { return it }
        throw SyncProblem(if (removed) SyncProblem.Why.REMOVED else SyncProblem.Why.NOT_FOUND)
    }

    private fun localNetwork(context: Context): Network? {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
        @Suppress("DEPRECATION")
        return manager.allNetworks.firstOrNull { one ->
            manager.getNetworkCapabilities(one)?.let {
                !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && (it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            } == true
        }
    }
    private fun interfaces() = runCatching { NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback } }.getOrDefault(emptyList())
    /** An address behind an interface that this phone itself made, as its hotspot does. */
    private fun isOwnHotspot(address: InetAddress): Boolean = interfaces().filter { it.name.startsWith("ap") || it.name.startsWith("swlan") || it.name.startsWith("rndis") || it.name.startsWith("wlan1") }
        .any { one -> one.interfaceAddresses.any { own -> own.broadcast != null && samePart(own.address.address, address.address, own.networkPrefixLength.toInt()) } }
    private fun samePart(a: ByteArray, b: ByteArray, bits: Int) = a.size == b.size && (0 until bits).all { (a[it / 8].toInt() xor b[it / 8].toInt()) and (128 shr it % 8) == 0 }

    /** Asks "is Vern here?" on every network of this phone and waits a moment for answers. */
    private fun search(network: Network?): List<InetSocketAddress> {
        val found = LinkedHashSet<InetSocketAddress>()
        val targets = interfaces().flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast }.distinct()
        for (socketNetwork in listOf(network, null).distinct()) runCatching {
            DatagramSocket().use { socket ->
                socketNetwork?.bindSocket(socket)
                socket.broadcast = true
                socket.soTimeout = 400
                targets.forEach { runCatching { socket.send(DatagramPacket(HELLO, HELLO.size, it, PORT)) } }
                val answer = DatagramPacket(ByteArray(16), 16)
                val end = System.nanoTime() + 1_200_000_000L
                while (System.nanoTime() < end) try {
                    socket.receive(answer)
                    if (answer.length == 7 && answer.data.copyOf(5).contentEquals(HELLO)) {
                        found += InetSocketAddress(answer.address, (answer.data[5].toInt() and 255 shl 8) or (answer.data[6].toInt() and 255))
                        break
                    }
                } catch (_: SocketTimeoutException) { }
            }
        }.also { if (found.isNotEmpty()) return found.toList() }
        return found.toList()
    }

    /** A code that is not the PC's ends the line without a word. */
    fun <T> withCode(work: () -> T): T = try { work() } catch (_: EOFException) { throw SyncProblem(SyncProblem.Why.WRONG_CODE) } catch (_: GeneralSecurityException) { throw SyncProblem(SyncProblem.Why.WRONG_CODE) }
}

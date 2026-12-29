package com.veritas.reader

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.AtomicFile
import android.util.Base64
import androidx.core.graphics.scale
import androidx.work.WorkManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

/** The PC this phone is paired with. */
internal class SyncPc(val id: String, val key: ByteArray, val name: String, val addresses: List<String>, val port: Int, val lastAt: Long) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("key", Base64.encodeToString(key, Base64.NO_WRAP)).put("name", name)
        .put("addresses", JSONArray(addresses)).put("port", port).put("lastAt", lastAt)
    fun seen(place: InetSocketAddress, at: Long = lastAt) =
        SyncPc(id, key, name, (listOfNotNull(place.address?.hostAddress) + addresses).distinct().take(5), place.port, at)
    companion object {
        fun fromJson(json: JSONObject) = SyncPc(json.getString("id"), Base64.decode(json.getString("key"), Base64.NO_WRAP), json.optString("name"),
            json.optJSONArray("addresses").strings().toList(), json.optInt("port", SyncLink.PORT), json.optLong("lastAt"))
    }
}

/** Something a sync took away here; it can be put back for a month. */
internal data class SyncGone(val key: String, val kind: String, val text: String, val at: Long)

internal data class SyncState(
    val pc: SyncPc? = null,
    val busy: Boolean = false,
    val problem: SyncProblem.Why? = null,
    /** What the first sync will do; nothing is changed until the reader says yes. */
    val preview: SyncSummary? = null,
    /** Books that are on the PC only, for the shelf. Their covers lie where those of other books do. */
    val books: List<SavedDocument> = emptyList(),
    val arriving: Set<String> = emptySet(),
    val gone: List<SyncGone> = emptyList()
)

/** One sync over an open line, without anything of Android's screens, so it can be tried against a PC in a test. */
internal class SyncExchange(private val line: SyncLine, private val library: SyncLibrary) {
    private val memory = library.memory

    /** Returns what would be joined when the first sync still needs a yes; otherwise joins and returns null. */
    suspend fun join(confirmed: Boolean, backUp: suspend () -> Unit): SyncSummary? {
        repeat(4) {
            val body = ByteArrayOutputStream()
            val head = line.ask(JSONObject().put("op", "state"), answer = body)
            var pc = JSONObject(body.toString("UTF-8")).items()
            var own = library.settle(library.render(pc))
            val twins = SyncJoin.twins(own, pc, memory.base)
            if (twins.isNotEmpty()) { library.adopt(twins); own = library.render(pc) }
            val phone = library.outgoing(own)
            pc = pc - SyncJoin.covered(phone, pc, memory.base)
            val joined = SyncJoin.join(phone, pc, memory.base)
            if (memory.base.isEmpty()) {
                if (!confirmed) return SyncJoin.summary(phone, pc, joined)
                backUp()
            }
            val here = memory.books.values.toSet()
            val onPc = head.optJSONArray("here").strings()
            val reply = try {
                line.ask(JSONObject().put("op", "apply").put("revision", head.getString("revision")).put("here", JSONArray(here)), JSONObject(joined).toString().toByteArray())
            } catch (problem: SyncProblem) {
                if (problem.why == SyncProblem.Why.CHANGED) return@repeat else throw problem
            }
            if (!library.apply(own, joined, onPc)) return@repeat
            reply.optJSONArray("covers").strings().forEach { key -> line.ask(JSONObject().put("op", "take-cover").put("key", key), library.cover(key)) }
            library.booksOnPc().map { it.id.removePrefix(ON_PC) }.filter { !library.coverFile(it).exists() }.forEach { key ->
                val cover = ByteArrayOutputStream()
                line.ask(JSONObject().put("op", "cover").put("key", key), answer = cover)
                library.saveCover(key, cover.toString("UTF-8"))
            }
            head.optJSONArray("wanted").strings().forEach { key ->
                val doc = library.documentOf(key) ?: return@forEach
                // One book that is too large or was moved must not stop the others.
                try {
                    val (name, bytes) = library.fileOf(doc)
                    if (bytes.size <= LARGEST_BOOK) line.ask(JSONObject().put("op", "take-book").put("key", key).put("name", name), bytes)
                } catch (problem: SyncProblem) { if (problem.why != SyncProblem.Why.BROKEN) throw problem } catch (_: OutOfMemoryError) { }
            }
            line.ask(JSONObject().put("op", "done"))
            return null
        }
        throw SyncProblem(SyncProblem.Why.CHANGED)
    }

    companion object {
        const val ON_PC = "pc-"
        const val LARGEST_BOOK = 64 * 1024 * 1024
    }
}

/**
 * Sync with Vern on a PC over Wi-Fi: when Vern is opened, when a book is closed and when the reader asks. Never by itself
 * in the background, and never by itself while Vern reads aloud.
 */
internal object SyncCenter {
    private const val CALM = 30_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val one = Mutex()
    private var lastTry = 0L
    val state = MutableStateFlow(SyncState())
    /** Ids of the books whose place moved in a sync that just ended; the screens read the library again. */
    val joined = MutableSharedFlow<Set<String>>(extraBufferCapacity = 4)

    private fun folder(context: Context) = File(context.noBackupFilesDir, "sync").apply { mkdirs() }
    private fun pcFile(context: Context) = AtomicFile(File(folder(context), "pc.json"))
    private fun memory(context: Context) = SyncMemory(File(folder(context), "library.json"))
    private fun library(context: Context) = SyncLibrary(DocumentRepository(context), memory(context))

    private fun save(context: Context, pc: SyncPc) {
        val file = pcFile(context)
        val out = file.startWrite()
        try { out.write(pc.toJson().toString().toByteArray()); file.finishWrite(out) } catch (failure: Exception) { file.failWrite(out); throw failure }
        state.update { it.copy(pc = pc) }
    }
    private fun show(library: SyncLibrary) = state.update { it.copy(books = library.booksOnPc(), gone = library.gone()) }

    /** Reads what is known about the PC, then syncs when that is due. */
    fun opened(context: Context) = scope.launch {
        one.withLock {
            if (state.value.pc == null) {
                val pc = runCatching { SyncPc.fromJson(JSONObject(pcFile(context).readFully().decodeToString())) }.getOrNull() ?: return@launch
                state.update { it.copy(pc = pc) }
                show(library(context))
            }
        }
        syncQuietly(context)
    }

    fun syncQuietly(context: Context) {
        val now = System.currentTimeMillis()
        // The first sync waits for a yes on the sync page.
        val pc = state.value.pc ?: return
        if (pc.lastAt == 0L || PlaybackStateStore.isPlaying || now - lastTry < CALM) return
        sync(context, confirmed = false)
    }

    fun sync(context: Context, confirmed: Boolean) = scope.launch {
        lastTry = System.currentTimeMillis()
        busy {
            val pc = state.value.pc ?: return@busy
            val repository = DocumentRepository(context)
            val (line, place) = SyncLink.open(context, bytes(pc.id), pc.key, pc.addresses, pc.port)
            line.use {
                val library = SyncLibrary(repository, memory(context))
                val before = repository.loadDocuments().associate { it.id to it.currentIndex }
                val summary = SyncExchange(line, library).join(confirmed) { backUp(context) }
                state.update { it.copy(preview = summary) }
                if (summary == null) {
                    save(context, pc.seen(place, System.currentTimeMillis()))
                    show(library)
                    joined.emit(repository.loadDocuments().filter { doc -> before[doc.id].let { it != null && it != doc.currentIndex } }.map { it.id }.toSet())
                }
            }
        }
    }

    fun pair(context: Context, invitation: SyncInvitation) = scope.launch {
        busy {
            val key = SyncLink.codeKey(invitation.code)
            // While pairing, "removed" means that no code is open on that PC.
            val (line, place) = try { SyncLink.open(context, ByteArray(16), key, invitation.addresses, invitation.port) }
                catch (problem: SyncProblem) { throw if (problem.why == SyncProblem.Why.REMOVED) SyncProblem(SyncProblem.Why.WRONG_CODE) else problem }
            val reply = line.use { SyncLink.withCode { it.ask(JSONObject().put("name", phoneName(context))) } }
            File(folder(context), "library.json").delete()
            save(context, SyncPc(reply.getString("id"), Base64.decode(reply.getString("key"), Base64.NO_WRAP), reply.optString("name", "PC"), invitation.addresses, invitation.port, 0L).seen(place))
        }
        if (state.value.problem == null) sync(context, confirmed = false).join()
    }

    /** Ends the pairing here, and on the PC when that can be reached. What was joined stays on both. */
    fun leave(context: Context) = scope.launch {
        one.withLock {
            val pc = state.value.pc ?: return@withLock
            state.update { it.copy(busy = true) }
            runCatching { SyncLink.open(context, bytes(pc.id), pc.key, pc.addresses, pc.port).first.use { it.ask(JSONObject().put("op", "leave")) } }
            library(context).run { booksOnPc().forEach { CoverExtractor.deleteCover(context, it.id) } }
            pcFile(context).delete()
            File(folder(context), "library.json").delete()
            state.value = SyncState()
        }
    }

    /** Brings the file of a book over; null when the PC cannot be reached. */
    suspend fun bring(context: Context, book: SavedDocument): File? = withContext(Dispatchers.IO) {
        state.update { it.copy(arriving = it.arriving + book.id) }
        var file: File? = null
        busy {
            val pc = state.value.pc ?: return@busy
            val target = File(context.cacheDir, "sync").apply { mkdirs() }.let { File(it, "book.part") }
            val (line, place) = SyncLink.open(context, bytes(pc.id), pc.key, pc.addresses, pc.port)
            val head = line.use { target.outputStream().use { out -> it.ask(JSONObject().put("op", "book").put("key", book.id.removePrefix(SyncExchange.ON_PC)), answer = out) } }
            val name = head.optString("name").substringAfterLast('/').substringAfterLast('\\').ifBlank { "book.txt" }
            file = File(target.parentFile, name).also { it.delete(); check(target.renameTo(it)) }
            save(context, pc.seen(place))
        }
        if (file == null) state.update { it.copy(arriving = it.arriving - book.id) }
        file
    }

    /** The book [documentId] came from the PC: it takes the place, marks and notes that were agreed on. */
    suspend fun arrived(context: Context, book: SavedDocument, documentId: String?) = withContext(Dispatchers.IO) {
        one.withLock {
            val library = library(context)
            if (documentId != null) {
                library.memory.books[documentId] = book.id.removePrefix(SyncExchange.ON_PC)
                library.settle(library.render())
                library.memory.save()
                CoverExtractor.deleteCover(context, book.id)
            }
            show(library)
        }
        state.update { it.copy(arriving = it.arriving - book.id) }
    }

    fun hide(context: Context, book: SavedDocument) = scope.launch {
        one.withLock { library(context).run { memory.hidden += book.id.removePrefix(SyncExchange.ON_PC); memory.save(); show(this) } }
    }
    fun restore(context: Context, key: String) = scope.launch {
        one.withLock { library(context).run { restore(key); show(this) } }
        joined.emit(emptySet())
    }
    fun forgetProblem() = state.update { it.copy(problem = null) }
    fun forgetPreview() = state.update { it.copy(preview = null) }

    private suspend fun busy(work: suspend () -> Unit) = one.withLock {
        state.update { it.copy(busy = true, problem = null) }
        val problem = try { work(); null } catch (cancelled: CancellationException) { throw cancelled } catch (problem: SyncProblem) { problem.why } catch (failure: Exception) {
            android.util.Log.w("SyncCenter", "Sync with the PC did not end", failure)
            SyncProblem.Why.BROKEN
        }
        state.update { it.copy(busy = false, problem = problem) }
    }
    private suspend fun backUp(context: Context) {
        AutoBackupWorker.backUpNow(context).result.get()
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(AutoBackupWorker.MANUAL_WORK_NAME).first { all -> all.isNotEmpty() && all.all { it.state.isFinished } }
        if (AutoBackupWorker.lastStatus(context) == AutomaticBackupStatus.FAILED) throw SyncProblem(SyncProblem.Why.BROKEN, "No backup could be made.")
    }
    private fun phoneName(context: Context) = android.provider.Settings.Global.getString(context.contentResolver, "device_name")?.takeIf { it.isNotBlank() } ?: Build.MODEL
    private fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

// Books that are on the PC only, and the covers that go both ways.
internal fun SyncLibrary.coverFile(key: String) = File(CoverExtractor.coversDir(repository.appContext), "${SyncExchange.ON_PC}$key.cover.jpg")
internal fun SyncLibrary.saveCover(key: String, data: String) {
    val bytes = if (data.isBlank()) ByteArray(0) else runCatching { Base64.decode(data.substringAfter(','), Base64.DEFAULT) }.getOrDefault(ByteArray(0))
    // An empty file says that the PC has no picture, so it is not asked again.
    coverFile(key).writeBytes(bytes)
}
internal fun SyncLibrary.cover(key: String): ByteArray {
    val doc = documentOf(key) ?: return ByteArray(0)
    val picture = BookCoverLoader.document(repository.appContext, doc.id, doc.catalogId) ?: return ByteArray(0)
    val factor = minOf(400f / picture.width, 600f / picture.height, 1f)
    val small = picture.scale((picture.width * factor).toInt().coerceAtLeast(1), (picture.height * factor).toInt().coerceAtLeast(1))
    for (quality in listOf(85, 60, 35)) {
        val out = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (out.size() <= 180 * 1024) return ("data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)).toByteArray()
    }
    return ByteArray(0)
}
internal fun SyncLibrary.booksOnPc(): List<SavedDocument> {
    val here = memory.books.values.toSet()
    return memory.there.filter { it !in here && it !in memory.hidden }.mapNotNull { key ->
        val book = memory.base["book:$key"] ?: return@mapNotNull null
        val place = memory.base["place:$key"]
        val at = place?.optLong("at") ?: 0L
        val author = book.text("author")?.takeIf { it.isNotBlank() && !book.optString("title").contains(it, ignoreCase = true) }
        SavedDocument(SyncExchange.ON_PC + key, listOfNotNull(book.text("title"), author).joinToString(" - "), "", book.text("format").orEmpty().uppercase(), at, at,
            currentIndex = place?.optInt("part") ?: 0, chunkCount = 10_000, charCount = 0, preview = "", catalogId = book.text("catalog").orEmpty())
    }.sortedByDescending { it.updatedAt }
}
internal fun SyncLibrary.gone(): List<SyncGone> = memory.gone.mapNotNull { (key, gone) ->
    val value = gone.optJSONObject("value") ?: return@mapNotNull null
    val text = listOf("title", "front", "word", "name", "note", "words", "content", "text").firstNotNullOfOrNull { field -> value.text(field)?.trim()?.takeIf { it.isNotEmpty() } }
    SyncGone(key, key.substringBefore(':'), text.orEmpty().take(160), gone.optLong("at"))
}.sortedByDescending { it.at }

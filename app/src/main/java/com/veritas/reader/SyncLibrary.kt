package com.veritas.reader

import android.util.AtomicFile
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlin.math.roundToInt

/** What this phone remembers between two syncs with a PC. Kept out of Android's own backup: it is only true on this phone. */
internal class SyncMemory(private val file: File) {
    /** The list as it was after the last sync, also with what this phone cannot show. */
    var base: SyncItems = emptyMap()
    /** The same items as this phone writes them. What differs from this was changed here. */
    var mine: SyncItems = emptyMap()
    /** The shared name of each book in this library. */
    val books = HashMap<String, String>()
    /** Items that got the name the PC had for them, "card:<own id>" to the shared id. */
    val alias = HashMap<String, String>()
    /** Where an item stood when it was written, so its book need not be read again. */
    var spots: Map<String, String> = emptyMap()
    /** What a sync took away here, for a month. */
    val gone = HashMap<String, JSONObject>()
    /** Shared names of the books on the PC. */
    var there: Set<String> = emptySet()
    val hidden = HashSet<String>()

    init {
        runCatching { JSONObject(AtomicFile(file).readFully().decodeToString()) }.getOrNull()?.let { all ->
            base = all.optJSONObject("base").items()
            mine = all.optJSONObject("mine").items()
            all.optJSONObject("books").texts(books)
            all.optJSONObject("alias").texts(alias)
            spots = HashMap<String, String>().also { all.optJSONObject("spots").texts(it) }
            gone.putAll(all.optJSONObject("gone").items())
            there = all.optJSONArray("there").strings()
            hidden.addAll(all.optJSONArray("hidden").strings())
        }
    }

    fun save() {
        val all = JSONObject().put("base", JSONObject(base)).put("mine", JSONObject(mine)).put("books", JSONObject(books as Map<*, *>))
            .put("alias", JSONObject(alias as Map<*, *>)).put("spots", JSONObject(spots)).put("gone", JSONObject(gone as Map<*, *>))
            .put("there", JSONArray(there)).put("hidden", JSONArray(hidden))
        file.parentFile?.mkdirs()
        val atomic = AtomicFile(file)
        val out = atomic.startWrite()
        try { out.write(all.toString().toByteArray()); atomic.finishWrite(out) } catch (failure: Exception) { atomic.failWrite(out); throw failure }
    }

    fun docOf(item: JSONObject): String? = item.text("book")?.let { key -> books.entries.firstOrNull { it.value == key }?.key }
}

internal fun JSONObject?.items(): Map<String, JSONObject> = this?.let { all -> all.fields().mapNotNull { key -> all.optJSONObject(key)?.let { key to it } }.toMap() }.orEmpty()
private fun JSONObject?.texts(into: MutableMap<String, String>) { this?.let { all -> all.fields().forEach { into[it] = all.optString(it) } } }
internal fun JSONArray?.strings(): Set<String> = this?.let { (0 until it.length()).mapTo(LinkedHashSet(), it::optString) }.orEmpty()
/** The text of [field], or null when it has none. JSONObject.optString would give the word "null". */
internal fun JSONObject.text(field: String): String? = value(field) as? String
private fun JSONObject.whole(field: String): Long? = (value(field) as? Number)?.toLong()
private fun item(vararg fields: Pair<String, Any?>) = JSONObject().apply { fields.forEach { (name, value) -> put(name, value ?: JSONObject.NULL) } }
private fun String.kind() = substringBefore(':')
private fun String.id() = substringAfter(':')
private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
private fun sha256(text: String) = hex(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))

/** The same name for an older id on both devices: `stable_id` in android_restore.rs on the PC. */
internal fun sharedSyncId(kind: String, source: String): String {
    runCatching { UUID.fromString(source).toString() }.getOrNull()?.takeIf { it.equals(source, ignoreCase = true) }?.let { return it }
    val bytes = MessageDigest.getInstance("SHA-256").digest("vern:android:$kind:$source".toByteArray()).copyOf(16)
    bytes[6] = (bytes[6].toInt() and 15 or 128).toByte()
    bytes[8] = (bytes[8].toInt() and 63 or 128).toByte()
    return java.nio.ByteBuffer.wrap(bytes).let { UUID(it.long, it.long).toString() }
}

private val NOTE_MEDIA = Regex("""!\[(?:image|photo)?]\([^)]+\)|\[(?:image|audio|video):[^]]+]|\[(?:audio|video)]\([^)]+\)""", RegexOption.IGNORE_CASE)
/** The words of a note. Its pictures and recordings are files of this phone. */
internal fun noteWords(content: String) = if (NOTE_MEDIA.containsMatchIn(content)) content.replace(NOTE_MEDIA, "").trim() else content
/** New [words] with the pictures and recordings that [old] had. */
internal fun noteWithMedia(words: String, old: String) =
    (listOf(words) + NOTE_MEDIA.findAll(old).map { it.value }).filter { it.isNotBlank() }.joinToString("\n")

/** Describes the library of this phone as shared items, and takes a joined list over. Rules: `docs/vern-sync.md`. */
internal class SyncLibrary(val repository: DocumentRepository, val memory: SyncMemory) {
    private val context = repository.appContext
    private var refs = HashMap<String, String>()
    private var spots = HashMap<String, String>()
    private var documents = emptyMap<String, SavedDocument>()
    private var last: SyncItems = emptyMap()
    private var openText: Pair<String, List<String>>? = null
    private var openFinder: Pair<String, WordFinder>? = null

    private fun sentences(docId: String): List<String> {
        openText?.takeIf { it.first == docId }?.let { return it.second }
        val doc = documents[docId] ?: return emptyList()
        return ReaderTextIndex.build(repository.readText(doc), doc.pageCount).sentences.map { it.text }.also { openText = docId to it }
    }
    private fun find(docId: String, item: JSONObject): IntRange? {
        val finder = openFinder?.takeIf { it.first == docId }?.second ?: WordFinder(sentences(docId)).also { openFinder = docId to it }
        return finder.find(item.text("words").orEmpty(), item.optInt("part"))
    }
    private fun shared(kind: String, own: String) = memory.alias["$kind:$own"] ?: sharedSyncId(if (kind == "mark") "annotation" else kind, own)
    private fun name(kind: String, own: String) = "$kind:${shared(kind, own)}".also { refs[it] = own }
    private fun part(at: Int, count: Int) = (at.toLong() * 10_000 / count.coerceAtLeast(1)).toInt()
    private fun markRef(mark: ReaderAnnotation) = mark.selectionGroupId?.takeIf { it.isNotBlank() }?.let { "$it:${mark.type.name}" } ?: mark.stableKey

    private fun open(doc: SavedDocument): InputStream? = runCatching {
        repository.originalFile(doc)?.inputStream() ?: repository.originalUri(doc)?.let(context.contentResolver::openInputStream)
    }.getOrNull()
    private fun fileDigest(doc: SavedDocument): String? = runCatching {
        open(doc)?.use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            while (true) { val read = input.read(buffer); if (read < 0) break; digest.update(buffer, 0, read) }
            hex(digest.digest())
        }
    }.getOrNull()

    /** An item as it was written before, when it still stands at [spot]: its book need not be read again. */
    private fun before(key: String, spot: String, lastSpots: Map<String, String>) =
        last[key]?.takeIf { lastSpots[key] == spot } ?: memory.mine[key]?.takeIf { memory.spots[key] == spot }

    /** Everything this phone has. [pc] tells which books the PC knows, so the same book gets one name. */
    fun render(pc: SyncItems = emptyMap()): SyncItems {
        val items = sortedMapOf<String, JSONObject>()
        val lastSpots = spots
        refs = HashMap(); spots = HashMap(); openText = null; openFinder = null
        val all = repository.loadDocuments().map { if (it.sentenceIndexVersion < 2) repository.ensureSentenceIndex(it) else it }
        documents = all.associateBy { it.id }
        (memory.books.keys - documents.keys).forEach { id -> memory.books.remove(id)?.let(memory.hidden::add) }
        val known = pc.filterKeys { it.startsWith("book:") } + memory.base.filterKeys { it.startsWith("book:") }
        for (doc in all) {
            // Still coming in: its text and its file are not whole yet.
            if (doc.partial && doc.originalFileName.isBlank()) continue
            val stamp = doc.originalFileName.ifBlank { "text:${doc.charCount}" }
            val before = memory.books[doc.id]?.let { before("book:$it", stamp, lastSpots) }
            val file = if (before != null) before.text("file") else fileDigest(doc)
            val letters = if (before != null) before.text("letters") else if (file == null) sha256(SyncJoin.letters(sentences(doc.id).joinToString(""))) else null
            val catalog = doc.catalogId.substringBefore(':').ifBlank { null }
            val key = memory.books.getOrPut(doc.id) {
                val taken = memory.books.values.toSet()
                known.entries.firstOrNull { (name, book) ->
                    name.id() !in taken && ((file != null && file == book.text("file")) || (catalog != null && catalog == book.text("catalog")) ||
                        (letters != null && letters == book.text("letters")))
                }?.key?.id() ?: (file ?: letters ?: sha256(doc.id)).take(32).takeIf { it !in taken } ?: UUID.randomUUID().toString().replace("-", "")
            }
            memory.hidden.remove(key)
            refs["book:$key"] = doc.id
            spots["book:$key"] = stamp
            // On the phone a collection is a reading list, and an author is a part of the title.
            items["book:$key"] = item("title" to doc.title, "author" to null, "format" to doc.originalFileName.substringAfterLast('.', "txt").lowercase().take(8),
                "catalog" to catalog, "file" to file, "letters" to letters, "favorite" to doc.favorite, "collection" to null)
            val spot = "${doc.currentIndex}/${doc.chunkCount}"
            spots["place:$key"] = spot
            refs["place:$key"] = doc.id
            items["place:$key"] = before("place:$key", spot, lastSpots) ?: item("book" to key,
                "words" to if (doc.currentIndex <= 0) "" else sentences(doc.id).getOrElse(doc.currentIndex) { "" },
                "part" to part(doc.currentIndex, doc.chunkCount), "at" to doc.updatedAt)
        }
        // Removing a book here takes its name off times and words; the PC still has it.
        fun away(key: String) = memory.base[key]?.takeIf { it.text("book") != null && memory.docOf(it) == null }?.text("book")
        for ((docId, marks) in repository.loadAllAnnotations().groupBy { it.documentId }) {
            val book = memory.books[docId] ?: continue
            for ((ref, group) in marks.groupBy(::markRef)) {
                val key = name("mark", ref)
                val from = group.minOf { it.chunkIndex }
                val to = group.maxOf { it.chunkIndex }
                val spot = "$from-$to/${documents[docId]?.chunkCount}"
                spots[key] = spot
                val before = before(key, spot, lastSpots)
                items[key] = item("book" to book, "kind" to if (group.first().type == AnnotationType.NOTE) "note" else "bookmark",
                    "words" to (before?.text("words") ?: sentences(docId).let { it.subList(from.coerceAtMost(it.size), (to + 1).coerceAtMost(it.size)) }.joinToString(" ").take(4000)),
                    "part" to (before?.optInt("part") ?: part(from, sentences(docId).size)),
                    "note" to group.map { it.note.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n\n"),
                    "color" to color(group.first().highlightColor), "created" to group.minOf { it.createdAt }, "updated" to group.maxOf { it.updatedAt })
            }
        }
        repository.loadDocumentNotes().forEach { (docId, text) -> memory.books[docId]?.let { items["booknote:$it"] = item("book" to it, "text" to text) } }
        repository.loadAllFlashcards().forEach { card ->
            items[name("card", card.id)] = item("book" to (memory.books[card.documentId] ?: away("card:${shared("card", card.id)}")), "deck" to card.setName, "front" to card.front, "back" to card.back,
                "page" to card.page.takeIf { it > 0 }, "sched" to item("recall" to card.recall, "due" to card.nextReviewDueTimestamp, "days" to card.intervalDays,
                    "reps" to card.repetitionCount, "ease" to (card.easeFactor * 1000).roundToInt()))
        }
        repository.loadAllQuizzes().forEach { quiz ->
            items[name("quiz", quiz.id)] = item("book" to (memory.books[quiz.documentId] ?: away("quiz:${shared("quiz", quiz.id)}")), "title" to quiz.title,
                "questions" to JSONArray(quiz.questions.map { item("question" to it.question, "options" to JSONArray(it.options), "answer" to it.answer, "explanation" to it.explanation, "page" to it.page) }),
                "best" to quiz.calibratedBestScore.takeIf { it >= 0 }, "tries" to JSONArray(quiz.tries.map { item("score" to it.score, "total" to it.total, "at" to it.at) }),
                "created" to quiz.createdAtTimestamp)
        }
        val notebooks = repository.loadNoteNotebooks()
        notebooks.forEach { items[name("notebook", it.id)] = item("name" to it.name, "created" to it.createdAt) }
        val labels = notebooks.map { it.id }.toSet()
        val notes = repository.loadGeneralNotesSnapshot().let { it.active + it.trashed }
        notes.filterNot { it.title.startsWith(VOCAB) }.forEach { note ->
            items[name("note", note.id)] = item("title" to note.title, "content" to noteWords(note.content), "color" to color(note.color), "pinned" to note.pinned,
                "checklist" to note.isChecklist, "labels" to JSONArray(note.allLabelIds.filter { it in labels }.map { shared("notebook", it) }), "reminder" to note.reminderAt?.takeIf { it > 0 },
                "created" to note.createdAt, "updated" to note.updatedAt, "deleted" to note.deletedAt)
        }
        // A book that is not here, or came just now, still stands in its lists.
        fun unsettled(key: String) = memory.books.values.none { it == key } || ("place:$key" in memory.base && "place:$key" !in memory.mine)
        repository.loadReadingListCatalog().lists.forEach { list ->
            val key = name("list", list.id)
            val books = list.items.mapNotNullTo(ArrayList()) { entry -> memory.books[entry.documentId]?.let { item("book" to it, "at" to entry.addedAt) } }
            memory.base[key]?.optJSONArray("books").objects().forEachIndexed { at, entry ->
                val book = entry.optString("book")
                if (unsettled(book) && books.none { it.optString("book") == book }) books.add(at.coerceAtMost(books.size), entry)
            }
            items[key] = item("title" to list.title, "description" to list.description, "archived" to list.archived, "sort" to SORTS[list.sortMode.ordinal],
                "books" to JSONArray(books), "created" to list.createdAt, "updated" to list.updatedAt)
        }
        val today = System.currentTimeMillis()
        repository.loadReadingSessions().forEach { one ->
            // The sitting that is going on now is sent when it is over.
            if (one.closedReason == null && !one.manual && today - one.checkpointAt < 3_600_000L) return@forEach
            val key = name("session", one.id)
            // The days as measured: a corrected time and "left out" go along by themselves.
            val days = one.manualDate?.let { mapOf(it.toString() to (one.correctedMillis ?: one.measuredMillis)) } ?: one.copy(correctedMillis = null, excluded = false).dayTotals
            items[key] = item("book" to (memory.books[one.documentId] ?: away(key)), "title" to one.title, "mode" to one.mode.name.lowercase(), "start" to one.startedAt,
                "updated" to one.modifiedAt, "days" to JSONObject(days), "corrected" to one.correctedMillis, "excluded" to one.excluded, "manual" to one.manual)
        }
        notes.filter { it.deletedAt == null && it.title.startsWith(VOCAB) }.forEach { note ->
            val book = memory.books[note.title.removePrefix(VOCAB)] ?: return@forEach
            note.content.split("\n\n").forEach { raw ->
                val entry = parseVocabularyNoteContent(raw).singleOrNull()?.takeIf { it.word.isNotBlank() } ?: return@forEach
                val key = "word:" + sharedSyncId("word", "$book:${entry.word.trim().lowercase()}")
                if (key !in items) items[key] = item("book" to book, "word" to entry.word, "meaning" to entry.explanation, "raw" to raw)
            }
        }
        val tracked = repository.loadTrackerDays()
        val restored = repository.loadRestoredStreakDays()
        (tracked.keys + restored).forEach { date ->
            val day = tracked[date] ?: ReaderTrackerDay(date)
            items["day:$date"] = item("opens" to day.appOpenCount, "usage" to day.usageMillis, "ms" to day.readingMillis, "read" to day.readDocumentIds.isNotEmpty(), "restored" to (date in restored))
        }
        repository.loadTrackerCompletions().forEach { done ->
            memory.books[done.documentId]?.let { items["done:$it@${trackerDateKey(done.completedAt)}"] = item("book" to it, "title" to done.title, "at" to done.completedAt, "done" to true) }
        }
        last = items
        return items
    }

    /** What this phone sends: what it wrote itself since the last sync, over what was agreed on then. */
    fun outgoing(own: SyncItems): SyncItems {
        val items = sortedMapOf<String, JSONObject>()
        for ((key, value) in own) {
            val agreed = memory.base[key]
            val before = memory.mine[key]
            items[key] = if (agreed == null) value else JSONObject(agreed.toString()).also { joined ->
                value.fields().forEach { if (before == null || !SyncJoin.same(before.value(it), value.value(it))) joined.put(it, value.get(it)) }
            }
        }
        for ((key, value) in memory.base) {
            if (key in own) continue
            // What was never shown here, or belongs to a book that is not here, was not deleted here.
            if (key.kind() in ALWAYS || key !in memory.mine || (value.text("book") != null && memory.docOf(value) == null)) items[key] = value
        }
        return items
    }

    /** Takes over what was agreed on earlier for books that came since. */
    fun settle(own: SyncItems): SyncItems {
        val arrived = memory.base.keys.filter { it.startsWith("place:") && it !in memory.mine && it in own }.map { it.id() }.toSet()
        if (arrived.isEmpty()) return own
        val waiting = memory.base.filter { (key, value) ->
            // Read on here before the PC was heard of: that stays.
            val further = key.startsWith("place:") && own[key]?.let { it.optInt("part") > 0 && it.optLong("at") > value.optLong("at") } == true
            key !in memory.mine && value.text("book") in arrived && !further
        }
        // A list names the books it could not show yet, so it is written again when one of them came.
        val lists = outgoing(own).filterKeys { it.startsWith("list:") }
        val after = repository.allOrNothing { write(waiting + lists, own); render() }
        memory.mine = memory.mine + after.filterKeys { it in waiting || it in lists }
        memory.spots = memory.spots + spots.filterKeys { it in waiting }
        return after
    }

    fun documentOf(key: String): SavedDocument? = memory.books.entries.firstOrNull { it.value == key }?.let { documents[it.key] }
    /** The file of a book, or its text when it never had one. */
    fun fileOf(doc: SavedDocument): Pair<String, ByteArray> = open(doc)?.use { input ->
        val type = doc.originalFileName.substringAfterLast('.', "").takeIf { it.length in 1..8 } ?: doc.originalMimeType.substringAfterLast('/').take(8)
        "${fileName(doc.title)}.$type" to input.readBytes()
    } ?: ("${fileName(doc.title)}.txt" to repository.readText(doc).toByteArray())
    private fun fileName(title: String) = title.map { if (it.isISOControl() || it in "/\\:*?\"<>|") ' ' else it }.joinToString("").trim().take(120).ifBlank { "book" }

    /** Gives items the name the PC has for the same thing. */
    fun adopt(twins: Map<String, String>) = twins.forEach { (own, theirs) -> refs[own]?.let { memory.alias["${own.kind()}:$it"] = theirs.id() } }

    /**
     * Takes the joined list over. [own] is what the join began with; false when something was changed here since, and then
     * nothing is touched and the sync starts again.
     */
    fun apply(own: SyncItems, joined: SyncItems, onPc: Set<String>): Boolean = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
        val now = render()
        if (now.keys != own.keys || now.any { (key, value) -> key.kind() != "day" && !SyncJoin.same(value, own[key]) }) return false
        val sent = outgoing(now)
        val lost = now.filterKeys { it !in joined && it.kind() !in ALWAYS }
        val changed = joined.filter { (key, value) -> key !in now || !SyncJoin.same(sent[key], value) }
        val whole = repository.loadGeneralNotesSnapshot().let { it.active + it.trashed }.associateBy { it.id }
        val lostNotes = lost.keys.filter { it.startsWith("note:") }.associateWith { whole[refs[it]] }
        val after = repository.allOrNothing { write(changed, now, lost.keys); render() }
        val at = System.currentTimeMillis()
        lost.filterKeys { it.kind() != "done" }.forEach { (key, value) ->
            memory.gone[key] = JSONObject().put("value", value).put("at", at).apply { lostNotes[key]?.let { put("whole", it.toJson()) } }
        }
        memory.gone.entries.removeAll { it.value.optLong("at") < at - MONTH }
        memory.base = joined
        memory.mine = after.filterKeys { it in joined }
        memory.spots = spots
        memory.there = onPc
        memory.save()
        refreshReminders(changed.keys, lostNotes.values.mapNotNull { it?.id })
        updateVeritasWidgets(context)
        true
    }

    /** Puts something back that a sync took away. */
    fun restore(key: String) = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
        val gone = memory.gone[key] ?: return@synchronized
        val own = render()
        repository.allOrNothing {
            val whole = gone.optJSONObject("whole")?.let { GeneralNote.fromJson(it) }
            if (whole != null) repository.replaceStoredGeneralNotes(repository.loadGeneralNotesSnapshot().let { it.active + it.trashed } + whole) else write(mapOf(key to gone.getJSONObject("value")), own)
        }
        memory.gone.remove(key)
        memory.save()
        refreshReminders(setOf(key))
    }

    private fun refreshReminders(keys: Set<String>, lost: List<String> = emptyList()) {
        val ids = (keys.filter { it.startsWith("note:") }.map { refs[it] ?: it.id() } + lost).ifEmpty { return }
        ids.forEach { NoteReminderScheduler.cancel(context, it) }
        NoteReminderScheduler.scheduleAll(context, repository.loadGeneralNotes())
    }

    /** Writes [items] and takes [remove] away. An item this phone cannot show, such as a mark whose words are not found, stays in the agreed list only. */
    private fun write(items: SyncItems, own: SyncItems, remove: Set<String> = emptySet()) {
        val kinds = (items.keys + remove).mapTo(HashSet()) { it.kind() }
        val marks = if ("mark" in kinds) repository.loadAllAnnotations().toMutableList() else mutableListOf()
        val bookNotes = repository.loadDocumentNotes().toMutableMap()
        val cards = if ("card" in kinds) repository.loadAllFlashcards().toMutableList() else mutableListOf()
        val quizzes = repository.loadAllQuizzes().toMutableList()
        val notebooks = repository.loadNoteNotebooks().toMutableList()
        val snapshot = repository.loadGeneralNotesSnapshot()
        val notes = (snapshot.active + snapshot.trashed).toMutableList()
        val lists = repository.loadReadingListCatalog().lists.toMutableList()
        val days = repository.loadTrackerDays().toMutableMap()
        val restored = repository.loadRestoredStreakDays().toMutableSet()
        val finished = repository.loadTrackerCompletions().toMutableList()
        fun word(note: GeneralNote, entry: String?): (String) -> Boolean = { chunk -> parseVocabularyNoteContent(chunk).singleOrNull()?.word?.trim()?.lowercase() == entry?.trim()?.lowercase() && note.title.startsWith(VOCAB) }

        for (key in remove) {
            val ref = refs[key] ?: key.id()
            when (key.kind()) {
                "mark" -> marks.removeAll { markRef(it) == ref }
                "booknote" -> memory.books.entries.firstOrNull { it.value == key.id() }?.let { bookNotes.remove(it.key) }
                "card" -> cards.removeAll { it.id == ref }
                "quiz" -> quizzes.removeAll { it.id == ref }
                "notebook" -> {
                    notebooks.removeAll { it.id == ref }
                    notes.replaceAll { if (ref in it.allLabelIds) it.withLabels(it.allLabelIds - ref) else it }
                }
                "note" -> notes.removeAll { it.id == ref }
                "list" -> lists.removeAll { it.id == ref }
                "session" -> ReadingSessionStore.delete(repository, setOf(ref))
                "word" -> own[key]?.let { gone ->
                    val title = VOCAB + memory.docOf(gone)
                    notes.replaceAll { note -> if (note.title != title) note else note.copy(content = note.content.split("\n\n").filterNot(word(note, gone.text("word"))).joinToString("\n\n")) }
                    notes.removeAll { it.title == title && it.content.isBlank() }
                }
                "done" -> own[key]?.let { gone -> finished.removeAll { it.documentId == memory.docOf(gone) && it.completedAt == gone.optLong("at") } }
            }
        }
        val order = listOf("book", "notebook")
        // Marks of one book follow each other, so each book is opened once.
        for ((key, value) in items.entries.sortedWith(compareBy({ order.indexOf(it.key.kind()).let { at -> if (at < 0) 9 else at } }, { it.value.optString("book") }, { it.key }))) {
            val id = key.id()
            val ref = refs[key] ?: id
            val docId = memory.docOf(value)
            val doc = docId?.let(documents::get)
            when (key.kind()) {
                "book" -> documents[refs[key]]?.let { old ->
                    val title = value.text("title")?.trim()?.ifBlank { null } ?: old.title
                    if (title != old.title) repository.dbHelper.renameDocument(old.id, title, old.updatedAt)
                    if (value.optBoolean("favorite") != old.favorite) repository.dbHelper.toggleDocumentFavorite(old.id, old.updatedAt)
                }
                "place" -> if (doc != null) {
                    val part = value.optInt("part")
                    val index = (find(doc.id, value)?.first ?: (doc.chunkCount.toLong() * part / 10_000).toInt()).coerceIn(0, (doc.chunkCount - 1).coerceAtLeast(0))
                    repository.dbHelper.updateDocumentProgress(doc.id, index, value.optLong("at"))
                    if (repository.prefs.getString("resume_document_id", null) == doc.id)
                        repository.prefs.edit { putInt("resume_chunk_index", index).putInt("resume_char_offset", 0).putInt("resume_word_count", 0) }
                }
                "mark" -> if (doc != null) {
                    val type = if (value.text("kind") == "note") AnnotationType.NOTE else AnnotationType.BOOKMARK
                    val old = marks.filter { markRef(it) == ref }
                    val note = value.text("note").orEmpty()
                    val tint = value.text("color")
                    fun ReaderAnnotation.changed() = copy(note = note, highlightColor = if (tint == null || tint == color(highlightColor)) highlightColor else tint,
                        createdAt = value.whole("created") ?: createdAt, updatedAt = value.whole("updated") ?: updatedAt)
                    if (old.isNotEmpty() && old.first().type == type && own[key]?.text("words") == value.text("words")) {
                        marks.replaceAll { if (markRef(it) == ref) it.changed() else it }
                    } else {
                        // A place that cannot be found is never guessed, and a mark that is there already is never written over.
                        val taken = marks.filter { it.documentId == doc.id && it.type == type && markRef(it) != ref }.map { it.chunkIndex }.toSet()
                        val places = find(doc.id, value)?.filterNot { it in taken }.orEmpty()
                        if (places.isNotEmpty()) {
                            marks.removeAll { markRef(it) == ref }
                            val now = value.whole("updated") ?: System.currentTimeMillis()
                            val sound = old.firstOrNull { it.audioPaths.isNotEmpty() }
                            places.forEachIndexed { at, place ->
                                val mark = ReaderAnnotation(doc.id, place, type, createdAt = value.whole("created") ?: now, updatedAt = now,
                                    highlightColor = if (type == AnnotationType.BOOKMARK) "#FFE082" else null, selectionGroupId = id).changed()
                                marks += if (at == 0 && sound != null) mark.copy(audioPath = sound.audioPath, audioDurationSeconds = sound.audioDurationSeconds, audioAttachment = sound.audioAttachment) else mark
                            }
                            memory.alias["mark:$id:${type.name}"] = id
                        }
                    }
                }
                "booknote" -> if (docId != null) bookNotes[docId] = value.text("text").orEmpty()
                "card" -> {
                    val old = cards.firstOrNull { it.id == ref }
                    val deck = value.text("deck")?.ifBlank { null } ?: "Cards"
                    val set = old?.setId?.takeIf { old.setName == deck } ?: cards.firstOrNull { it.setName == deck && it.documentId == docId.orEmpty() }?.setId
                        ?: cards.firstOrNull { it.setName == deck }?.setId ?: sharedSyncId("set", deck)
                    val sched = value.optJSONObject("sched") ?: JSONObject()
                    val card = FlashcardProgress(old?.id ?: id, if (value.text("book") == null) "" else docId ?: old?.documentId.orEmpty(), value.text("front").orEmpty(), value.text("back").orEmpty(), set, deck,
                        sched.text("recall").orEmpty(), sched.optLong("due"), sched.optInt("days"), sched.optInt("reps"), sched.optInt("ease", 2500).coerceIn(1300, 3000) / 1000f,
                        value.whole("page")?.toInt() ?: old?.page ?: 0)
                    if (old == null) cards += card else cards[cards.indexOf(old)] = card
                }
                "quiz" -> {
                    val old = quizzes.firstOrNull { it.id == ref }
                    val questions = value.optJSONArray("questions").objects().map { q ->
                        QuizQuestion(q.text("question").orEmpty(), q.text("answer").orEmpty(), q.optJSONArray("options").strings().toList(), q.text("explanation").orEmpty(),
                            old?.questions?.firstOrNull { it.question == q.text("question") }?.attachments.orEmpty(), q.whole("page")?.toInt())
                    }
                    val quiz = QuizSet(old?.id ?: id, value.text("title").orEmpty(), if (value.text("book") == null) "" else docId ?: old?.documentId.orEmpty(), questions,
                        value.whole("best")?.toInt() ?: -1, value.optLong("created"), value.optJSONArray("tries").objects().map { QuizTry(it.optInt("score"), it.optInt("total"), it.optLong("at")) })
                    if (old == null) quizzes += quiz else quizzes[quizzes.indexOf(old)] = quiz
                }
                "notebook" -> {
                    val old = notebooks.firstOrNull { it.id == ref }
                    val name = value.text("name").orEmpty().trim().take(60)
                    if (old == null) notebooks += NoteNotebook(id, name, value.optLong("created")) else notebooks[notebooks.indexOf(old)] = old.copy(name = name)
                }
                "note" -> {
                    val old = notes.firstOrNull { it.id == ref }
                    val words = value.text("content").orEmpty()
                    val tint = value.text("color")
                    val note = (old ?: GeneralNote(id, "", "", 0)).let { note ->
                        note.copy(title = value.text("title").orEmpty(), content = if (noteWords(note.content) == words) note.content else noteWithMedia(words, note.content),
                            updatedAt = value.optLong("updated"), createdAt = value.optLong("created"), color = if (tint == color(note.color)) note.color else tint?.uppercase(),
                            pinned = value.optBoolean("pinned"), isChecklist = value.optBoolean("checklist"), reminderAt = value.whole("reminder"), deletedAt = value.whole("deleted"))
                            .withLabels(value.optJSONArray("labels").strings().map { refs["notebook:$it"] ?: it }.filter { label -> notebooks.any { it.id == label } })
                    }
                    if (old == null) notes += note else notes[notes.indexOf(old)] = note
                }
                "list" -> {
                    val old = lists.firstOrNull { it.id == ref }
                    val books = value.optJSONArray("books").objects().mapNotNull { entry -> memory.docOf(entry)?.let { it to entry.optLong("at") } }.distinctBy { it.first }
                    val list = VeritasReadingList(old?.id ?: id, value.text("title")?.ifBlank { null } ?: continue, value.text("description").orEmpty(), value.optLong("created"), value.optLong("updated"),
                        value.optBoolean("archived"), VeritasReadingListSortMode.entries[SORTS.indexOf(value.text("sort")).coerceAtLeast(0)],
                        books.mapIndexed { at, (book, added) -> VeritasReadingListItem(book, added, at) })
                    if (old == null) lists += list else lists[lists.indexOf(old)] = list
                }
                "session" -> {
                    val old = repository.loadReadingSessions().firstOrNull { it.id == ref }
                    val start = value.optLong("start")
                    val updated = value.whole("updated") ?: start
                    val measured = value.optJSONObject("days")?.let { all -> all.fields().sorted().mapNotNull { daySpan(it, all.optLong(it), start) } }.orEmpty()
                    val sameTimes = own[key]?.let { SyncJoin.same(it.value("days"), value.value("days")) } == true
                    val session = (old ?: ReadingSession(id, docId ?: "away", "", "", ReadingSessionMode.READING, start, updated, 0, 0, closedReason = "sync")).copy(
                        documentId = docId ?: old?.documentId ?: "away", title = value.text("title") ?: "Reading", mode = if (value.text("mode") == "listening") ReadingSessionMode.LISTENING else ReadingSessionMode.READING,
                        startedAt = start, modifiedAt = updated, spans = if (sameTimes) old?.spans.orEmpty() else measured, correctedMillis = value.whole("corrected"),
                        excluded = value.optBoolean("excluded"), manual = value.optBoolean("manual"), manualDate = old?.manualDate?.takeIf { sameTimes })
                    ReadingSessionStore.put(repository, session)
                }
                "word" -> if (docId != null) {
                    val title = VOCAB + docId
                    val meaning = value.text("meaning").orEmpty().replace(Regex("\\s+"), " ").trim()
                    val raw = value.text("raw")?.lines()?.toMutableList()?.takeIf { it.size > 1 }?.also { if (it[1].trim() != meaning) it[1] = "  $meaning" }?.joinToString("\n")
                        ?: formatVocabularyEntry(VocabularyEntry(value.text("word").orEmpty(), meaning, "(looked up: source location unavailable)", -1))
                    val note = notes.firstOrNull { it.title == title } ?: GeneralNote(UUID.randomUUID().toString(), title, "", System.currentTimeMillis()).also { notes += it }
                    val matches = word(note, value.text("word"))
                    val entries = note.content.split("\n\n").filter { it.isNotBlank() }
                    val content = if (entries.any(matches)) entries.map { if (matches(it)) raw else it } else entries + raw
                    notes[notes.indexOf(note)] = note.copy(content = content.joinToString("\n\n"))
                }
                "day" -> {
                    val old = days[id] ?: ReaderTrackerDay(id)
                    val read = old.readDocumentIds.ifEmpty { if (value.optBoolean("read")) setOf("vern-sync") else emptySet() }
                    days[id] = old.copy(appOpenCount = maxOf(old.appOpenCount, value.optInt("opens")), usageMillis = maxOf(old.usageMillis, value.optLong("usage")),
                        readingMillis = maxOf(old.readingMillis, value.optLong("ms")), readDocumentIds = read)
                    if (value.optBoolean("restored")) restored += id
                }
                "done" -> if (docId != null) finished += ReaderTrackerCompletion(docId, value.text("title").orEmpty(), value.optLong("at"))
            }
        }
        if ("mark" in kinds) repository.saveAllAnnotations(marks)
        if ("booknote" in kinds) repository.saveDocumentNotes(bookNotes)
        if ("card" in kinds) repository.saveAllFlashcards(cards)
        if ("quiz" in kinds) repository.saveAllQuizzes(quizzes)
        if ("notebook" in kinds) repository.saveNoteNotebooks(notebooks)
        if (kinds.any { it == "note" || it == "word" || it == "notebook" }) repository.replaceStoredGeneralNotes(notes)
        if ("list" in kinds) repository.saveReadingListCatalog(VeritasReadingListCatalog(lists))
        if ("day" in kinds) {
            repository.saveTrackerDays(days.values)
            repository.prefs.edit { putStringSet(STREAK_RESTORED_DAYS, restored) }
        }
        if ("done" in kinds) repository.saveTrackerCompletions(finished)
    }

    companion object {
        private const val VOCAB = "__vocab__"
        private const val MONTH = 30 * 86_400_000L
        private val ALWAYS = setOf("book", "place", "day")
        /** In the order of [VeritasReadingListSortMode]. */
        private val SORTS = listOf("manual", "title", "title-desc", "newest", "oldest")

        /** "#rrggbb" of a colour in any of the ways the app has written it. */
        internal fun color(stored: String?): String? = stored?.trim()?.lowercase()?.takeIf { it.matches(Regex("#([0-9a-f]{2})?[0-9a-f]{6}")) }?.let { "#" + it.takeLast(6) }

        /** [millis] of reading on [date], at the hour the sitting began. */
        internal fun daySpan(date: String, millis: Long, start: Long, zone: ZoneId = ZoneId.systemDefault()): ReadingSessionSpan? {
            if (millis !in 1..86_400_000L) return null
            val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
            for (one in listOf(zone, ZoneOffset.UTC)) {
                val first = day.atStartOfDay(one).toInstant().toEpochMilli()
                val end = day.plusDays(1).atStartOfDay(one).toInstant().toEpochMilli()
                if (millis <= end - first) return ReadingSessionSpan(start.coerceIn(first, end - millis), millis, if (one === zone) zone.id else "UTC", 0)
            }
            return null
        }
    }
}

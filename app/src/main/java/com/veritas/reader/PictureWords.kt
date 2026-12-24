package com.veritas.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Sentences (a screenshot, a scanned letter), single names (a diagram), or nothing worth reading. */
internal enum class PictureKind { WRITING, LABELS, NONE }

/** The words of picture [picture] of a page. [added]: they stand in the book's text now. [following] is the text under the picture, which says where it belongs. */
internal data class PictureWords(val picture: Int, val kind: PictureKind, val lines: List<String>, val added: Boolean = false, val following: String? = null) {
    val shown: Boolean get() = kind != PictureKind.NONE && !added
}

internal object PictureWordsRules {
    private const val SURE = .5f
    private val word = Regex("[\\p{L}\\p{N}_]*\\p{L}\\p{L}[\\p{L}\\p{N}_]*")
    private val mathSign = Regex("[=+×÷±∫∑∏√∞≈≠≤≥∂∇^<>]")
    private val mathPart = Regex("[=+×÷±∫∑∏√∞≈≠≤≥∂∇^<>/\\d]")

    fun read(picture: Int, seen: List<SeenLine>, typedOnPage: String): PictureWords {
        val typed = letters(typedOnPage)
        val sure = seen.filter { line -> line.confidence >= SURE && word.containsMatchIn(line.text) }
        // One name of a drawing may well be mentioned in the text; when most of them are, the page has them already.
        val typedLines = sure.filter { letters(it.text) in typed }
        val kept = sure - (if (typedLines.size * 2 > sure.size) typedLines else typedLines.filter { letters(it.text).length >= 12 }).toSet()
        val all = kept.joinToString(" ") { it.text }
        val signs = all.count { !it.isWhitespace() }
        val equation = mathSign.containsMatchIn(all) && mathPart.findAll(all).count() * 3 > signs
        if (equation || all.split(Regex("\\s+")).count { part -> part.any { it.isLetter() } } < 4) return PictureWords(picture, PictureKind.NONE, emptyList())
        val writing = kept.count { it.text.trim().split(Regex("\\s+")).size >= 3 } * 2 >= kept.size
        val lines = PictureText.merge(emptyList(), kept).map { block ->
            when (block) {
                is DocBlock.Title -> block.text; is DocBlock.Heading -> block.text; is DocBlock.Paragraph -> block.text
                is DocBlock.ListItem -> "${block.marker} ${block.text}".trim()
                else -> ""
            }
        }.map { it.trim() }.filter { it.isNotEmpty() }
        return PictureWords(picture, if (writing) PictureKind.WRITING else PictureKind.LABELS, lines)
    }

    /** The lines as they are read: a line of writing that goes on in the next one is joined with it, a label stays alone. */
    fun paragraphs(words: PictureWords): List<String> = words.lines.fold(emptyList()) { done, line ->
        val before = done.lastOrNull()
        if (words.kind == PictureKind.WRITING && before != null && before.last() !in ".!?:;…" && line.first().isLowerCase())
            done.dropLast(1) + "$before $line" else done + line
    }

    /** What the voice says: [opening], then the words, with a pause after every label. */
    fun spoken(words: PictureWords, opening: String): String = (listOf(opening) + paragraphs(words))
        .joinToString(" ") { if (it.last() in ".!?:;…") it else "$it." }

    private fun letters(text: String) = text.lowercase().filter { it.isLetterOrDigit() }
}

/** The words found so far, one small file for each book. They can be read again from the pictures, so backups leave them out. */
internal class PictureWordsStore(private val folder: File) {
    constructor(context: Context) : this(File(context.filesDir, "picture_words"))

    /** Null: not scanned yet. */
    fun page(documentId: String, page: Int): List<PictureWords>? = all(documentId)[page]

    fun save(documentId: String, page: Int, words: List<PictureWords>) = synchronized(LOCK) {
        val pages = all(documentId) + (page to words)
        val json = JSONObject()
        for ((number, found) in pages) json.put(number.toString(), JSONArray(found.map { one ->
            JSONObject().put("picture", one.picture).put("kind", one.kind.name).put("lines", JSONArray(one.lines)).put("added", one.added).putOpt("following", one.following)
        }))
        folder.mkdirs()
        val temporary = File(folder, "$documentId.tmp")
        temporary.writeText(json.toString())
        if (!temporary.renameTo(file(documentId))) { file(documentId).delete(); temporary.renameTo(file(documentId)) }
        Unit
    }

    fun all(documentId: String): Map<Int, List<PictureWords>> = synchronized(LOCK) {
        runCatching {
            val json = JSONObject(file(documentId).takeIf { it.isFile }?.readText() ?: return emptyMap())
            json.keys().asSequence().associate { page -> page.toInt() to json.getJSONArray(page).let { found -> List(found.length()) { index ->
                val one = found.getJSONObject(index); val lines = one.getJSONArray("lines")
                PictureWords(one.getInt("picture"), PictureKind.valueOf(one.getString("kind")), List(lines.length()) { lines.getString(it) },
                    one.optBoolean("added"), one.optString("following").ifEmpty { null })
            } } }.toSortedMap()
        }.getOrDefault(emptyMap())
    }

    fun remove(documentId: String) { synchronized(LOCK) { file(documentId).delete() } }

    private fun file(documentId: String) = File(folder, "${documentId.filter { it.isLetterOrDigit() || it in "-_" }}.json")
    private companion object { val LOCK = Any() }
}

/** Where a picture stands among the sentences of its page. */
internal object PicturePlaces {
    /** For each picture of [pictures] the sentence it is read after: its marker, else the one before the text that follows it, else the page's last. */
    fun sentences(model: ReaderTextModel, page: Int, pictures: List<Int>, followingTexts: List<String?>): Map<Int, Int> {
        val onPage = model.sentences.filter { it.pageNumber == page }.ifEmpty { return emptyMap() }
        val words = onPage.map { letters(it.text) }
        return pictures.associateWith { picture ->
            onPage.firstOrNull { "[[VERITAS_IMAGE:$picture]]" in it.text }?.index ?: run {
                val following = letters(followingTexts.getOrNull(pictures.indexOf(picture)).orEmpty()).take(60)
                val before = if (following.length < 12) -1 else words.indexOfFirst { it.isNotEmpty() && (it.startsWith(following) || following.startsWith(it) && it.length >= 12) }
                if (before > 0) onPage[before - 1].index else if (before == 0) onPage.first().index else onPage.last().index
            }
        }
    }

    /** The shown words of a book by the sentence they are read after. */
    fun bySentence(model: ReaderTextModel, words: Map<Int, List<PictureWords>>): Map<Int, List<PictureWords>> =
        words.flatMap { (page, found) ->
            val places = sentences(model, page, found.map { it.picture }, found.map { it.following })
            found.filter { it.shown }.mapNotNull { one -> places[one.picture]?.let { it to one } }
        }.groupBy({ it.first }, { it.second })

    private fun letters(text: String) = text.lowercase().filter { it.isLetterOrDigit() }
}

/** The words of a picture written into the book after sentence [sentence]. */
internal fun ReaderTextIndex.addPictureText(rawText: String, storedPageCount: Int, sentence: Int, lines: List<String>): String {
    val before = build(rawText, storedPageCount).sentences.getOrNull(sentence) ?: return rawText
    return replaceSentenceRange(rawText, storedPageCount, sentence, sentence + 1, before.text + "\n\n" + lines.joinToString("\n\n"))
}

internal data class PictureReading(val documentId: String, val sentence: Int, val lines: List<String>)

internal data class SearchHit(val sentence: Int, val inPicture: Boolean)

/** Every sentence that holds [query], and every sentence with a picture beside it that does. */
internal fun searchHits(chunks: List<String>, query: String, pictures: Map<Int, List<String>>): List<SearchHit> {
    val needle = query.trim().ifEmpty { return emptyList() }
    return chunks.indices.flatMap { index ->
        listOfNotNull(SearchHit(index, false).takeIf { chunks[index].contains(needle, ignoreCase = true) },
            SearchHit(index, true).takeIf { pictures[index]?.any { it.contains(needle, ignoreCase = true) } == true })
    }
}

/** Reads the pictures of one page at a time and keeps what it finds, also when that is nothing. */
internal object PictureWordsScanner {
    private const val PIXELS = 1_600L * 1_200
    private val one = Mutex()

    suspend fun page(context: Context, repository: DocumentRepository, documentId: String, page: Int): List<PictureWords> = withContext(Dispatchers.IO) {
        val store = PictureWordsStore(context)
        store.page(documentId, page) ?: one.withLock {
            store.page(documentId, page)?.let { return@withLock it }
            val media = DocumentPageImageLoader.loadPageMedia(context, repository, documentId, page)
            val document = repository.findDocument(documentId) ?: return@withLock emptyList()
            // A book that is still being added may not have this page's text yet.
            if (document.partial) return@withLock emptyList()
            val typed = if (media.pictures.isEmpty()) "" else ReaderTextModelCache.get(documentId, repository.readText(document), document.pageCount)
                .sentences.filter { it.pageNumber == page }.joinToString("\n") { it.text }
            val found = media.pictures.mapIndexedNotNull { index, picture ->
                if (picture.bitmap == null || picture.width < 80 || picture.height < 40) return@mapIndexedNotNull null
                val full = DocumentPageImageLoader.loadFullPicture(context, repository, documentId, page, index, PIXELS) ?: return@mapIndexedNotNull null
                PictureWordsRules.read(index, PictureScanner.seen(onWhite(full)), typed).copy(following = media.followingTexts.getOrNull(index)?.take(100))
            }
            store.save(documentId, page, found)
            found
        }
    }

    /** Black writing on clear ground would be black on black. */
    private fun onWhite(picture: Bitmap): Bitmap = if (!picture.hasAlpha()) picture else
        Bitmap.createBitmap(picture.width, picture.height, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(picture, 0f, 0f, null) } }
}

package com.veritas.reader

/** Follows sentences through an edit, so your place and your notes stay with the words around them. */
internal class EditedSentences(private val old: List<String>, private val new: List<String>) {
    private val prefix = old.zip(new).takeWhile { (before, after) -> before == after }.size
    private val suffix: Int

    init {
        val room = minOf(old.size, new.size) - prefix
        var same = 0
        while (same < room && old[old.lastIndex - same] == new[new.lastIndex - same]) same++
        suffix = same
    }

    fun position(index: Int): Int {
        if (new.isEmpty()) return 0
        val at = when {
            index < prefix -> index
            index >= old.size - suffix -> index + new.size - old.size
            else -> {
                val before = old.size - prefix - suffix
                val after = new.size - prefix - suffix
                val scaled = prefix + if (before <= 0) 0 else ((index - prefix).toLong() * after / before).toInt()
                val text = old.getOrNull(index)
                (prefix until new.size - suffix).filter { new[it] == text }.minByOrNull { kotlin.math.abs(it - scaled) } ?: scaled
            }
        }
        return at.coerceIn(0, new.lastIndex)
    }
}

/** Notes move with their words; when two sentences become one, what was on both is kept. */
internal fun remapEditedAnnotations(
    annotations: List<ReaderAnnotation>,
    documentId: String,
    oldChunks: List<String>,
    newChunks: List<String>
): List<ReaderAnnotation> {
    if (oldChunks.isEmpty() || newChunks.isEmpty()) return annotations
    val moved = EditedSentences(oldChunks, newChunks)
    val newIndexByText = HashMap<String, MutableList<Int>>()
    newChunks.forEachIndexed { idx, chunk ->
        newIndexByText.getOrPut(normalizeChunkForRemap(chunk)) { mutableListOf() }.add(idx)
    }
    return mergeOnSameSentence(annotations.map { ann ->
        if (ann.documentId != documentId) return@map ann
        val oldText = oldChunks.getOrNull(ann.chunkIndex) ?: return@map ann
        val candidates = newIndexByText[normalizeChunkForRemap(oldText)]
        // An edited sentence keeps its notes at the place it moved to; a repeated one takes the nearest copy.
        val place = moved.position(ann.chunkIndex)
        val newIndex = candidates?.minByOrNull { kotlin.math.abs(it - place) } ?: place
        if (newIndex != ann.chunkIndex) ann.copy(chunkIndex = newIndex) else ann
    })
}

private fun normalizeChunkForRemap(chunk: String): String =
    chunk.trim().replace(Regex("\\s+"), " ").lowercase(java.util.Locale.US)

/** One sentence holds one note: several that land on it become one with every text and recording. */
internal fun mergeOnSameSentence(annotations: List<ReaderAnnotation>): List<ReaderAnnotation> =
    annotations.groupBy { it.stableKey }.values.map { same ->
        if (same.size == 1) return@map same.single()
        val latest = same.maxBy { it.updatedAt }
        val texts = same.map { it.note }.filter { it.isNotBlank() }.distinct()
        val voices = same.filter { !it.audioPath.isNullOrBlank() }.distinctBy { it.audioPath }
        latest.copy(
            note = texts.joinToString("\n\n"),
            // Several recordings share the field as in SentenceNoteDialog.
            audioPath = voices.joinToString("||") { it.audioPath.orEmpty() }.ifEmpty { null },
            audioDurationSeconds = voices.sumOf { it.audioDurationSeconds },
            audioAttachment = voices.singleOrNull()?.audioAttachment,
            highlightColor = latest.highlightColor ?: same.firstNotNullOfOrNull { it.highlightColor },
            // A group shows its first sentence's note, which would hide the text added here.
            selectionGroupId = latest.selectionGroupId.takeIf { texts.size < 2 && voices.size < 2 }
        )
    }

/** Repairs what reading text out of a PDF usually breaks: lines cut mid-sentence, split words, stray spaces. */
internal object ExtractedTextCleanup {
    private val structural = Regex("^\\s*(?:#|>|\\||[-*•]\\s|\\d{1,4}[.)]\\s|\\[\\[)")
    private val blankLines = Regex("\\n[ \\t]*(?:\\n[ \\t]*)+")
    private val spaces = Regex("(?<=\\S)[ \\t\\u00A0]{2,}")
    private val spaceBeforeMark = Regex("(?<=\\p{L})[ \\t]+(?=[,.;:!?](?:\\s|$))")
    private val splitWord = Regex("\\p{L}{2,}[-\\u00AD]$")

    fun clean(text: String): String = text.replace("\r\n", "\n").replace('\r', '\n').split(blankLines)
        .map(::cleanParagraph).filter { it.isNotBlank() }.joinToString("\n\n").trim('\n', ' ', '\t')

    private fun cleanParagraph(paragraph: String): String {
        val lines = paragraph.split('\n').map { it.trimEnd() }.filter { it.isNotBlank() }
        val longest = lines.maxOfOrNull { it.trim().length } ?: return ""
        val output = mutableListOf<String>()
        lines.forEachIndexed { index, line ->
            val previous = output.lastOrNull()
            if (previous == null || !continues(previous, lines[index - 1], line, longest)) output += line
            else if (splitWord.containsMatchIn(previous) && line.trimStart().firstOrNull()?.isLowerCase() == true) {
                output[output.lastIndex] = previous.dropLast(1) + line.trimStart()
            } else output[output.lastIndex] = previous + " " + line.trimStart()
        }
        return output.joinToString("\n") { line ->
            if (line.trimStart().startsWith("|")) line
            else line.replace("\u00AD", "").replace(spaces, " ").replace(spaceBeforeMark, "")
        }
    }

    /** Short lines are verse, an address or a list, and stay apart unless the sentence plainly runs on. */
    private fun continues(joined: String, lastLine: String, next: String, longest: Int): Boolean {
        if (structural.containsMatchIn(next) || structural.containsMatchIn(lastLine)) return false
        val first = next.trimStart().first()
        if (first.isLowerCase()) return true
        if (longest < 45) return false
        if (joined.last() in ",;-" || joined.last().isLetterOrDigit()) return lastLine.trim().length * 10 >= longest * 6
        return lastLine.trim().length * 10 >= longest * 8
    }
}

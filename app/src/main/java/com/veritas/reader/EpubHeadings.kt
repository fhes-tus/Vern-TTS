package com.veritas.reader

/**
 * A chapter's heading once (owner's phone, Peter Pan from Gutenberg, 21 December 2026): the contents gave
 * "Chapter V. THE ISLAND COME TRUE" while the page itself had "Chapter V." and "THE ISLAND COME TRUE" as
 * separate headings, and a numbered "Chapter 6" came before them all.
 */
internal object EpubHeadings {
    private fun fold(text: String) = text.lowercase().filter { it.isLetterOrDigit() }
    private fun isHeading(paragraph: String) = paragraph.startsWith("#") || (paragraph.length <= 80 && !paragraph.trimEnd().endsWith('.') ||
        paragraph.length <= 24)
    private val generic = Regex("""(chapter|section|part|page)\d+""")

    fun same(first: String, second: String): Boolean = fold(first) == fold(second)

    /** Whether the page already begins with its [title], whole or in parts. */
    fun says(title: String, paragraphs: List<String>): Boolean {
        val lead = paragraphs.take(4).takeWhile(::isHeading)
        val folded = fold(title)
        return folded.isEmpty() || lead.any { fold(it).let { f -> f == folded || f.contains(folded) || (f.isNotEmpty() && folded.contains(f)) } } ||
            (generic.matches(folded) && lead.isNotEmpty())
    }

    /** The heading line (from the contents, when the page lacks it) followed by the paragraphs, without repeats. */
    fun withoutRepeats(title: String, paragraphs: List<String>): List<String> {
        val lead = paragraphs.take(4).takeWhile(::isHeading)
        val folded = fold(title)
        val titleRepeats = says(title, paragraphs)
        val out = ArrayList<String>()
        if (!titleRepeats) out.add(if (title.startsWith("#")) title else "# $title")
        val kept = ArrayList<String>()
        if (!titleRepeats) kept.add(folded)
        paragraphs.forEachIndexed { index, paragraph ->
            val f = fold(paragraph)
            // A leading heading already said by a fuller one before it ("Chapter V." after "Chapter V. The Island ...").
            if (index < lead.size && f.isNotEmpty() && kept.any { it.contains(f) }) return@forEachIndexed
            if (index < lead.size && f.isNotEmpty()) {
                // A fuller heading after its parts ("Chapter V." then "THE ISLAND COME TRUE") keeps only the first full one.
                kept.add(f)
            }
            out.add(paragraph)
        }
        return out
    }
}

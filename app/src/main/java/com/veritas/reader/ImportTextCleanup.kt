package com.veritas.reader

/**
 * Turns text files that carry their own markup into plain reading text (15 December 2026). Before, subtitles kept their
 * cue numbers and timestamps (read aloud as "zero zero colon…"), Markdown kept its symbols and ran headings into the
 * paragraph under them, and web pages let the page title, comments and script fallbacks into the book.
 * Headings come out as "# Heading", the form the reader already shows as a heading.
 */
internal object ImportTextCleanup {
    private val SUBTITLE_TIME = Regex("""^\s*(\d{1,2}:)?\d{1,2}:\d{2}[.,]\d{1,3}\s*-->\s*(\d{1,2}:)?\d{1,2}:\d{2}[.,]\d{1,3}.*$""")
    private val CUE_NUMBER = Regex("""^\s*\d+\s*$""")
    private val SUBTITLE_TAG = Regex("""</?[a-zA-Z][^>]*>|\{\\[^}]*\}""")

    /** Subtitles (.srt, .vtt): the spoken lines only, a paragraph per pause. */
    fun subtitles(raw: String): String {
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n').lines()
        val paragraphs = mutableListOf<String>()
        val current = StringBuilder()
        var inNote = false
        fun flush() { if (current.isNotBlank()) paragraphs += current.toString().trim(); current.clear() }
        for (line in lines) {
            val text = line.trim()
            when {
                text.startsWith("WEBVTT") || text.startsWith("STYLE") || text.startsWith("REGION") -> inNote = true
                text.startsWith("NOTE") -> inNote = true
                text.isEmpty() -> { inNote = false; flush() }
                inNote -> Unit
                SUBTITLE_TIME.matches(text) -> Unit
                CUE_NUMBER.matches(text) -> Unit
                else -> {
                    val spoken = text.replace(SUBTITLE_TAG, "").trim()
                    if (spoken.isNotEmpty()) { if (current.isNotEmpty()) current.append(' '); current.append(spoken) }
                }
            }
        }
        flush()
        // Cues are short; join them into readable paragraphs of a few lines, keeping repeats once.
        return paragraphs.fold(mutableListOf<String>()) { acc, p -> if (acc.lastOrNull() != p) acc += p; acc }
            .chunked(4).joinToString("\n\n") { it.joinToString(" ") }
    }

    private val MD_HEADING = Regex("""^\s{0,3}(#{1,6})\s+(.*?)\s*#*\s*$""")
    private val MD_SETEXT = Regex("""^\s{0,3}(=+|-+)\s*$""")
    private val MD_IMAGE = Regex("""!\[([^\]]*)]\([^)]*\)""")
    private val MD_LINK = Regex("""\[([^\]]+)]\([^)]*\)""")
    private val MD_REF_LINK = Regex("""\[([^\]]+)]\[[^\]]*]""")
    private val MD_REF_DEF = Regex("""^\s{0,3}\[[^\]]+]:\s+\S+.*$""")
    private val MD_AUTOLINK = Regex("""<((?:https?|mailto):[^>]+)>""")
    private val MD_STRONG = Regex("""(\*\*|__)(?=\S)(.+?)(?<=\S)\1""")
    private val MD_EM = Regex("""(?<![\w*])([*_])(?=\S)(.+?)(?<=\S)\1(?![\w*])""")
    private val MD_STRIKE = Regex("""~~(.+?)~~""")
    private val MD_CODE = Regex("""`+([^`]+?)`+""")
    private val MD_RULE = Regex("""^\s{0,3}([-*_])(\s*\1){2,}\s*$""")
    private val MD_QUOTE = Regex("""^\s{0,3}>\s?""")
    private val MD_BULLET = Regex("""^(\s*)[-*+]\s+""")
    private val MD_HTML = Regex("""</?[a-zA-Z][^>]*>""")

    /** Markdown (.md): headings on their own, lists as bullets, and no symbols left to be read aloud. */
    fun markdown(raw: String): String {
        val out = StringBuilder()
        var inFence = false
        var inQuote = false
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n').lines()
        fun block() { if (out.isNotEmpty() && !out.endsWith("\n\n")) out.append(if (out.endsWith("\n")) "\n" else "\n\n") }
        lines.forEachIndexed { i, line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) { inFence = !inFence; block(); return@forEachIndexed }
            if (inFence) { out.append(DocumentTextWriter.code(line.trimEnd())).append('\n'); return@forEachIndexed }
            if (MD_REF_DEF.matches(line)) { block(); return@forEachIndexed }
            if (MD_SETEXT.matches(line) && i > 0 && lines[i - 1].isNotBlank()) return@forEachIndexed
            if (MD_RULE.matches(line)) { block(); if (out.isNotEmpty()) out.append("* * *\n\n"); return@forEachIndexed }
            val next = lines.getOrNull(i + 1)
            MD_HEADING.matchEntire(line)?.let { m ->
                block(); out.append("#".repeat(m.groupValues[1].length.coerceAtMost(3))).append(' ').append(inline(m.groupValues[2])).append("\n\n")
                return@forEachIndexed
            }
            if (next != null && trimmed.isNotEmpty() && MD_SETEXT.matches(next) && !MD_BULLET.containsMatchIn(line)) {
                block(); out.append(if (next.trim().startsWith("=")) "# " else "## ").append(inline(trimmed)).append("\n\n")
                return@forEachIndexed
            }
            if (trimmed.isEmpty()) { block(); inQuote = false; return@forEachIndexed }
            val quoted = MD_QUOTE.containsMatchIn(line)
            val unquoted = line.replace(MD_QUOTE, "")
            // A quotation keeps its mark, which the reader draws as a line beside the text.
            if (quoted && unquoted.isBlank()) { block(); inQuote = false; return@forEachIndexed }
            if (quoted && !inQuote) {
                inQuote = true
                block()
                if (!MD_BULLET.containsMatchIn(unquoted)) { out.append("> ").append(inline(unquoted.trim().trimStart('#', ' '))); return@forEachIndexed }
            }
            val bullet = MD_BULLET.find(unquoted)
            if (bullet != null) {
                if (out.isNotEmpty() && !out.endsWith("\n")) out.append('\n')
                out.append("• ").append(inline(unquoted.substring(bullet.range.last + 1))).append('\n')
            } else {
                if (out.isNotEmpty() && !out.endsWith("\n")) out.append(' ')
                out.append(inline(unquoted.trim()))
            }
        }
        return out.toString().replace(Regex("\n{3,}"), "\n\n").trim()
    }

    private fun inline(text: String): String = text
        .replace(MD_IMAGE) { it.groupValues[1] }
        .replace(MD_LINK) { it.groupValues[1] }
        .replace(MD_REF_LINK) { it.groupValues[1] }
        .replace(MD_AUTOLINK) { it.groupValues[1] }
        .replace(MD_CODE) { it.groupValues[1] }
        .replace(MD_STRONG) { it.groupValues[2] }
        .replace(MD_EM) { it.groupValues[2] }
        .replace(MD_STRIKE) { it.groupValues[1] }
        .replace(MD_HTML, "")
        .replace(Regex("""\\([\\`*_{}\[\]()#+\-.!])"""), "$1")

    /** Web pages: drop what a reader never sees, and mark headings and list items before the tags go. */
    fun htmlBeforeTags(html: String): String = html
        .replace(Regex("(?is)<head\\b.*?</head>"), " ")
        .replace(Regex("(?s)<!--.*?-->"), " ")
        .replace(Regex("(?is)<(noscript|template|iframe|nav|button|form|select)\\b[^>]*>.*?</\\1>"), " ")
        .replace(Regex("(?is)<h1\\b[^>]*>(.*?)</h1>")) { "\n\n# ${it.groupValues[1]}\n\n" }
        .replace(Regex("(?is)<h2\\b[^>]*>(.*?)</h2>")) { "\n\n## ${it.groupValues[1]}\n\n" }
        .replace(Regex("(?is)<h[3-6]\\b[^>]*>(.*?)</h[3-6]>")) { "\n\n### ${it.groupValues[1]}\n\n" }
        .replace(Regex("(?i)<li\\b[^>]*>"), "\n• ")

    /** Which cleanup a text import needs, from its file name. */
    fun forFile(name: String, text: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "srt", "vtt" -> subtitles(text)
        "md", "markdown" -> markdown(text)
        else -> text
    }
}

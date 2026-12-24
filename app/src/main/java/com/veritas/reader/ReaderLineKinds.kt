package com.veritas.reader

import java.util.Locale

/** [indent] is the level, 0 for the outermost; [contentStart] is where the words of the item begin in the line. */
internal data class ListPrefix(val indent: Int, val marker: String, val contentStart: Int)
internal data class PageLink(val range: IntRange, val address: String)

/** What a line of the page is, from its words alone. Used for display only: sentences are never cut by these rules. */
internal object ReaderLineKinds {
    private const val NUMBER = """(?:\d{1,4}(?:\.\d{1,3})*|[IVXLC]{1,7}|[ivxl]{1,5}|(?i:one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|""" +
        """thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty))"""
    private val hashes = Regex("""^#{1,6}\s+""")
    private val numbered = Regex("""^(?i:chapter|part|book|section)(?:[\s.:]+$NUMBER([.:]?|\s*[.:—–-]\s*\S.*|\s+[\p{Lu}\p{Lo}\d"“‘'(].*))?$""")
    private val named = Regex("""^(?i:introduction|preface|prologue|epilogue)(?:[.:]?|\s*:\s*\S.*)$""")
    private val sentenceVerbs = setOf("is", "are", "was", "were", "has", "have", "had", "will", "would", "can", "could", "should", "describes",
        "discusses", "explores", "presents", "provides", "examines", "shows", "deals", "focuses", "covers")
    private val numberedStart = Regex("""^(?:chapter|part|section|book)\s*[ivxlcdm\d]+(?:\.[ivxlcdm\d]+)*\.""", RegexOption.IGNORE_CASE)

    private val list = Regex("""^([ \t]*)([•◦▪‣⁃●○■□*-]|\d{1,3}[.)]|\(\d{1,3}\)|\(?[\p{L}]\)|\(?(?i:[ivx]{1,7})\)|[a-z]\.|(?i:[ivx]{2,7})\.|\d{1,2}(?:\.\d{1,2})+\.?(?=[ \t]+(?!\p{Ll})\p{L}))[ \t]+(?=\S)""")

    private val mail = Regex("""(?<![\p{L}\p{N}_.+-])[\p{L}\p{N}_.+-]+@[\p{L}\p{N}-]+(?:\.[\p{L}\p{N}-]+)+""")

    /** "Chapter 3", "Prologue", "METHODS" and "# Results", but not a sentence that only starts with such a word. */
    fun isTitle(line: String): Boolean {
        val text = line.trim()
        if (hashes.containsMatchIn(text)) return !isSentence(text.replace(hashes, ""))
        return isNamedTitle(text) || (text.length in 4..60 && !text.endsWith('.') && text.any(Char::isLetter) &&
            text.all { !it.isLetter() || it.isUpperCase() })
    }

    /** A title by its own word, "Chapter", "Part" or "Introduction", rather than by its capitals. */
    fun isNamedTitle(line: String): Boolean {
        val text = line.trim()
        if (named.matches(text)) return !isSentence(text)
        val title = numbered.matchEntire(text) ?: return false
        // "Chapter 3." may end in a full stop; "Chapter 3 Results were good." may not.
        return (title.groupValues[1].length <= 1 || !text.endsWith('.')) && !isSentence(text)
    }

    /** Too long, unfinished or built like a sentence, whatever mark or word it starts with. */
    fun isSentence(line: String): Boolean {
        val text = line.trim()
        if (text.length > 90 || text.endsWith(',') || text.endsWith(';') || text.endsWith('—') || text.endsWith('-')) return true
        if (". " in text && !numberedStart.containsMatchIn(text)) return true
        return text.split(Regex("""\s+""")).getOrNull(2)?.lowercase(Locale.ROOT)?.trim('.', ',', ':', ';') in sentenceVerbs
    }

    fun listPrefix(line: String): ListPrefix? = list.find(line)?.takeIf { match -> line.drop(match.value.length).any(Char::isLetterOrDigit) }?.let { match ->
        val space = match.groupValues[1].length + match.groupValues[1].count { it == '\t' }
        ListPrefix((space / 2).coerceAtMost(4), match.groupValues[2], match.value.length)
    }

    fun links(text: String): List<PageLink> {
        if (!text.contains("://") && '@' !in text && !text.contains("www.", ignoreCase = true)) return emptyList()
        val web = SpeechDecoration.addresses.findAll(text).map { match ->
            var address = match.value
            while (address.isNotEmpty() && (address.last() in ".,;:!?'\"*_…" ||
                    address.last() == ')' && address.count { it == ')' } > address.count { it == '(' } ||
                    address.last() == ']' && address.count { it == ']' } > address.count { it == '[' })) address = address.dropLast(1)
            PageLink(match.range.first until match.range.first + address.length,
                if (address.startsWith("www.", ignoreCase = true)) "https://$address" else address)
        }.toList()
        val letters = mail.findAll(text).filter { match -> web.none { it.range.first <= match.range.first && match.range.first <= it.range.last } }
            .map { PageLink(it.range, "mailto:" + it.value) }
        return (web + letters).sortedBy { it.range.first }
    }

    /** The start of note [offset]'s number on this page, when the raised digits there are a note's number; else null. */
    fun noteFor(pageText: String, offset: Int): Int? {
        if (pageText.getOrNull(offset)?.let { it in SpeechDecoration.RAISED } != true) return null
        var first = offset
        while (first > 0 && pageText[first - 1] in SpeechDecoration.RAISED) first--
        var end = offset + 1
        while (end < pageText.length && pageText[end] in SpeechDecoration.RAISED) end++
        if (first == 0 || pageText[first - 1] == '\n' || ReadingSymbols.hasExponentBase(pageText, first)) return null
        val raised = pageText.substring(first, end)
        val number = raised.map { '0' + SpeechDecoration.RAISED.indexOf(it) }.joinToString("")
        return Regex("""(?m)^[ \t]*((?:\[$number]|$number[.)]|$raised)[ \t]*\S)""").findAll(pageText, end).lastOrNull()?.groups?.get(1)?.range?.first
    }

    /** The whole note that starts at [start]. */
    fun noteText(pageText: String, start: Int): String =
        ReadingTextCleanup.forDisplay(pageText.substring(start).split(noteEnd, 2).first().trim())

    private val noteEnd = Regex("""\n[ \t]*\n|\n(?=[ \t]*(?:\[?\d{1,3}[.)\]]|[⁰¹²³⁴⁵⁶⁷⁸⁹]))""")
}

package com.veritas.reader

/** Which lines are titles by their own words. The contents list, the text it is found in and PDF bookmarks share these rules. */
internal object OutlineTitles {
    private const val ONES = "one|two|three|four|five|six|seven|eight|nine"
    private const val NUMBER = "(?:\\d{1,3}|[ivxlc]{1,8}|(?:twenty|thirty|forty|fifty)(?:[ -](?:$ONES))?|$ONES|ten|eleven|twelve|" +
        "(?:thir|four|fif|six|seven|eigh|nine)teen|the (?:first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|last))"
    private val part = Regex("^(?:volume|part|book|act)\\s+$NUMBER(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)
    private val chapter = Regex("^(?:chapter|canto|letter|stave|lesson|unit|module|lecture|article|appendix)\\s+(?:$NUMBER|[a-z])(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)
    private val section = Regex("^(?:section|scene)\\s+$NUMBER(?:\\.\\d{1,3})*(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)
    private val alone = Regex("^(?:prologue|epilogue|preface|introduction|foreword|afterword|interlude|postscript|abstract|executive summary|summary|conclusions?|" +
        "recommendations?|acknowledge?ments?|dedication|glossary|bibliography|references|citations|sources|notes|index|appendix|appendices|background|methodology|methods|" +
        "results|discussion|future work|about the authors?|author[’']s note|a note on the text)\\s*(?:[.:]?|[:—–]\\s*\\S.*)$", RegexOption.IGNORE_CASE)
    private val counted = Regex("^(?:task|requirement|exercise|solution|example|definition|theorem|lemma|proof|corollary|proposition|remark|case|scenario|feature|step|goal|outcome)" +
        "\\s+\\d+(?:\\.\\d+)*(?:\\s*[:.—–-].*)?$", RegexOption.IGNORE_CASE)
    private val markedName = Regex("^[.:—–-]+\\s*(\\S.*)$")
    private val nameStart = Regex("^[\\p{Lu}\\p{Lo}\\d\"“‘'(]")
    private val verbs = setOf("is", "are", "was", "were", "has", "have", "had", "will", "would", "can", "could", "should", "describes", "discusses", "explores",
        "presents", "provides", "examines", "shows", "deals", "covers")
    private val numbered = Regex("^(\\d{1,2}(?:\\.\\d{1,2}){0,3})[.):]?\\s+[\"“‘(]?\\p{Lu}\\S*(?:\\s+\\S+){0,11}$")
    private val spaces = Regex("\\s+")
    private val bare = Regex("^(?:\\p{L}+\\s+)?(?:\\d{1,3}|[ivxlc]{1,8}|(?:$ONES|ten|eleven|twelve|\\p{L}+teen|(?:twenty|thirty|forty|fifty)(?:[ -](?:$ONES))?))\\s*[.:]?$", RegexOption.IGNORE_CASE)
    private val emptyBookmark = Regex("^(?:page|p\\.?|slide|sheet)?\\s*\\d+$|\\.(?:indd|docx?|pdf|qxd|pmd|p65|tex|fm)$|^(?:untitled|blank page|_?(?:toc|hlk|ref|goback)\\w*)$", RegexOption.IGNORE_CASE)

    fun isPart(line: String): Boolean = part.containsMatchIn(line.trim())

    /** "Chapter 3", and not "Epilogue" or "Appendix A". */
    fun isChapter(line: String): Boolean = chapter.containsMatchIn(line.trim()) && !line.trim().startsWith("appendix", ignoreCase = true)

    /** 1 for "Part One: The River", 2 for "Chapter 3" and "Prologue", 3 for "Section 2"; 0 for "Part of me wanted to stay". */
    fun level(line: String): Int {
        val text = line.trim()
        if (text.isEmpty() || text.length > 90 || text.endsWith(',') || text.endsWith(';')) return 0
        if (alone.matches(text)) return 2
        if (counted.matches(text)) return 3
        val (found, level) = part.find(text)?.let { it to 1 } ?: chapter.find(text)?.let { it to 2 } ?: section.find(text)?.let { it to 3 } ?: return 0
        val rest = text.substring(found.value.length).trim()
        if (rest.isEmpty() || rest == "." || rest == ":") return level
        val name = markedName.find(rest)?.groupValues?.get(1)
        // Without a mark between them only "Chapter 4 The Long Road" is a title, not "Book 3 of the series".
        if (name == null && (!nameStart.containsMatchIn(rest) || rest.endsWith('.'))) return 0
        return if ((name ?: rest).split(spaces).take(3).any { it in verbs }) 0 else level
    }

    /** The depth of the number in "2.1 Methods", or 0. */
    fun numberDepth(line: String): Int {
        val text = line.trim()
        if (text.length !in 1..90 || text.last() in ".,;:!?") return 0
        return numbered.find(text)?.groupValues?.get(1)?.split('.')?.size ?: 0
    }

    /** "Chapter 3" or "IV." with nothing else: the next title is its name. */
    fun isBare(line: String): Boolean = bare.matches(line.trim()) && (level(line) > 0 || line.trim().trimEnd('.', ':').all { it.isDigit() || it in "IVXLC" })

    /** Bookmarks that only number the pages, or name the files a PDF was made from, say nothing to a reader. */
    fun <T> usefulBookmarks(bookmarks: List<T>, pages: Int, title: (T) -> String, page: (T) -> Int?): List<T> {
        val good = bookmarks.filterNot { emptyBookmark.containsMatchIn(title(it).trim()) }
        return if (good.size < bookmarks.size * 0.3 || pages > 12 && good.mapNotNull(page).distinct().size < 2) emptyList() else good
    }

    /** The first words of a passage, to name a place that has no title. */
    fun openingWords(text: String): String {
        val words = text.replace(spaces, " ").trim()
        return if (words.length <= 60) words else words.take(60).substringBeforeLast(' ').trimEnd(',', ';', ':', '—', '-') + "…"
    }
}

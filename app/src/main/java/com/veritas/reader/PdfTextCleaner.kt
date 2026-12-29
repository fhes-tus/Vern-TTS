package com.veritas.reader

import java.util.Locale
import kotlin.math.abs

data class PdfCleanupResult(
    val text: String,
    val removedRepeatedLineCount: Int,
    val removedPageNumberCount: Int,
    val joinedHyphenationCount: Int
)

object PdfTextCleaner {
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val NUMBERED_HEADING_REGEX = Regex("""^\d+(\.\d+)*\s+[A-Z0-9].*""")
    private val NUMBERED_ITEM_REGEX = Regex("""^\s*(\d{1,3}[.)]|\d{1,3}\s+[A-Za-z0-9])\s+\S+""")
    private val BULLET_ITEM_REGEX = Regex("""^\s*([•◦▪▫‣⁃∙*–—\-]|(?:\([a-zA-Z0-9]+\)|[a-zA-Z]\)))\s+\S+""")
    private val EXPLICIT_CHAPTER_REGEX = Regex(
        """^(CHAPTER|Chapter|PROLOGUE|Prologue|EPILOGUE|Epilogue|INTRODUCTION|Introduction|PREFACE|Preface|PART|Part|BOOK|Book|SECTION|Section|ACT|Act|SCENE|Scene)\b.*""",
        RegexOption.IGNORE_CASE
    )
    private val CHAPTER_NUMBERED_DOT_PATTERN = Regex("""^(CHAPTER|Chapter|Part|Section)?\s*[IVXLCDM\d]+(\.[IVXLCDM\d]+)*\.$""", RegexOption.IGNORE_CASE)
    private val STANDALONE_PAGE_NUMBER_REGEX = Regex("""^[-–—]?\s*\d{1,4}\s*[-–—]?$""")
    private val STANDALONE_PAGE_WORD_REGEX = Regex("""^(page|p\.)\s*\d{1,4}(\s*(of|/)\s*\d{1,4})?$""", RegexOption.IGNORE_CASE)

    /** Bullets of the Symbol and Wingdings fonts. */
    private val symbolBullet = Regex("^( *)[\uF0B7\uF0A7\uF0D8\uF0FC\uF076] *")
    private val startsWithBullet = Regex("^\\s*[•◦▪▫‣●○■□❏❑❖➢➤✓✔]")
    private val noteMarks = Regex("(?:\\[[\\d ,–-]+]|[⁰¹²³⁴-⁹,]+(?<=[⁰¹²³⁴-⁹])|\\s)+$")
    private const val SENTENCE_ENDS = ".!?:…\"”’')]"
    private val LINE_TO_FILL_IN = Regex("\\.{4,}|…{2,}|_{4,}|(?:\\. ){4,}")

    private val RUNNING_PROSE_VERBS = setOf(
        "describes", "explores", "examines", "focuses", "covers", "discusses",
        "presents", "analyzes", "reviews", "addresses", "investigates",
        "illustrates", "shows", "demonstrates", "argues", "explains", "details",
        "is", "was", "are", "were", "will", "has", "have", "had", "contains", "provides",
        "updates", "offers", "introduces", "concludes", "follows", "leads", "opens", "begins", "ends"
    )

    private val MINOR_WORDS = setOf(
        "a", "an", "the", "and", "but", "or", "for", "nor", "on", "at", "to", "by", "with",
        "in", "of", "vs", "vs.", "v", "v."
    )

    private val BARE_CHAPTER_PREFIX_REGEX = Regex(
        """^(CHAPTER|Chapter|PART|Part|BOOK|Book|SECTION|Section)(\s+[IVXLCDM\d]+|\s+[A-Za-z]+)?\.?$|^\d{1,3}\.?$|^[IVXLCDM]{1,7}\.?$""",
        RegexOption.IGNORE_CASE
    )

    private const val DOTTED_WORD = "[\\p{L}\\p{M}]{2,}(?:[’'-][\\p{L}\\p{M}]+)*"
    private const val PDF_WRAP_SPACE = "[ \\t]*(?:\\n[ \\t]*)?"
    private val dottedProse = Regex("(?<![\\p{L}\\p{N}_])$DOTTED_WORD(?:$PDF_WRAP_SPACE[.·]$PDF_WRAP_SPACE$DOTTED_WORD){4,96}")
    private val wordDot = Regex("$PDF_WRAP_SPACE[.·]$PDF_WRAP_SPACE(?=\\p{L})")
    private val linkToken = Regex("(?i)(?:https?://|www\\.)[^\\s<>]+|[^\\s<>]+@[^\\s<>]+|\\b(?:[a-z0-9-]+\\.)+(?:com|org|net|edu|gov|io|dev|uk)\\b")
    private val tightConnector = Regex("\\b(?:to|of|in|for|with|from|and|the)\\.(?=\\p{Ll}{2,}\\b)")
    private val mixedCaseTitle = Regex("(?m)^([ \\t#]*)([a-z][a-zA-Z]{6,})(:)[ \\t]*$")

    /** Some PDF fonts map inter-word space to a dot. Repair runs with repeated evidence. */
    internal fun repairPdfSpacing(text: String): String {
        val candidates = dottedProse.findAll(text).filter { phrase ->
            val separators = wordDot.findAll(phrase.value).toList()
            separators.count { it.value.length == 1 } >= 3 ||
                separators.count { phrase.value.getOrNull(it.range.last + 1)?.isLowerCase() == true } >= 3
        }.toList()
        if (candidates.isEmpty()) return text
        val links = linkToken.findAll(text).map { it.range }.toList()
        val damaged = candidates.filterNot { phrase ->
            links.any { phrase.range.first <= it.last && it.first <= phrase.range.last }
        }
        if (damaged.isEmpty()) return text
        val replacements = damaged.map { phrase ->
            val preceding = phrase.range.first - 1
            val start = if (preceding > 0 && text[preceding] == '.' && text[preceding - 1] == ':') preceding else phrase.range.first
            val separators = wordDot.findAll(phrase.value).toList()
            val lineStart = text.lastIndexOf('\n', preceding).let { it + 1 }
            val afterStart = phrase.range.last + 1
            val afterEnd = text.indexOf('\n', afterStart).takeIf { it >= 0 } ?: text.length
            val after = text.substring(afterStart, afterEnd).trimStart()
            (start..phrase.range.last) to (if (start < phrase.range.first) " " else "") +
                wordDot.replace(phrase.value) { separator ->
                    val nextStartsSentence = phrase.value.getOrNull(separator.range.last + 1)?.isUpperCase() == true &&
                        separator.value.any { it.isWhitespace() }
                    val previousProse = separator.range == separators.first().range &&
                        text.substring(lineStart, phrase.range.first).any { it.isLetter() }
                    val followingProse = separator.range == separators.last().range && after.firstOrNull()?.isLetter() == true
                    if (nextStartsSentence && (previousProse || followingProse)) ". "
                    else if ('\n' in separator.value) "\n" else " "
                }
        } + tightConnector.findAll(text).mapNotNull { connector ->
            val dot = connector.range.last
            if (damaged.any { dot in it.range } || links.any { dot in it }) null else (dot..dot) to " "
        }.toList()
        val corrected = StringBuilder(text)
        replacements.sortedByDescending { it.first.first }.forEach { (range, value) ->
            corrected.replace(range.first, range.last + 1, value)
        }
        return mixedCaseTitle.replace(corrected) { title ->
            val word = title.groupValues[2]
            if (word.zipWithNext().count { (a, b) -> a.isUpperCase() != b.isUpperCase() } < 4) title.value
            else title.groupValues[1] + word.lowercase().replaceFirstChar { it.uppercase() } + title.groupValues[3]
        }
    }

    fun cleanPages(pageTexts: List<String>, pageNumbers: List<Int> = pageTexts.indices.map { it + 1 }, options: PdfImportOptions = PdfImportOptions()): PdfCleanupResult =
        cleanPages(pageTexts, pageNumbers, options, PdfPageContext())

    internal fun cleanPages(pageTexts: List<String>, pageNumbers: List<Int>, options: PdfImportOptions, context: PdfPageContext): PdfCleanupResult {
        val scan = context.scan
        val cleaner = PageCleaner(options, context.bodySize.takeIf { it > 0f } ?: scan?.bodySize?.takeIf { it > 0f } ?: PdfLineStyles.bodySize(context.styles),
            scan?.hyphenated.orEmpty())
        val running = scan?.runningLines.orEmpty()
        val pages = pageTexts.mapIndexed { index, text -> PdfPageText(text, context.styles.getOrNull(index).orEmpty()) }
        val repeatedKeys = running + findRepeatedHeaderFooterKeys(pages.map { splitLines(it.text) })
        val hyphenated = PdfFileScanner.hyphenated(pageTexts)

        // Page n and the page after it, with the pages beside the batch at both ends.
        val around = listOf(context.before) + pages + context.after
        val moved = around.zipWithNext { page, next -> if (page == null || next == null) null else cleaner.sentenceEndOnNextPage(page, next, running) }

        val cleaned = pages.map { cleaner.clean(it, repeatedKeys, hyphenated) }
        val documentOutput = StringBuilder()
        cleaned.forEachIndexed { pageIndex, page ->
            val withoutStart = moved[pageIndex]?.let { withoutFirst(page.text, it) } ?: page.text
            val merged = moved[pageIndex + 1]?.let { cleaner.join(withoutStart, it) } ?: withoutStart
            if (merged.isNotBlank()) {
                if (documentOutput.isNotBlank()) documentOutput.append("\n\n")
                val pageNumber = pageNumbers.getOrNull(pageIndex) ?: (pageIndex + 1)
                documentOutput.append(ReaderTextIndex.pageMarker(pageNumber)).append("\n")
                // Page identity lives in the internal marker and reader chrome;
                // an audible "Page N" line would duplicate it in the prose.
                documentOutput.append(merged)
            }
            if (pageIndex < cleaned.lastIndex && merged.isNotBlank()) {
                documentOutput.append("\n")
            }
        }

        return PdfCleanupResult(
            text = documentOutput.toString(),
            removedRepeatedLineCount = cleaned.sumOf { it.repeatedLines },
            removedPageNumberCount = cleaned.sumOf { it.pageNumbers },
            joinedHyphenationCount = cleaned.sumOf { it.joinedWords }
        )
    }

    private class CleanedPage(val text: String, val repeatedLines: Int, val pageNumbers: Int, val joinedWords: Int)

    private class PageCleaner(val options: PdfImportOptions, val bodySize: Float, val hyphenated: Set<String>) {
        fun clean(page: PdfPageText, repeatedKeys: Set<String>, moreHyphenated: Set<String>): CleanedPage {
            val lines = splitLines(page.text)
            val styles = PdfLineStyles.match(lines, page.styles)
            var removedRepeated = 0
            var removedPageNumbers = 0
            var joinedHyphenations = 0
            val cleanedLines = mutableListOf<String>()
            val cleanedStyles = mutableListOf<PdfLineStyle?>()
            lines.forEachIndexed { lineIndex, line ->
                val body = line.trimStart()
                val tableLine = isPipeTableLine(body)
                val cleanLine = if (tableLine) {
                    body
                } else {
                    line.takeWhile { it == ' ' }.take(12) + body.replace(WHITESPACE_REGEX, " ")
                }
                when {
                    options.cleanupRepeatedLines && !tableLine && (options.removeTopPageNoise && lineIndex < 3 ||
                        options.removeBottomPageNoise && lineIndex >= lines.size - 3) &&
                        normalizedLineKey(cleanLine) in repeatedKeys -> removedRepeated++
                    options.removePageNumbers && isStandalonePageNumber(cleanLine) -> removedPageNumbers++
                    else -> {
                        cleanedLines.add(cleanLine)
                        cleanedStyles.add(styles[lineIndex])
                    }
                }
            }
            val look = PageLook(cleanedStyles, bodySize)
            joinTitles(cleanedLines, look)
            val merged = mergePdfLines(cleanedLines, look, options.repairHyphenation, hyphenated + moreHyphenated) { joinedHyphenations++ }
            return CleanedPage(merged, removedRepeated, removedPageNumbers, joinedHyphenations)
        }

        /**
         * The end of [page]'s last sentence when it stands at the top of [next]. It is worked out from the two pages and the file
         * alone, so two batches that share them come to the same words.
         */
        fun sentenceEndOnNextPage(page: PdfPageText, next: PdfPageText, running: Set<String>): String? {
            if (page.text.isBlank() || next.text.isBlank()) return null
            val shared = keysAtEdges(splitLines(page.text)).let { keys -> keys intersect keysAtEdges(splitLines(next.text)) }
            val hyphenated = PdfFileScanner.hyphenated(listOf(page.text, next.text))
            val start = clean(next, running + shared, hyphenated).text
            if (start.trimStart().firstOrNull()?.isLowerCase() != true) return null
            val lastLine = clean(page, running + shared, hyphenated).text.trimEnd().substringAfterLast('\n')
            if (lastLine.isBlank() || lastLine.startsWith("#") || isPipeTableLine(lastLine) || looksLikeTableOfContentsRow(lastLine) ||
                lastLine.replace(noteMarks, "").lastOrNull()?.let { it in SENTENCE_ENDS } != false) return null
            val paragraph = start.substringBefore("\n\n")
            val end = ReaderTextIndex.endOfFirstSentence(paragraph) ?: return null
            return paragraph.substring(0, end).trim().takeIf { start.length > end && start.substring(end).isNotBlank() }
        }

        fun join(page: String, end: String): String {
            val text = StringBuilder(page.trimEnd())
            if (!options.repairHyphenation || !joinBrokenWord(text, end, hyphenated)) text.append(' ').append(end)
            return text.toString()
        }
    }

    /** [text] without the words of [moved] at its top; a page heading that stands before them is kept. */
    private fun withoutFirst(text: String, moved: String): String {
        val letters = text.indices.filter { text[it].isLetterOrDigit() }
        val at = String(CharArray(letters.size) { text[letters[it]] }).indexOf(moved.filter { it.isLetterOrDigit() })
        if (at !in 0..200) return text
        val last = letters[at + moved.count { it.isLetterOrDigit() } - 1]
        // Its full stop, and the quotation mark behind it.
        val end = (last + 1 until text.length).firstOrNull { text[it].isWhitespace() } ?: text.length
        return (text.substring(0, letters[at]) + text.substring(end).trimStart()).trim()
    }

    /** Puts [line] behind the broken word at the end of [output]; false when no word is broken there. */
    private fun joinBrokenWord(output: StringBuilder, line: String, hyphenated: Set<String>): Boolean {
        if (!output.endsWith("-") || line.firstOrNull()?.isLowerCase() != true) return false
        val first = output.takeLastWhile { it.isLetter() || it == '-' }.toString()
        if (first == "-") return false
        // "well-" and "known" keep the hyphen when the book writes "well-known" inside a line.
        if ((first + line.takeWhile { it.isLetter() || it == '-' }).trimEnd('-').lowercase() !in hyphenated) output.deleteCharAt(output.length - 1)
        output.append(line)
        return true
    }

    private fun splitLines(text: String): List<String> = repairPdfSpacing(text.replace("\r\n", "\n").replace('\r', '\n'))
        .split('\n')
        .map { it.trimEnd().replace(symbolBullet, "$1• ") }

    /** The key of a line that may be a running header or footer; frequency alone must never remove any other. */
    internal fun runningLineKey(line: String): String? = normalizedLineKey(line).takeIf { key ->
        // Contents entries and real section headings may repeat within a short batch.
        key.length in 4..120 && !isPipeTableLine(line.trim()) && !isStandalonePageNumber(line) &&
            !isStructuralChapterHeading(line.trim()) &&
            key !in setOf("contents", "table of contents", "dedication", "acknowledgements", "acknowledgments")
    }

    private fun keysAtEdges(lines: List<String>): Set<String> = (lines.take(3) + lines.takeLast(3)).mapNotNull(::runningLineKey).toSet()

    private fun findRepeatedHeaderFooterKeys(pageLines: List<List<String>>): Set<String> {
        if (pageLines.size < 3) return emptySet()
        val counts = pageLines.flatMap(::keysAtEdges).groupingBy { it }.eachCount()
        val threshold = maxOf(2, (pageLines.size * 0.55f).toInt())
        return counts.filterValues { it >= threshold }.keys
    }

    private fun looksLikeTableOfContentsRow(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.length < 3 || !trimmed.last().isDigit()) return false

        var i = trimmed.length - 1
        var digitCount = 0
        while (i >= 0 && trimmed[i].isDigit()) {
            digitCount++
            i--
        }
        if (digitCount !in 1..5 || i < 0) return false

        var wsCount = 0
        while (i >= 0 && (trimmed[i] == ' ' || trimmed[i] == '\t')) {
            if (trimmed[i] == '\t') wsCount += 4 else wsCount++
            i--
        }
        if (i < 0) return false

        var leaderCharCount = 0
        while (i >= 0 && (trimmed[i] in ".·•…-_" || trimmed[i] == ' ')) {
            if (trimmed[i] in ".·•…-_") leaderCharCount++
            i--
        }

        if (leaderCharCount >= 2 || wsCount >= 2) {
            return i >= 0 && trimmed.substring(0, i + 1).any { it.isLetter() }
        }

        if (trimmed[0].isDigit()) {
            val spaceIdx = trimmed.indexOf(' ')
            if (spaceIdx in 2..15) {
                val prefix = trimmed.substring(0, spaceIdx)
                if (prefix.contains('.') && prefix.all { it.isDigit() || it == '.' }) {
                    return true
                }
            }
        }

        return false
    }

    /** The look of the lines of a page, one for each line of its text. */
    private class PageLook(val styles: MutableList<PdfLineStyle?>, val bodySize: Float) {
        private val usualGap = styles.mapNotNull { it?.gapBefore?.takeIf { gap -> gap > 0f } }.sorted().let { it.getOrElse(it.size / 2) { 1.2f } }

        fun isLarge(style: PdfLineStyle?) = style != null && bodySize > 0f && style.size >= bodySize * 1.3f

        /** Whether a line that reads like a title also looks like one: larger or bolder than the text, or set apart from it. */
        fun standsOut(index: Int): Boolean {
            val style = styles.getOrNull(index) ?: return true
            if (bodySize <= 0f || style.bold || style.size >= bodySize * 1.05f) return true
            val below = styles.getOrNull(index + 1)
            return (style.gapBefore == 0f || style.gapBefore >= usualGap * 1.35f) && (below == null || below.gapBefore >= usualGap * 1.35f)
        }

        /** The line above ended long before the margin, as the lines of a contents list, an address or a verse do. */
        fun followsShortLine(index: Int, line: String): Boolean {
            val above = styles.getOrNull(index - 1) ?: return false
            return styles.getOrNull(index) != null && above.fill < .7f && line.trimStart('“', '"', '‘', '\'', '(').firstOrNull()?.let { it.isUpperCase() || it.isDigit() } == true
        }

        fun isFull(index: Int) = styles.getOrNull(index)?.let { it.fill >= .7f } == true

        fun startsParagraph(index: Int, before: String): Boolean {
            val style = styles.getOrNull(index) ?: return false
            val above = styles.getOrNull(index - 1) ?: return false
            if (before.trimEnd().lastOrNull()?.let { it in SENTENCE_ENDS } != true) return false
            if (style.gapBefore >= usualGap * 1.35f) return true
            if (style.indent < 1f || style.indent > 5f) return false
            val below = styles.getOrNull(index + 1)
            // The further lines of a source or a list item hang below its first; a talk has one short line after another.
            return if (above.indent < .5f) below == null || below.indent < .5f || below.gapBefore >= usualGap * 1.35f
            else abs(above.indent - style.indent) < .5f && above.fill < .85f
        }
    }

    /** A title in large type that runs over two or three lines becomes one line, marked as a heading. */
    private fun joinTitles(lines: MutableList<String>, look: PageLook) {
        fun large(index: Int) = look.isLarge(look.styles.getOrNull(index)) && lines[index].trim().let { line ->
            line.length <= 90 && line.count { it.isLetter() } >= 3 && !isPipeTableLine(line) && !startsWithBullet.containsMatchIn(line) &&
                !looksLikeTableOfContentsRow(line) && !isLineToFillIn(line)
        }
        var index = 0
        while (index < lines.size) {
            if (!large(index) || BARE_CHAPTER_PREFIX_REGEX.matches(lines[index].trim())) { index++; continue }
            val size = look.styles[index]!!.size
            var last = index
            while (true) {
                val next = (last + 1 until lines.size).firstOrNull { lines[it].isNotBlank() } ?: break
                val style = look.styles[next] ?: break
                if (next > last + 2 || !large(next) || abs(style.size - size) > .5f || style.gapBefore !in .1f..1.6f ||
                    NUMBERED_HEADING_REGEX.matches(lines[next].trim()) || isStructuralChapterHeading(lines[next].trim())) break
                last = next
            }
            val title = (index..last).map { lines[it].trim().removePrefix("## ") }.filter { it.isNotBlank() }.joinToString(" ").replace("</u> <u>", " ")
            // The sentence of a large first line can go on in the size of the text.
            val goesOn = look.styles.getOrNull(last + 1)?.let { !look.isLarge(it) } != true &&
                lines.getOrNull(last + 1)?.trim()?.firstOrNull()?.isLowerCase() == true
            if (title.length <= 150 && !goesOn && !endsLikeSentence(title) && title.substringAfterLast(' ', "").lowercase(Locale.ROOT) !in MINOR_WORDS) {
                lines[index] = "# $title"
                for (extra in last downTo index + 1) { lines.removeAt(extra); look.styles.removeAt(extra) }
                index++
            } else index = last + 1
        }
    }

    /** "… protection, containing compounds that support growth.[1]" */
    internal fun endsLikeSentence(line: String) = line.replace(noteMarks, "").lastOrNull()?.let { it in ".,;" } == true && line.split(' ').size >= 8

    private fun mergePdfLines(lines: List<String>, look: PageLook, repairHyphenation: Boolean, hyphenated: Set<String>, onHyphenationJoined: () -> Unit): String {
        val output = StringBuilder()
        var previousWasHeading = false
        var previousHeadingText: String? = null
        var previousWasTable = false
        var previousWasNumberedItem = false

        lines.forEachIndexed { index, originalLine ->
            val line = originalLine.trim()
            if (line.isBlank()) {
                if (output.isNotEmpty() && !output.endsWith("\n\n")) {
                    output.append("\n\n")
                }
                previousWasHeading = false
                previousHeadingText = null
                previousWasTable = false
                previousWasNumberedItem = false
                return@forEachIndexed
            }
            val currentIsTable = isPipeTableLine(line)
            val prevLine = lines.getOrNull(index - 1)
            val nextLine = lines.getOrNull(index + 1)
            val readsLikeHeading = !currentIsTable && looksLikeHeading(line, prevLine, nextLine)
            val currentIsHeading = readsLikeHeading && (line.startsWith("#") || isStructuralChapterHeading(line) || look.standsOut(index))
            // "2.1 Rainfall" in the type of the text is an entry of a contents list.
            val currentIsNumberedItem = !currentIsTable && !currentIsHeading &&
                (looksLikeNumberedItemStart(line) || readsLikeHeading && NUMBERED_HEADING_REGEX.matches(line))

            if (!currentIsTable && repairHyphenation && joinBrokenWord(output, line, hyphenated)) {
                previousWasHeading = false
                previousHeadingText = null
                previousWasTable = false
                previousWasNumberedItem = false
                onHyphenationJoined()
                return@forEachIndexed
            }

            if (output.isBlank()) {
                if (currentIsHeading && !line.startsWith("#")) {
                    output.append("# ").append(line)
                } else {
                    if (!currentIsHeading && !currentIsTable) {
                        output.append(originalLine.takeWhile { it == ' ' })
                    }
                    output.append(line)
                }
                previousWasHeading = currentIsHeading
                previousHeadingText = if (currentIsHeading) line else null
                previousWasTable = currentIsTable
                previousWasNumberedItem = currentIsNumberedItem
                return@forEachIndexed
            }

            // Heading Reassembly (Image 1 fix):
            // When previous line was a bare chapter/number prefix (e.g. "Chapter 1" or "1.") without a title,
            // and current line is the chapter subtitle/title, glue them into a single cohesive heading.
            val prevHeading = previousHeadingText
            val canReassembleHeading = previousWasHeading && prevHeading != null &&
                BARE_CHAPTER_PREFIX_REGEX.matches(prevHeading.trim()) &&
                (currentIsHeading || isTitleCasedSubheading(line)) &&
                !line.startsWith("\"") && !line.startsWith("“") && !line.startsWith("‘")

            if (canReassembleHeading) {
                val prev = prevHeading.trim()
                val glue = if (prev.endsWith(".") || prev.endsWith(":")) " " else ": "
                output.append(glue).append(line.removePrefix("#").trim())
                previousHeadingText = "$prev$glue$line"
                previousWasHeading = true
                previousWasTable = false
                previousWasNumberedItem = false
                return@forEachIndexed
            }

            when {
                output.endsWith("\n\n") -> {
                    if (currentIsHeading && !line.startsWith("#")) {
                        output.append("# ")
                    } else if (!currentIsHeading && !currentIsTable) {
                        output.append(originalLine.takeWhile { it == ' ' })
                    }
                }
                currentIsTable -> {
                    if (previousWasTable) {
                        output.append("\n")
                    } else {
                        output.append("\n\n")
                    }
                }
                previousWasTable -> {
                    output.append("\n\n")
                    if (currentIsHeading && !line.startsWith("#")) {
                        output.append("# ")
                    }
                }
                currentIsHeading -> {
                    output.append("\n\n")
                    if (!line.startsWith("#")) {
                        output.append("# ")
                    }
                }
                currentIsNumberedItem -> {
                    if (previousWasNumberedItem) {
                        output.append("\n")
                    } else {
                        output.append("\n\n")
                    }
                }
                previousWasHeading || look.startsParagraph(index, prevLine.orEmpty()) -> {
                    output.append("\n\n")
                }
                look.followsShortLine(index, line) ->
                    output.append(if (look.isFull(index) && prevLine?.trimEnd()?.lastOrNull()?.let { it in SENTENCE_ENDS } == true) "\n\n" else "\n")
                else -> {
                    output.append(' ')
                }
            }
            output.append(line)
            previousWasHeading = currentIsHeading
            previousHeadingText = if (currentIsHeading) line else null
            previousWasTable = currentIsTable
            previousWasNumberedItem = currentIsNumberedItem
        }
        return output.toString()
    }

    internal fun isPipeTableLine(line: String): Boolean {
        return line.startsWith("|") && line.endsWith("|") && line.length > 2
    }

    private fun looksLikeHeading(line: String, prevLine: String? = null, nextLine: String? = null): Boolean {
        val trimmed = line.trim()
        if (trimmed.length > 90 || trimmed.isEmpty()) return false
        if (trimmed.startsWith("[[VERITAS_") || trimmed.contains("VERITAS_PAGE", ignoreCase = true) || trimmed.contains("veritas page", ignoreCase = true)) return false
        if (trimmed.startsWith("#")) return true
        if (looksLikeTableOfContentsRow(trimmed) || isLineToFillIn(trimmed) || startsWithBullet.containsMatchIn(trimmed)) return false

        // Check whether next line starts with lowercase (sentence continues across wrapped line)
        val nextTrimmed = nextLine?.trim().orEmpty()
        val nextStartsLower = nextTrimmed.firstOrNull()?.isLowerCase() == true
        if (nextStartsLower) {
            // A line whose sentence spills onto the next line in lowercase is NEVER a heading!
            return false
        }

        val isExplicitChapter = isStructuralChapterHeading(trimmed)
        val isNumberedHeading = NUMBERED_HEADING_REGEX.containsMatchIn(trimmed) && !endsLikeSentence(trimmed)

        // Check whether previous line was an unfinished sentence
        val prevTrimmed = prevLine?.trim().orEmpty()
        val prevEndsWithTerminal = prevTrimmed.isEmpty() ||
            prevTrimmed.startsWith("#") ||
            looksLikeExplicitHeading(prevTrimmed) ||
            prevTrimmed.lastOrNull() in listOf('.', '!', '?', ':', '"', '”', '’', '\'')

        if (!prevEndsWithTerminal) {
            // In the middle of running prose, only unambiguous short structural headings qualify
            if (!isExplicitChapter && !isNumberedHeading) return false
            val words = trimmed.split(WHITESPACE_REGEX).filter { it.isNotBlank() }
            if (words.size > 5) return false
        }

        if (isExplicitChapter || isNumberedHeading) return true

        val letters = trimmed.filter { it.isLetter() }
        if (letters.length in 4..65) {
            val upperRatio = letters.count { it.isUpperCase() }.toFloat() / letters.length
            if (upperRatio >= 0.85f) return true
        }
        if (isTitleCasedSubheading(trimmed)) return true
        return false
    }

    /** "NAME: ........" or "SCHOOL: ______": a form's line, not a title. */
    internal fun isLineToFillIn(line: String): Boolean = LINE_TO_FILL_IN.containsMatchIn(line)

    private fun isStructuralChapterHeading(trimmed: String): Boolean {
        if (!EXPLICIT_CHAPTER_REGEX.matches(trimmed)) return false
        val words = trimmed.split(WHITESPACE_REGEX).filter { it.isNotBlank() }
        if (words.size in 1..2) return true
        if (words.size > 8) return false
        // If 3rd word is an active verb (e.g. "Part 5 describes...", "Part 2 updates..."), this is inline prose
        val thirdWord = words.getOrNull(2)?.lowercase(Locale.ROOT).orEmpty().trim('.', ',', ':', ';')
        if (thirdWord in RUNNING_PROSE_VERBS) return false
        // Complete sentences ending in periods/quotes are prose
        if (words.size > 4 && (trimmed.endsWith('.') || trimmed.endsWith('?') || trimmed.endsWith(',') || trimmed.endsWith('"') || trimmed.endsWith('”'))) {
            return false
        }
        return true
    }

    private fun looksLikeExplicitHeading(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.startsWith("#")) return true
        if (EXPLICIT_CHAPTER_REGEX.matches(trimmed)) return true
        if (NUMBERED_HEADING_REGEX.containsMatchIn(trimmed)) return true
        return false
    }

    private fun isTitleCasedSubheading(trimmed: String): Boolean {
        if (trimmed.length !in 3..60) return false
        if (trimmed.contains("\t") || trimmed.contains("   ")) return false
        if (trimmed.startsWith("\"") || trimmed.startsWith("“") || trimmed.startsWith("‘") || trimmed.startsWith("—") || trimmed.startsWith("-")) return false
        if (trimmed.endsWith(",") || trimmed.endsWith(";") || trimmed.endsWith("-") || trimmed.endsWith(":")) return false
        if (trimmed.endsWith(".") && !CHAPTER_NUMBERED_DOT_PATTERN.matches(trimmed)) {
            return false
        }
        val words = trimmed.split(WHITESPACE_REGEX).filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > 10) return false
        val significantWords = words.filter { it.lowercase(Locale.ROOT) !in MINOR_WORDS }
        if (significantWords.isEmpty()) return false
        val capitalizedSignificant = significantWords.count { word -> word.firstOrNull()?.isUpperCase() == true }
        return capitalizedSignificant == significantWords.size
    }

    private fun looksLikeNumberedItemStart(line: String): Boolean {
        val trimmed = line.trim()
        return NUMBERED_ITEM_REGEX.containsMatchIn(trimmed) ||
            BULLET_ITEM_REGEX.containsMatchIn(trimmed) ||
            looksLikeTableOfContentsRow(trimmed)
    }

    private fun normalizedLineKey(line: String): String {
        return line.lowercase(Locale.ROOT)
            .replace(Regex("\\d+"), "#")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    private fun isStandalonePageNumber(line: String): Boolean {
        val trimmed = line.trim()
        return STANDALONE_PAGE_NUMBER_REGEX.matches(trimmed) ||
            STANDALONE_PAGE_WORD_REGEX.matches(trimmed)
    }
}

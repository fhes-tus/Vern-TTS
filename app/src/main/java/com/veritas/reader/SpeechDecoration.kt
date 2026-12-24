package com.veritas.reader

import java.text.Normalizer

/** Dividers, bullets, blanks and icons: seen on the page, not read aloud. */
internal object SpeechDecoration {
    private val styledLetters = Regex("""[\x{1D400}-\x{1D7FF}\x{2460}-\x{24FF}\x{1F110}-\x{1F169}\x{FF21}-\x{FF5A}]""")
    private val lineMark = Regex("""(?m)^[ \t]*(?:[¶»]|§(?![ \t]*[0-9])|>(?=[ \t]+\p{L}))[ \t]+""")
    private val letterBullet = Regex("""(?m)^[ \t]*o[ \t]+(?=\S)""")
    // Two or three touching a word are Markdown's __bold__; "is____" is a blank.
    private val blank = Regex("""(?:(?<![\p{L}\p{N}_])_{2,}(?![\p{L}\p{N}_])|_{4,})(?:[ \t]*/[ \t]*_{2,})*""")
    private val loudRun = Regex("""([!?])(?:[ \t]*\1){2,}""")
    private val run = Regex("""([^\p{L}\p{M}\p{N}\s\p{Cc}\p{Cf}!?.…*#|`_,;:'"()\[\]{}\p{Pd}\p{Pi}\p{Pf}。、，．])(?:[ \t]*\1){2,}""")
    private val typedArrow = Regex("""<?(?:-{1,3}|={1,3})>""")
    private val arrow = Regex("""[\x{2190}-\x{21FF}]""")
    internal const val RAISED = "⁰¹²³⁴⁵⁶⁷⁸⁹"
    private val raisedNumbers = Regex("""[$RAISED]+(?:[⁻,–-][$RAISED]+)*""")
    private val mathematics = Regex("""[=+×÷≤≥≠√∑∫]|(?<![\p{L}\p{N}_])[0-9]+\s*-\s*[0-9]+(?![\p{L}\p{N}_])""")
    internal val addresses = Regex("""(?i)(?<![\p{L}\p{N}_])(?:https?://|www\.)[^\s<>"“”]+""")

    /** "= = =" between scenes is not a sum. */
    fun isMathematical(text: String): Boolean = mathematics.containsMatchIn(text) && text.any(Char::isLetterOrDigit)

    fun clean(input: SpokenText, english: Boolean): SpokenText {
        var spoken = input.edit(styledLetters) { _, match ->
            val point = match.value.codePointAt(0)
            // Letters in filled circles have no plain form in Unicode.
            if (point in 0x1F150..0x1F169) ('A' + (point - 0x1F150)).toString()
            else Normalizer.normalize(match.value, Normalizer.Form.NFKC)
        }
        spoken = spoken.edit(lineMark) { _, _ -> " " }
        if (english) spoken = spoken.edit(letterBullet) { _, _ -> " " }
        spoken = spoken.edit(blank) { text, match ->
            if (english && isMissingWord(text, match.range)) {
                val before = if (text.getOrNull(match.range.first - 1)?.isLetterOrDigit() == true) " " else ""
                val after = if (text.getOrNull(match.range.last + 1)?.isLetterOrDigit() == true) " " else ""
                before + "blank" + after
            } else null
        }.edit(padded(blank)) { text, match -> silence(text, match.range) }
        spoken = spoken.edit(loudRun) { _, match -> match.groupValues[1] }
        spoken = spoken.edit(padded(run)) { text, match -> silence(text, match.range) }
        spoken = spoken.edit(padded(typedArrow)) { text, match -> silence(text, match.range) }
        if (!isMathematical(spoken.text)) spoken = spoken.edit(padded(arrow)) { text, match -> silence(text, match.range) }
        return spoken.edit(raisedNumbers) { text, match ->
            val before = text.substring(0, match.range.first)
            val afterWord = before.takeLastWhile(Char::isLetter).length > 1 || before.lastOrNull()?.let { it in ".,;:!?\"”’" } == true
            if (afterWord && !ReadingSymbols.hasExponentBase(text, match.range.first)) "" else null
        }
    }

    private fun padded(mark: Regex) = Regex("[ \\t]*(?:${mark.pattern})[ \\t]*")

    /** Replace [pattern] outside code and web addresses; null leaves the text as it is. */
    private fun SpokenText.edit(pattern: Regex, value: (String, MatchResult) -> String?): SpokenText {
        if (!pattern.containsMatchIn(text)) return this
        val kept = literalRanges(text)
        return replace(pattern) { match ->
            if (kept.any { it.first <= match.range.last && match.range.first <= it.last }) match.value
            else value(text, match) ?: match.value
        }
    }

    /** What a silent mark leaves behind: a short pause between two words, otherwise a space. */
    private fun silence(text: String, range: IntRange): String =
        if (text.getOrNull(range.first - 1)?.isLetterOrDigit() == true &&
            text.getOrNull(range.last + 1)?.isLetterOrDigit() == true) ", " else " "

    /** "The capital is ____." asks for a word; "Name: ____" is a line to write on. */
    private fun isMissingWord(text: String, range: IntRange): Boolean {
        val before = text.substring(0, range.first).trimEnd()
        val after = text.substring(range.last + 1).trimStart()
        if ('/' in text.substring(range) || before.endsWith(':') || before.endsWith('/') || after.startsWith('/')) return false
        return before.takeLastWhile { !it.isWhitespace() }.firstOrNull(Char::isLetter)?.isLowerCase() == true ||
            after.takeWhile { !it.isWhitespace() }.firstOrNull(Char::isLetter)?.isLowerCase() == true ||
            after.firstOrNull()?.let { it in ".,?!" } == true
    }

    fun literalRanges(text: String): List<IntRange> =
        ReadingTextCleanup.codeRanges(text) + addresses.findAll(text).map { it.range }

    /** Every character without a place in speech becomes a space, so positions do not move. */
    fun silenceSymbols(input: SpokenText): SpokenText {
        if (input.text.all { it.isLetterOrDigit() || it == ' ' || it in ".,'" }) return input
        val code = ReadingTextCleanup.codeRanges(input.text)
        val links = addresses.findAll(input.text).map { it.range }.toList()
        return input.mapChars { index, char ->
            if (links.any { index in it } || (char.code < 128 && char !in "#|" && code.any { index in it }) ||
                isSpoken(input.text, index)) char else ' '
        }
    }

    /** Backticks protect code until the text is final; no voice should say them. */
    fun withoutCodeMarks(input: SpokenText): SpokenText = input.mapChars { _, char -> if (char == '`') ' ' else char }

    /** Whether the character at [index] is said or shapes how the words around it are said. */
    fun isSpoken(text: String, index: Int): Boolean {
        val char = text[index]
        val point = if (char.isLowSurrogate() && index > 0 && text[index - 1].isHighSurrogate()) text.codePointAt(index - 1)
            else text.codePointAt(index)
        val before = text.getOrNull(index - 1)
        val after = text.getOrNull(index + 1)
        when (char) {
            in "`%‰&@°" -> return true
            '+' -> return before?.let { it.isLetterOrDigit() || it == '+' && isSpoken(text, index - 1) } == true ||
                after?.isDigit() == true || betweenValues(text, index)
            in "−±√≈≤≥" -> return after?.isDigit() == true || betweenValues(text, index)
            '~' -> return after?.isDigit() == true || sameSpacing(before, after) && before?.isWhitespace() == false && betweenValues(text, index)
            in "*^" -> return sameSpacing(before, after) && betweenValues(text, index)
            in "=<>/" -> return betweenValues(text, index)
            '§' -> return text.substring(index + 1).trimStart().firstOrNull()?.isDigit() == true
            '\\' -> return after?.let { it.isLetterOrDigit() || it in "()[]{}" } == true
            in "\u200C\u200D·´" -> return before?.let(::partOfWord) == true && after?.let(::partOfWord) == true
            in "′″" -> return before?.isLetterOrDigit() == true
            in "#|_†‡•¶©®™℠\uFFFD" -> return false
        }
        if (point in 0xFE00..0xFE0F || point == 0x20E3 || point in 0xE0000..0xE007F) return false
        return when (Character.getType(point).toByte()) {
            Character.PRIVATE_USE, Character.SURROGATE, Character.UNASSIGNED, Character.MODIFIER_SYMBOL,
            Character.CONNECTOR_PUNCTUATION -> false
            // Units such as ℃ and ㎏ are symbols too; every other picture is silent.
            Character.OTHER_SYMBOL -> point in 0x2100..0x214F || point in 0x3200..0x33FF
            Character.MATH_SYMBOL -> !(point in 0x2190..0x21FF || point in 0x2300..0x27BF || point in 0x2900..0x297F ||
                point in 0x2B00..0x2BFF) && (betweenValues(text, index) || char in "∞∑∏∫∂∇∀∃" && besideValue(text, index))
            Character.OTHER_PUNCTUATION -> char in ".,;:!?'\"…¿¡" || point > 0xFF && point !in 0x2010..0x205E
            else -> true
        }
    }

    private fun partOfWord(char: Char) = char.isLetter() || Character.getType(char).toByte() in
        listOf(Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK)

    private fun sameSpacing(before: Char?, after: Char?) = (before?.isWhitespace() != false) == (after?.isWhitespace() != false)

    private fun isValue(char: Char?) = char != null &&
        (partOfWord(char) || char.isDigit() || Character.getType(char).toByte() == Character.OTHER_NUMBER || char in "()[]{}%°∞" ||
            Character.getType(char).toByte() == Character.CURRENCY_SYMBOL)

    private fun valueBefore(text: String, index: Int): Boolean =
        isValue((index - 1 downTo 0).firstOrNull { !text[it].isWhitespace() && text[it] !in "=<>!" }?.let(text::get))

    private fun valueAfter(text: String, index: Int): Boolean {
        val next = (index + 1 until text.length).firstOrNull { !text[it].isWhitespace() && text[it] !in "=<>" }?.let(text::get)
        return isValue(next) || next != null && next in "-−+±√∑∏∫"
    }

    private fun betweenValues(text: String, index: Int) = valueBefore(text, index) && valueAfter(text, index)
    private fun besideValue(text: String, index: Int) = valueBefore(text, index) || valueAfter(text, index)
}

package com.veritas.reader

/**
 * Numbers as English words for Vern's own voices. Kitten swallows the start of a number it is given as digits
 * ("1066" was heard as "sixty-six", "3456" as "three fourteen fifty-six"), so no digits of a sentence reach it.
 */
internal object SpeechNumbers {
    private const val START = """(?<![\p{L}\p{N}_])"""
    private const val END = """(?![\p{L}\p{N}_])"""
    private val small = ("zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen " +
        "sixteen seventeen eighteen nineteen").split(' ')
    private val tens = listOf("", "ten", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
    private val ordinalEnds = mapOf("one" to "first", "two" to "second", "three" to "third", "five" to "fifth",
        "eight" to "eighth", "nine" to "ninth", "twelve" to "twelfth")

    private val height = Regex("""${START}(\d{1,2})'(\d{1,2})"""")
    private val inches = Regex("""(?<=\d)"""")
    private val clock = Regex("""(?<![\p{L}\p{N}_:.])([01]?\d|2[0-3]):([0-5]\d)(?![\p{L}\p{N}_:]|\.\d)(?=(\s*[ap]\.?\s?m\b)?)""", RegexOption.IGNORE_CASE)
    private val ratio = Regex("""(?<![\p{L}\p{N}_:.])(\d{1,3}):(\d)(?![\p{L}\p{N}_:]|\.\d)""")
    private val ordinal = Regex("""$START(\d{1,3}(?:,\d{3})+|\d{1,9})(?:st|nd|rd|th)$END""", RegexOption.IGNORE_CASE)
    private val centuryDecade = Regex("""$START(1\d|20)(\d)0['’]?s$END""")
    private val shortDecade = Regex("""$START(['’])?([1-9])0['’]?s$END""")
    private val decadeBefore = Regex("""\b(?:in|the|his|her|their|my|our|your|early|mid|late)[\s-]+$""", RegexOption.IGNORE_CASE)
    private val yearPair = Regex("""$START(1\d{3}|20\d{2})(\s+to\s+|\s*[/–-]\s*)(\d{4}|\d{2})$END(?!\.\d|,\d|[/–-]\d)""")
    private val fraction = Regex("""(?<![\p{L}\p{N}_/.,])(\d{1,3})/(\d{1,3})(?![\p{L}\p{N}_/]|[.,]\d)""")
    private val dotted = Regex("""(?<![\p{N}_])\d+(?:\.\d+){2,}(?![\p{N}_])""")
    private val number = Regex("""(?<![\p{N}_])(\d{1,3}(?:,\d{3})+|\d+)(?:\.(\d+))?(?![\p{N}_])""")
    private val fractions = mapOf("1/2" to "one half", "1/3" to "one third", "2/3" to "two thirds", "1/4" to "one quarter", "3/4" to "three quarters")

    // Words beside a four-digit number that settle whether it is a year.
    private val yearBefore = Regex("""(?:\b(?:in|since|until|till|during|circa|ca?\.|year|early|mid|late|born|died|spring|summer|autumn|fall|winter|AD|A\.D\.|January|February|March|April|May|June|July|August|September|October|November|December),?\s*)$""", RegexOption.IGNORE_CASE)
    private val eraAfter = Regex("""^\s*(?:AD|BC|BCE|CE|A\.D|B\.C)\b""")
    private val countBefore = Regex("""(?:\b(?:pages?|pp?\.|rooms?|numbers?|nos?\.|lines?|figures?|tables?|plus|minus|times|equals|over|than|nearly|almost)\s+)$""", RegexOption.IGNORE_CASE)
    private val countAfter = Regex("""^\s*(?:%|°|(?:dollars?|cents?|pounds?|euros?|cedis?|CFA|percent|degrees|times|plus|minus|equals|divided|kg|g|mg|km|m|cm|mm|ml|l|kb|mb|gb|hz|rpm|kilo\w*|gram\w*|met(?:re|er)s?|lit(?:re|er)s?|miles?|feet|foot|inch(?:es)?|acres?|tons?|tonnes?|watts?|volts?|calories|people|persons?|men|women|children|students?|pupils?|members?|workers?|soldiers?|patients?|users?|voters?|votes?|copies|words?|pages?|books?|houses?|homes?|items?|units?|points?|years?|months?|weeks?|days?|hours?|minutes?|seconds?)$END)""", RegexOption.IGNORE_CASE)

    fun expand(input: SpokenText, literal: (String) -> List<IntRange>): SpokenText {
        if (input.text.none { it in '0'..'9' }) return input
        var out = input
        fun rewrite(pattern: Regex, words: (MatchResult, String) -> String?) {
            val text = out.text
            val kept = literal(text)
            out = out.replace(pattern) { match ->
                if (kept.any { match.range.first in it }) match.value else words(match, text) ?: match.value
            }
        }
        rewrite(height) { m, _ -> "${cardinal(m.groupValues[1])} foot ${cardinal(m.groupValues[2])}" }
        rewrite(inches) { _, _ -> " inch" }
        rewrite(clock) { m, _ ->
            val hour = m.groupValues[1].toInt()
            val minute = m.groupValues[2].toInt()
            cardinal(hour.toLong()) + when {
                minute > 9 -> " " + cardinal(minute.toLong())
                minute > 0 -> " oh " + small[minute]
                m.groupValues[3].isNotEmpty() -> ""
                hour in 1..12 -> " o'clock"
                else -> " hundred"
            }
        }
        rewrite(ratio) { m, _ -> "${cardinal(m.groupValues[1])} to ${cardinal(m.groupValues[2])}" }
        rewrite(ordinal) { m, _ -> ordinal(cardinal(m.groupValues[1])) }
        rewrite(centuryDecade) { m, _ ->
            val century = m.groupValues[1].toInt()
            if (m.groupValues[2] == "0") (if (century == 20) "two thousands" else cardinal(century.toLong()) + " hundreds")
            else cardinal(century.toLong()) + " " + plural(tens[m.groupValues[2].toInt()])
        }
        rewrite(shortDecade) { m, text ->
            if (m.groupValues[1].isEmpty() && !decadeBefore.containsMatchIn(text.substring(0, m.range.first))) null
            else plural(tens[m.groupValues[2].toInt()])
        }
        rewrite(yearPair) { m, _ ->
            val first = m.groupValues[1].toInt()
            val second = m.groupValues[3]
            val later = if (second.length == 2) first / 100 * 100 + second.toInt() else second.toInt()
            // Only years that follow one another: "1990 to 95", "2023/2024".
            if (later <= first || later > 2099) null
            else year(first) + (if ('/' in m.groupValues[2]) ", " else " to ") + (if (second.length == 2) shortYear(second) else year(later))
        }
        rewrite(fraction) { m, _ -> fractions[m.value] ?: "${cardinal(m.groupValues[1])} ${if (m.value == "24/7") "" else "over "}${cardinal(m.groupValues[2])}" }
        rewrite(dotted) { m, _ -> m.value.split('.').joinToString(" point ") { cardinal(it) } }
        rewrite(number) { m, text ->
            val whole = m.groupValues[1]
            val decimals = m.groupValues[2]
            val words = when {
                decimals.isNotEmpty() -> cardinal(whole) + " point " + digits(decimals)
                isYear(whole, text, m.range) -> year(whole.toInt())
                else -> cardinal(whole)
            }
            // "mp3", "3D", "1500m"
            val before = if (text.getOrNull(m.range.first - 1)?.isLetter() == true) " " else ""
            val after = if (text.getOrNull(m.range.last + 1)?.isLetter() == true) " " else ""
            before + words + after
        }
        return out
    }

    private fun isYear(digits: String, text: String, at: IntRange): Boolean {
        if (digits.length != 4 || digits.toInt() !in 1000..2099) return false
        val before = text.substring(maxOf(0, at.first - 24), at.first)
        val after = text.substring(at.last + 1, minOf(text.length, at.last + 25))
        return when {
            eraAfter.containsMatchIn(after) -> true
            countAfter.containsMatchIn(after) || countBefore.containsMatchIn(before) -> false
            yearBefore.containsMatchIn(before) || before.endsWith('(') && after.startsWith(')') -> true
            else -> digits.toInt() >= 1500 // the owner keeps an unmarked 1500 to 2099 as a year
        }
    }

    fun year(value: Int): String {
        val rest = value % 100
        return when {
            value < 1000 || value > 2099 || value in 2000..2009 || value == 1000 -> cardinal(value.toLong()).replace(" and ", " ")
            rest == 0 -> cardinal(value / 100L) + " hundred"
            rest < 10 -> cardinal(value / 100L) + " oh " + small[rest]
            else -> cardinal(value / 100L) + " " + cardinal(rest.toLong())
        }
    }

    private fun shortYear(two: String): String = if (two[0] == '0') "oh " + small[two[1] - '0'] else cardinal(two.toLong())
    private fun plural(ten: String): String = if (ten.endsWith('y')) ten.dropLast(1) + "ies" else ten + "s"
    private fun digits(value: String): String = value.map { small[it - '0'] }.joinToString(" ")

    private fun ordinal(words: String): String {
        val cut = words.lastIndexOfAny(charArrayOf(' ', '-')) + 1
        val last = words.substring(cut)
        return words.substring(0, cut) + (ordinalEnds[last] ?: if (last.endsWith('y')) last.dropLast(1) + "ieth" else last + "th")
    }

    /** Phone and account numbers are said digit by digit. */
    private fun cardinal(value: String): String {
        val plain = value.replace(",", "")
        val long = plain.length > 7 && ',' !in value && !plain.endsWith("000")
        return if (plain.length > 15 || long || plain.length > 1 && plain[0] == '0')
            plain.chunked(3).joinToString(if (plain.length > 5) ", " else " ") { digits(it) }
        else cardinal(plain.toLong())
    }

    private fun cardinal(value: Long): String = when {
        value < 20 -> small[value.toInt()]
        value < 100 -> tens[(value / 10).toInt()] + if (value % 10 == 0L) "" else "-" + small[(value % 10).toInt()]
        value < 1000 -> small[(value / 100).toInt()] + " hundred" + if (value % 100 == 0L) "" else " and " + cardinal(value % 100)
        else -> {
            val (size, name) = listOf(1_000_000_000_000L to "trillion", 1_000_000_000L to "billion", 1_000_000L to "million", 1000L to "thousand").first { value >= it.first }
            val rest = value % size
            cardinal(value / size) + " $name" + if (rest == 0L) "" else if (rest < 100) " and " + cardinal(rest) else " " + cardinal(rest)
        }
    }
}

package com.veritas.reader.tts

import com.veritas.reader.ReadingTextCleanup
import com.veritas.reader.SpeechDates
import com.veritas.reader.SpokenText
import java.util.Locale

/** Final neural preparation, with a composed map back to the unchanged stored book. */
internal object NeuralSpeechText {
    private val invisible = Regex("[\\u00AD\\u200B\\u2060\\uFEFF\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]")
    private val whitespace = Regex("[\\s\\u00A0\\u202F]+")
    private val quotationMarks = Regex("""["“”„‟«»‹›'‘’]""")
    private val addresses = Regex("""(?i)\b(?:https?://|www\.)[^\s<>"“”]+""")
    private val elision = Regex("""(?i)(?:tis|twas|twere|em|cause|cos|til|till|round|bout|n|[0-9]{2}s?)(?![\p{L}\p{N}])""")
    private val clusteredMarks = Regex("""[.!?,;:](?:[ \t]*[.!?,;:]|[ \t]*[)\]}]+[ \t]*[.!?])+""")
    private val gapBeforeMark = Regex("""(?<=[\p{L}\p{N}%)\]}])[ \t]+(?=[.!?,;:](?![\p{L}\p{N}]))""")
    private val everything = Regex("[\\s\\S]+")
    private val punctuationOnly = Regex("""^[\s.!?,;:…—–()\[\]{}]+$""")

    private val PRESERVED_ACRONYMS = setOf(
        "NASA", "FBI", "CIA", "USA", "UK", "UN", "NATO", "EU", "HTML", "CSS", "PDF", "API",
        "URL", "SDK", "UI", "UX", "TTS", "AI", "GPS", "CPU", "RAM", "ROM", "USB", "DVD", "CD",
        "TV", "FM", "AM", "CEO", "CFO", "CTO", "HR", "PR", "VIP", "IQ", "EQ", "ID", "PIN",
        "ATM", "SOS", "RIP", "DIY", "FAQ", "ASAP", "HIV", "AIDS", "COVID", "WHO", "IMF", "BBC", "CNN"
    )

    private val COMMON_UPPERCASE_WORDS = setOf(
        "IT", "IS", "A", "AN", "THE", "IN", "ON", "AT", "TO", "FOR", "OF", "WITH", "BY", "FROM",
        "UP", "ABOUT", "INTO", "OVER", "AFTER", "BENEATH", "UNDER", "ABOVE", "AND", "BUT", "OR",
        "NOR", "SO", "YET", "IF", "WHILE", "AS", "THAT", "THIS", "THESE", "THOSE", "THEN", "THAN",
        "BE", "ARE", "WAS", "WERE", "BEEN", "BEING", "HAVE", "HAS", "HAD", "DO", "DOES", "DID",
        "WILL", "WOULD", "SHALL", "SHOULD", "CAN", "COULD", "MAY", "MIGHT", "MUST",
        "HE", "SHE", "THEY", "WE", "YOU", "ME", "HIM", "HER", "US", "THEM", "MY", "YOUR", "HIS",
        "ITS", "OUR", "THEIR", "MINE", "YOURS", "HERS", "OURS", "THEIRS", "WHO", "WHOM", "WHOSE",
        "WHICH", "WHAT", "WHERE", "WHEN", "WHY", "HOW", "ALL", "ANY", "BOTH", "EACH", "FEW",
        "MORE", "MOST", "OTHER", "SOME", "SUCH", "NO", "NOT", "ONLY", "OWN", "SAME", "TOO", "VERY",
        "JUST", "NOW", "BOY", "GIRL", "MAN", "MEN", "WOMAN", "WOMEN", "CHILD", "CHILDREN",
        "DAY", "NIGHT", "TIME", "YEAR", "GOOD", "BAD", "NEW", "OLD", "FIRST", "LAST", "LONG",
        "GREAT", "LITTLE", "OWN", "OTHER", "RIGHT", "BIG", "HIGH", "SMALL", "LARGE", "NEXT", "EARLY",
        "YOUNG", "IMPORTANT", "PUBLIC", "ABLE", "CHAPTER", "BOOK", "PAGE",
        "ONE", "TWO", "THREE", "FOUR", "FIVE", "SIX", "SEVEN", "EIGHT", "NINE", "TEN"
    )

    /** Vern voices return no audio for "* * *" or "~", which a player can only take for a failure. */
    fun isSpeakable(text: String): Boolean = text.codePoints().anyMatch(Character::isLetterOrDigit)

    fun prepare(text: String): String = prepare(SpokenText.identity(text)).text

    fun prepare(text: SpokenText): SpokenText {
        // PDF/web copies can contain soft hyphens and decomposed accents. Remove discretionary
        // breaks without separating the two halves of a word; keep real apostrophes/hyphens.
        val normalized = text.replace(invisible) { "" }.normalizeNfc()
        var sanitized = normalized.sanitize().replace(whitespace) { " " }.trim()
        sanitized = SpeechDates.expand(sanitized, ::verbalizeYear)

        sanitized = normalizeProsody(sanitized)

        // 2. Normalize all-caps words so words like "IT IS A BOY" are read as words, not spelled acronyms
        sanitized = sanitized.replace(Regex("\\b[A-Z]{1,10}\\b")) { match ->
            val word = match.value
            if (word in PRESERVED_ACRONYMS) {
                word
            } else if (word == "US" && !isAmongCapitals(sanitized.text, match.range)) {
                "U S" // the country; "CONTACT US" is the pronoun
            } else if (word in COMMON_UPPERCASE_WORDS) {
                word.lowercase(Locale.ROOT)
            } else {
                word
            }
        }

        // 3. 4-digit years (1500..2099): verbalize as paired words e.g. "1982" -> "nineteen eighty-two"
        // Avoids Kitten neural TTS mumbling the initial two digits of standalone numbers
        sanitized = sanitized.replace(Regex("(?<![\\d.])\\b(1[5-9]\\d{2}|20\\d{2})\\b(?![\\d.])")) { match ->
            val year = match.value.toIntOrNull()
            if (year != null) verbalizeYear(year) else match.value
        }

        val ready = sanitized.replace(whitespace) { " " }.trim()
        return if (isSpeakable(ready.text)) ready else ready.replace(everything) { "" }
    }

    private fun isAmongCapitals(text: String, word: IntRange): Boolean {
        val before = text.substring(0, word.first).trimEnd().takeLastWhile(Char::isLetter)
        val after = text.substring(word.last + 1).trimStart().takeWhile(Char::isLetter)
        return listOf(before, after).any { it.length > 1 && it.all(Char::isUpperCase) && it !in PRESERVED_ACRONYMS }
    }

    /** Keep grammatical pauses and emphasis; remove typography that the phonemizer can read aloud. */
    private fun normalizeProsody(input: SpokenText): SpokenText {
        fun literalRanges(text: String) = ReadingTextCleanup.codeRanges(text) + addresses.findAll(text).map { it.range }.toList()
        val source = input.text
        val sourceLiterals = literalRanges(source)
        var singleQuoteOpen = false
        var doubleQuoteOpen = false
        val prose = input.replace(quotationMarks) { match ->
            val index = match.range.first
            if (sourceLiterals.any { index in it }) return@replace match.value
            val before = source.getOrNull(index - 1)
            val after = source.getOrNull(index + 1)
            val followsWord = before?.isLetterOrDigit() == true
            val precedesWord = after?.isLetterOrDigit() == true
            val quote = match.value.single()
            if (quote in "'‘’") {
                val wordApostrophe = followsWord && precedesWord
                val startsElision = !followsWord && elision.matchAt(source, index + 1) != null
                val pluralPossessive = !singleQuoteOpen && before?.lowercaseChar() == 's' && !precedesWord
                val feet = quote == '\'' && !singleQuoteOpen && before?.isDigit() == true
                if (wordApostrophe || startsElision || pluralPossessive || feet) return@replace match.value
                singleQuoteOpen = quote == '‘' || (quote == '\'' && !singleQuoteOpen && precedesWord)
            } else {
                if (quote == '"' && !doubleQuoteOpen && before?.isDigit() == true) return@replace match.value
                doubleQuoteOpen = quote in "“„«‹" || (quote == '"' && !doubleQuoteOpen)
            }
            if (precedesWord && (followsWord || before != null && before in ".!?")) " " else ""
        }

        val proseLiterals = literalRanges(prose.text)
        val singleStops = prose.replace(clusteredMarks) { match ->
            if (proseLiterals.any { it.first <= match.range.last && match.range.first <= it.last }) {
                return@replace match.value
            }
            // A scope operator within a technical name is not a prose pause.
            if (match.value == "::" &&
                prose.text.getOrNull(match.range.first - 1)?.isLetterOrDigit() == true &&
                prose.text.getOrNull(match.range.last + 1)?.isLetterOrDigit() == true) {
                return@replace match.value
            }
            val stop = when {
                '?' in match.value -> "?"
                '!' in match.value -> "!"
                '.' in match.value -> "."
                ';' in match.value -> ";"
                ':' in match.value -> ":"
                else -> ","
            }
            match.value.filter { it in ")]}" } + stop
        }
        val stopLiterals = literalRanges(singleStops.text)
        val attachedStops = singleStops.replace(gapBeforeMark) { match ->
            if (stopLiterals.any { match.range.first in it }) match.value else ""
        }
        return attachedStops.replace(punctuationOnly) { "" }
    }

    private fun verbalizeYear(year: Int): String {
        if (year in 1500..1999) {
            val century = year / 100
            val rem = year % 100
            val centuryWord = when (century) {
                15 -> "fifteen"; 16 -> "sixteen"; 17 -> "seventeen"
                18 -> "eighteen"; 19 -> "nineteen"; else -> return year.toString()
            }
            return when {
                rem == 0 -> "$centuryWord hundred"
                rem < 10 -> "$centuryWord oh ${numberUnderTwenty(rem)}"
                rem < 20 -> "$centuryWord ${numberUnderTwenty(rem)}"
                else -> {
                    val tens = when (rem / 10) {
                        2 -> "twenty"; 3 -> "thirty"; 4 -> "forty"; 5 -> "fifty"
                        6 -> "sixty"; 7 -> "seventy"; 8 -> "eighty"; 9 -> "ninety"
                        else -> ""
                    }
                    val ones = rem % 10
                    if (ones == 0) "$centuryWord $tens" else "$centuryWord $tens-${numberUnderTwenty(ones)}"
                }
            }
        } else if (year in 2000..2009) {
            val rem = year % 100
            return if (rem == 0) "two thousand" else "two thousand ${numberUnderTwenty(rem)}"
        } else if (year in 2010..2099) {
            val rem = year % 100
            val remWord = when {
                rem < 20 -> numberUnderTwenty(rem)
                else -> {
                    val tens = when (rem / 10) {
                        1 -> "ten"; 2 -> "twenty"; 3 -> "thirty"; 4 -> "forty"; 5 -> "fifty"
                        6 -> "sixty"; 7 -> "seventy"; 8 -> "eighty"; 9 -> "ninety"
                        else -> ""
                    }
                    val ones = rem % 10
                    if (ones == 0) tens else "$tens-${numberUnderTwenty(ones)}"
                }
            }
            return "twenty $remWord"
        }
        return year.toString()
    }

    private fun numberUnderTwenty(n: Int): String = when (n) {
        1 -> "one"; 2 -> "two"; 3 -> "three"; 4 -> "four"; 5 -> "five"
        6 -> "six"; 7 -> "seven"; 8 -> "eight"; 9 -> "nine"; 10 -> "ten"
        11 -> "eleven"; 12 -> "twelve"; 13 -> "thirteen"; 14 -> "fourteen"
        15 -> "fifteen"; 16 -> "sixteen"; 17 -> "seventeen"; 18 -> "eighteen"
        19 -> "nineteen"; else -> ""
    }
}

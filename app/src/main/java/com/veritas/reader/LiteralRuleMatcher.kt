package com.veritas.reader

import java.text.Normalizer

/**
 * Finds a Text rule in book text. Books spell the same word with curly quotes, decomposed accents,
 * ligatures, soft hyphens or a line break, none of which a reader can see or type.
 */
internal class LiteralRuleMatcher(find: String, caseSensitive: Boolean) {
    private val text = LIGATURES.entries.fold(Normalizer.normalize(find.trim(), Normalizer.Form.NFC)) { value, (joined, letters) ->
        value.replace(joined, letters)
    }
    private val regex = Regex(expression(text, caseSensitive), if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE))
    private val first = text.codePointAt(0)
    private val last = text.codePointBefore(text.length)
    private val koreanStem = text.length >= 2 && script(last) == Character.UnicodeScript.HANGUL

    fun matches(source: String): Sequence<IntRange> = sequence {
        var from = 0
        while (from < source.length) {
            val match = regex.find(source, from) ?: break
            if (startsCleanly(source, match.range.first) && endsCleanly(source, match.range.last + 1)) {
                yield(match.range)
                from = match.range.last + 1
            } else from = match.range.first + Character.charCount(source.codePointAt(match.range.first))
        }
    }

    private fun startsCleanly(source: String, start: Int): Boolean {
        if (!isWord(first)) return true
        val at = source.skipInvisibleBack(start)
        if (at == 0) return true
        val before = source.codePointBefore(at)
        if (joins(first, before)) return false
        val further = source.skipInvisibleBack(at - Character.charCount(before))
        if (further == 0) return true
        val beyond = source.codePointBefore(further)
        return when {
            isInnerMark(before) -> !joins(first, beyond)
            Character.isDigit(first) && isDecimalMark(before) -> !Character.isDigit(beyond)
            else -> true
        }
    }

    private fun endsCleanly(source: String, end: Int): Boolean {
        if (!isWord(last)) return true
        val at = source.skipInvisible(end)
        if (at >= source.length) return true
        val after = source.codePointAt(at)
        // Korean particles attach to the noun: 서울 also covers 서울은.
        if (koreanStem && script(after) == Character.UnicodeScript.HANGUL) return true
        if (joins(last, after)) return false
        val next = source.skipInvisible(at + Character.charCount(after))
        if (next >= source.length) return true
        val beyond = source.codePointAt(next)
        return when {
            isInnerMark(after) -> !joins(last, beyond) || after != '_'.code && isPossessive(source, next)
            Character.isDigit(last) && isDecimalMark(after) -> !Character.isDigit(beyond)
            else -> true
        }
    }

    private fun isPossessive(source: String, at: Int): Boolean {
        if (source[at] != 's' && source[at] != 'S') return false
        val end = source.skipInvisible(at + 1)
        return end >= source.length || !isWord(source.codePointAt(end))
    }

    /** True when [other] continues the same word as the rule's own [edge] character. */
    private fun joins(edge: Int, other: Int): Boolean {
        if (!isWord(other)) return false
        if (Character.isDigit(edge)) return true
        if (isUnspaced(edge) || isUnspaced(other) && !Character.isDigit(other)) return false
        return script(other) != Character.UnicodeScript.HANGUL || script(edge) == Character.UnicodeScript.HANGUL
    }

    private fun isWord(code: Int) = Character.isLetterOrDigit(code) || when (Character.getType(code)) {
        Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt(),
        Character.LETTER_NUMBER.toInt(), Character.OTHER_NUMBER.toInt() -> true
        else -> false
    }

    private fun isInnerMark(code: Int) = code == '_'.code || code == '\''.code || code == '’'.code
    private fun isDecimalMark(code: Int) = code == '.'.code || code == ','.code
    private fun script(code: Int) = Character.UnicodeScript.of(code)
    private fun isUnspaced(code: Int) = script(code) in UNSPACED

    private fun String.skipInvisible(index: Int): Int {
        var at = index
        while (at < length && this[at] in INVISIBLE) at++
        return at
    }

    private fun String.skipInvisibleBack(index: Int): Int {
        var at = index
        while (at > 0 && this[at - 1] in INVISIBLE) at--
        return at
    }

    private companion object {
        const val INVISIBLE = "\u00AD\u200B\u2060\uFEFF"
        const val HIDDEN = "[\\u00AD\\u200B\\u2060\\uFEFF]*"
        // One line break may sit inside a phrase; a blank line ends it.
        const val GAP = "(?:[\\p{Zs}\\t]+(?:\\r?\\n[\\p{Zs}\\t]*)?|\\r?\\n[\\p{Zs}\\t]*)"
        val LIGATURES = linkedMapOf("ﬃ" to "ffi", "ﬄ" to "ffl", "ﬀ" to "ff", "ﬁ" to "fi", "ﬂ" to "fl")
        val UNSPACED = setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.BOPOMOFO, Character.UnicodeScript.THAI, Character.UnicodeScript.LAO,
            Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR, Character.UnicodeScript.TIBETAN)

        fun expression(text: String, caseSensitive: Boolean): String {
            val parts = mutableListOf<String>()
            var at = 0
            while (at < text.length) {
                val code = text.codePointAt(at)
                if (isSpace(code)) {
                    while (at < text.length && isSpace(text.codePointAt(at))) at++
                    parts += GAP
                    continue
                }
                val joined = LIGATURES.entries.firstOrNull { text.startsWith(it.value, at, ignoreCase = !caseSensitive) }
                if (joined != null) {
                    val letters = text.substring(at, at + joined.value.length)
                    parts += ligature(letters, joined)
                    at += letters.length
                    continue
                }
                parts += character(code)
                at += Character.charCount(code)
            }
            return parts.joinToString(HIDDEN)
        }

        private fun isSpace(code: Int) = code == '\t'.code || code == '\n'.code || code == '\r'.code ||
            Character.getType(code) == Character.SPACE_SEPARATOR.toInt()

        private fun ligature(letters: String, joined: Map.Entry<String, String>): String {
            val separate = letters.map { exact(it.code) }.joinToString(HIDDEN)
            // ffi can also be typeset as f + fi or ff + i.
            val partial = if (letters.length == 3) {
                val tail = LIGATURES.entries.first { it.value == joined.value.drop(1) }.key
                "|${exact(letters[0].code)}$HIDDEN${exact(tail[0].code)}|${exact('ﬀ'.code)}$HIDDEN${exact(letters[2].code)}"
            } else ""
            return "(?:$separate|${exact(joined.key[0].code)}$partial)"
        }

        private fun character(code: Int): String = when (code) {
            '\''.code, '’'.code, '‘'.code, 'ʼ'.code -> "['’‘ʼ]"
            '"'.code, '“'.code, '”'.code -> "[\"“”]"
            '-'.code, '‐'.code, '‑'.code -> "[\\-‐‑]"
            else -> {
                val composed = String(Character.toChars(code))
                val decomposed = Normalizer.normalize(composed, Normalizer.Form.NFD)
                if (decomposed == composed) exact(code)
                else "(?:${exact(code)}|${decomposed.codePoints().toArray().joinToString("") { exact(it) }})"
            }
        }

        private fun exact(code: Int) = "\\x{${code.toString(16)}}"
    }
}

package com.veritas.reader

import java.nio.charset.Charset

/** Turns codes such as &#8217; and &eacute; back into the letters they stand for. A name it does not know stays as written. */
internal object HtmlEntities {
    private val code = Regex("&(#[xX][0-9a-fA-F]+|#[0-9]+|[a-zA-Z][a-zA-Z0-9]*);")

    /** The names of U+00A0 to U+00FF, in order. */
    private const val LATIN = "nbsp iexcl cent pound curren yen brvbar sect uml copy ordf laquo not shy reg macr deg plusmn sup2 sup3 acute micro para middot " +
        "cedil sup1 ordm raquo frac14 frac12 frac34 iquest Agrave Aacute Acirc Atilde Auml Aring AElig Ccedil Egrave Eacute Ecirc Euml Igrave Iacute Icirc Iuml " +
        "ETH Ntilde Ograve Oacute Ocirc Otilde Ouml times Oslash Ugrave Uacute Ucirc Uuml Yacute THORN szlig agrave aacute acirc atilde auml aring aelig ccedil " +
        "egrave eacute ecirc euml igrave iacute icirc iuml eth ntilde ograve oacute ocirc otilde ouml divide oslash ugrave uacute ucirc uuml yacute thorn yuml"
    private val named = LATIN.split(' ').withIndex().associate { (index, name) -> name to (0xA0 + index).toChar().toString() } + mapOf(
        "nbsp" to " ", "shy" to "", "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'",
        "ndash" to "–", "mdash" to "—", "lsquo" to "‘", "rsquo" to "’", "sbquo" to "‚", "ldquo" to "“", "rdquo" to "”", "bdquo" to "„",
        "lsaquo" to "‹", "rsaquo" to "›", "hellip" to "…", "bull" to "•", "prime" to "′", "Prime" to "″", "euro" to "€", "trade" to "™",
        "ensp" to " ", "emsp" to " ", "thinsp" to " ", "zwnj" to "", "zwj" to "", "OElig" to "Œ", "oelig" to "œ", "Scaron" to "Š", "scaron" to "š",
        "larr" to "←", "uarr" to "↑", "rarr" to "→", "darr" to "↓", "minus" to "−", "le" to "≤", "ge" to "≥", "ne" to "≠")

    fun decode(text: String): String = code.replace(text) { match ->
        val entity = match.groupValues[1]
        if (entity[0] != '#') return@replace named[entity] ?: match.value
        val point = if (entity[1] in "xX") entity.drop(2).toIntOrNull(16) else entity.drop(1).toIntOrNull()
        when {
            point == null || point == 0 || !Character.isValidCodePoint(point) || point in 0xD800..0xDFFF -> match.value
            point == 0xA0 -> " "
            // Pages written on old Windows machines number their quotes this way, and browsers read them so.
            point in 0x80..0x9F -> String(byteArrayOf(point.toByte()), Charset.forName("windows-1252"))
            else -> String(Character.toChars(point))
        }
    }
}

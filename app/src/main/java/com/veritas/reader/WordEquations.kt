package com.veritas.reader

import org.w3c.dom.Element

/** Word's equations as one line of text. What a line cannot show becomes "[equation]". */
internal object WordEquations {
    private const val MAX_CHARS = 80
    const val PLACEHOLDER = "[equation]"

    fun text(math: Element): String =
        write(math)?.let(MathText::beautify)?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.length <= MAX_CHARS } ?: PLACEHOLDER

    /** Null when some part has no place on a line, such as a matrix or a sum with limits. */
    private fun write(element: Element): String? = when (element.local) {
        "oMath", "oMathPara", "e", "num", "den", "sup", "sub", "deg", "fName", "box", "ins" -> all(element)
        "r" -> element.children().filter { it.local == "t" }.joinToString("") { it.textContent.orEmpty() }
        "f" -> if (element.child("fPr")?.child("type")?.attribute("m:val") == "noBar") null
            else part(element, "num") { top -> part(element, "den") { bottom -> "($top)/($bottom)" } }
        "sSup" -> part(element, "e") { base -> part(element, "sup") { base + script(it, "^") } }
        "sSub" -> part(element, "e") { base -> part(element, "sub") { base + script(it, "_") } }
        "sSubSup" -> part(element, "e") { base -> part(element, "sub") { sub -> part(element, "sup") { base + script(sub, "_") + script(it, "^") } } }
        "rad" -> part(element, "e") { inside ->
            val degree = element.child("deg")?.let(::write).orEmpty()
            if (degree.isBlank()) "√($inside)" else MathText.raised(degree)?.let { "$it√($inside)" }
        }
        "func" -> part(element, "fName") { name -> part(element, "e") { "$name $it" } }
        "d" -> {
            val properties = element.child("dPr")
            fun sign(tag: String, usual: String) = properties?.child(tag)?.attribute("m:val") ?: usual
            val parts = element.children().filter { it.local == "e" }.map(::write)
            if (parts.any { it == null }) null else parts.joinToString(sign("sepChr", "|"), sign("begChr", "("), sign("endChr", ")"))
        }
        "bookmarkStart", "bookmarkEnd", "proofErr", "del" -> ""
        else -> if (element.local.endsWith("Pr")) "" else null
    }

    private fun all(element: Element): String? =
        element.children().map(::write).let { parts -> if (parts.any { it == null }) null else parts.joinToString("") }

    private inline fun part(element: Element, tag: String, use: (String) -> String?): String? =
        element.child(tag)?.let(::write)?.let(use)

    private fun script(text: String, sign: String): String {
        val value = text.trim().replace('−', '-')
        if (value.isEmpty()) return ""
        return (if (sign == "^") MathText.raised(value) else MathText.lowered(value)) ?: if (value.length == 1) sign + value else "$sign{$value}"
    }
}

package com.veritas.reader

import org.w3c.dom.Element

/** The numbers and letters Word puts before list items and headings. It counts as it is asked, so ask in reading order. */
internal class WordNumbering(numberingXml: String) {
    private class Level(val start: Int, val format: String, val text: String, val style: String, val legal: Boolean)
    private class Numbering(val counter: String, val levels: Map<Int, Level>)

    private val counts = mutableMapOf<String, IntArray>()
    private val numberings: Map<String, Numbering>

    init {
        val root = readXml(numberingXml)?.children().orEmpty()
        val abstracts = root.filter { it.local == "abstractNum" }
        val levels = abstracts.associate { it.attribute("w:abstractNumId") to levels(it) }
        val byStyle = abstracts.mapNotNull { list -> list.child("styleLink")?.let { it.attribute("w:val") to list.attribute("w:abstractNumId") } }.toMap()
        val links = abstracts.mapNotNull { list -> list.child("numStyleLink")?.let { list.attribute("w:abstractNumId") to it.attribute("w:val") } }.toMap()
        numberings = root.filter { it.local == "num" }.associate { num ->
            val id = num.attribute("w:numId")
            val named = num.child("abstractNumId")?.attribute("w:val").orEmpty()
            val list = links[named]?.let { byStyle[it] } ?: named
            val overrides = num.children().filter { it.local == "lvlOverride" }
            val changed = overrides.mapNotNull { change ->
                val number = change.attribute("w:ilvl").toIntOrNull() ?: return@mapNotNull null
                val base = change.child("lvl")?.let(::level) ?: levels[list]?.get(number) ?: return@mapNotNull null
                val start = change.child("startOverride")?.attribute("w:val")?.toIntOrNull() ?: base.start
                number to Level(start, base.format, base.text, base.style, base.legal)
            }
            // Lists made from the same definition go on counting together, unless one of them says where it starts.
            id to Numbering(if (overrides.isEmpty()) "list $list" else "own $id", levels[list].orEmpty() + changed)
        }
    }

    private fun levels(list: Element): Map<Int, Level> = list.children().filter { it.local == "lvl" }
        .associate { (it.attribute("w:ilvl").toIntOrNull() ?: 0) to level(it) }

    private fun level(element: Element) = Level(
        start = element.child("start")?.attribute("w:val")?.toIntOrNull() ?: 1,
        format = element.child("numFmt")?.attribute("w:val") ?: "decimal",
        text = element.child("lvlText")?.attribute("w:val").orEmpty(),
        style = element.child("pStyle")?.attribute("w:val").orEmpty(),
        legal = element.child("isLgl") != null
    )

    /** The level a paragraph style is tied to in this list. */
    fun levelOf(numId: String, styleId: String): Int? = numberings[numId]?.levels?.entries?.firstOrNull { it.value.style == styleId }?.key

    fun next(numId: String, level: Int): String {
        val numbering = numberings[numId] ?: return "•"
        val here = numbering.levels[level] ?: return "•"
        if (here.format == "bullet") return ListMarkers.clean(here.text)
        val count = counts.getOrPut(numbering.counter) { IntArray(10) { UNUSED } }
        if (level !in count.indices) return "•"
        fun start(index: Int) = numbering.levels[index]?.start ?: 1
        count[level] = if (count[level] == UNUSED) start(level) else count[level] + 1
        for (above in 0 until level) if (count[above] == UNUSED) count[above] = start(above)
        for (below in level + 1..count.lastIndex) count[below] = UNUSED
        val shown = Regex("%([1-9])").replace(here.text) { match ->
            val index = match.groupValues[1].toInt() - 1
            val format = numbering.levels[index]?.format ?: "decimal"
            if (count[index] == UNUSED) "" else number(count[index], if (here.legal) "decimal" else format)
        }.trim()
        return shown.ifEmpty { "•" }
    }

    companion object {
        private const val UNUSED = Int.MIN_VALUE

        fun number(value: Int, format: String): String = when (format) {
            "lowerLetter" -> letters(value)
            "upperLetter" -> letters(value).uppercase()
            "lowerRoman" -> roman(value).lowercase()
            "upperRoman" -> roman(value)
            "decimalZero" -> value.toString().padStart(2, '0')
            "none" -> ""
            else -> value.toString()
        }

        private fun letters(value: Int): String =
            if (value !in 1..780) value.toString() else ('a' + (value - 1) % 26).toString().repeat((value - 1) / 26 + 1)

        private fun roman(value: Int): String {
            if (value !in 1..3999) return value.toString()
            var left = value
            return buildString {
                for ((amount, letters) in listOf(1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC",
                    50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I")) while (left >= amount) { append(letters); left -= amount }
            }
        }
    }
}

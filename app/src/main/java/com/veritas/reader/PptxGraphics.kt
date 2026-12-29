package com.veritas.reader

import org.w3c.dom.Element

/** The words of SmartArt, and the values a chart was drawn from. */
internal object PptxGraphics {
    private const val MAX_ROWS = 60

    fun smartArt(dataXml: String): List<DocBlock> {
        val root = readXml(dataXml) ?: return emptyList()
        val points = root.child("ptLst")?.children().orEmpty().filter { it.local == "pt" }.associateBy { it.getAttribute("modelId") }
        fun type(id: String) = points[id]?.getAttribute("type").orEmpty().ifEmpty { "node" }
        val links = root.child("cxnLst")?.children().orEmpty().filter { it.local == "cxn" && it.getAttribute("type").ifEmpty { "parOf" } == "parOf" }
        val children = links.groupBy { it.getAttribute("srcId") }
            .mapValues { (_, all) -> all.sortedBy { it.getAttribute("srcOrd").toIntOrNull() ?: 0 }.map { it.getAttribute("destId") } }
        val seen = mutableSetOf<String>()
        val output = mutableListOf<DocBlock>()
        fun add(id: String, level: Int) {
            if (type(id) !in setOf("node", "asst") || !seen.add(id)) return
            val words = points[id]?.child("t")?.children().orEmpty().filter { it.local == "p" }
                .joinToString(" ") { paragraph -> paragraph.all("t").joinToString("") { it.textContent.orEmpty() } }.trim()
            if (words.isNotEmpty()) output += DocBlock.ListItem(level.coerceAtMost(1), if (level == 0) "•" else "◦", words)
            children[id].orEmpty().forEach { add(it, if (words.isEmpty()) level else level + 1) }
        }
        points.keys.filter { type(it) == "doc" }.forEach { document -> children[document].orEmpty().forEach { add(it, 0) } }
        // Points that no link reaches still hold words.
        points.keys.forEach { add(it, 0) }
        return output
    }

    fun chart(chartXml: String): List<DocBlock> {
        val chart = readXml(chartXml)?.first("chart") ?: return emptyList()
        fun words(element: Element?) = element?.all("t")?.joinToString("") { it.textContent.orEmpty() }?.trim().orEmpty()
        val title = words(chart.child("title"))
        val plot = chart.child("plotArea") ?: return listOfNotNull(title.takeIf { it.isNotEmpty() }?.let { DocBlock.Paragraph(it) })
        val series = plot.children().flatMap { kind -> kind.children().filter { it.local == "ser" } }
        fun values(element: Element?): Map<Int, String> {
            val dates = element?.first("formatCode")?.textContent.orEmpty().let { format -> 'y' in format.lowercase() }
            return element?.all("pt").orEmpty().associate { point ->
                (point.getAttribute("idx").toIntOrNull() ?: 0) to shown(point.child("v")?.textContent.orEmpty(), dates)
            }
        }
        val columns = series.mapIndexed { index, one ->
            val name = values(one.child("tx"))[0] ?: one.child("tx")?.first("v")?.textContent.orEmpty()
            Triple(name.ifEmpty { if (series.size > 1) "${index + 1}" else "" }, values(one.child("cat") ?: one.child("xVal")), values(one.child("val") ?: one.child("yVal")))
        }.filter { it.third.isNotEmpty() }
        val rows = columns.flatMap { it.second.keys + it.third.keys }.distinct().sorted()
        if (columns.isEmpty() || rows.isEmpty()) return listOfNotNull(title.takeIf { it.isNotEmpty() }?.let { DocBlock.Paragraph(it) })
        val axis = words((plot.children().firstOrNull { it.local == "catAx" || it.local == "dateAx" } ?: plot.child("valAx"))?.child("title"))
        val table = listOf(listOf(axis) + columns.map { it.first }) + rows.take(MAX_ROWS).map { row ->
            listOf(columns.firstNotNullOfOrNull { it.second[row] }.orEmpty()) + columns.map { it.third[row].orEmpty() }
        }
        return listOfNotNull(title.takeIf { it.isNotEmpty() }?.let { DocBlock.Paragraph(it) }, DocBlock.Table(table))
    }

    /** Saved values carry every digit the sheet worked with: 0.30000000000000004. */
    private fun shown(value: String, isDate: Boolean): String {
        val number = value.toDoubleOrNull() ?: return value.trim()
        if (isDate && number in 1.0..80_000.0) return java.time.LocalDate.of(1899, 12, 30).plusDays(number.toLong()).toString()
        return java.math.BigDecimal(value.trim()).setScale(4, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }
}

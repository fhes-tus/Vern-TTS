package com.veritas.reader

/** One drawn path, in points from the page's top left. [ruled]: it has only level and upright lines, as tables do. */
internal data class InkBox(val left: Float, val top: Float, val right: Float, val bottom: Float, val ruled: Boolean)

/** Finds the charts and drawings of a PDF page that are drawn with lines and so are no pictures in the file. */
internal object PdfDrawnFigures {
    private const val NEAR = 12f
    private const val LEAST_PATHS = 20

    fun find(ink: List<InkBox>, words: List<PdfLineBox>, pageWidth: Float, pageHeight: Float): List<PdfLineBox> {
        val page = pageWidth * pageHeight
        // The page's own frame or ground would join everything that stands on it.
        val drawn = ink.filter { (it.right - it.left) * (it.bottom - it.top) < page * .8f }
        if (drawn.count { !it.ruled } < 2) return emptyList()
        return groups(drawn, pageWidth, pageHeight).mapNotNull { group ->
            if (group.size < LEAST_PATHS || group.count { !it.ruled } < 2) return@mapNotNull null
            var left = group.minOf { it.left }.coerceAtLeast(0f); var top = group.minOf { it.top }.coerceAtLeast(0f)
            var right = group.maxOf { it.right }.coerceAtMost(pageWidth); var bottom = group.maxOf { it.bottom }.coerceAtMost(pageHeight)
            val area = (right - left) * (bottom - top)
            if (area < page * .03f || area > page * .8f) return@mapNotNull null
            // A line as wide as the text is text; the short ones are the figure's own labels.
            val lines = words.filter { it.right > left && it.left < right && it.bottom > top && it.top < bottom }
            val covered = lines.filter { it.right - it.left > (right - left) * .5f }
                .sumOf { ((minOf(it.right, right) - maxOf(it.left, left)) * (it.bottom - it.top) * 1.3f).toDouble() }
            if (covered > area / 3f) return@mapNotNull null
            for (label in words) if (label.right - label.left < (right - left) * .7f && label.right > left - 6f && label.left < right + 6f && label.bottom > top - 6f && label.top < bottom + 6f) {
                left = minOf(left, label.left); top = minOf(top, label.top); right = maxOf(right, label.right); bottom = maxOf(bottom, label.bottom)
            }
            PdfLineBox(left, top, right, bottom)
        }.sortedBy { it.top }
    }

    /** Paths closer than [NEAR] belong together. They meet in the squares of a grid, so many paths cost no more than few. */
    private fun groups(ink: List<InkBox>, pageWidth: Float, pageHeight: Float): List<List<InkBox>> {
        val columns = (pageWidth / NEAR).toInt() + 1; val rows = (pageHeight / NEAR).toInt() + 1
        val parent = IntArray(columns * rows) { it }
        fun root(at: Int): Int { var node = at; while (parent[node] != node) { parent[node] = parent[parent[node]]; node = parent[node] }; return node }
        val used = BooleanArray(parent.size)
        fun column(x: Float) = (x / NEAR).toInt().coerceIn(0, columns - 1)
        fun row(y: Float) = (y / NEAR).toInt().coerceIn(0, rows - 1)
        val home = IntArray(ink.size) { index ->
            val box = ink[index]
            val first = row(box.top) * columns + column(box.left)
            for (y in row(box.top)..row(box.bottom)) for (x in column(box.left)..column(box.right)) {
                val cell = y * columns + x
                used[cell] = true
                parent[root(cell)] = root(first)
            }
            first
        }
        for (y in 0 until rows) for (x in 0 until columns) if (used[y * columns + x]) {
            val cell = y * columns + x
            if (x + 1 < columns && used[cell + 1]) parent[root(cell + 1)] = root(cell)
            if (y + 1 < rows) for (step in -1..1) if (x + step in 0 until columns && used[cell + columns + step]) parent[root(cell + columns + step)] = root(cell)
        }
        return ink.indices.groupBy { root(home[it]) }.values.map { group -> group.map(ink::get) }
    }
}

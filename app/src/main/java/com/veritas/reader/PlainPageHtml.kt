package com.veritas.reader

/** Pages for files that have no look of their own: plain text and tables of values. */
internal object PlainPageHtml {
    const val TEXT_LIMIT = 2 * 1024 * 1024
    const val ROW_LIMIT = 5_000

    fun text(source: String): String {
        val lines = source.replace("\r\n", "\n").replace('\r', '\n')
        val body = if (!PlainTextLayout.isWrapped(lines)) "<pre>${escaped(lines.trimEnd())}</pre>"
            else lines.split(Regex("\n[ \t]*\n+")).map { it.lines().joinToString(" ") { line -> line.trim() }.trim() }.filter { it.isNotEmpty() }.joinToString("") { "<p>${escaped(it)}</p>" }
        return page(body)
    }

    fun table(rows: List<List<String>>): String {
        val width = rows.maxOfOrNull { it.size } ?: 0
        fun row(cells: List<String>, tag: String) = List(width) { "<$tag>${escaped(cells.getOrElse(it) { "" })}</$tag>" }.joinToString("", "<tr>", "</tr>")
        return page("<table><thead>${rows.take(1).joinToString("") { row(it, "th") }}</thead><tbody>${rows.drop(1).joinToString("") { row(it, "td") }}</tbody></table>")
    }

    private fun page(body: String) = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width"><style>""" +
        "@font-face{font-family:VernPageFont;src:url(page-font)}body{margin:0;font-family:VernPageFont,serif;line-height:1.5}pre{margin:0;font:inherit;white-space:pre-wrap;overflow-wrap:break-word}p{margin:0 0 .8em}" +
        "table{border-collapse:collapse}th,td{border:1px solid #8886;padding:.3em .6em;text-align:start;vertical-align:top}" +
        "th{position:sticky;top:0;background:#fff}</style></head><body dir=\"auto\">$body</body></html>"

    private fun escaped(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}

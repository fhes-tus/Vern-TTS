package com.veritas.reader

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/** What is left of a slide once its animations have played. */
internal object SlideFinalState {
    /** The ids of the shapes that have left the slide at the end of its animations. */
    fun hiddenAtTheEnd(slideXml: String): Set<String> {
        if ("presetClass=\"exit\"" !in slideXml) return emptySet()
        val last = mutableMapOf<String, String>()
        for (effect in read(slideXml).getElementsByTag("p:cTn")) {
            val kind = effect.attr("presetClass").takeIf { it == "exit" || it == "entr" } ?: continue
            // Effects that wait for a tap on another shape may never play.
            if (effect.parents().any { it.attr("nodeType") == "interactiveSeq" }) continue
            targets(effect).filter { it.childrenSize() == 0 }.forEach { last[it.attr("spid")] = kind }
        }
        return last.filterValues { it == "exit" }.keys
    }

    /** The slide without these shapes and their animations; everything else stays letter for letter. */
    fun without(slideXml: String, shapeIds: Set<String>): String {
        if (shapeIds.isEmpty()) return slideXml
        val slide = read(slideXml)
        val shapes = slide.getElementsByTag("p:cNvPr").filter { it.attr("id") in shapeIds }.mapNotNull { it.parent()?.parent() }.filter { it.tagName() != "p:spTree" }
        val effects = slide.getElementsByTag("p:cTn").filter { it.hasAttr("presetClass") && targets(it).let { found -> found.isNotEmpty() && found.all { target -> target.attr("spid") in shapeIds } } }
            .mapNotNull { it.parent() }
        val builds = slide.getElementsByTag("p:bldLst").flatMap { it.children() }.filter { it.attr("spid") in shapeIds }
        val cut = (shapes + effects + builds).map { it.sourceRange().startPos()..maxOf(it.sourceRange().endPos(), it.endSourceRange().endPos()) }.sortedBy { it.first }
        var at = 0
        return buildString {
            for (range in cut) {
                if (range.first >= at) append(slideXml, at, range.first)
                at = maxOf(at, range.last)
            }
            append(slideXml, at, slideXml.length)
        }
    }

    private fun targets(effect: Element) = effect.getElementsByTag("p:spTgt")
    private fun read(xml: String) = Jsoup.parse(xml, "", Parser.xmlParser().setTrackPosition(true))
}

/** The pages of the view and the slides of the file, which are numbered from 1: slides that build up one slide share a page. */
internal class SlideSteps(private val runs: List<IntRange>) {
    val pageCount: Int get() = runs.size
    fun pageOfSlide(slide: Int): Int = runs.indexOfFirst { slide in it }.takeIf { it >= 0 } ?: runs.indexOfLast { it.last < slide }.coerceAtLeast(0)
    fun slides(page: Int): IntRange = runs[page.coerceIn(runs.indices)]
}

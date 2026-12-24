package com.veritas.reader

import kotlin.math.abs

/** One thing on a slide: a paragraph or a picture, and the box it stands in. */
internal data class SlidePart(val box: SlideBox, val content: String)

/** Animated slides are often saved as several slides, each with a little more on it than the one before. */
internal object SlideBuildUps {
    private const val SAME_PLACE = .01f

    /** Runs of slides that are one slide building up. Every slide is in exactly one run; most runs hold one. */
    fun runs(slides: List<List<SlidePart>>): List<IntRange> {
        val runs = mutableListOf<IntRange>()
        for (index in slides.indices) {
            val last = runs.lastOrNull()
            if (last != null && growsInto(slides[index - 1], slides[index])) runs[runs.lastIndex] = last.first..index else runs.add(index..index)
        }
        return runs
    }

    private fun growsInto(before: List<SlidePart>, after: List<SlidePart>): Boolean {
        if (before.isEmpty() || after.size <= before.size) return false
        val left = after.toMutableList()
        for (part in before) {
            val same = left.indexOfFirst { it.content == part.content && samePlace(it.box, part.box) }
            if (same < 0) return false
            left.removeAt(same)
        }
        return true
    }

    private fun samePlace(a: SlideBox, b: SlideBox) = abs(a.left - b.left) <= SAME_PLACE && abs(a.top - b.top) <= SAME_PLACE &&
        abs(a.right - b.right) <= SAME_PLACE && abs(a.bottom - b.bottom) <= SAME_PLACE
}

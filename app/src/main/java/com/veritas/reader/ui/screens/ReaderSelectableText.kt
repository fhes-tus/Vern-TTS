package com.veritas.reader.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.widget.TextView
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollableState

internal object SelectionEdge {
    /**
     * Pixels to scroll (negative is up) when the end being moved is on a line within 1.5 lines of the top or 2.5 of the bottom,
     * where the handle hangs below its line; 0 otherwise.
     */
    fun scrollBy(lineTop: Float, lineBottom: Float, viewTop: Float, viewBottom: Float): Float {
        val line = lineBottom - lineTop
        return when {
            line <= 0f || viewBottom - viewTop < line * 6 -> 0f
            lineBottom > viewBottom - line * 2.5f -> line * 3
            lineTop < viewTop + line * 1.5f -> -line * 3
            else -> 0f
        }
    }

    /**
     * Pixels that bring what comes after a page (or before it) into view once an end of the selection stands at its last
     * (first) line: Android's handle stops there, in the middle of the screen, however far the finger goes on.
     */
    fun scrollPast(lineTop: Float, lineBottom: Float, viewTop: Float, viewBottom: Float, onwards: Boolean): Float {
        val third = (viewBottom - viewTop) / 3
        return if (onwards) (lineBottom - viewTop - third).coerceAtLeast(0f) else (lineTop - viewBottom + third).coerceAtMost(0f)
    }

    /**
     * A page is drawn in pieces: a table, a picture and a very long text each start a new one, and Android's handles stop where
     * a piece does. The selected sentences when one end has reached such a place and the book goes on past it; null otherwise.
     */
    fun furtherFrom(start: Int, end: Int, length: Int, sentences: List<com.veritas.reader.ReaderPartSentenceRange>, bookSentences: Int): IntRange? {
        val from = minOf(start, end)
        val to = maxOf(start, end)
        if (from == to || sentences.isEmpty()) return null
        val before = from <= sentences.first().start && sentences.first().sentenceIndex > 0
        val after = to >= minOf(sentences.last().endExclusive, length) && sentences.last().sentenceIndex < bookSentences - 1
        if (!before && !after) return null
        val touched = sentences.filter { it.start < to && it.endExclusive > from }.ifEmpty { return null }
        return touched.first().sentenceIndex..touched.last().sentenceIndex
    }
}

/** Scrolls along with a selection. Android also asks for a small scroll that just uncovers the line; without the priority it stops this one. */
internal suspend fun ScrollableState.followSelection(step: Float) = scroll(MutatePriority.UserInput) {
    var done = 0f
    animate(0f, step, animationSpec = tween(150)) { value, _ -> done += scrollBy(value - done) }
}

/** The page's text, telling the page when one end of a selection is dragged, so the page can scroll along. */
@SuppressLint("AppCompatCustomView", "ViewConstructor")
internal class ReaderSelectableText(context: Context) : TextView(context) {
    var onSelectionMoved: ((movedOffset: Int) -> Unit)? = null
    var onSelectionSpan: ((start: Int, end: Int) -> Unit)? = null
    private var lastStart = 0
    private var lastEnd = 0

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        // Only a selection that was already open and moved one end is a drag; a new one, or Select all, is not.
        // Android takes the two ends of a closing selection away one by one: -1 is an end already gone.
        if (lastStart != lastEnd && selStart != selEnd && selStart >= 0 && selEnd >= 0) {
            if (selStart == lastStart && selEnd != lastEnd) onSelectionMoved?.invoke(selEnd)
            else if (selEnd == lastEnd && selStart != lastStart) onSelectionMoved?.invoke(selStart)
        }
        // Called once while the view is being built, before its fields exist.
        if (selStart != lastStart || selEnd != lastEnd) onSelectionSpan?.invoke(selStart, selEnd)
        lastStart = selStart
        lastEnd = selEnd
    }
}

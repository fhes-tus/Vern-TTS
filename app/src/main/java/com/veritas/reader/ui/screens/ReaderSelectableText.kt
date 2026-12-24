package com.veritas.reader.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.widget.TextView

internal object SelectionEdge {
    /** Pixels to scroll (negative is up) when the end being moved is on a line within 1.5 lines of an edge; 0 otherwise. */
    fun scrollBy(lineTop: Float, lineBottom: Float, viewTop: Float, viewBottom: Float): Float {
        val line = lineBottom - lineTop
        return when {
            line <= 0f || viewBottom - viewTop < line * 6 -> 0f
            lineBottom > viewBottom - line * 1.5f -> line * 3
            lineTop < viewTop + line * 1.5f -> -line * 3
            else -> 0f
        }
    }
}

/** The page's text, telling the page when one end of a selection is dragged, so the page can scroll along. */
@SuppressLint("AppCompatCustomView", "ViewConstructor")
internal class ReaderSelectableText(context: Context) : TextView(context) {
    var onSelectionMoved: ((movedOffset: Int) -> Unit)? = null
    private var lastStart = 0
    private var lastEnd = 0

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        // Only a selection that was already open and moved one end is a drag; a new one, or Select all, is not.
        if (lastStart != lastEnd && selStart != selEnd) {
            if (selStart == lastStart && selEnd != lastEnd) onSelectionMoved?.invoke(selEnd)
            else if (selEnd == lastEnd && selStart != lastStart) onSelectionMoved?.invoke(selStart)
        }
        lastStart = selStart
        lastEnd = selEnd
    }
}

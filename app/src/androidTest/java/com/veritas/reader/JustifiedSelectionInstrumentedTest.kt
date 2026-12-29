package com.veritas.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.text.Layout
import android.text.Spannable
import android.text.SpannableString
import android.text.style.BackgroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.veritas.reader.ui.screens.ReaderSelectableText
import com.veritas.reader.ui.screens.SafeSpannableString
import com.veritas.reader.ui.screens.hideMarkup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** A word must be touched, and its handles must stand, where it is drawn, on a justified page. */
class JustifiedSelectionInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val words = "The **committee** of ten had long since agreed that extraordinarily complicated arrangements were not worth " +
        "the\u00A0trouble, and\u00A0so the representatives went home through the uncharacteristically quiet streets of the old town, " +
        "talking of nothing in particular until the lamps were lit and the bridge came into view.\n\nA short last paragraph."

    private fun TextView.show(marked: IntRange) {
        val spannable = SpannableString(words)
        spannable.hideMarkup(4, 6)
        spannable.hideMarkup(15, 17)
        spannable.setSpan(RelativeSizeSpan(1.4f), 40, 47, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        spannable.setSpan(BackgroundColorSpan(Color.RED), marked.first, marked.last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        layoutParams = ViewGroup.LayoutParams(700, ViewGroup.LayoutParams.WRAP_CONTENT)
        setSpannableFactory(object : Spannable.Factory() {
            override fun newSpannable(source: CharSequence): Spannable = source as? SafeSpannableString ?: SafeSpannableString(source)
        })
        setTextIsSelectable(true)
        textSize = 20f
        setTextColor(Color.TRANSPARENT)
        text = SafeSpannableString(spannable)
        measure(View.MeasureSpec.makeMeasureSpec(700, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        layout(0, 0, measuredWidth, measuredHeight)
    }

    /** The left and right pixel of the red behind the marked word. */
    private fun TextView.drawnAt(line: Int): Pair<Int, Int> {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap))
        val y = layout.getLineBaseline(line) - 4
        val red = (0 until width).filter { Color.red(bitmap.getPixel(it, y)) > 128 }
        return red.first() to red.last() + 1
    }

    private fun worstError(view: TextView): Float {
        var worst = 0f
        Regex("[A-Za-z]+").findAll(words).forEach { word ->
            view.show(word.range)
            val line = view.layout.getLineForOffset(word.range.first)
            if (view.layout.getLineForOffset(word.range.last) != line) return@forEach
            val (left, right) = view.drawnAt(line)
            worst = maxOf(worst, abs(view.layout.getPrimaryHorizontal(word.range.first) - left))
            if (view is ReaderSelectableText) {
                val y = (view.layout.getLineTop(line) + view.layout.getLineBottom(line)) / 2f
                val touched = view.getOffsetForPosition((left + right) / 2f, y)
                assertTrue("touching ${word.value} found $touched", touched in word.range.first..word.range.last + 1)
            }
        }
        return worst
    }

    @Test fun wordsAreTouchedWhereTheyAreDrawn() = instrumentation.runOnMainSync {
        val android = TextView(instrumentation.targetContext).apply { justificationMode = Layout.JUSTIFICATION_MODE_INTER_WORD }
        val ours = ReaderSelectableText(instrumentation.targetContext)
        Log.i("JustifiedSelection", "Android's own justification is off by up to ${worstError(android)} px")
        val worst = worstError(ours)
        Log.i("JustifiedSelection", "The page's text is off by up to $worst px")
        assertTrue("off by $worst px", worst <= 2f)
    }

    @Test fun linesFillTheWidthAndTheLastOneDoesNot() = instrumentation.runOnMainSync {
        val view = ReaderSelectableText(instrumentation.targetContext).apply { show(0..2) }
        val lines = view.layout
        assertTrue(lines.lineCount > 5)
        for (line in 0 until lines.lineCount) {
            val end = lines.getLineEnd(line)
            if (end < words.length && words[end - 1] != '\n') assertEquals("line $line: ${words.substring(lines.getLineStart(line), end)}", view.width.toFloat(), lines.getLineMax(line), 1.5f)
            else assertTrue("line $line", lines.getLineMax(line) < view.width)
        }
    }
}

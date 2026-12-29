package com.veritas.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.veritas.reader.ui.screens.silkTones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SilkTonesTest {
    /** White words lie on the moving background, whatever the cover looks like. */
    @Test fun everyCoverGivesFourColoursDarkEnoughForWhiteWords() {
        listOf(emptyList(), listOf(Color.White), listOf(Color.Black), listOf(Color.Yellow, Color(0xFF102030))).forEach { cover ->
            val tones = silkTones(cover)
            assertEquals(4, tones.size)
            assertTrue("$cover $tones", tones.all { it.luminance() in .028f..0.135f })
        }
    }
}

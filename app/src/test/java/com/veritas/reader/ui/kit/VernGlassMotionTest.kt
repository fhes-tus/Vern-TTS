package com.veritas.reader.ui.kit

import org.junit.Assert.assertEquals
import org.junit.Test

class VernGlassMotionTest {
    @Test fun theDropIsRoundOnAnOptionAndLongestHalfway() {
        assertEquals(0f, glassStretch(0f), .001f)
        assertEquals(0f, glassStretch(2f), .001f)
        assertEquals(1f, glassStretch(1.5f), .001f)
    }

    @Test fun aFlickLandsWhereItIsHeadingAndNeverPastTheEnds() {
        assertEquals(0, flickLanding(.4f, 0f, 3))
        assertEquals(1, flickLanding(.4f, 4f, 3))
        assertEquals(3, flickLanding(2.6f, 90f, 3))
        assertEquals(0, flickLanding(1f, -90f, 3))
    }
}

package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenRefreshRateTest {
    private val full60 = ScreenMode(1, 1080, 2340, 60f)
    private val full120 = ScreenMode(2, 1080, 2340, 120f)
    private val low144 = ScreenMode(3, 720, 1560, 144f)

    @Test fun picksTheFastestModeWithoutChangingTheResolution() {
        assertEquals(2, fastestModeId(full60, listOf(full60, full120, low144)))
        assertEquals(2, fastestModeId(full120, listOf(low144, full120, full60)))
    }

    @Test fun asksForNothingOnAScreenWithOneSpeed() {
        assertEquals(0, fastestModeId(full60, listOf(full60, low144)))
        assertEquals(0, fastestModeId(full60, listOf(full60, full60.copy(id = 4, refreshRate = 60.2f))))
        assertEquals(0, fastestModeId(full60, emptyList()))
    }
}

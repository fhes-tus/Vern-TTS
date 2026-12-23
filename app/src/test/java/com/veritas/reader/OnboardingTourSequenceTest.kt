package com.veritas.reader

import com.veritas.reader.ui.OnboardingStep
import com.veritas.reader.ui.screens.VernTip
import com.veritas.reader.ui.screens.VernTips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingTourSequenceTest {
    @Test fun theTourIsSixStepsEachWithItsOwnButtonAndWords() {
        val steps = OnboardingStep.entries
        assertEquals(6, steps.size)
        assertEquals(6, steps.map { it.targetKey }.toSet().size)
        assertEquals(12, steps.flatMap { listOf(it.titleRes, it.bodyRes) }.toSet().size)
    }

    @Test fun aScreenShowsThreeTipsEachTimeTheAppIsOpened() {
        val three = listOf(VernTip.READER, VernTip.RETURN_PILL, VernTip.PAGE_CURL)
        assertTrue(VernTips.mayShow(VernTip.PAGE_CURL, three.take(2)))
        assertFalse(VernTips.mayShow(VernTip.TOOLS, three))
        assertTrue("A tip that was cut short may come back", VernTips.mayShow(VernTip.PAGE_CURL, three))
        assertTrue("Another screen has its own three", VernTips.mayShow(VernTip.LIBRARY, three))
    }
}

package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OriginalRendererSupportTest {
    @Test
    fun theVersionIsTheFirstNumber() {
        assertEquals(104, OriginalRendererSupport.major("104.0.5112.69"))
        assertNull(OriginalRendererSupport.major(null))
        assertNull(OriginalRendererSupport.major(""))
    }

    @Test
    fun theFirstReasonWins() {
        assertEquals(SimpleViewReason.WEBVIEW_MISSING, OriginalRendererSupport.reason(null, 0, false))
        assertEquals(SimpleViewReason.WEBVIEW_MISSING, OriginalRendererSupport.reason(null, 2, true))
        assertEquals(SimpleViewReason.WEBVIEW_OLD, OriginalRendererSupport.reason(97, 0, false))
        assertNull(OriginalRendererSupport.reason(98, 1, false))
        assertEquals(SimpleViewReason.PAGE_FAILED, OriginalRendererSupport.reason(120, 2, false))
        assertEquals(SimpleViewReason.FILE_FAILED, OriginalRendererSupport.reason(120, 0, true))
    }

    @Test
    fun crashesAreCountedForEachBook() {
        assertEquals(1, OriginalRendererSupport.countCrash("a"))
        assertEquals(2, OriginalRendererSupport.countCrash("a"))
        assertEquals(0, OriginalRendererSupport.crashesOf("b"))
        OriginalRendererSupport.forgetCrashes("a")
        assertEquals(0, OriginalRendererSupport.crashesOf("a"))
    }
}

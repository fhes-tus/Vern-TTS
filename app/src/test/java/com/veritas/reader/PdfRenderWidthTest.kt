package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfRenderWidthTest {
    @Test fun pagesAreDrawnAtTheWidthTheyFillAndSharperWhenZoomed() {
        // Before 15 December 2026 every page was 1,500 px wide whatever the screen, and zoom only stretched it.
        assertEquals(1080, PdfRenderWidth.forView(1080))
        assertEquals(1080, PdfRenderWidth.forView(1080, 1.03f))
        assertEquals(1620, PdfRenderWidth.forView(1080, 1.5f))
        assertEquals(2160, PdfRenderWidth.forView(1080, 2f))
        assertEquals(3240, PdfRenderWidth.forView(1080, 5f))
        assertEquals(PdfRenderWidth.MAX_EDGE, PdfRenderWidth.forView(2000, 5f))
        assertEquals(320, PdfRenderWidth.forView(10))
    }
}

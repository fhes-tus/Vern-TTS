package com.veritas.reader

import com.veritas.reader.ui.screens.PictureFrame
import com.veritas.reader.ui.screens.PictureZoom
import com.veritas.reader.ui.screens.pictureDescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PictureFrameTest {
    private fun size(width: Int, height: Int) = PictureFrame.size(width, height, 340f, 800f).let { Math.round(it.first) to Math.round(it.second) }

    @Test fun theFrameTakesThePicturesShape() {
        assertEquals(340 to 170, size(1200, 600))
        assertEquals("a small picture stays small", 90 to 90, size(90, 90))
        assertEquals("never taller than two thirds of the screen", 107 to 533, size(600, 3000))
        assertEquals("room for the message", 340 to 120, size(0, 0))
    }

    @Test fun aPictureIsDecodedAtTheSizeItIsShown() {
        assertEquals(DecodeSize(2, 1080, 810), DecodeSize.toFit(4000, 3000, 1080, 1600))
        assertEquals("never enlarged", DecodeSize(1, 90, 90), DecodeSize.toFit(90, 90, 1080, 1600))
        assertEquals(DecodeSize(2, 2000, 1500), DecodeSize.within(4000, 3000, 8_000_000))
        assertEquals(DecodeSize(1, 2000, 1500), DecodeSize.within(2000, 1500, 8_000_000))
    }

    @Test fun zoomGoesToTwoScreenPixelsForEachPicturePixel() {
        assertEquals(3f, PictureZoom.most(1080f, 2000f, 90, 90), .01f)
        assertEquals("a large picture can be read to its last line", 7.4f, PictureZoom.most(1080f, 2000f, 4000, 3000), .01f)
        assertEquals("a picture smaller than the screen stays in the middle", 0f, PictureZoom.keepInside(50f, 800f, 1080f), 0f)
        assertEquals(460f, PictureZoom.keepInside(900f, 2000f, 1080f), 0f)
        assertEquals(-460f, PictureZoom.keepInside(-900f, 2000f, 1080f), 0f)
    }

    @Test fun aPictureIsDescribedByItsWriterThenByItsCaption() {
        assertEquals("A hand holding a sensor", pictureDescription("A hand holding a sensor", "Figure 2: The device"))
        assertEquals("Figure 2: The device", pictureDescription("", "Figure 2: The device\nThe wires are hidden."))
        assertEquals("Figure 2: The device", pictureDescription("A picture containing text\nDescription automatically generated", "Figure 2: The device"))
        assertNull(pictureDescription("image12.png", "The rain fell for weeks."))
        assertNull(pictureDescription("Picture 3", null))
    }
}

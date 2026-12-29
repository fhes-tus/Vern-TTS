package com.veritas.reader

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import org.junit.Assert.*
import org.junit.Test

class PdfIllustrationInstrumentedTest {
    @Test fun allPicturesOfAPageAreFoundAndALargeOneIsMadeSmaller() {
        PDFBoxResourceLoader.init(InstrumentationRegistry.getInstrumentation().targetContext)
        PDDocument().use { document ->
            val page = PDPage().also(document::addPage)
            fun picture(width: Int, height: Int) = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565).let { bitmap ->
                bitmap.eraseColor(android.graphics.Color.BLUE)
                com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory.createFromImage(document, bitmap).also { bitmap.recycle() }
            }
            PDPageContentStream(document, page).use { stream ->
                repeat(4) { stream.drawImage(picture(120, 120), 60f + it * 120f, 600f, 100f, 100f) }
                stream.drawImage(picture(6000, 4000), 60f, 200f, 300f, 200f)
            }
            val found = PdfIllustrationExtractor.extract(document, 1)
            assertEquals(5, found.size)
            assertEquals(6000 to 4000, found.last().width to found.last().height)
            assertTrue(found.last().bitmap.width in 600..720)
            val color = found.last().bitmap.getPixel(300, 200)
            assertTrue("the photo keeps its colour", android.graphics.Color.blue(color) > 200 && android.graphics.Color.red(color) < 60)
            assertEquals(6000, PdfIllustrationExtractor.extract(document, 1, 2_000, only = 4).single().width)
        }
    }

    @Test fun aLargePhotoWithAMaskIsCutOutOfThePageAndTheOthersStay() {
        PDFBoxResourceLoader.init(InstrumentationRegistry.getInstrumentation().targetContext)
        PDDocument().use { document ->
            val page = PDPage().also(document::addPage) // 612 x 792
            val photo = Bitmap.createBitmap(3000, 2000, Bitmap.Config.ARGB_8888).apply { eraseColor(0x800000FF.toInt()) }
            val small = Bitmap.createBitmap(120, 120, Bitmap.Config.RGB_565)
            PDPageContentStream(document, page).use { stream ->
                stream.drawImage(com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory.createFromImage(document, photo).also { assertNotNull(it.softMask) }, 60f, 200f, 300f, 200f)
                stream.drawImage(com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory.createFromImage(document, small), 60f, 600f, 100f, 100f)
            }
            val asked = mutableListOf<PdfLineBox>()
            assertEquals(2, PdfIllustrationExtractor.extract(document, 1) { box -> asked += box; Bitmap.createBitmap(10, 10, Bitmap.Config.RGB_565) }.size)
            assertEquals(PdfLineBox(60f, 392f, 360f, 592f), asked.single())
            assertEquals("without a way to cut it out only that one is missing", 1, PdfIllustrationExtractor.extract(document, 1).size)
        }
    }

    @Test fun theDarkToneKnowsWherePicturesAre() {
        PDFBoxResourceLoader.init(InstrumentationRegistry.getInstrumentation().targetContext)
        PDDocument().use { document ->
            val page = PDPage().also(document::addPage) // 612 x 792
            // Only the upper left quarter of this picture can be seen; the rest is see-through.
            val sticker = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(sticker).drawRect(0f, 0f, 100f, 100f, android.graphics.Paint().apply { color = android.graphics.Color.RED })
            val solid = Bitmap.createBitmap(120, 120, Bitmap.Config.RGB_565).apply { eraseColor(android.graphics.Color.BLUE) }
            PDPageContentStream(document, page).use { stream ->
                stream.drawImage(com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory.createFromImage(document, solid), 61.2f, 594f, 306f, 118.8f)
                stream.drawImage(LosslessFactory.createFromImage(document, sticker), 306f, 0f, 306f, 396f)
                stream.saveGraphicsState()
                stream.addRect(0f, 396f, 153f, 79.2f); stream.clip()
                stream.drawImage(com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory.createFromImage(document, solid), 0f, 396f, 306f, 79.2f)
                stream.restoreGraphicsState()
            }
            fun check(left: Float, top: Float, right: Float, bottom: Float, got: PictureBox) {
                assertEquals(left, got.left, .01f); assertEquals(top, got.top, .01f); assertEquals(right, got.right, .01f); assertEquals(bottom, got.bottom, .01f)
            }
            val found = PdfPicturePlaces.of(page)
            assertEquals(3, found.size)
            check(.1f, .1f, .6f, .25f, found[0])
            check(.5f, .5f, .75f, .75f, found[1])
            check(0f, .4f, .25f, .5f, found[2])
            page.rotation = 90
            check(.75f, .1f, .9f, .6f, PdfPicturePlaces.of(page)[0])
        }
    }

    @Test fun aChartDrawnWithLinesIsOnePictureOfItsPartOfThePage() {
        PDFBoxResourceLoader.init(InstrumentationRegistry.getInstrumentation().targetContext)
        PDDocument().use { document ->
            val page = PDPage().also(document::addPage)
            PDPageContentStream(document, page).use { stream ->
                repeat(40) { stream.moveTo(100f + it * 10f, 400f); stream.lineTo(108f + it * 10f, 400f + (it * 37) % 200); stream.stroke() }
            }
            val asked = mutableListOf<PdfLineBox>()
            val found = PdfIllustrationExtractor.extract(document, 1) { box -> asked += box; Bitmap.createBitmap(10, 10, Bitmap.Config.RGB_565) }
            assertEquals(1, found.size)
            assertEquals(100f, asked.single().left, 2f); assertEquals(792f - 400f, asked.single().bottom, 2f)
        }
    }

    @Test fun drawnImageUsesItsFollowingSentenceAsInlineAnchor() {
        PDFBoxResourceLoader.init(InstrumentationRegistry.getInstrumentation().targetContext)
        PDDocument().use { document ->
            val page = PDPage().also(document::addPage)
            val bitmap = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.BLUE)
            val image = LosslessFactory.createFromImage(document, bitmap)
            PDPageContentStream(document, page).use { stream ->
                fun text(value: String, y: Float) {
                    stream.beginText(); stream.setFont(PDType1Font.HELVETICA, 12f)
                    stream.newLineAtOffset(60f, y); stream.showText(value); stream.endText()
                }
                text("Before the illustration is a separate sentence.", 700f)
                stream.drawImage(image, 60f, 500f, 120f, 120f)
                text("Following the illustration is another sentence.", 470f)
            }
            val illustrations = PdfIllustrationExtractor.extract(document, 1)
            try {
                assertEquals(1, illustrations.size)
                assertEquals("Following the illustration is another sentence.", illustrations.single().followingText?.trim())
                val part = ReaderTextIndex.build(PdfPageTextExtractor.extractPage(document, 1), 1).parts.single()
                val anchor = InlineIllustrationPlanner.anchors(part, illustrations.map { it.followingText }).single()
                assertTrue(anchor.start > 0)
                assertTrue(part.text.substring(anchor.start).startsWith("Following the illustration"))
                assertEquals(anchor.start, anchor.endExclusive)
                page.rotation = 90
                val rotated = PdfIllustrationExtractor.extract(document, 1)
                try {
                    assertEquals("Rotation must retain the image for bottom-of-page placement", 1, rotated.size)
                    assertNull(rotated.single().followingText)
                } finally { rotated.forEach { it.bitmap.recycle() } }
            } finally { illustrations.forEach { it.bitmap.recycle() }; bitmap.recycle() }
        }
    }
}

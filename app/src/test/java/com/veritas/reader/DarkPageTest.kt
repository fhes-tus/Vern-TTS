package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class DarkPageTest {
    private val paper = 0xFF141414.toInt()
    private val ink = 0xFFE4E4E4.toInt()

    private fun shown(color: Int): IntArray {
        val m = DarkPage.matrix(paper, ink)
        val c = floatArrayOf((color shr 16 and 255).toFloat(), (color shr 8 and 255).toFloat(), (color and 255).toFloat(), 255f, 1f)
        return IntArray(3) { row -> (0..4).sumOf { (m[row * 5 + it] * c[it]).toDouble() }.roundToInt().coerceIn(0, 255) }
    }

    private fun page(wide: Int = 40, tall: Int = 50, color: (Int, Int) -> Int) = IntArray(wide * tall) { color(it % wide, it / wide) }
    private fun look(pixels: IntArray, vararg pictures: PictureBox) = DarkPage.look(pixels, 40, 50, pictures.toList())
    private val white = 0xFFFFFFFF.toInt()
    private val photo = { x: Int, y: Int -> if ((x + y) % 2 == 0) 0xFF8A5A3C.toInt() else 0xFF5E7F3A.toInt() }

    @Test fun whitePaperBecomesThePaperOfTheToneAndBlackTextItsInk() {
        assertEquals(listOf(20, 20, 20), shown(white).toList())
        assertEquals(listOf(228, 228, 228), shown(0xFF000000.toInt()).toList())
    }

    @Test fun coloursKeepTheirFamily() {
        val (r, g, b) = shown(0xFFC00000.toInt()).toList()
        assertTrue("dark red stays red: $r $g $b", r > g + 30 && r > b + 30)
        val blue = shown(0xFF1F3F9F.toInt())
        assertTrue("dark blue stays blue: ${blue.toList()}", blue[2] > blue[0] + 20)
        val green = shown(0xFF1E6B4E.toInt())
        assertTrue("dark green stays green: ${green.toList()}", green[1] > green[0] + 20)
    }

    @Test fun aPictureOnAWhitePageIsLeftAlone() {
        val box = PictureBox(.25f, .2f, .75f, .6f)
        val look = look(page { x, y -> if (x in 10..29 && y in 10..29) photo(x, y) else white }, box)
        assertTrue(look.turned)
        assertEquals(listOf(box), look.pictures)
    }

    @Test fun aPageThatIsDarkAlreadyStaysAsItIs() {
        val look = look(page { x, y -> if (x in 10..29 && y in 10..29) white else 0xFF0B3A2A.toInt() }, PictureBox(.25f, .2f, .75f, .6f))
        assertFalse(look.turned)
        assertFalse(look.dimmed)
    }

    @Test fun aScannedPageIsTurnedDark() {
        val look = look(page { x, y -> if (y % 5 == 0 && x % 3 == 0) 0xFF333333.toInt() else 0xFFEDE8DC.toInt() }, PictureBox(0f, 0f, 1f, 1f))
        assertTrue(look.turned)
        assertEquals(emptyList<PictureBox>(), look.pictures)
    }

    @Test fun aScanCutIntoStripsIsOneScan() {
        val strips = Array(25) { PictureBox(0f, it / 25f, 1f, (it + 1) / 25f) }
        val look = look(page { x, y -> if (y % 5 == 0 && x % 3 == 0) 0xFF333333.toInt() else white }, *strips)
        assertTrue(look.turned)
        assertEquals(emptyList<PictureBox>(), look.pictures)
    }

    @Test fun aPhotoOrCoverThatFillsThePageKeepsItsColours() {
        val look = look(page(color = photo), PictureBox(0f, 0f, 1f, .5f), PictureBox(0f, .5f, 1f, 1f))
        assertFalse(look.turned)
        assertTrue(look.dimmed)
    }

    @Test fun aPhotoCutIntoStripsIsOnePicture() {
        val strips = Array(10) { PictureBox(.2f, .2f + it * .01f, .8f, .2f + (it + 1) * .01f) }
        val pictures = look(page { _, _ -> white }, *strips).pictures
        assertEquals(1, pictures.size)
        assertEquals(.2f, pictures[0].top, .001f)
        assertEquals(.3f, pictures[0].bottom, .001f)
    }

    @Test fun bulletsDrawnAsPicturesGoDarkWithTheText() {
        assertEquals(emptyList<PictureBox>(), look(page { _, _ -> white }, PictureBox(.1f, .1f, .11f, .11f)).pictures)
    }

    @Test fun picturesThatOnlyTouchAtACornerStayApart() {
        val pictures = look(page { _, _ -> white }, PictureBox(.1f, .1f, .3f, .3f), PictureBox(.3f, .3f, .6f, .6f)).pictures
        assertEquals(2, pictures.size)
    }

    @Test fun aTurnedPageTurnsThePlacesOfItsPictures() {
        val box = PictureBox(.1f, .2f, .3f, .6f)
        fun near(expected: PictureBox, got: PictureBox) {
            assertEquals(expected.left, got.left, .001f); assertEquals(expected.top, got.top, .001f)
            assertEquals(expected.right, got.right, .001f); assertEquals(expected.bottom, got.bottom, .001f)
        }
        near(box, box.turned(0))
        near(PictureBox(.4f, .1f, .8f, .3f), box.turned(90))
        near(PictureBox(.7f, .4f, .9f, .8f), box.turned(180))
        near(PictureBox(.2f, .7f, .6f, .9f), box.turned(270))
        near(PictureBox(.2f, .7f, .6f, .9f), box.turned(-90))
    }
}

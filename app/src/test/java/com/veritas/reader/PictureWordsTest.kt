package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

class PictureWordsTest {
    private fun seen(vararg lines: String, confidence: Float = .9f, right: Float = .9f) = lines.mapIndexed { row, text ->
        SeenLine(text, SlideBox(.1f, .05f + row * .09f, right, .09f + row * .09f), confidence)
    }
    private fun read(vararg lines: String) = PictureWordsRules.read(0, seen(*lines), "")

    @Test fun aScreenshotIsWriting() {
        val lines = List(10) { "Line number $it says something here." }
        val words = PictureWordsRules.read(0, seen(*lines.toTypedArray()).shuffled(java.util.Random(4)), "")
        assertEquals(PictureKind.WRITING, words.kind); assertEquals(lines, words.lines)
    }

    @Test fun aDiagramIsLabelsAndEachGetsAPause() {
        val places = listOf("Wrist" to (.1f to .2f), "Thumb" to (.6f to .4f), "Servo motor" to (.2f to .8f))
        val words = PictureWordsRules.read(0, places.map { (text, at) -> SeenLine(text, SlideBox(at.first, at.second, at.first + .15f, at.second + .04f), .9f) }, "")
        assertEquals(PictureKind.LABELS, words.kind)
        assertEquals("Text in picture. Wrist. Thumb. Servo motor.", PictureWordsRules.spoken(words, "Text in picture"))
    }

    @Test fun writingKeepsItsSentences() {
        assertEquals("Text in picture. Are we meeting at four?", PictureWordsRules.spoken(PictureWords(0, PictureKind.WRITING, listOf("Are we meeting", "at four?")), "Text in picture"))
        assertEquals("Text in picture. Kofi: Hello there. Ama: Yes!", PictureWordsRules.spoken(PictureWords(0, PictureKind.WRITING, listOf("Kofi: Hello there", "Ama: Yes!")), "Text in picture"))
    }

    @Test fun photosDoubtsAndEquationsAreNothing() {
        assertEquals(PictureKind.NONE, read("7:42", "SAMSUNG").kind)
        assertEquals(PictureKind.NONE, PictureWordsRules.read(0, seen("four words not sure", confidence = .3f), "").kind)
        assertEquals(PictureKind.NONE, read("∫ x2 dx = 1/3 x3 + C").kind)
        assertEquals("numbers alone do not make an equation", PictureKind.WRITING, read("Yield rose 12 to 14 in 2020").kind)
    }

    @Test fun typedTextIsNotRepeated() {
        val words = PictureWordsRules.read(0, seen("Figure 2: Two hands", "The glove has five motors in it."), "As before.\nFigure 2: Two hands\nMore.")
        assertEquals(listOf("The glove has five motors in it."), words.lines)
    }

    @Test fun theStoreGivesBackWhatItKeeps() {
        val folder = Files.createTempDirectory("words").toFile()
        try {
            val store = PictureWordsStore(folder)
            assertNull(store.page("a", 3))
            val kept = listOf(PictureWords(1, PictureKind.LABELS, listOf("Wrist", "“Thumb”"), following = "The hand"))
            store.save("a", 3, kept); store.save("a", 4, emptyList()); store.save("b", 1, kept)
            assertEquals(kept, store.page("a", 3)); assertEquals(emptyList<PictureWords>(), store.page("a", 4))
            assertEquals(mapOf(3 to kept, 4 to emptyList()), store.all("a"))
            folder.resolve("a.json").writeText("{\"3\":[{")
            assertNull("a damaged file counts as not scanned", store.page("a", 3))
            store.remove("a")
            assertEquals(listOf("b.json"), folder.list()!!.toList())
        } finally { folder.deleteRecursively() }
    }
}

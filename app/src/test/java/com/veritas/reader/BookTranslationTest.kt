package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookTranslationTest {
    @Test fun splitsTextIntoParagraphsWithoutLosingAny() {
        assertEquals(listOf("One.\nStill one.", "Two."), translationParts("One.\nStill one.\n\n \n\nTwo.\n"))
        assertEquals(emptyList<String>(), translationParts("  \n\n "))
        val sentences = (0 until 400).map { "Sentence $it is here." }
        val parts = translationParts(sentences.joinToString(" "))
        assertTrue(parts.size > 1)
        assertTrue(parts.all { it.length <= 3_000 })
        assertEquals(sentences.joinToString(" "), parts.joinToString(" "))
        // Text with no sentence ends still has to fit.
        assertTrue(translationParts("x".repeat(10_000)).all { it.length <= 3_000 })
    }

    @Test fun batchesOnlyWhatIsStillMissing() {
        val parts = listOf(TranslatedPart("a".repeat(2_500)), TranslatedPart("b", "done"),
            TranslatedPart("c".repeat(2_500)), TranslatedPart("d".repeat(2_500)))
        assertEquals(listOf(listOf(0, 2), listOf(3)), translationBatches(parts))
        assertEquals(emptyList<List<Int>>(), translationBatches(listOf(TranslatedPart("a", "b"))))
    }

    @Test fun repliesAreUsedOnlyWhenEveryPassageIsThere() {
        assertEquals(listOf("Uno.", "Dos\n\nmás."), readTranslationReply("<<1>>\nUno.\n\n<<2>>\nDos\n\nmás.\n", 2))
        assertEquals(listOf("Uno."), readTranslationReply("Uno.", 1))
        assertNull("A missing passage", readTranslationReply("<<1>>\nUno.", 2))
        assertNull("Passages out of order", readTranslationReply("<<2>>\nDos.\n<<1>>\nUno.", 2))
        assertNull("An empty passage", readTranslationReply("<<1>>\n\n<<2>>\nDos.", 2))
        assertNull("No numbers", readTranslationReply("Uno. Dos.", 2))
    }

    @Test fun promptNamesBothLanguagesAndNumbersThePassages() {
        val prompt = translationPrompt(listOf("Bonjour.", "Merci."), "fr", "es")
        assertTrue("from French into Spanish" in prompt)
        assertTrue("<<1>>\nBonjour." in prompt && "<<2>>\nMerci." in prompt)
        assertFalse(" from " in translationPrompt(listOf("Bonjour."), null, "zh").substringBefore('\n'))
        assertTrue("Simplified Chinese" in translationPrompt(listOf("Bonjour."), null, "zh"))
    }
}

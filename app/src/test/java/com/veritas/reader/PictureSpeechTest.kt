package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureSpeechTest {
    private val raw = "[[VERITAS_PAGE:1]]\n\nThe first page ends here.\n\n[[VERITAS_PAGE:2]]\n\nThe glove is worn on the hand. It has five motors.\n\n[[VERITAS_IMAGE:0]]\n\nThe second trial took place in June. It rained.\n\nThe last words stand here."
    private val model = ReaderTextIndex.build(raw, 2)
    private fun at(words: String) = model.sentences.first { words in it.text }.index

    @Test fun aPictureIsReadAfterTheSentenceBeforeIt() {
        val places = PicturePlaces.sentences(model, 2, listOf(0, 1, 2), listOf(null, "The second trial took place in June.", "Words that are nowhere."))
        assertEquals("a marker is its own place", at("[[VERITAS_IMAGE:0]]"), places[0])
        assertEquals("before the text that follows it", at("The second trial") - 1, places[1])
        assertEquals("else at the page's end", at("The last words"), places[2])
        assertEquals(emptyMap<Int, Int>(), PicturePlaces.sentences(model, 9, listOf(0), emptyList()))
    }

    @Test fun pictureWordsAreExtraPartsThatLightUpNoWord() {
        val parts = SpeechPlan.pictureParts("doc", "revision", 4, "It rained.", "Text in picture. Wrist. Thumb.", VoiceSettings(), NarrationSettings(), 1f, 1f, emptyList(), null)
        assertEquals("Text in picture. Wrist. Thumb.", parts.spoken.text)
        assertEquals(4, parts.sentenceIndex)
        assertEquals(10 to 10, parts.sourceStart to parts.sourceEnd)
        for (offset in 0..parts.spoken.text.length) assertEquals(0, parts.spoken.sourceOffset(offset))
    }

    @Test fun pictureTextIsPutAfterItsSentence() {
        val sentence = at("[[VERITAS_IMAGE:0]]")
        val after = ReaderTextIndex.build(ReaderTextIndex.addPictureText(raw, 2, sentence, listOf("Wrist", "Thumb")), 2)
        assertEquals(model.sentences.take(sentence + 1).map { it.text }, after.sentences.take(sentence + 1).map { it.text })
        assertEquals(listOf("Wrist", "Thumb"), after.sentences.drop(sentence + 1).take(2).map { it.text })
        assertEquals(model.sentences.drop(sentence + 1).map { it.text to it.pageNumber }, after.sentences.drop(sentence + 3).map { it.text to it.pageNumber })
    }

    @Test fun notesAfterItMoveWithTheirSentences() {
        val sentence = at("[[VERITAS_IMAGE:0]]")
        val after = ReaderTextIndex.build(ReaderTextIndex.addPictureText(raw, 2, sentence, listOf("Wrist", "Thumb")), 2)
        val note = ReaderAnnotation("doc", at("It rained"), AnnotationType.NOTE, "wet", createdAt = 1, updatedAt = 1)
        val moved = remapEditedAnnotations(listOf(note), "doc", model.sentences.map { it.text }, after.sentences.map { it.text }).single()
        assertTrue(after.sentences[moved.chunkIndex].text.contains("It rained"))
    }

    @Test fun aWordInAPictureIsFoundBesideTheText() {
        val chunks = listOf("The motor turns.", "It rained.", "No motor here.")
        assertEquals(listOf(SearchHit(0, false), SearchHit(1, true), SearchHit(2, false), SearchHit(2, true)),
            searchHits(chunks, "Motor", mapOf(1 to listOf("Servo motor"), 2 to listOf("motor", "motor two"), 0 to listOf("Wrist"))))
        assertEquals(emptyList<SearchHit>(), searchHits(chunks, " ", emptyMap()))
    }
}

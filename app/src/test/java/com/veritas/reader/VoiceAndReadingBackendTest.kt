package com.veritas.reader

import com.veritas.reader.tts.NeuralSpeechText
import com.veritas.reader.tts.PcmOutputOwnership
import com.veritas.reader.tts.PiperSpeechChunks
import org.junit.Assert.*
import org.junit.Test

/** Faults found in the December 2026 check of playback, export and sentence numbering. */
class VoiceAndReadingBackendTest {
    private fun segment(text: String, voice: String = "piper_en_us_ryan") = SpeechPlan.segment("book", "r", 0, text,
        VoiceSettings(voiceName = voice, localeTag = "en-US"), NarrationSettings(), 1f, 1f, emptyList())

    @Test fun ornamentsAreSkippedInsteadOfStoppingAVernVoice() {
        // A neural voice returns no audio for these, which ended playback and aborted exports.
        for (ornament in listOf("* * *", "***", "---", "- - -", "~ ~ ~", "~", "= = =", "⁂", "§", "¶", "♦ ♦ ♦", "😀", "+", "* *", "_ _ _", "-", "— —", "❦")) {
            for (voice in listOf("piper_en_us_ryan", "kitten_0", "kokoro_af_heart")) {
                assertEquals("$voice: $ornament", "", segment(ornament, voice).spoken.text)
                assertTrue(SpeechPlan.split(segment(ornament, voice)).isEmpty())
            }
        }
    }

    @Test fun shortSentencesWithAnyLetterOrNumberAreStillRead() {
        for (text in listOf("I", "7", "No!", "* a", "é", "Я", "語", "𝐀")) {
            assertTrue(text, segment(text).spoken.text.isNotBlank())
        }
    }

    @Test fun aLongFillInLineDoesNotLeaveASilentPart() {
        val text = "Name of applicant " + "_ ".repeat(900) + "signature"
        val parts = SpeechPlan.split(segment(text))
        assertTrue(parts.isNotEmpty())
        for (part in parts) {
            assertTrue(NeuralSpeechText.isSpeakable(part.spoken.text))
            PiperSpeechChunks.split(part.spoken.text).forEach { assertTrue(it, NeuralSpeechText.isSpeakable(it)) }
        }
        assertTrue(parts.joinToString(" ") { it.spoken.text }.contains("signature"))
    }

    @Test fun theCountryIsNotReadAsThePronoun() {
        assertEquals("The U S economy grew.", NeuralSpeechText.prepare("The US economy grew."))
        assertEquals("He moved to the U S.", NeuralSpeechText.prepare("He moved to the US."))
        assertEquals("GIVE us THE KEYS", NeuralSpeechText.prepare("GIVE US THE KEYS").replace("the", "THE"))
        assertEquals("Tell us more.", NeuralSpeechText.prepare("Tell us more."))
    }

    @Test fun aBookIsNumberedTheSameWayEverywhere() {
        // No page markers, and a stored page count unlike the estimate: scans and edited books.
        val text = (1..60).joinToString(" ") { "“This is spoken line number $it, which is long enough to matter.” \n\n" +
            "Sentence $it runs on without any stop, " + "word ".repeat(90) }
        for (pages in listOf(1, 2, 3, 7, 40)) {
            val reader = ReaderTextIndex.build(text, pages).sentences.map { it.text }
            assertEquals("pages=$pages", reader, TextChunker.chunk(text, pages))
        }
        assertNotEquals("the page count must matter for this test to mean anything",
            ReaderTextIndex.build(text, 1).sentences.size, ReaderTextIndex.build(text).sentences.size)
    }

    @Test fun aTrackThatFailedIsReplacedForTheNextSentence() {
        class Track { var released = 0 }
        val output = PcmOutputOwnership({ Track() }, {}, { it.released++ })
        val owner = output.newOwner()
        val broken = requireNotNull(output.acquire(owner, 24000))
        output.release(broken, broken = true)
        assertEquals(1, broken.track.released)
        val next = requireNotNull(output.acquire(owner, 24000))
        assertNotSame(broken.track, next.track)
        output.release(next)
        assertSame(next.track, requireNotNull(output.acquire(owner, 24000)).track)
    }
}

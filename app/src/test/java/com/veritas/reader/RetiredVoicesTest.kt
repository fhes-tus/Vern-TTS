package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Vern Studio (Kokoro) is gone; readers who had it move to a voice that exists (21 December 2026). */
class RetiredVoicesTest {
    @Test fun studioVoicesAreRecognised() {
        assertTrue(RetiredVoices.isRetired("kokoro_af_heart", "com.veritas.voice.studio"))
        assertTrue(RetiredVoices.isRetired("", "com.veritas.voice.studio"))
        assertFalse(RetiredVoices.isRetired("kitten_0", VoiceManager.KITTEN))
        assertFalse(RetiredVoices.isRetired("piper_en_us_amy", VoiceManager.VERITAS_LITE))
    }

    @Test fun aStudioReaderMovesToKittenWhenItIsInstalled() {
        val moved = RetiredVoices.replacement(VoiceSettings(voiceName = "kokoro_af_heart", enginePackage = "com.veritas.voice.studio"), "kitten_3")
        assertEquals("kitten_3", moved.voiceName)
        assertEquals(VoiceManager.KITTEN, moved.enginePackage)
    }

    @Test fun withoutKittenTheyGetThePhonesVoice() {
        val moved = RetiredVoices.replacement(VoiceSettings(voiceName = "kokoro_bf_emma", enginePackage = "com.veritas.voice.studio"), null)
        assertEquals("", moved.voiceName)
        assertEquals("", moved.enginePackage)
    }

    @Test fun otherVoicesAreLeftAlone() {
        val amy = VoiceSettings(voiceName = "piper_en_us_amy", enginePackage = VoiceManager.VERITAS_LITE)
        assertEquals(amy, RetiredVoices.replacement(amy, "kitten_0"))
    }
}

package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Choosing a Vern engine (Kitten, Lite, Studio) from the engine list used to save a blank voice, and a neural
 * engine cannot speak without one: playback then showed "Voice not installed" although voices were downloaded
 * (owner, 21 December 2026). The engine choice now carries an installed voice of that engine.
 */
class NeuralEngineVoicePickTest {
    private val installed = listOf(
        "piper_en_GB-alan-medium" to "en-GB",
        "kitten_0" to "en-US",
        "kitten_3" to "en-US",
        "kokoro_af_heart" to "en-US",
        "piper_en_US-amy-medium" to "en-US",
    )

    @Test
    fun picksAnInstalledVoiceOfTheChosenEngine() {
        assertEquals("kitten_0", SpeechEngineRouting.voiceForEngine(VoiceManager.KITTEN, installed, "en-US"))
        assertEquals("kokoro_af_heart", SpeechEngineRouting.voiceForEngine(VoiceManager.VERITAS_STUDIO, installed, "en-US"))
    }

    @Test
    fun prefersTheReadersLanguage() {
        assertEquals("piper_en_US-amy-medium", SpeechEngineRouting.voiceForEngine(VoiceManager.VERITAS_LITE, installed, "en-US"))
        assertEquals("piper_en_GB-alan-medium", SpeechEngineRouting.voiceForEngine(VoiceManager.VERITAS_LITE, installed, "en-GB"))
        assertEquals("piper_en_GB-alan-medium", SpeechEngineRouting.voiceForEngine(VoiceManager.VERITAS_LITE, installed, "fr-FR"))
    }

    @Test
    fun keepsTheCurrentVoiceWhenItAlreadyBelongsToTheEngine() {
        assertEquals("kitten_3", SpeechEngineRouting.voiceForEngine(VoiceManager.KITTEN, installed, "en-US", current = "kitten_3"))
    }

    @Test
    fun noInstalledVoiceMeansNoPick() {
        assertNull(SpeechEngineRouting.voiceForEngine(VoiceManager.KITTEN, installed.filterNot { it.first.startsWith("kitten") }, "en-US"))
    }
}

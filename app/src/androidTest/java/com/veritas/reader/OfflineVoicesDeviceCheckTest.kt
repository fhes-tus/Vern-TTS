package com.veritas.reader

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.veritas.reader.tts.KittenEngine
import com.veritas.reader.tts.KokoroGraphPool
import com.veritas.reader.tts.PiperEngine
import com.veritas.reader.tts.SpeechModelRole
import com.veritas.reader.tts.TtsEngine
import com.veritas.reader.tts.VoiceModelManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Downloads one voice of each offline engine through the app's own downloader (when it is missing), then has each
 * speak, and logs how fast it speaks on this phone (16 December 2026). Runs only in the isolated checks app: it
 * downloads about 220 MB, so run it on Wi-Fi.
 */
class OfflineVoicesDeviceCheckTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val text = "The road was quiet. She moved to the city, and the lights were bright. That was all."

    private fun check(voiceId: String, engine: () -> TtsEngine) = runBlocking {
        assumeTrue(context.packageName.endsWith(".checks"))
        val voice = VoiceModelManager.availableVoices.first { it.id == voiceId }
        if (!VoiceModelManager.isVoiceInstalled(context, voiceId)) {
            val started = System.currentTimeMillis()
            assertTrue("Download of $voiceId failed", VoiceModelManager.downloadVoice(context, voice))
            Log.i(TAG, "$voiceId downloaded in ${System.currentTimeMillis() - started} ms")
        }
        assertTrue("$voiceId is not installed after download", VoiceModelManager.isVoiceInstalled(context, voiceId))
        val tts = engine()
        try {
            val loadStart = System.currentTimeMillis()
            assertTrue("$voiceId did not start", tts.awaitReady())
            val loadMs = System.currentTimeMillis() - loadStart
            repeat(2) { round ->
                val start = System.currentTimeMillis()
                val audio = tts.synthesizeFloat(text, 1f, 1f)
                val took = System.currentTimeMillis() - start
                assertTrue("$voiceId made no audio", audio != null && audio.samples.isNotEmpty())
                val seconds = audio!!.samples.size.toDouble() / audio.sampleRate
                Log.i(TAG, "$voiceId round $round: load $loadMs ms, ${"%.2f".format(seconds)} s of speech in $took ms " +
                    "(${"%.2f".format(took / 1000.0 / seconds)}× real time)")
                println("VOICE $voiceId round $round load=${loadMs}ms speech=${"%.2f".format(seconds)}s took=${took}ms rtf=${"%.2f".format(took / 1000.0 / seconds)}")
            }
        } finally {
            tts.shutdown()
            tts.awaitShutdown()
        }
    }

    @Test fun kittenSpeaks() = check("kitten_1") { KittenEngine(context, "kitten_1", SpeechModelRole.EXPORT) }

    @Test fun piperSpeaks() = check("piper_en_us_amy") { PiperEngine(context, "piper_en_us_amy", SpeechModelRole.EXPORT) }

    @Test fun kokoroSpeaks() {
        val pool = KokoroGraphPool(context, SpeechModelRole.EXPORT)
        try { check("kokoro_af_heart") { pool.voice("kokoro_af_heart", false) } } finally { pool.close() }
    }

    private companion object { const val TAG = "VernVoiceCheck" }
}

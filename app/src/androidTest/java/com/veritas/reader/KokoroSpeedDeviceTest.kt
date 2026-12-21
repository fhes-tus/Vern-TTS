package com.veritas.reader

import androidx.test.platform.app.InstrumentationRegistry
import com.veritas.reader.tts.KokoroRuntime
import com.veritas.reader.tts.KokoroTtsEngine
import com.veritas.reader.tts.VoiceModelManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Times Kokoro (Vern Studio) on each runtime the bundled ONNX Runtime offers (owner, 21 December 2026). Prints
 * "KOKORO provider=... threads=... rtf=..." lines; rtf below 1 means faster than real time. Runs only in the
 * `.checks` test app and downloads Kokoro once (about 120 MB).
 */
class KokoroSpeedDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val text = "The road was quiet. She moved to the city, and the lights were bright. That was all."

    @Test fun timeEachRuntime() = runBlocking {
        assumeTrue(context.packageName.endsWith(".checks"))
        val id = "kokoro_af_heart"
        if (!VoiceModelManager.isVoiceInstalled(context, id))
            assertTrue("download", VoiceModelManager.downloadVoice(context, VoiceModelManager.availableVoices.first { it.id == id }))
        for ((provider, threads) in listOf("cpu" to 2, "xnnpack" to 2, "xnnpack" to 4, "nnapi" to 2)) {
            KokoroRuntime.provider = provider
            KokoroRuntime.threads = threads
            val load = System.currentTimeMillis()
            val tts = KokoroTtsEngine(context, id)
            val ready = runCatching { tts.isReady() }.getOrDefault(false)
            val loadMs = System.currentTimeMillis() - load
            if (!ready) { println("KOKORO provider=$provider threads=$threads failed to load"); continue }
            repeat(3) { round ->
                val start = System.currentTimeMillis()
                val audio = tts.synthesizeFloat(text, 1f, 1f)
                val took = System.currentTimeMillis() - start
                val seconds = (audio?.samples?.size ?: 0).toDouble() / (audio?.sampleRate ?: 1)
                println("KOKORO provider=$provider threads=$threads round=$round load=${loadMs}ms speech=${"%.2f".format(seconds)}s took=${took}ms rtf=${"%.2f".format(took / 1000.0 / seconds)}")
            }
            tts.shutdown()
            tts.awaitShutdown()
        }
        KokoroRuntime.provider = "cpu"
        KokoroRuntime.threads = null
    }
}

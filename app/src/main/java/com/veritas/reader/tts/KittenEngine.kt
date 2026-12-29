package com.veritas.reader.tts

import android.content.Context
import com.k2fsa.sherpa.onnx.*
import com.veritas.reader.SpeechDelivery
import kotlinx.coroutines.*
import java.io.File

/** Kitten Nano 0.8 FP32, its own phoneme table and all eight reference-style rows. */
internal class KittenEngine(context: Context, voiceId: String, role: SpeechModelRole = SpeechModelRole.EXPORT) : TtsEngine, PlaybackModelPin {
    private val sid = voiceId.removePrefix("kitten_").toInt().also { require(it in 0..7) }
    private val native = NativeModel(NativeModelResources.get(context),role, {
        val directory = VoiceModelManager.getVoiceDirectory(context, OfflineEngineType.KITTEN)
        require(VoiceModelManager.isVoiceInstalled(context,voiceId)) { "Download the selected Kitten voice first." }
        OfflineTts(config = OfflineTtsConfig(model = OfflineTtsModelConfig(kitten = OfflineTtsKittenModelConfig(
            model = File(directory,"model.fp32.onnx").path,voices = File(directory,"voices.bin").path,
            tokens = File(directory,"tokens.txt").path,dataDir = File(directory,"espeak-ng-data").path),numThreads = 2)))
            .also { if(it.numSpeakers() != 8) { it.free(); error("Incompatible Kitten speaker table") } }
    },OfflineTts::free)
    @Volatile private var closed = false
    override val sampleRate: Int get() = 24000
    override fun isReady() = !closed && runBlocking { awaitReady() }
    override suspend fun awaitReady(): Boolean = !closed && withContext(Dispatchers.Default) { native.use { it.isReady } }
    override suspend fun synthesize(sentence: String,rate: Float,pitch: Float): ShortArray? = synthesizeFloat(sentence,rate,pitch)?.pcm16()
    override suspend fun synthesizeFloat(sentence: String,rate: Float,pitch: Float): FloatPcmAudio? = withContext(Dispatchers.Default) {
        val clean = NeuralSpeechText.prepare(sentence)
        if(clean.isBlank() || closed) return@withContext null
        // Long sentences in parts that end where a reader breathes, each followed by its short pause.
        val parts = PiperSpeechChunks.split(clean, PiperSpeechChunks.KITTEN_LIMIT)
        var rateHz = 24000
        val clips = parts.mapIndexed { index, part ->
            ensureActive()
            val last = index == parts.lastIndex
            val spoken = NeuralSpeechText.closed(part, if (last) '.' else ',')
            val audio = native.use { it.generate(spoken, sid, SpeechDelivery.rate(rate)) }
            rateHz = audio.sampleRate
            if (last) audio.samples
            else audio.samples.also { fadeKittenTail(it, audio.sampleRate) }
                .copyOf(audio.samples.size + (audio.sampleRate * kittenSentenceGapMs(part, rate) / 1000L).toInt())
        }
        val generated = GeneratedAudio(if (clips.size == 1) clips.first() else FloatArray(clips.sumOf { it.size }).also { out ->
            var at = 0; clips.forEach { it.copyInto(out, at); at += it.size } }, rateHz)
        ensureActive()
        if(closed || generated.samples.isEmpty()) return@withContext null
        val pcm = PcmPitchShift.apply(generated.samples, generated.sampleRate, pitch)
        fadeKittenTail(pcm, generated.sampleRate)
        // Kitten stops almost at once after a full stop, so sentences ran into each other (owner, 16 December 2026).
        val gap = (generated.sampleRate * kittenSentenceGapMs(NeuralSpeechText.closed(clean), rate) / 1000L).toInt()
        FloatPcmAudio(if (gap > 0) pcm.copyOf(pcm.size + gap) else pcm, generated.sampleRate)
    }
    override fun setPlaybackActive(active: Boolean) = native.setPlaybackActive(active)
    override fun shutdown() { closed = true; native.close() }
    override suspend fun awaitShutdown() = native.awaitClosed()
}

/**
 * The pause Kitten leaves after [text]: a breath after a sentence, a shorter one after a clause, none mid-sentence.
 * Faster reading shortens it. Lite passes its own [sentenceMs]: it adds hardly any quiet of its own.
 */
internal fun kittenSentenceGapMs(text: String, rate: Float, sentenceMs: Long = 340L): Long {
    val end = text.trimEnd().trimEnd('"', '\'', '”', '’', ')', ']').lastOrNull() ?: return 0L
    val base = when (end) {
        '.', '!', '?', '…' -> sentenceMs
        ',', ';', ':', '—', '–' -> 150L
        else -> 0L
    }
    return (base / rate.coerceIn(0.5f, 3f)).toLong()
}

/** Smooth the discontinuity between the vocoder's final samples and playback silence. */
internal fun fadeKittenTail(samples: FloatArray, sampleRate: Int) {
    val length = (sampleRate * 15L / 1000L).toInt().coerceAtMost(samples.size / 2)
    if (length < 2) return
    val start = samples.size - length
    for (index in 0 until length) {
        val remaining = (length - 1 - index).toFloat() / (length - 1)
        samples[start + index] *= remaining * remaining
    }
}

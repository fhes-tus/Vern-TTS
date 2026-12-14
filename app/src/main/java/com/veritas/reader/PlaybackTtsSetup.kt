package com.veritas.reader

import android.speech.tts.TextToSpeech
import com.veritas.reader.tts.VoiceModelManager
import kotlinx.coroutines.launch

internal fun PlaybackService.ensureTtsReadyAndSpeak() = speakCurrent()
internal fun PlaybackService.ensureTtsReadyAndSpeakSelection(text: String) = speakSelectionText(text)

/** The phone's default engine and that same engine chosen by name are one engine, so a cast can use both without a restart. */
internal fun PlaybackService.sameSpeechEngine(first: String?, second: String?): Boolean {
    if (first == second) return true
    if (first != null && second != null) return false
    val system = android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.TTS_DEFAULT_SYNTH)
    return !system.isNullOrBlank() && (first ?: second) == system
}

/** One live output owner; cast changes happen only before the next source segment. */
internal fun PlaybackService.prepareSpeechEngine(settings: VoiceSettings, selection: String? = null): Boolean {
    if (usesCloudVoice()) {
        ++engineSetupGeneration
        tts?.stop(); tts?.shutdown(); tts = null; ttsReady = false
        veritasAudioBuffer?.flush()
        pendingSpeak = false; pendingSelectionText = null
        return true
    }
    val named = settings.enginePackage.ifBlank { null }
    val requested = if (sameSpeechEngine(named, activeEnginePackage)) activeEnginePackage else named
    val neural = VoiceManager.isVeritasEngine(requested)
    if (neural && !VoiceModelManager.isVoiceInstalled(applicationContext, settings.voiceName)) {
        if (replaceMissingCastVoice(settings)) return false
        handlePlaybackVoiceNotInstalled()
        return false
    }
    pendingSpeak = selection == null
    pendingSelectionText = selection
    if (activeEnginePackage != requested || (neural && veritasAudioBuffer != null &&
            (veritasAudioVoiceId != settings.voiceName || veritasVoiceShaping != settings.voiceShaping))) {
        ++engineSetupGeneration
        clearQueuedChunk()
        retireUtterance(activeChunkUtteranceId)
        activeChunkUtteranceId = null
        tts?.stop(); tts?.shutdown(); tts = null; ttsReady = false
        releaseVoiceShaping()
        veritasAudioBuffer?.let { it.shutdown(); retiringAudioBuffer = it }
        veritasAudioBuffer = null; veritasAudioVoiceId = null
        if (requested != VoiceManager.VERITAS_STUDIO && requested != "com.veritas.voice") {
            kokoroGraphPool?.let { retiringKokoroGraphJob = it.closeAsync() }
            kokoroGraphPool = null
        }
        activeTtsRate = Float.NaN; activeTtsPitch = Float.NaN
        activeEnginePackage = requested
    }
    val old = retiringAudioBuffer
    val retiringGraph = retiringKokoroGraphJob
    if (old != null || retiringGraph != null) {
        val generation = ++engineSetupGeneration
        serviceScope.launch {
            old?.awaitShutdown()
            retiringGraph?.join()
            if (generation != engineSetupGeneration) return@launch
            retiringAudioBuffer = null
            retiringKokoroGraphJob = null
            resumeAfterEngineSetup()
        }
        return false
    }
    if (neural) {
        ttsReady = true; pendingSpeak = false; pendingSelectionText = null
        return true
    }
    if (ttsReady && tts != null) {
        if (settings.voiceShaping) attachVoiceShaping() else releaseVoiceShaping()
        val engine = requireNotNull(tts)
        if (settings.voiceName.isNotBlank() && engine.voices.orEmpty().none { it.name == settings.voiceName }) {
            if (replaceMissingCastVoice(settings)) return false
            handlePlaybackVoiceNotInstalled()
            return false
        }
        val activation = VoiceConfigurator.activate(engine, settings)
        when (activation.languageStatus) {
            TextToSpeech.LANG_MISSING_DATA -> {
                if (replaceMissingCastVoice(settings)) return false
                handlePlaybackVoiceNotInstalled()
                return false
            }
            TextToSpeech.LANG_NOT_SUPPORTED -> {
                if (replaceMissingCastVoice(settings)) return false
                handleTtsFailure(activation.message)
                return false
            }
        }
        pendingSpeak = false; pendingSelectionText = null
        return true
    }
    if (tts == null) {
        // A new engine starts at its own speed, whatever the last one was told.
        activeTtsRate = Float.NaN; activeTtsPitch = Float.NaN
        val generation = ++engineSetupGeneration
        val callback = TextToSpeech.OnInitListener { status ->
            // Post also covers engines that invoke OnInit before the constructor returns.
            mainHandler.post { if (generation == engineSetupGeneration) handleTtsInit(status) }
        }
        tts = if (requested == null) TextToSpeech(applicationContext, callback)
            else TextToSpeech(applicationContext, callback, requested)
    }
    return false
}

internal fun PlaybackService.handleTtsInit(status: Int) {
    if (status != TextToSpeech.SUCCESS) {
        ++engineSetupGeneration
        tts?.shutdown(); tts = null; ttsReady = false
        releaseVoiceShaping()
        if (pendingPartStart != null && partVoice?.let(::replaceMissingCastVoice) == true) return
        handleTtsFailure("The selected voice engine could not initialize. Open Voice Studio to choose another engine.")
        return
    }
    tts?.setAudioAttributes(readerPlaybackAudioAttributes())
    ttsReady = true
    attachListener()
    resumeAfterEngineSetup()
}

private fun PlaybackService.resumeAfterEngineSetup() {
    val part = pendingPartStart
    when {
        part != null -> part()
        pendingSpeak && PlaybackStateStore.isPlaying -> speakCurrent()
        else -> pendingSelectionText?.let(::speakSelectionText)
    }
}

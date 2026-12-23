package com.veritas.reader

import android.content.Context
import android.content.Intent
import com.veritas.reader.tts.VoiceModelManager

/*
 * What choosing a voice does to the saved settings, shared by the reader, Listen, Voice & language and the PDF
 * viewer, so every screen saves the same VoiceSettings the same way.
 */

internal fun VoiceSettings.withVoice(voice: TtsVoiceOption, engines: List<TtsEngineOption>): VoiceSettings {
    val engine = VoiceManager.engineForVoice(voice.name) ?: voice.enginePackage
    return copy(
        voiceName = voice.name,
        voiceLabel = voice.label.ifBlank { voice.name },
        localeTag = voice.localeTag,
        enginePackage = engine,
        engineLabel = when (engine) {
            VoiceManager.VERITAS_LITE -> "Vern Lite"
            VoiceManager.KITTEN -> "Kitten"
            "" -> "System default"
            else -> engines.firstOrNull { it.packageName == engine }?.label ?: engine
        }
    )
}

internal fun VoiceSettings.withEngine(context: Context, engine: TtsEngineOption): VoiceSettings {
    if (VoiceManager.isVeritasEngine(engine.packageName)) {
        val voices = VoiceModelManager.availableVoices
        val installed = voices.filter { VoiceModelManager.isVoiceInstalled(context, it.id) }.map { it.id to it.localeTag }
        val pick = SpeechEngineRouting.voiceForEngine(engine.packageName, installed,
            localeTag.ifBlank { java.util.Locale.getDefault().toLanguageTag() }, voiceName)
        val voice = pick?.let { id -> voices.firstOrNull { it.id == id } }
        if (voice != null) return copy(enginePackage = engine.packageName, engineLabel = engine.label,
            voiceName = voice.id, voiceLabel = voice.name, localeTag = voice.localeTag)
    }
    return copy(enginePackage = engine.packageName, engineLabel = engine.label, voiceName = "", voiceLabel = "System default voice")
}

internal fun VoiceSettings.withSystemVoice(): VoiceSettings =
    copy(enginePackage = "", engineLabel = "System default", voiceName = "", voiceLabel = "System default voice")

internal fun previewVoiceOption(context: Context, voice: TtsVoiceOption, voiceShaping: Boolean) = VoiceManager.previewVoice(
    context = context,
    enginePackage = VoiceManager.engineForVoice(voice.name) ?: voice.enginePackage,
    voiceName = voice.name,
    text = "There is surely a future for you, and your hope will not be cut off",
    voiceShaping = voiceShaping,
    rate = 1.0f,
    pitch = 1.0f
)

internal fun previewVoiceSettings(context: Context, settings: VoiceSettings, rate: Float, pitch: Float) = VoiceManager.previewVoice(
    context = context,
    enginePackage = VoiceManager.engineForVoice(settings.voiceName)
        ?: settings.enginePackage.takeUnless(VoiceManager::isVeritasEngine).orEmpty(),
    voiceName = settings.voiceName,
    text = "Brethren, whatever things are true, noble, just, pure, lovely, whatever things are of good report, - if anything is excellent or praiseworthy, - think about such things",
    voiceShaping = settings.voiceShaping,
    rate = SpeechDelivery.userRate(rate),
    pitch = SpeechDelivery.userPitch(pitch)
)

internal fun openSystemTtsSettings(context: Context) {
    fun open(action: String) = context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    runCatching { open("com.android.settings.TTS_SETTINGS") }
        .onFailure { runCatching { open(android.provider.Settings.ACTION_SETTINGS) } }
}

internal fun openTtsDataInstaller(context: Context) {
    runCatching {
        context.startActivity(Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

package com.veritas.reader

import android.content.Context
import java.io.File

/**
 * Vern Studio (Kokoro) was taken out of Vern (owner, 21 December 2026): on the owner's Galaxy A17 it needed 3 to 4
 * times as long as the speech it made, on every runtime the speech library offers. This is the only place that still
 * knows its old ids, so readers who updated are moved to a voice that exists and get its download space back.
 */
internal object RetiredVoices {
    private const val STUDIO_ENGINE = "com.veritas.voice.studio"
    private const val DONE_KEY = "studio_voices_retired"

    fun isRetired(voiceName: String?, enginePackage: String?): Boolean =
        voiceName?.startsWith("kokoro_", ignoreCase = true) == true || enginePackage == STUDIO_ENGINE

    /** The voice to use instead: an installed Kitten voice when there is one, else the phone's own voice. */
    fun replacement(settings: VoiceSettings, installedKitten: String?): VoiceSettings {
        if (!isRetired(settings.voiceName, settings.enginePackage)) return settings
        return if (installedKitten != null) settings.copy(voiceName = installedKitten, voiceLabel = installedKitten,
            enginePackage = VoiceManager.KITTEN, engineLabel = "Kitten", localeTag = "en-US")
        else settings.copy(voiceName = "", voiceLabel = "System default voice", enginePackage = "", engineLabel = "System default")
    }

    /** Once per install: settings moved off Studio voices, its files and any half download deleted. */
    fun retire(context: Context) {
        val prefs = context.getSharedPreferences("veritas_offline_tts_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean(DONE_KEY, false)) return
        runCatching {
            val repository = DocumentRepository(context.applicationContext)
            val kitten = com.veritas.reader.tts.VoiceModelManager.availableVoices
                .firstOrNull { it.engineType == com.veritas.reader.tts.OfflineEngineType.KITTEN &&
                    com.veritas.reader.tts.VoiceModelManager.isVoiceInstalled(context, it.id) }?.id
            val voice = repository.loadVoiceSettings()
            if (isRetired(voice.voiceName, voice.enginePackage)) repository.saveVoiceSettings(replacement(voice, kitten))
            val narration = repository.loadNarrationSettings()
            val castVoices = narration.characterProfiles.mapNotNull { it.voiceName }.filter { isRetired(it, null) }.toSet()
            if (castVoices.isNotEmpty()) repository.saveNarrationSettings(narration.withoutVoices(castVoices))
            val tts = File(context.filesDir, "tts")
            tts.listFiles().orEmpty().filter { it.name == "kokoro" || it.name.startsWith("kokoro.") }.forEach { it.deleteRecursively() }
            File(tts, "downloads").listFiles().orEmpty().filter { it.name.startsWith("KOKORO") }.forEach { it.delete() }
            prefs.getStringSet("installed_voice_ids", null)?.let { ids ->
                prefs.edit().putStringSet("installed_voice_ids", ids.filterNot { it.startsWith("kokoro_") }.toSet()).apply()
            }
        }
        prefs.edit().putBoolean(DONE_KEY, true).apply()
    }
}

package com.veritas.reader

/** Pure identity routing is shared by planning and UI; it must not initialize Android handlers. */
internal object SpeechEngineRouting {
    fun isVeritasEngine(enginePackage: String?): Boolean = enginePackage == VoiceManager.VERITAS_STUDIO ||
        enginePackage == VoiceManager.VERITAS_LITE || enginePackage == VoiceManager.KITTEN || enginePackage == "com.veritas.voice"

    fun engineForVoice(voiceName: String?): String? = when {
        voiceName.isNullOrBlank() -> null
        voiceName.startsWith("piper_", ignoreCase = true) -> VoiceManager.VERITAS_LITE
        voiceName.startsWith("kokoro_", ignoreCase = true) -> VoiceManager.VERITAS_STUDIO
        voiceName.startsWith("kitten_", ignoreCase = true) -> VoiceManager.KITTEN
        else -> com.veritas.reader.tts.VoiceModelManager.availableVoices
            .firstOrNull { it.id.equals(voiceName, ignoreCase = true) }?.let {
                if (it.engineType == com.veritas.reader.tts.OfflineEngineType.PIPER) VoiceManager.VERITAS_LITE else VoiceManager.VERITAS_STUDIO
            }
    }

    /**
     * A Vern engine cannot speak with a blank voice, so choosing the engine also chooses one of its installed
     * voices: the current one if it already belongs to the engine, else one in the reader's language, then the
     * same language in another region, then any. [installed] is voice id to locale tag; null when none is installed.
     */
    fun voiceForEngine(engine: String, installed: List<Pair<String, String>>, localeTag: String, current: String? = null): String? {
        val own = installed.filter { engineForVoice(it.first) == engine }
        if (own.isEmpty()) return null
        own.firstOrNull { it.first == current }?.let { return it.first }
        val language = localeTag.substringBefore('-')
        return (own.firstOrNull { it.second.equals(localeTag, ignoreCase = true) }
            ?: own.firstOrNull { it.second.substringBefore('-').equals(language, ignoreCase = true) }
            ?: own.first()).first
    }
}

package com.veritas.reader

import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TtsEngineOption(
    val packageName: String,
    val label: String
)

data class TtsVoiceOption(
    val name: String,
    val label: String,
    val localeTag: String,
    val requiresNetwork: Boolean,
    val quality: Int,
    val latency: Int,
    val enginePackage: String = ""
)

private fun inferVoiceGender(name: String): String {
    val normalized = name.lowercase(Locale.getDefault())
    val femaleMarkers = listOf(
        "female", "woman", "girl", "samantha", "susan", "zira", "victoria", "karen",
        "moira", "tessa", "veena", "joanna", "salli", "kimberly", "ivy", "nicole",
        "emma", "amy", "olivia", "aria", "jenny", "natasha", "elizabeth"
    )
    val maleMarkers = listOf(
        "male", "man", "boy", "david", "mark", "daniel", "alex", "fred", "tom",
        "brian", "matthew", "joey", "justin", "russell", "arthur", "guy"
    )
    return when {
        femaleMarkers.any { it in normalized } -> "F"
        maleMarkers.any { it in normalized } -> "M"
        else -> ""
    }
}

private fun voiceLanguageLabel(localeTag: String): String {
    if (localeTag.isBlank()) return "Default language"
    val locale = Locale.forLanguageTag(localeTag)
    val display = locale.getDisplayName(Locale.getDefault())
    return display.ifBlank { localeTag }
}

private fun buildVoiceLabel(name: String, localeTag: String, requiresNetwork: Boolean): String {
    val networkLabel = if (requiresNetwork) "N" else "L"
    val genderLabel = inferVoiceGender(name)
    val baseLabel = listOf(voiceLanguageLabel(localeTag), networkLabel, genderLabel, name)
        .filter { it.isNotBlank() }
        .joinToString(" • ")
    return if (requiresNetwork) "[HQ] $baseLabel" else baseLabel
}

object VoiceNamingRegistry {
    private val humanVoiceMap = mapOf(
        // US Voices (Google / Samsung)
        "en-US-language" to Pair("Amanda", "Female"),
        "en-us-x-iob" to Pair("Bella", "Female"),
        "en-us-x-iog" to Pair("Amanda (v)", "Female"),
        "en-us-x-iol" to Pair("David", "Male"),
        "en-us-x-iom" to Pair("Ethan", "Male"),
        "en-us-x-sfg" to Pair("Fiona", "Female"),
        "en-us-x-tpc" to Pair("Grace", "Female"),
        "en-us-x-tpd" to Pair("Henry", "Male"),
        "en-us-x-tpf" to Pair("Ivy", "Female"),

        // UK Voices (Google / Samsung)
        "en-GB-language" to Pair("Victoria", "Female"),
        "en-gb-x-gba" to Pair("Alice", "Female"),
        "en-gb-x-gbb" to Pair("Arthur", "Male"),
        "en-gb-x-gbc" to Pair("Beatrice", "Female"),
        "en-gb-x-gbd" to Pair("Charles", "Male"),
        "en-gb-x-gbg" to Pair("Victoria (v)", "Female"),
        "en-gb-x-rjs" to Pair("Edward", "Male"),

        // Australia Voices
        "en-au-x-afh" to Pair("Ava", "Female"),
        "en-au-x-aub" to Pair("Ayla", "Female"),
        "en-au-x-aud" to Pair("Archie", "Male"),
        "en-au-x-aue" to Pair("Audrey", "Female"),

        // Canada Voices
        "en-ca-x-cab" to Pair("Claire", "Female"),
        "en-ca-x-cac" to Pair("Caleb", "Male"),
        "en-ca-x-cad" to Pair("Chloe", "Female"),
        "en-ca-x-cae" to Pair("Connor", "Male"),

        // India Voices
        "en-in-x-ena" to Pair("Ananya", "Female"),
        "en-in-x-enb" to Pair("Arjun", "Male"),
        "en-in-x-enc" to Pair("Diya", "Female"),
        "en-in-x-end" to Pair("Rohan", "Male"),

        // Ireland Voices
        "en-ie-x-iea" to Pair("Fiona", "Female"),
        "en-ie-x-ieb" to Pair("Liam", "Male")
    )

    fun resolveHumanName(voiceName: String, localeTag: String, isNetwork: Boolean): String {
        val baseId = voiceName.removeSuffix("-local").removeSuffix("-network")
        val mapped = humanVoiceMap[baseId] ?: humanVoiceMap[voiceName]
        val region = when {
            localeTag.equals("en-US", ignoreCase = true) || localeTag.equals("en_US", ignoreCase = true) -> "US"
            localeTag.equals("en-GB", ignoreCase = true) || localeTag.equals("en_GB", ignoreCase = true) -> "UK"
            localeTag.equals("en-AU", ignoreCase = true) -> "AU"
            localeTag.equals("en-CA", ignoreCase = true) -> "CA"
            localeTag.equals("en-IN", ignoreCase = true) -> "IN"
            localeTag.equals("en-IE", ignoreCase = true) -> "IE"
            else -> localeTag.uppercase().take(2).ifBlank { "Voice" }
        }
        val typeBadge = if (isNetwork) "Network" else "Offline"

        if (mapped != null) {
            val (name, gender) = mapped
            return "$name ($region $gender • $typeBadge)"
        }

        val cleanBaseName = voiceName
            .replace(Regex("(English|Offline|voice|quality|latency|network|local|\\d+)"), "")
            .replace(Regex("[^A-Za-z0-9]"), " ")
            .trim()
            .take(24)
            .ifBlank { "Voice ${voiceName.takeLast(4)}" }
        return "$cleanBaseName ($region • $typeBadge)"
    }
}

object VoiceManager {
    /** The two offline engines. Both route to the neural playback path. */
    const val VERITAS_STUDIO = "com.veritas.voice.studio"
    const val VERITAS_LITE = "com.veritas.voice.lite"
    const val KITTEN = "com.veritas.voice.kitten"

    /** True for either offline engine, including the legacy combined id. */
    fun isVeritasEngine(enginePackage: String?): Boolean = SpeechEngineRouting.isVeritasEngine(enginePackage)

    /** True if the voice name belongs to a Veritas offline model (Piper or Kokoro). */
    fun isVeritasVoice(voiceName: String?): Boolean =
        !voiceName.isNullOrBlank() && (
            voiceName.startsWith("piper_", ignoreCase = true) ||
            voiceName.startsWith("kokoro_", ignoreCase = true) ||
            com.veritas.reader.tts.VoiceModelManager.availableVoices.any { it.id.equals(voiceName, ignoreCase = true) }
        )

    /** Returns the Veritas engine identifier for a given voice name, or null if system TTS. */
    fun engineForVoice(voiceName: String?): String? = SpeechEngineRouting.engineForVoice(voiceName)

    fun loadInstalledEngines(context: Context): List<TtsEngineOption> {
        val pm = context.packageManager
        val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
        val systemEngines = pm.queryIntentServices(intent, 0)
            .mapNotNull { resolveInfo ->
                val serviceInfo = resolveInfo.serviceInfo ?: return@mapNotNull null
                val label = resolveInfo.loadLabel(pm).toString().ifBlank { serviceInfo.packageName }
                TtsEngineOption(packageName = serviceInfo.packageName, label = label)
            }
            // Samsung's engine does not serve third-party apps, so offering it only
            // gives users a choice that silently fails.
            .filterNot { it.packageName.startsWith("com.samsung.SMT") }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }

        // Studio and Lite are separate choices, so each lists only its own voices
        // instead of one mixed roster.
        fun installed(engine: com.veritas.reader.tts.OfflineEngineType) =
            com.veritas.reader.tts.VoiceModelManager.availableVoices
                .any { it.engineType == engine && com.veritas.reader.tts.VoiceModelManager.isVoiceInstalled(context, it.id) }

        val studio = TtsEngineOption(
            packageName = VERITAS_STUDIO,
            label = if (installed(com.veritas.reader.tts.OfflineEngineType.KOKORO)) "Vern Studio"
            else "Vern Studio (tap to download)"
        )
        val lite = TtsEngineOption(
            packageName = VERITAS_LITE,
            label = if (installed(com.veritas.reader.tts.OfflineEngineType.PIPER)) "Vern Lite"
            else "Vern Lite (tap to download)"
        )
        return listOf(studio, lite,TtsEngineOption(KITTEN,"Kitten")) + systemEngines
    }

    /**
     * Studio (Kokoro) voices first, then Lite (Piper), each alphabetical.
     *
     * The quality and latency figures are the ones the picker displays, so they are
     * the measured reality rather than a flat 500/50 for everything: Studio sounds
     * richer but synthesises at roughly twice real time on mid-range hardware, while
     * Lite runs at about a sixth of real time and never makes the reader wait.
     */
    fun loadVeritasVoices(context: Context, enginePackage: String? = null): List<TtsVoiceOption> {
        val only = when (enginePackage) {
            VERITAS_STUDIO -> com.veritas.reader.tts.OfflineEngineType.KOKORO
            VERITAS_LITE -> com.veritas.reader.tts.OfflineEngineType.PIPER
            KITTEN -> com.veritas.reader.tts.OfflineEngineType.KITTEN
            else -> null
        }
        return com.veritas.reader.tts.VoiceModelManager.availableVoices
            .filter { only == null || it.engineType == only }
            .sortedWith(compareBy({ it.engineType != com.veritas.reader.tts.OfflineEngineType.KOKORO }, { it.name }))
            .map { voice ->
                val isInstalled = com.veritas.reader.tts.VoiceModelManager.isVoiceInstalled(context, voice.id)
                val isStudio = voice.engineType == com.veritas.reader.tts.OfflineEngineType.KOKORO
                TtsVoiceOption(
                    name = voice.id,
                    label = if (isInstalled) voice.name else "${voice.name} (Download Required)",
                    localeTag = voice.localeTag,
                    requiresNetwork = false,
                    quality = if (isStudio) 500 else 400,
                    latency = if (isStudio) 300 else 50,
                    enginePackage = when(voice.engineType) {
                        com.veritas.reader.tts.OfflineEngineType.PIPER -> VERITAS_LITE
                        com.veritas.reader.tts.OfflineEngineType.KITTEN -> KITTEN
                        else -> VERITAS_STUDIO
                    }
                )
            }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    suspend fun loadVoices(context: Context, enginePackage: String): List<TtsVoiceOption> {
        if (isVeritasEngine(enginePackage)) {
            return loadVeritasVoices(context, enginePackage)
        }
        val installedVeritas = if (enginePackage.isBlank()) {
            loadVeritasVoices(context).filter { option ->
                com.veritas.reader.tts.VoiceModelManager.isVoiceInstalled(context, option.name)
            }
        } else emptyList()

        val systemVoices = withTimeoutOrNull(8_000L) {
            suspendCancellableCoroutine { continuation ->
                val engineDeferred = CompletableDeferred<TextToSpeech>()
                val listener = TextToSpeech.OnInitListener { status ->
                    previewScope.launch {
                    val current = engineDeferred.await()
                    if (status == TextToSpeech.SUCCESS) {
                        val voices = current.voices.orEmpty()
                            .map { voice ->
                                val localeTag = voice.locale?.toLanguageTag().orEmpty()
                                TtsVoiceOption(
                                    name = voice.name,
                                    label = VoiceNamingRegistry.resolveHumanName(voice.name, localeTag, voice.isNetworkConnectionRequired),
                                    localeTag = localeTag,
                                    requiresNetwork = voice.isNetworkConnectionRequired,
                                    quality = voice.quality,
                                    latency = voice.latency,
                                    enginePackage = enginePackage
                                )
                            }
                            .distinctBy { it.name }
                            .sortedWith { a, b ->
                                val aEn = a.localeTag.startsWith("en", ignoreCase = true)
                                val bEn = b.localeTag.startsWith("en", ignoreCase = true)
                                val enCompare = when {
                                    aEn && !bEn -> -1
                                    !aEn && bEn -> 1
                                    aEn && bEn -> {
                                        val aUS = a.localeTag.equals("en-US", ignoreCase = true) || a.localeTag.equals("en_US", ignoreCase = true)
                                        val bUS = b.localeTag.equals("en-US", ignoreCase = true) || b.localeTag.equals("en_US", ignoreCase = true)
                                        val aGB = a.localeTag.equals("en-GB", ignoreCase = true) || a.localeTag.equals("en_GB", ignoreCase = true)
                                        val bGB = b.localeTag.equals("en-GB", ignoreCase = true) || b.localeTag.equals("en_GB", ignoreCase = true)
                                        when {
                                            aUS && !bUS -> -1
                                            !aUS && bUS -> 1
                                            aGB && !bGB -> -1
                                            !aGB && bGB -> 1
                                            else -> a.localeTag.compareTo(b.localeTag, ignoreCase = true)
                                        }
                                    }
                                    else -> a.localeTag.compareTo(b.localeTag, ignoreCase = true)
                                }
                                if (enCompare != 0) enCompare
                                else {
                                    val netCompare = a.requiresNetwork.compareTo(b.requiresNetwork)
                                    if (netCompare != 0) netCompare
                                    else a.name.compareTo(b.name, ignoreCase = true)
                                }
                            }
                        runCatching { current.shutdown() }
                        if (continuation.isActive) continuation.resume(voices)
                        else runCatching { current.shutdown() }
                    } else {
                        runCatching { current.shutdown() }
                        if (continuation.isActive) continuation.resumeWithException(IllegalStateException("Could not initialize this voice engine."))
                    }
                }
                }
                val engine = if (enginePackage.isBlank()) {
                    TextToSpeech(context.applicationContext, listener)
                } else {
                    TextToSpeech(context.applicationContext, listener, enginePackage)
                }
                engineDeferred.complete(engine)
                continuation.invokeOnCancellation { runCatching { engine.shutdown() } }
            }
        } ?: emptyList()
        return installedVeritas + systemVoices
    }

    // Cached preview engine. Voice auditioning happens in a settings screen, so one
    // engine at a time is plenty; it is released when the requested voice changes.
    private var previewEngine: com.veritas.reader.tts.TtsEngine? = null
    private var previewEngineVoiceId: String? = null
    private var previewEngineShaping: Boolean? = null
    private var previewKokoroPool: com.veritas.reader.tts.KokoroGraphPool? = null
    private var previewEqualizer: android.media.audiofx.Equalizer? = null
    private var previewTrack: android.media.AudioTrack? = null

    private fun previewEngineFor(
        appContext: Context,
        voiceName: String,
        shaping: Boolean
    ): com.veritas.reader.tts.TtsEngine {
        previewEngine?.let { if (previewEngineVoiceId == voiceName && previewEngineShaping == shaping) return it }
        previewEngine?.shutdown()
        previewEngine = null
        val isPiper = voiceName.contains("piper", ignoreCase = true)
        val engine: com.veritas.reader.tts.TtsEngine = if (isPiper) {
            previewKokoroPool?.close(); previewKokoroPool = null
            com.veritas.reader.tts.PiperEngine(appContext, voiceName, com.veritas.reader.tts.SpeechModelRole.PREVIEW)
        } else if(voiceName.startsWith("kitten_")) {
            previewKokoroPool?.close(); previewKokoroPool = null
            com.veritas.reader.tts.KittenEngine(appContext,voiceName,com.veritas.reader.tts.SpeechModelRole.PREVIEW)
        } else {
            (previewKokoroPool ?: com.veritas.reader.tts.KokoroGraphPool(appContext, com.veritas.reader.tts.SpeechModelRole.PREVIEW).also { previewKokoroPool = it }).voice(voiceName, shaping)
        }
        previewEngine = engine
        previewEngineVoiceId = voiceName
        previewEngineShaping = shaping
        return engine
    }

    private val previewScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default + kotlinx.coroutines.SupervisorJob())
    private var previewJob: kotlinx.coroutines.Job? = null
    private var previewSystemTts: TextToSpeech? = null
    private val previewSynthesisMutex = kotlinx.coroutines.sync.Mutex()
    @Volatile private var previewGeneration = 0
    private val previewHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun releasePreviewTrack() {
        previewTrack?.let { track ->
            runCatching { track.stop() }
            runCatching { track.release() }
        }
        previewTrack = null
    }

    private fun releaseSystemTts() {
        runCatching { previewEqualizer?.release() }; previewEqualizer = null
        previewSystemTts?.let { tts ->
            runCatching { tts.stop() }
            runCatching { tts.shutdown() }
        }
        previewSystemTts = null
    }

    /** Frees the cached preview engine, active preview coroutine, and any track still holding its audio. */
    fun releasePreviewEngine() {
        previewGeneration++
        previewJob?.cancel()
        previewJob = null
        releasePreviewTrack()
        releaseSystemTts()
        val generation = previewGeneration
        previewScope.launch {
            previewSynthesisMutex.withLock {
                if (generation == previewGeneration) {
                    previewEngine?.shutdown()
                    previewEngine = null
                    previewEngineVoiceId = null
                    previewKokoroPool?.close(); previewKokoroPool = null
                }
            }
        }
    }

    fun previewVoice(
        context: Context,
        enginePackage: String,
        voiceName: String,
        text: String = "This is a preview of the selected voice.",
        rate: Float = 1.0f,
        pitch: Float = 1.0f,
        voiceShaping: Boolean? = null,
        onFinished: (String?) -> Unit = {}
    ) {
        val generation = ++previewGeneration
        val resolvedRate = SpeechDelivery.rate(rate)
        val resolvedPitch = SpeechDelivery.pitch(pitch)
        val shaping = voiceShaping ?: DocumentRepository(context).loadVoiceSettings().voiceShaping
        fun finish(error: String? = null) {
            previewHandler.post { if (generation == previewGeneration) onFinished(error) }
        }

        // Cancel previous preview immediately so multiple previews never overlap
        previewJob?.cancel()
        releasePreviewTrack()
        releaseSystemTts()

        val isVeritas = isVeritasVoice(voiceName) || isVeritasEngine(enginePackage)
        if (isVeritas) {
            previewJob = previewScope.launch {
                // Auditioning voices used to build a whole engine per tap — a 114MB
                // model load and teardown to speak one phrase. Keep the last one and
                // only rebuild when the voice actually changes.
                try {
                val synthesized = previewSynthesisMutex.withLock {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val ttsEngine = previewEngineFor(context.applicationContext, voiceName, shaping)
                    if (!ttsEngine.awaitReady()) null else ttsEngine.synthesize(text, resolvedRate, resolvedPitch)?.let { it to ttsEngine.sampleRate }
                }
                if (synthesized == null) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        android.widget.Toast.makeText(
                            context.applicationContext,
                            com.veritas.reader.AppText.get(context.applicationContext, com.veritas.reader.R.string.toast_voice_not_downloaded),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                    finish("Download this voice model in Settings before previewing it.")
                    return@launch
                }
                val (pcm, sampleRate) = synthesized
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (generation != previewGeneration) return@launch
                if (pcm.isNotEmpty()) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    if (generation != previewGeneration) return@withContext
                    releasePreviewTrack()
                    val audioTrack = android.media.AudioTrack.Builder()
                        .setAudioAttributes(
                            android.media.AudioAttributes.Builder()
                                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        .setAudioFormat(
                            android.media.AudioFormat.Builder()
                                .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(sampleRate)
                                .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setBufferSizeInBytes(pcm.size * 2)
                        .setTransferMode(android.media.AudioTrack.MODE_STATIC)
                        .build()
                    audioTrack.write(pcm, 0, pcm.size)
                    previewTrack = audioTrack
                    audioTrack.setNotificationMarkerPosition(pcm.size)
                    audioTrack.setPlaybackPositionUpdateListener(object : android.media.AudioTrack.OnPlaybackPositionUpdateListener {
                        override fun onPeriodicNotification(track: android.media.AudioTrack?) = Unit
                        override fun onMarkerReached(track: android.media.AudioTrack?) {
                            if (generation == previewGeneration && previewTrack === audioTrack) {
                                releasePreviewTrack()
                                finish()
                            }
                        }
                    }, previewHandler)
                    audioTrack.play()
                    }
                } else {
                    finish("Voice synthesis failed. Check the downloaded voice model.")
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        android.widget.Toast.makeText(
                            context.applicationContext,
                            com.veritas.reader.AppText.get(context.applicationContext, com.veritas.reader.R.string.toast_voice_preview_failed),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (busy: com.veritas.reader.tts.SpeechModelBusyException) { finish(busy.message) }
                catch (failure: Exception) { finish("Could not play this voice. Check the voice model and try again.") }
            }
            return
        }

        var engine: TextToSpeech? = null
        val listener = TextToSpeech.OnInitListener { status ->
            previewHandler.post {
            if (generation != previewGeneration || previewSystemTts !== engine) return@post
            if (status == TextToSpeech.SUCCESS) {
                if (voiceName.isNotBlank() && engine?.voices.orEmpty().none { it.name == voiceName }) {
                    releaseSystemTts(); finish("This voice is unavailable. Choose another voice in Voice Studio."); return@post
                }
                engine?.voices?.firstOrNull { it.name == voiceName }?.let { voice ->
                    engine?.voice = voice
                }
                if (engine?.let { VoiceConfigurator.applyDelivery(it, resolvedRate, resolvedPitch) } != true) {
                    releaseSystemTts(); finish("The speech engine could not apply the selected speed or pitch."); return@post
                }
                engine?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        previewHandler.post {
                            if (generation == previewGeneration && previewSystemTts === engine) {
                                releaseSystemTts()
                                finish()
                            }
                        }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        previewHandler.post {
                            if (generation == previewGeneration && previewSystemTts === engine) {
                                releaseSystemTts()
                                finish("The speech engine could not play this voice.")
                            }
                        }
                    }
                })
                val params = android.os.Bundle()
                if (shaping) runCatching {
                    val audio = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
                    val session = audio.generateAudioSessionId()
                    previewEqualizer = SpeechEqualizer.create(session)
                    params.putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID, session)
                }.onFailure { android.util.Log.w("VeritasSystemTts", "Preview EQ unavailable", it) }
                if (engine?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "preview") == TextToSpeech.ERROR) {
                    releaseSystemTts(); finish("The speech engine could not play this voice.")
                }
            } else {
                runCatching { engine?.shutdown() }
                finish("The speech engine could not be started.")
            }
        }
        }
        engine = if (enginePackage.isBlank()) {
            TextToSpeech(context.applicationContext, listener)
        } else {
            TextToSpeech(context.applicationContext, listener, enginePackage)
        }
        previewSystemTts = engine
    }
}

object VoiceConfigurator {
    internal fun applyDelivery(tts: TextToSpeech, rate: Float, pitch: Float): Boolean =
        SpeechDelivery.applyResolved(rate, pitch,
            { tts.setSpeechRate(it) == TextToSpeech.SUCCESS }, { tts.setPitch(it) == TextToSpeech.SUCCESS })

    internal data class Activation(val languageStatus: Int, val message: String)

    fun apply(tts: TextToSpeech, settings: VoiceSettings): String = activate(tts, settings).message

    internal fun activate(tts: TextToSpeech, settings: VoiceSettings): Activation {
        val locale = settings.localeTag.takeIf { it.isNotBlank() }?.let { Locale.forLanguageTag(it) }
            ?: tts.defaultVoice?.locale ?: AppLanguages.systemSpeechLocale()
        val languageStatus = tts.setLanguage(locale)
        val selectedVoice = settings.voiceName.takeIf { it.isNotBlank() }
            ?.let { name -> tts.voices?.firstOrNull { it.name == name } }
        if (selectedVoice != null) {
            tts.voice = selectedVoice
        }
        val message = when (languageStatus) {
            TextToSpeech.LANG_MISSING_DATA -> "Voice data is missing for ${locale.displayLanguage}."
            TextToSpeech.LANG_NOT_SUPPORTED -> "${locale.displayLanguage} is not supported by this TTS engine."
            else -> "Voice ready: ${settings.displayName}."
        }
        return Activation(languageStatus, message)
    }
}

object TutorialSpeaker {
    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private data class Preview(val text: String, val speed: Float, val pitch: Float)
    private var pendingText: Preview? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var utteranceId = ""
    private var initializationGeneration = 0
    var previewActive by androidx.compose.runtime.mutableStateOf(false)
        private set
    var previewError by androidx.compose.runtime.mutableStateOf<String?>(null)
        private set

    fun init(context: Context) {
        if (tts == null) {
            val generation = ++initializationGeneration
            tts = TextToSpeech(context.applicationContext) { status ->
                if (generation != initializationGeneration) return@TextToSpeech
                if (status == TextToSpeech.SUCCESS) {
                    isInitialized = true
                    tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                        override fun onStart(id: String?) = Unit
                        override fun onDone(id: String?) { finish(id, null) }
                        @Deprecated("Legacy TTS callback")
                        override fun onError(id: String?) { finish(id, "This voice could not play the preview.") }
                        override fun onError(id: String?, errorCode: Int) { finish(id, "This voice could not play the preview.") }
                        override fun onStop(id: String?, interrupted: Boolean) { finish(id, null) }
                    })
                    pendingText?.let { preview ->
                        pendingText = null
                        speakWithTuning(preview.text, preview.speed, preview.pitch)
                    }
                } else {
                    pendingText = null
                    previewActive = false
                    previewError = "No speech engine is available. Install or enable one in Android settings."
                }
            }
        }
    }

    fun speak(text: String) {
        speakWithTuning(text, 1.0f, 1.0f)
    }

    fun speakWithTuning(text: String, speed: Float = 1.0f, pitch: Float = 1.0f) {
        val safeSpeed = SpeechDelivery.tutorialRate(speed)
        val safePitch = SpeechDelivery.tutorialPitch(pitch)
        if (text.isBlank()) return
        previewError = null
        previewActive = true
        utteranceId = java.util.UUID.randomUUID().toString()
        if (tts != null && isInitialized) {
            if (tts?.setSpeechRate(safeSpeed) != TextToSpeech.SUCCESS || tts?.setPitch(safePitch) != TextToSpeech.SUCCESS) {
                previewActive = false
                previewError = "The speech engine could not apply the selected speed or pitch."
                return
            }
            if (tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId) == TextToSpeech.ERROR) {
                previewActive = false
                previewError = "This voice could not play the preview."
            }
        } else {
            pendingText = Preview(text, safeSpeed, safePitch)
        }
    }

    private fun finish(id: String?, error: String?) {
        mainHandler.post {
            if (id == utteranceId) { previewActive = false; previewError = error }
        }
    }

    fun isSpeaking(): Boolean {
        return tts?.isSpeaking == true
    }

    fun stop() {
        pendingText = null
        utteranceId = ""
        previewActive = false
        if (tts != null && isInitialized) {
            tts?.stop()
        }
    }

    fun shutdown() {
        initializationGeneration++
        stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
    }
}

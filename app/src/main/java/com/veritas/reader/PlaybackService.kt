package com.veritas.reader

import android.content.Intent
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.veritas.reader.tts.PageContinuation
import java.util.UUID

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    internal val serviceJob = SupervisorJob()
    internal val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    internal val cloudVoicePlayer by lazy { CloudVoicePlayer(applicationContext, serviceScope) }
    internal var cloudFallbackForSession = false
    internal fun usesCloudVoice(): Boolean = !cloudFallbackForSession && CloudVoiceStore.load(applicationContext).enabled
    internal fun playbackVoiceSettings(): VoiceSettings = if (usesCloudVoice() ||
        (cloudFallbackForSession && CloudVoiceStore.load(applicationContext).enabled))
        VoiceSettings() else repository.loadVoiceSettings()
    private val speechMeter = SystemSpeechMeter(serviceScope) {
        PlaybackStateStore.voiceAmplitude = if (PlaybackStateStore.isPlaying) it else 0f
    }

    internal val TAG_TTS = "VeritasSystemTts"
    internal lateinit var repository: DocumentRepository
    internal var mediaSession: MediaSession? = null
    internal var mediaSessionPlayer: VeritasMediaSessionPlayer? = null
    internal val mainHandler = Handler(Looper.getMainLooper())

    internal var tts: TextToSpeech? = null
    internal var ttsReady = false
    internal var pendingSpeak = false
    internal var pendingSelectionText: String? = null
    internal var activeEnginePackage: String? = null
    internal var engineSetupGeneration = 0
    internal var retiringAudioBuffer: com.veritas.reader.tts.VeritasAudioBuffer? = null

    internal var activeDocument: SavedDocument? = null
    // Slide number per chunk for PPTX docs (null otherwise): drives the short
    // silence beats at slide transitions and after slide titles.
    internal var chunkPageNumbers: IntArray? = null
    internal var transientPlaybackSettings = false
    internal var lastSavedRate = Float.NaN
    internal var lastSavedPitch = Float.NaN
    internal var chunks: List<String> = emptyList()
    internal var speechContentRevision = ""
    private var narrationCues: List<NarrationCue> = emptyList()
    private var curatedSpeakerLabels = false
    /** The sentence model of [activeDocument], so section ends are found without reading the book again. */
    private var activeReadingModel: ReaderTextModel? = null
    /** The words of pictures by the sentence they are read after, for the pages prepared so far. */
    internal val pictureSpeech = HashMap<Int, List<PictureWords>>()
    private val picturePages = HashSet<Int>()
    private var pictureWordsJob: kotlinx.coroutines.Job? = null

    /** A book read and split off the main thread, waiting for [loadDocument] to take it. */
    private class PreparedText(val id: String, val fileName: String, val charCount: Int, val text: String,
        val model: ReaderTextModel, val chunks: List<String>, val revision: String, val cues: List<NarrationCue>)
    @Volatile private var preparedText: PreparedText? = null
    internal var documentLoadJob: Job? = null

    /**
     * Runs [then] once [documentId] can be loaded without touching the disk on the main thread.
     * A book that is already loaded continues at once; any other is read and split on a
     * background thread first. A newer request, pause or stop drops the waiting one.
     */
    internal fun whenDocumentReady(documentId: String, then: () -> Unit) {
        documentLoadJob?.cancel()
        documentLoadJob = null
        if (isLoaded(documentId, repository.findDocument(documentId))) { then(); return }
        documentLoadJob = serviceScope.launch {
            // A failure here only means loadDocument reads the book itself and reports what went wrong.
            withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val doc = repository.findDocument(documentId) ?: return@runCatchingCancellable
                    val text = repository.readText(doc)
                    val model = ReaderTextModelCache.get(doc.id, text, doc.pageCount)
                    // Finding who speaks reads every sentence of the book. On the main thread a long book froze Vern
                    // until Android offered to close it (a reader's report from Google Play, 28 December 2026).
                    val sentences = model.sentences.map { it.text }
                    preparedText = PreparedText(doc.id, doc.fileName, doc.charCount, text, model, sentences, SpeechPlan.revision(sentences), LiteraryDialogue.cues(model.sentences))
                }.onFailure { Log.w(TAG_TTS, "Could not prepare the book off the main thread", it) }
            }
            documentLoadJob = null
            then()
        }
    }

    /** True when a book was still being read for a play request; that request is dropped. */
    private fun cancelPendingDocumentLoad(): Boolean {
        val pending = documentLoadJob?.isActive == true
        documentLoadJob?.cancel()
        documentLoadJob = null
        if (pending) PlaybackStateStore.finishPreparing()
        return pending
    }

    /**
     * Keeps the processor awake while Vern reads (16 December 2026). Between two sentences a neural voice is still
     * making the next one while nothing plays; with the screen off Android could put the processor to sleep there,
     * and the reader heard long pauses. Renewed at every sentence with a time limit, released on pause and stop.
     */
    private val playbackWakeLock by lazy {
        (getSystemService(POWER_SERVICE) as android.os.PowerManager)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "Vern:reading-aloud").apply { setReferenceCounted(false) }
    }

    internal fun holdPlaybackWakeLock() = runCatching { playbackWakeLock.acquire(15 * 60_000L) }

    internal fun releasePlaybackWakeLock() = runCatching { if (playbackWakeLock.isHeld) playbackWakeLock.release() }

    /** Saves the place off the main thread, in order, and outliving the service if it stops. */
    internal fun persistProgress(index: Int) {
        val doc = activeDocument ?: return
        // Playback was told to forget this book: its place is already saved, and the index is back at 0.
        if (PlaybackStateStore.activeDocumentId != doc.id) return
        PlaybackProgressWriter.save(repository, doc, index)
    }

    /** Cast voices that failed to load for this book. Their characters fall back to the reading voice. */
    private val unavailableCastVoices = mutableSetOf<String>()
    private var castSettingsSeen = 0
    private var partSourceStart = 0
    internal var partVoice: VoiceSettings? = null

    /** The cast of the book being read. Choosing new voices gives every voice another chance. */
    internal fun narrationSettings(): NarrationSettings {
        val settings = repository.loadNarrationSettings().forBook(activeDocument?.id)
        val revision = settings.hashCode()
        if (revision != castSettingsSeen) { castSettingsSeen = revision; unavailableCastVoices.clear() }
        return settings.withoutVoices(unavailableCastVoices)
    }

    /** True when [settings] is a character's voice: playback carries on in the reading voice instead of stopping. */
    internal fun replaceMissingCastVoice(settings: VoiceSettings): Boolean {
        if (speechParts?.selection == true || settings.voiceName.isBlank() ||
            settings.voiceName == playbackVoiceSettings().voiceName || !unavailableCastVoices.add(settings.voiceName)) return false
        Log.w(TAG, "Cast voice ${settings.voiceName} is unavailable; using the reading voice")
        pendingSpeak = false
        pendingPartStart = null
        val index = PlaybackStateStore.currentIndex
        val offset = partSourceStart
        mainHandler.post {
            if (PlaybackStateStore.isPlaying && PlaybackStateStore.currentIndex == index) {
                pendingJumpCharOffset = offset
                speakCurrent()
            }
        }
        return true
    }

    internal fun literaryTurnPauseMs(index: Int): Long {
        val settings = narrationSettings()
        val detect = settings.enabled && settings.dialogueDetection
        return LiteraryDialogue.transitionPause(narrationCues.getOrNull(index - 1), narrationCues.getOrNull(index),
            detectDialogue = detect, stripLabels = curatedSpeakerLabels || detect)
    }
    internal var artworkDocumentId: String? = null
    internal var notificationArtwork: Bitmap? = null
    internal var artworkBytes: ByteArray? = null
    internal var artworkBytesDocumentId: String? = null
    internal var defaultAppArtwork: Bitmap? = null
    internal val notificationTurn = ShowOnChange(15_000)
    internal val sessionLabelTurn = ShowOnChange(15_000)
    internal val widgetTurn = ShowOnChange(60_000)
    internal var sessionLabel = ""
    internal var isCoverLoading = false
    internal var activeTtsRate = Float.NaN
    internal var activeTtsPitch = Float.NaN
    internal var queuedChunkUtteranceId: String? = null
    internal var queuedChunkIndex = -1
    internal var queuedChunkSpeechText = ""
    internal var queuedChunkBaseOffset = 0
    internal var queuedSpokenText: SpokenText? = null
    internal var queuedRunOn: SpeechRunOn? = null
    internal var activeChunkUtteranceId: String? = null
    internal var activeChunkIndex = -1
    /**
     * Utterances playback has already moved past, whose completion must not advance.
     *
     * onRangeStart promotes the pre-queued sentence the instant the engine starts
     * speaking it, so the previous sentence's onDone always arrives after playback has
     * already moved on. Advancing on it calls speak() with QUEUE_FLUSH over audio that
     * is mid-word, cutting it off and restarting it — the stammer.
     *
     * A single slot was not enough: promotions can outrun onDone callbacks, so more
     * than one retired utterance can be in flight and the older one fell through.
     */
    internal val retiredUtteranceIds = LinkedHashSet<String>()

    internal fun retireUtterance(id: String?) {
        if (id == null) return
        speechMeter.finish(id)
        retiredUtteranceIds.add(id)
        while (retiredUtteranceIds.size > 16) {
            retiredUtteranceIds.remove(retiredUtteranceIds.first())
        }
    }

    internal var veritasAudioBuffer: com.veritas.reader.tts.VeritasAudioBuffer? = null
    internal var veritasAudioOutput: com.veritas.reader.tts.PcmAudioOutput? = null
    internal var veritasAudioVoiceId: String? = null
    internal var veritasVoiceShaping: Boolean? = null
    internal var activeChunkSpeechText = ""
    internal var activeChunkBaseOffset = 0
    internal var activeSpokenText: SpokenText? = null
    /** The rest of the active sentence on the next page, in the same utterance; null once the voice is in it. */
    internal var activeRunOn: SpeechRunOn? = null
    /** Where [activeSpokenText] starts in its utterance; above 0 only inside a joined sentence's second piece. */
    internal var activeSpokenShift = 0
    /** Null until the engine shows whether it reports words. Without them the highlight cannot cross a join. */
    internal var engineReportsWords: Boolean? = null
    internal var speechParts: SpeechPartSequence? = null
    internal var pendingPartStart: (() -> Unit)? = null
    private var skippedSectionAdvance: Runnable? = null

    internal fun cancelSpeechParts() {
        pendingPartStart = null
        cloudVoicePlayer.stop()
        skippedSectionAdvance?.let(mainHandler::removeCallbacks)
        skippedSectionAdvance = null
        speechMeter.finish(speechParts?.utteranceId)
        speechParts?.cancel()
        speechParts = null
        PlaybackStateStore.pictureReading = null
        // This also runs during ordinary completion cleanup. Finishing the meter must
        // not classify that successfully completed utterance as a stale callback.
        speechMeter.finish(activeChunkUtteranceId)
        activeChunkUtteranceId = null
        clearQueuedChunk()
    }
    internal var spokenCharOffset = 0
    /** True when [spokenCharOffset] is estimated from audio length (neural voices), not reported word by word. */
    internal var spokenOffsetEstimated = false
    internal var spokenWordCount = 0
    internal var resumeDocumentId: String? = null
    internal var resumeChunkIndex = -1
    internal var resumeCharOffset = 0
    internal var resumeWordCount = 0
    internal var pendingJumpCharOffset: Int? = null
    internal var sleepTimerRunnable: Runnable? = null

    internal var audioFocusRequest: android.media.AudioFocusRequest? = null
    internal var pausedDueToTransientFocusLoss = false
    internal val audioManager by lazy { getSystemService(AUDIO_SERVICE) as android.media.AudioManager }

    internal var ttsSessionId: Int = android.media.AudioManager.ERROR
    internal var ttsEqualizer: android.media.audiofx.Equalizer? = null
    internal var sleepFadeVolume: Float = 1.0f

    internal var sensorManager: SensorManager? = null
    internal var accelerometer: Sensor? = null
    internal var lastShakeTimestamp = 0L
    internal var lastAcceleration = 0f
    internal var currentAcceleration = 0f
    internal var shakeAcceleration = 0f
    internal var isShakeListenerRegistered = false

    internal val shakeEventListener by lazy { createShakeEventListener() }
    internal val sleepTimerTicker by lazy { createSleepTimerTicker() }
    internal val noisyReceiver by lazy { createNoisyReceiver() }

    override fun onCreate() {
        super.onCreate()
        repository = DocumentRepository(applicationContext)
        ReadingSessionTracker.get(applicationContext)
        PlaybackStateStore.restoreFromPersistence(applicationContext)
        PlaybackStateStore.queueCount = repository.loadQueueDocuments().size
        createNotificationChannel()
        setupMediaSession()
        registerNoisyReceiver()
        // If the process died while a sleep timer was running, restore it from prefs
        // so the timer survives instead of silently disappearing.
        if (PlaybackStateStore.activeSleepTimerSnapshot() == null) {
            repository.loadPersistedSleepTimer()?.let { persisted ->
                PlaybackStateStore.sleepTimerDurationMillis = persisted.durationMillis
                PlaybackStateStore.sleepTimerEndsAtMillis = persisted.endsAtMillis
                PlaybackStateStore.sleepTimerActionName = persisted.action.name
                PlaybackStateStore.sleepTimerStopAtEndOfSection = persisted.stopAtEndOfSection
            }
        }
        scheduleSleepTimerFromStore()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        if (controllerInfo.isTrusted) mediaSession else null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Media3 handles system/headset commands. Private application commands
        // must carry our capability; exported service delivery has no caller UID.
        if (intent != null && intent.action != Intent.ACTION_MEDIA_BUTTON &&
            !PlaybackCommandSecurity.isAuthorized(this, intent)) {
            if (!PlaybackStateStore.isForegroundActive) stopSelf(startId)
            return START_NOT_STICKY
        }
        super.onStartCommand(intent, flags, startId)
        // Satisfy the Android foreground service requirement immediately (Android 12, 14, 15, 16)
        startForegroundNow()

        if (intent == null) {
            // Process was killed and restarted by system via START_STICKY.
            // If nothing is playing or queued, tear down cleanly after meeting system foreground requirement.
            if (!PlaybackStateStore.isPlaying && activeDocument == null && PlaybackStateStore.activeDocumentId == null) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }

        val action = intent?.action
        when (action) {
            PlaybackActions.ACTION_PLAY -> handlePlay(intent.extras)
            PlaybackActions.ACTION_PAUSE -> {
                val target = intent.getStringExtra(PlaybackActions.EXTRA_DOCUMENT_ID)
                // A book still being read for Play has not become activeDocument yet.
                if (target == null || activeDocument?.id == target ||
                    (documentLoadJob?.isActive == true && PlaybackStateStore.isPreparingFor(target))) {
                    pauseSpeech()
                    if (intent.getBooleanExtra(PlaybackActions.EXTRA_END_TRANSIENT_SETTINGS, false)) {
                        transientPlaybackSettings = false
                        PlaybackStateStore.rate = intent.getFloatExtra(PlaybackActions.EXTRA_RATE, PlaybackStateStore.rate)
                        PlaybackStateStore.pitch = intent.getFloatExtra(PlaybackActions.EXTRA_PITCH, PlaybackStateStore.pitch)
                        updateMediaSessionState()
                    }
                }
            }
            PlaybackActions.ACTION_STOP -> stopSpeechAndService()
            PlaybackActions.ACTION_NEXT -> moveBy(1)
            PlaybackActions.ACTION_PREVIOUS -> moveBy(-1)
            PlaybackActions.ACTION_JUMP_TO -> handleJump(intent.extras)
            PlaybackActions.ACTION_SPEAK_SELECTION -> handleSpeakSelection(intent.extras)
            PlaybackActions.ACTION_UPDATE_PLAYBACK_SETTINGS -> handlePlaybackSettingsUpdate(intent.extras)
            PlaybackActions.ACTION_SET_SLEEP_TIMER -> handleSetSleepTimer(intent.extras)
            PlaybackActions.ACTION_CANCEL_SLEEP_TIMER -> cancelSleepTimer(pbText(R.string.pb_sleep_cancelled))
            // ACTION_MEDIA_BUTTON is intentionally NOT handled here. MediaSessionService's
            // super.onStartCommand() already routes hardware/Bluetooth media keys through the
            // MediaSession to this service's Player (VeritasMediaSessionPlayer), which maps
            // play/pause/next/previous/stop to the controller.
            else -> refreshForegroundNotification()
        }
        return START_STICKY
    }

    internal fun handlePlay(extras: Bundle?) {
        cloudFallbackForSession = false
        transientPlaybackSettings = extras?.getBoolean(PlaybackActions.EXTRA_TRANSIENT_SETTINGS, false) ?: false
        val documentId = extras?.getString(PlaybackActions.EXTRA_DOCUMENT_ID)
            ?: PlaybackStateStore.activeDocumentId
            ?: repository.loadQueueDocuments().firstOrNull()?.id
            ?: run { PlaybackStateStore.finishPreparing(); return }
        val startIndex = extras?.getInt(PlaybackActions.EXTRA_START_INDEX, PlaybackStateStore.currentIndex)
            ?: PlaybackStateStore.currentIndex
        val charOffset = extras?.getInt(PlaybackActions.EXTRA_CHAR_OFFSET, -1).takeIf { it != null && it >= 0 }

        applyRequestedDelivery(extras)

        pausedDueToTransientFocusLoss = false
        PlaybackStateStore.beginPreparing(documentId)
        // A fresh PLAY command is also how live voice/pronunciation edits restart the
        // current section. Drop audio synthesized using the previous configuration.
        cancelSpeechParts()
        tts?.stop()
        veritasAudioBuffer?.flush()
        // From the notification, a widget or headphones the book may not be open yet:
        // reading and splitting it here on the main thread could freeze the phone.
        whenDocumentReady(documentId) { continuePlay(extras, documentId, startIndex, charOffset) }
    }

    private fun continuePlay(extras: Bundle?, documentId: String, startIndex: Int, charOffset: Int?) {
        if (!loadDocument(documentId, startIndex)) {
            PlaybackStateStore.finishPreparing()
            updateMediaSessionState()
            return
        }

        // Explicit controls override remembered document settings on a cold load.
        if (extras?.containsKey(PlaybackActions.EXTRA_RATE) == true)
            PlaybackStateStore.rate = SpeechDelivery.userRate(extras.getFloat(PlaybackActions.EXTRA_RATE), PlaybackStateStore.rate)
        if (extras?.containsKey(PlaybackActions.EXTRA_PITCH) == true)
            PlaybackStateStore.pitch = SpeechDelivery.userPitch(extras.getFloat(PlaybackActions.EXTRA_PITCH), PlaybackStateStore.pitch)

        pendingJumpCharOffset = charOffset
        PlaybackStateStore.isPlaying = true
        PlaybackStateStore.isForegroundActive = true
        PlaybackStateStore.showStatus(pbText(R.string.pb_preparing), PlaybackStatusKind.PREPARING)
        if (!requestAudioFocus()) {
            pauseSpeech(pbText(R.string.pb_waiting_focus))
            return
        }
        startForegroundNow()
        runCatching { ensureTtsReadyAndSpeak() }.onFailure {
            handleTtsFailure(pbText(R.string.pb_voice_start_failed))
        }
    }

    private fun handleJump(extras: Bundle?) {
        ReadingSessionTracker.get(applicationContext).seek()
        val documentId = extras?.getString(PlaybackActions.EXTRA_DOCUMENT_ID)
            ?: PlaybackStateStore.activeDocumentId
            ?: return
        val index = extras?.getInt(PlaybackActions.EXTRA_START_INDEX, PlaybackStateStore.currentIndex)
            ?: PlaybackStateStore.currentIndex
        val charOffset = extras?.getInt(PlaybackActions.EXTRA_CHAR_OFFSET, -1).takeIf { it != null && it >= 0 }

        val wasPlaying = PlaybackStateStore.isPlaying
        whenDocumentReady(documentId) { continueJump(extras, documentId, index, charOffset, wasPlaying) }
    }

    private fun continueJump(extras: Bundle?, documentId: String, index: Int, charOffset: Int?, wasPlaying: Boolean) {
        if (!loadDocument(documentId, index)) return
        persistProgress(PlaybackStateStore.currentIndex)

        pendingJumpCharOffset = charOffset
        if (wasPlaying || charOffset != null) {
            // Jumping can be the first playback action after service creation.
            // Use the same focus/voice initialization path as Play.
            handlePlay(extras)
        } else {
            refreshForegroundNotification()
        }
    }

    private fun handleSpeakSelection(extras: Bundle?) {
        val selection = extras?.getString(PlaybackActions.EXTRA_SELECTION_TEXT)
            .orEmpty()
        if (selection.isBlank()) return
        applyRequestedDelivery(null)
        if (PlaybackStateStore.isPlaying) rememberPausePoint()
        cancelSpeechParts()
        tts?.stop()
        PlaybackStateStore.speechPosition = null
        // The neural engine writes directly to AudioTrack, so stopping only platform TTS
        // leaves the previous reading audible beneath the selection preview.
        veritasAudioBuffer?.flush()
        PlaybackStateStore.isPlaying = false
        if (!requestAudioFocus()) {
            finishSelection(pbText(R.string.pb_sound_busy))
            return
        }
        ensureTtsReadyAndSpeakSelection(selection)
    }

    private fun applyRequestedDelivery(extras: Bundle?) {
        PlaybackStateStore.rate = SpeechDelivery.userRate(
            extras?.getFloat(PlaybackActions.EXTRA_RATE, PlaybackStateStore.rate) ?: PlaybackStateStore.rate, PlaybackStateStore.rate)
        PlaybackStateStore.pitch = SpeechDelivery.userPitch(
            extras?.getFloat(PlaybackActions.EXTRA_PITCH, PlaybackStateStore.pitch) ?: PlaybackStateStore.pitch, PlaybackStateStore.pitch)
    }

    private fun handlePlaybackSettingsUpdate(extras: Bundle?) {
        if (speechParts?.selection == true) {
            cancelSpeechParts()
            tts?.stop()
            abandonAudioFocus()
            PlaybackStateStore.statusMessage = pbText(R.string.pb_settings_updated)
        }
        applyRequestedDelivery(extras)
        if (!transientPlaybackSettings) activeDocument?.let { repository.saveDocVoiceMemory(it.id, PlaybackStateStore.rate, PlaybackStateStore.pitch) }
        lastSavedRate = PlaybackStateStore.rate
        lastSavedPitch = PlaybackStateStore.pitch
        veritasAudioBuffer?.flush()
        if (PlaybackStateStore.isPlaying) {
            speakCurrent()
        } else {
            updateMediaSessionState()
            refreshForegroundNotification()
        }
    }

    private fun handleSetSleepTimer(extras: Bundle?) {
        val durationMillis = extras?.getLong(PlaybackActions.EXTRA_SLEEP_TIMER_DURATION_MILLIS, 0L) ?: 0L
        val action = VeritasSleepTimerAction.fromName(extras?.getString(PlaybackActions.EXTRA_SLEEP_TIMER_ACTION))
        val stopAtEndOfSection = extras?.getBoolean(PlaybackActions.EXTRA_SLEEP_TIMER_STOP_AT_END_OF_SECTION, false) ?: false
        val request = runCatching {
            VeritasSleepTimerRequest(durationMillis = durationMillis, action = action, stopAtEndOfSection = stopAtEndOfSection)
        }.getOrNull()

        if (request == null) {
            cancelSleepTimer(pbText(R.string.pb_sleep_failed))
            return
        }

        PlaybackStateStore.setSleepTimer(request)
        repository.saveSleepTimerState(
            durationMillis = PlaybackStateStore.sleepTimerDurationMillis,
            endsAtMillis = PlaybackStateStore.sleepTimerEndsAtMillis,
            actionName = PlaybackStateStore.sleepTimerActionName,
            stopAtEndOfSection = PlaybackStateStore.sleepTimerStopAtEndOfSection
        )
        scheduleSleepTimerFromStore()
        PlaybackStateStore.statusMessage = if (stopAtEndOfSection) {
            pbText(R.string.pb_sleep_end_of_section)
        } else {
            pbText(R.string.pb_sleep_set_for, VeritasSleepTimerFormatter.formatDuration(this, request.durationMillis))
        }
        updateMediaSessionState()
        refreshForegroundNotification()
    }

    /** False also for a book that grew while it was being read, as an import adds its pages. */
    private fun isLoaded(documentId: String, doc: SavedDocument?): Boolean = activeDocument?.let { loaded ->
        loaded.id == documentId && chunks.isNotEmpty() && doc != null &&
            loaded.fileName == doc.fileName && loaded.charCount == doc.charCount &&
            loaded.chunkCount == doc.chunkCount && loaded.partial == doc.partial
    } == true

    /** True when the book is loaded as it is now. Otherwise it is read in the background, and [again] runs after it. */
    private fun loadedOrLater(documentId: String, again: () -> Unit): Boolean {
        if (isLoaded(documentId, repository.findDocument(documentId))) return true
        whenDocumentReady(documentId) {
            if (loadDocument(documentId, PlaybackStateStore.currentIndex)) again() else finishPlayback(PlaybackStateStore.statusMessage)
        }
        return false
    }

    internal fun loadDocument(documentId: String, requestedIndex: Int): Boolean {
        val doc = repository.findDocument(documentId)
        val existingLoaded = isLoaded(documentId, doc)
        if (doc == null) {
            PlaybackStateStore.showStatus(pbText(R.string.pb_reading_missing), PlaybackStatusKind.PROBLEM)
            return false
        }

        if (!existingLoaded) {
            // PCM cache keys are sentence indexes, not document IDs. Do not allow a cached
            // sentence from a previous reading to be reused after switching documents.
            veritasAudioBuffer?.flush()
            val prepared = preparedText?.takeIf { it.id == doc.id && it.fileName == doc.fileName && it.charCount == doc.charCount }
            val rawText = prepared?.text ?: repository.readText(doc)
            preparedText = null
            // The reader's own model: without the page count, a scan or an edited book is split at
            // different places and the voice runs ahead of, or behind, the highlighted sentence.
            val readingModel = prepared?.model ?: ReaderTextModelCache.get(doc.id, rawText, doc.pageCount)
            activeReadingModel = readingModel
            pictureWordsJob?.cancel(); pictureSpeech.clear(); picturePages.clear()
            chunks = prepared?.chunks ?: readingModel.sentences.map { it.text }
            speechContentRevision = prepared?.revision ?: SpeechPlan.revision(chunks)
            narrationCues = prepared?.cues ?: LiteraryDialogue.cues(readingModel.sentences)
            curatedSpeakerLabels = doc.catalogId.substringBefore(':') == "classic_pilgrims_progress" ||
                (doc.sourceLabel.contains("classic", ignoreCase = true) && doc.title.contains("Pilgrim", ignoreCase = true))
            // Restore this document's remembered narration pace (if any).
            if (!transientPlaybackSettings) repository.loadDocVoiceMemory(doc.id)?.let { (rate, pitch) ->
                PlaybackStateStore.rate = rate
                PlaybackStateStore.pitch = pitch
            }
            chunkPageNumbers = if (doc.sourceLabel == "PPTX") {
                IntArray(readingModel.sentences.size) { readingModel.sentences[it].pageNumber }
            } else null
            activeDocument = doc
            // After a restart the place inside a sentence exists only on disk, so loading its book must not erase it.
            val savedPlace = repository.loadPersistedResumePoint()?.takeIf { it.documentId == doc.id }
            clearResumePoint()
            savedPlace?.let { repository.savePersistedResumePoint(it.documentId, it.chunkIndex, it.charOffset, it.wordCount) }
            if (artworkDocumentId != doc.id) {
                artworkDocumentId = null
                notificationArtwork = null
                artworkBytes = null
                artworkBytesDocumentId = null
            }
        }

        if (chunks.isEmpty()) {
            PlaybackStateStore.showStatus(pbText(R.string.pb_no_sentences), PlaybackStatusKind.PROBLEM)
            return false
        }

        val safeIndex = requestedIndex.coerceIn(0, chunks.lastIndex)
        PlaybackStateStore.activeDocumentId = documentId
        PlaybackStateStore.documentTitle = doc.title
        PlaybackStateStore.sourceLabel = doc.sourceLabel
        PlaybackStateStore.currentIndex = safeIndex
        PlaybackStateStore.chunkCount = chunks.size
        PlaybackStateStore.queueCount = repository.loadQueueDocuments().size
        return true
    }

    private fun usesEnglishSymbolReadings(): Boolean {
        val locale = playbackVoiceSettings().localeTag.takeIf { it.isNotBlank() }
            ?.let(java.util.Locale::forLanguageTag) ?: tts?.voice?.locale ?: AppLanguages.systemSpeechLocale()
        return locale.language == "en"
    }

    private fun maybePrequeueNext(currentIndex: Int) {
        if (speechParts != null) return // Finish every part of this sentence before queuing another.
        if (!PlaybackStateStore.isPlaying || chunks.isEmpty()) return
        val nextIndex = (activeRunOn?.index ?: currentIndex) + 1
        if (nextIndex > chunks.lastIndex || sleepsAfter(nextIndex - 1)) return
        if (leadingSilenceMsFor(nextIndex) > 0L || nextIndex in pictureSpeech) return

        val rawNextText = chunks.getOrNull(nextIndex).orEmpty()
        if (rawNextText.isBlank()) return
        if (narrationCues.getOrNull(nextIndex)?.runs?.isNotEmpty() == true &&
            narrationSettings().let { it.enabled && it.dialogueDetection }) return
        val nextLabelEnd = narrationCues.getOrNull(nextIndex)?.labelEnd?.takeIf { narrationSettings().let { curatedSpeakerLabels || (it.enabled && it.dialogueDetection) } } ?: 0
        if (nextLabelEnd > 0) return // labelled turns use the normal source-mapped path
        val mappedNext = repository.prepareSpokenText(rawNextText, usesEnglishSymbolReadings())
        val speakNextText = mappedNext.text
        if (!com.veritas.reader.tts.NeuralSpeechText.isSpeakable(speakNextText)) return
        if (speakNextText.length > TextToSpeech.getMaxSpeechInputLength()) return

        val narrationSettings = narrationSettings()
        val nextRate = NarrationAnalyzer.effectiveRate(PlaybackStateStore.rate, narrationSettings, rawNextText, cue = narrationCues.getOrNull(nextIndex))
        val nextPitch = NarrationAnalyzer.effectivePitch(PlaybackStateStore.pitch, narrationSettings, rawNextText, cue = narrationCues.getOrNull(nextIndex))

        val nextVoice = SpeechPlan.voiceFor(rawNextText, playbackVoiceSettings(), narrationSettings, narrationCues.getOrNull(nextIndex))
        if (!sameSpeechEngine(nextVoice.enginePackage.ifBlank { null }, activeEnginePackage)) return
        val nextCharacter = NarrationAnalyzer.getActiveCharacter(rawNextText, narrationSettings, narrationCues.getOrNull(nextIndex))
        val requestedVoice = if (narrationSettings.enabled && narrationSettings.fullCastEnabled) nextCharacter.voiceName else null
        val baseSettings = playbackVoiceSettings()
        val baseVoice = baseSettings.voiceName.takeIf { it.isNotBlank() }
            ?: tts?.defaultVoice?.name
        if ((requestedVoice ?: baseVoice) != tts?.voice?.name) return
        if (nextRate != activeTtsRate || nextPitch != activeTtsPitch) {
            return
        }

        val runOn = runOnAfter(nextIndex, speakNextText, nextVoice, nextRate, nextPitch)
        val nextUtteranceId = "$CHUNK_UTTERANCE_PREFIX${UUID.randomUUID()}"
        val result = tts?.speak(runOn?.text ?: speakNextText, TextToSpeech.QUEUE_ADD, ttsParams(nextUtteranceId), nextUtteranceId)
        if (result == TextToSpeech.SUCCESS) {
            queuedChunkUtteranceId = nextUtteranceId
            queuedChunkIndex = nextIndex
            queuedChunkSpeechText = rawNextText
            queuedChunkBaseOffset = 0
            queuedSpokenText = mappedNext
            queuedRunOn = runOn
        }
    }

    /** The next piece, when it carries on the sentence [spokenText] began and the same voice reads both alike. */
    private fun runOnAfter(index: Int, spokenText: String, voice: VoiceSettings, rate: Float, pitch: Float): SpeechRunOn? {
        val next = index + 1
        if (engineReportsWords == false || next > chunks.lastIndex || !PageContinuation.endsOpen(spokenText) ||
            leadingSilenceMsFor(next) > 0L || PlaybackStateStore.sleepTimerStopAtEndOfSection ||
            index in pictureSpeech || next in pictureSpeech) return null
        val narration = narrationSettings()
        val segment = SpeechPlan.segments(activeDocument?.id.orEmpty(), speechContentRevision, next, chunks[next],
            playbackVoiceSettings(), narration, PlaybackStateStore.rate, PlaybackStateStore.pitch,
            repository.compiledPronunciationRules(), narrationCues.getOrNull(next),
            stripSpeakerLabel = curatedSpeakerLabels || (narration.enabled && narration.dialogueDetection)).singleOrNull() ?: return null
        if (segment.family != SpeechEngineFamily.ANDROID || segment.sourceStart != 0 || segment.rate != rate || segment.pitch != pitch ||
            segment.voice.voiceName != voice.voiceName || segment.voice.enginePackage != voice.enginePackage ||
            !PageContinuation.continues(spokenText, segment.spoken.text)) return null
        return SpeechRunOn(spokenText, next, chunks[next], segment.spoken)
            .takeIf { it.text.length <= TextToSpeech.getMaxSpeechInputLength() }
    }

    /** The voice has crossed the page edge inside a joined sentence: the second piece becomes the sentence being read. */
    private fun enterRunOn() {
        val next = activeRunOn ?: return
        activeRunOn = null
        activeChunkIndex = next.index
        activeChunkSpeechText = next.source
        activeChunkBaseOffset = 0
        activeSpokenText = next.spoken
        activeSpokenShift = next.shift
        spokenCharOffset = 0
        spokenWordCount = 0
        updateCurrentSentenceBounds(0)
        val utterance = activeChunkUtteranceId
        activeDocument?.let { if (utterance != null) ReadingSessionTracker.get(applicationContext).audioStarted(it.id, next.index, utterance) }
        PlaybackStateStore.currentIndex = next.index
        persistProgress(next.index)
        updateMediaSessionState()
        refreshForegroundNotification()
    }

    internal fun attachListener() {
        attachVoiceShaping()
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onBeginSynthesis(utteranceId: String?, sampleRateInHz: Int, audioFormat: Int, channelCount: Int) {
                speechMeter.begin(utteranceId, sampleRateInHz, audioFormat, channelCount)
            }
            override fun onAudioAvailable(utteranceId: String?, audio: ByteArray?) {
                speechMeter.append(utteranceId, audio)
            }
            override fun onStart(utteranceId: String?) {
                Log.d(TAG_TTS, "Started utterance $utteranceId")
                mainHandler.post {
                    if (utteranceId != null && speechParts?.let { it.selection && it.accepts(utteranceId) } == true) {
                        speechMeter.start(utteranceId)
                    }
                    if (PlaybackStateStore.isPlaying && utteranceId != null &&
                        (utteranceId == activeChunkUtteranceId || utteranceId == queuedChunkUtteranceId)) {
                        activeDocument?.let { ReadingSessionTracker.get(applicationContext).audioStarted(it.id,
                            if (utteranceId == queuedChunkUtteranceId) queuedChunkIndex else activeChunkIndex, utteranceId) }
                        val queued = utteranceId == queuedChunkUtteranceId
                        val source = if (queued) queuedChunkSpeechText else activeChunkSpeechText
                        val base = if (queued) queuedChunkBaseOffset else activeChunkBaseOffset
                        val mapped = if (queued) queuedSpokenText else activeSpokenText
                        val rangeStart = (base + (mapped?.sourceOffset(0) ?: 0)).coerceIn(0, source.length)
                        val rangeEnd = (base + (mapped?.sourceEndOffset(mapped.text.length) ?: source.length))
                            .coerceIn(rangeStart, source.length)
                        activeDocument?.let { doc -> PlaybackStateStore.speechPosition = SpeechPosition(doc.id,
                            if (queued) queuedChunkIndex else activeChunkIndex, rangeStart, rangeEnd,
                            SpeechPositionTiming.SENTENCE, utteranceId) }
                        playbackAudioStarted()
                        speechMeter.start(utteranceId)
                    }
                }
            }

            override fun onDone(utteranceId: String?) {
                mainHandler.post {
                    speechMeter.finish(utteranceId)
                    if (completeSpeechPart(utteranceId)) return@post
                    if (utteranceId == null || (utteranceId != activeChunkUtteranceId && utteranceId != queuedChunkUtteranceId)) {
                        return@post
                    }
                    if (PlaybackStateStore.isPlaying) {
                        if (utteranceId == activeChunkUtteranceId && activeRunOn != null) {
                            // Both pieces were spoken, but no word was reported past the page edge.
                            if (engineReportsWords == null) engineReportsWords = false
                            enterRunOn()
                        }
                        // Audio end suspends the measured listening session before preparation.
                        recordListeningEnded(utteranceId)
                        // clearResumePoint() nulls activeChunkUtteranceId AND calls
                        // clearQueuedChunk(), so every value this decision depends on has to
                        // be captured before it runs.
                        val finishedWasActive = utteranceId == activeChunkUtteranceId
                        // The timer can be set after the next sentence was queued.
                        val sleepNow = finishedWasActive && sleepsAfter(activeChunkIndex)
                        val promotedIndex = queuedChunkIndex
                        val promotedUtteranceId = queuedChunkUtteranceId
                        val promotedSpeechText = queuedChunkSpeechText
                        val promotedBaseOffset = queuedChunkBaseOffset
                        val promotedSpokenText = queuedSpokenText
                        val promotedRunOn = queuedRunOn

                        clearResumePoint()

                        if (sleepNow) {
                            fireSleepTimer()
                        } else if (promotedUtteranceId != null && finishedWasActive) {
                            // The next sentence was pre-queued and is ALREADY playing.
                            retireUtterance(utteranceId)
                            activeChunkUtteranceId = promotedUtteranceId
                            activeChunkIndex = promotedIndex
                            activeChunkSpeechText = promotedSpeechText
                            activeChunkBaseOffset = promotedBaseOffset
                            activeSpokenText = promotedSpokenText
                            activeRunOn = promotedRunOn
                            spokenCharOffset = promotedBaseOffset
                            spokenWordCount = wordCountBefore(promotedSpeechText, promotedBaseOffset)
                            updateCurrentSentenceBounds(promotedBaseOffset)

                            PlaybackStateStore.currentIndex = promotedIndex
                            persistProgress(promotedIndex)
                            updateMediaSessionState()
                            refreshForegroundNotification()

                            maybePrequeueNext(promotedIndex)
                        } else if (retiredUtteranceIds.contains(utteranceId)) {
                            // Playback already moved past this sentence; its completion is
                            // just late news. See retiredUtteranceIds.
                            return@post
                        } else {
                            advanceAfterSection()
                        }
                    }
                }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                mainHandler.post {
                    if (!PlaybackStateStore.isPlaying) return@post
                    engineReportsWords = true
                    if (PlaybackStateStore.isPlaying && (utteranceId == activeChunkUtteranceId || utteranceId == queuedChunkUtteranceId))
                        speechMeter.align(utteranceId, frame)
                    if (utteranceId == queuedChunkUtteranceId && queuedChunkUtteranceId != null) {
                        // Engine started speaking the pre-queued sentence.
                        val promotedIndex = queuedChunkIndex
                        val promotedUtteranceId = queuedChunkUtteranceId
                        val promotedSpeechText = queuedChunkSpeechText
                        val promotedBaseOffset = queuedChunkBaseOffset
                        val promotedSpokenText = queuedSpokenText
                        val promotedRunOn = queuedRunOn
                        clearQueuedChunk()

                        retireUtterance(activeChunkUtteranceId)
                        activeChunkUtteranceId = promotedUtteranceId
                        activeChunkIndex = promotedIndex
                        activeChunkSpeechText = promotedSpeechText
                        activeChunkBaseOffset = promotedBaseOffset
                        activeSpokenText = promotedSpokenText
                        activeRunOn = promotedRunOn
                        activeSpokenShift = 0

                        PlaybackStateStore.currentIndex = promotedIndex
                        PlaybackStateStore.activeTableColumnIndex = if (SpeechSanitizer.isTableRow(promotedSpeechText)) 0 else -1
                        persistProgress(promotedIndex)
                        updateMediaSessionState()
                        refreshForegroundNotification()

                        maybePrequeueNext(promotedIndex)
                    }

                    if (utteranceId == activeChunkUtteranceId && activeRunOn?.reachedBy(start) == true) enterRunOn()

                    if (utteranceId == activeChunkUtteranceId && activeChunkSpeechText.isNotBlank()) {
                        val from = start - activeSpokenShift
                        val to = end - activeSpokenShift
                        val absoluteStart = (activeChunkBaseOffset + (activeSpokenText?.sourceOffset(from) ?: from)).coerceIn(0, activeChunkSpeechText.length)
                        activeDocument?.let { doc ->
                            val absoluteEnd = (activeChunkBaseOffset + (activeSpokenText?.sourceEndOffset(to) ?: to))
                                .coerceIn(absoluteStart, activeChunkSpeechText.length)
                            PlaybackStateStore.speechPosition = SpeechPosition(doc.id, activeChunkIndex, absoluteStart,
                                absoluteEnd, SpeechPositionTiming.WORD_RANGE, utteranceId.orEmpty())
                        }
                        spokenCharOffset = absoluteStart
                        spokenOffsetEstimated = false
                        spokenWordCount = wordCountBefore(activeChunkSpeechText, absoluteStart)
                        updateCurrentSentenceBounds(absoluteStart)
                        if (SpeechSanitizer.isTableRow(activeChunkSpeechText)) {
                            PlaybackStateStore.activeTableColumnIndex = SpeechSanitizer.tableColumnIndexAt(activeChunkSpeechText, absoluteStart)
                        }
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post {
                    speechMeter.finish(utteranceId)
                    if (utteranceId == null || (utteranceId != activeChunkUtteranceId && utteranceId != queuedChunkUtteranceId && speechParts?.accepts(utteranceId) != true)) {
                        return@post
                    }
                    clearQueuedChunk()
                    handleTtsFailure(pbText(R.string.pb_engine_failed_sentence), utteranceId)
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                mainHandler.post {
                    speechMeter.finish(utteranceId)
                    if (utteranceId == null || (utteranceId != activeChunkUtteranceId && utteranceId != queuedChunkUtteranceId && speechParts?.accepts(utteranceId) != true)) {
                        return@post
                    }
                    clearQueuedChunk()
                    if (errorCode == TextToSpeech.ERROR_NOT_INSTALLED_YET) {
                        handlePlaybackVoiceNotInstalled(utteranceId)
                        return@post
                    }
                    val errorMsg = when (errorCode) {
                        TextToSpeech.ERROR_NETWORK -> pbText(R.string.pb_network_error)
                        TextToSpeech.ERROR_NETWORK_TIMEOUT -> pbText(R.string.pb_network_timeout)
                        TextToSpeech.ERROR_OUTPUT -> pbText(R.string.pb_output_error)
                        else -> pbText(R.string.pb_engine_error_code, errorCode)
                    }
                    handleTtsFailure(errorMsg, utteranceId)
                }
            }
        })
    }

    /** End only the matching audio span; an older queued callback cannot suspend newer audio. */
    private fun recordListeningEnded(token: String? = activeChunkUtteranceId) {
        ReadingSessionTracker.get(applicationContext).audioEnded(token)
    }

    internal fun handlePlaybackVoiceNotInstalled(utteranceId: String? = null) {
        PlaybackStateStore.playbackVoiceNotInstalled = true
        handleTtsFailure(getString(R.string.playback_voice_not_installed_message), utteranceId)
    }

    internal fun handleTtsFailure(message: String, utteranceId: String? = null) {
        releasePlaybackWakeLock()
        Log.w(TAG, "$message utterance=$utteranceId")
        pausedDueToTransientFocusLoss = false
        ReadingSessionTracker.get(applicationContext).playbackRequested(false)
        PlaybackStateStore.finishPreparing()
        veritasAudioBuffer?.flush()
        PlaybackStateStore.playbackFailure = message
        pendingSpeak = false
        pendingSelectionText = null
        PlaybackStateStore.isPlaying = false
        persistProgress(PlaybackStateStore.currentIndex)
        clearResumePoint()
        runCatching { tts?.stop() }
        PlaybackStateStore.showStatus(message, PlaybackStatusKind.PROBLEM)
        updateMediaSessionState()
        leaveForeground()
        abandonAudioFocus()
    }

    private fun playbackAudioStarted() {
        if (!PlaybackStateStore.isPreparing) return
        PlaybackStateStore.finishPreparing()
        updateMediaSessionState()
        refreshForegroundNotification()
    }

    internal fun speakCurrent() {
        holdPlaybackWakeLock()
        ReadingSessionTracker.get(applicationContext).audioEnded()
        cancelSpeechParts()
        // Progressive imports may have published more pages since the previous
        // sentence. Recheck content metadata before using the cached chunk list.
        activeDocument?.let { if (!loadedOrLater(it.id, ::speakCurrent)) return }
        if (chunks.isEmpty()) {
            PlaybackStateStore.finishPreparing()
            updateMediaSessionState()
            return
        }
        clearQueuedChunk()
        val index = PlaybackStateStore.currentIndex.coerceIn(0, chunks.lastIndex)
        val rawChunkText = chunks.getOrNull(index).orEmpty()
        preparePictureWords(index)
        val pictures = pictureSpeech[index].orEmpty()

        val jumpOffset = pendingJumpCharOffset?.coerceIn(0, rawChunkText.length)
        pendingJumpCharOffset = null

        val requestedResumeOffset = jumpOffset ?: resumeOffsetForCurrentChunk(rawChunkText, index)
        val narration = narrationSettings()
        val resumeOffset = maxOf(requestedResumeOffset, narrationCues.getOrNull(index)?.labelEnd?.takeIf { curatedSpeakerLabels || (narration.enabled && narration.dialogueDetection) } ?: 0)
        val text = repository.applyPronunciationRules(rawChunkText.substring(resumeOffset).trimStart())
        if (text.isBlank() && pictures.isEmpty()) {
            skipSpeechSection(index)
            return
        }

        // Persist the pace being used with this document, but only when it changes.
        if (!transientPlaybackSettings && (PlaybackStateStore.rate != lastSavedRate || PlaybackStateStore.pitch != lastSavedPitch)) {
            activeDocument?.let { repository.saveDocVoiceMemory(it.id, PlaybackStateStore.rate, PlaybackStateStore.pitch) }
            lastSavedRate = PlaybackStateStore.rate
            lastSavedPitch = PlaybackStateStore.pitch
        }
        val narrationSettings = narration
        val segments = if (text.isBlank()) emptyList() else SpeechPlan.segments(activeDocument?.id.orEmpty(), speechContentRevision,
            index, rawChunkText, playbackVoiceSettings(), narrationSettings,
            PlaybackStateStore.rate, PlaybackStateStore.pitch, repository.compiledPronunciationRules(),
            narrationCues.getOrNull(index), resumeOffset, curatedSpeakerLabels || (narrationSettings.enabled && narrationSettings.dialogueDetection),
            leadingSilenceMsFor(index))
        val parts = buildList {
            for (segment in segments) addAll(boundedSpeechParts(segment) ?: return)
            for (picture in pictures) addAll(boundedSpeechParts(SpeechPlan.pictureParts(activeDocument?.id.orEmpty(), speechContentRevision, index, rawChunkText,
                PictureWordsRules.spoken(picture, getString(R.string.picture_text)), playbackVoiceSettings(), narrationSettings, PlaybackStateStore.rate,
                PlaybackStateStore.pitch, repository.compiledPronunciationRules(), narrationCues.getOrNull(index))) ?: return)
        }
        if (parts.isEmpty()) { skipSpeechSection(index); return }
        PlaybackStateStore.currentIndex = index
        PlaybackStateStore.isPlaying = true
        PlaybackStateStore.activeTableColumnIndex = if (SpeechSanitizer.isTableRow(text)) 0 else -1
        PlaybackStateStore.statusMessage = if (cloudFallbackForSession) {
            getString(R.string.cloud_fallback_active)
        } else if (narrationSettings.enabled) {
            readingAs(parts.first().role)
        } else {
            pbText(R.string.pb_reading)
        }
        speechParts = if (parts.size > 1) SpeechPartSequence(parts, false, CHUNK_UTTERANCE_PREFIX) else null
        val utteranceId = speechParts?.utteranceId ?: "$CHUNK_UTTERANCE_PREFIX${UUID.randomUUID()}"
        PlaybackStateStore.queueCount = repository.loadQueueDocuments().size
        persistProgress(index)
        updateMediaSessionState()
        refreshForegroundNotification()
        startNarrationPart(parts.first(), utteranceId)
    }

    /** Looks for words in the pictures of this page and the next while the voice goes on. Words found too late are passed over. */
    private fun preparePictureWords(index: Int) {
        val document = activeDocument ?: return
        val model = activeReadingModel ?: return
        val page = model.sentences.getOrNull(index)?.pageNumber ?: return
        if (page in picturePages && page + 1 in picturePages) return
        val earlier = pictureWordsJob
        val pages = listOf(page, page + 1).filter(picturePages::add)
        pictureWordsJob = serviceScope.launch {
            earlier?.join()
            for (number in pages) {
                val found = runCatchingCancellable {
                    val words = PictureWordsScanner.page(applicationContext, repository, document.id, number)
                    withContext(Dispatchers.Default) { PicturePlaces.bySentence(model, mapOf(number to words)) }
                }.onFailure { Log.w(TAG_TTS, "Could not read the pictures of a page", it) }.getOrNull().orEmpty()
                if (activeReadingModel === model) pictureSpeech.putAll(found)
            }
        }
    }

    private fun boundedSpeechParts(segment: SpeechSegment): List<SpeechSegment>? = try {
        SpeechPlan.split(segment, if (usesCloudVoice()) 800 else SpeechInputBudget.limit(segment.family, TextToSpeech.getMaxSpeechInputLength()))
    } catch (_: IllegalArgumentException) {
        handleTtsFailure(pbText(R.string.pb_long_character))
        null
    }

    /** Returns true when this callback belongs to a bounded request and is fully handled. */
    private fun completeSpeechPart(utteranceId: String?): Boolean {
        val sequence = speechParts ?: return false
        when (sequence.complete(utteranceId)) {
            SpeechPartSequence.Completion.IGNORED -> return false
            SpeechPartSequence.Completion.NEXT -> {
                if (!sequence.selection && !PlaybackStateStore.isPlaying) { cancelSpeechParts(); return true }
                if (!sequence.selection) recordListeningEnded(utteranceId)
                retireUtterance(utteranceId)
                val next = requireNotNull(sequence.current)
                val nextId = requireNotNull(sequence.utteranceId)
                if (sequence.selection) playResolvedSpeechPart(next, nextId, selection = true, continuation = true)
                else startNarrationPart(next, nextId, continuation = true)
                return true
            }
            SpeechPartSequence.Completion.FINISHED -> {
                speechParts = null
                if (sequence.selection) {
                    veritasAudioBuffer?.releaseModelPin()
                    finishSelection()
                    return true
                }
                return false // Existing sentence/queue advancement runs exactly once, after the final part.
            }
        }
    }

    private fun readingAs(role: BookCharacter): String = when (role.id) {
        "narrator" -> getString(R.string.narration_status_narrator)
        "dialogue" -> getString(R.string.narration_status_dialogue)
        else -> role.name
    }

    private fun startNarrationPart(segment: SpeechSegment, utterance: String, continuation: Boolean = false) {
        partSourceStart = segment.sourceStart + segment.spoken.sourceOffset(0)
        partVoice = segment.voice
        PlaybackStateStore.pictureReading = if (segment.sourceStart < segment.sourceText.length) null else activeDocument?.let { document ->
            pictureSpeech[segment.sentenceIndex]?.let { PictureReading(document.id, segment.sentenceIndex, it.flatMap { one -> one.lines }) }
        }
        fun startWhenReady() {
            if (!PlaybackStateStore.isPlaying) {
                pendingPartStart = null
                return
            }
            if (!prepareSpeechEngine(segment.voice)) return
            pendingPartStart = null
            if (continuation && narrationSettings().enabled && !cloudFallbackForSession) {
                PlaybackStateStore.statusMessage = readingAs(segment.role)
            }
            playResolvedSpeechPart(segment, utterance, selection = false, continuation = continuation)
        }
        pendingPartStart = ::startWhenReady
        startWhenReady()
    }

    private fun playResolvedSpeechPart(segment: SpeechSegment, utterance: String, selection: Boolean, continuation: Boolean = false) {
        val index = segment.sentenceIndex
        val speakText = segment.spoken.text
        val mappedSpeech = segment.spoken
        val effectiveRate = segment.rate
        val effectivePitch = segment.pitch
        val rawChunkText = segment.sourceText
        val resumeOffset = segment.sourceStart
        if (!usesCloudVoice() && segment.family == SpeechEngineFamily.ANDROID &&
            (effectiveRate != activeTtsRate || effectivePitch != activeTtsPitch)) {
            if (tts?.let { VoiceConfigurator.applyDelivery(it, effectiveRate, effectivePitch) } != true) {
                handleTtsFailure(pbText(R.string.pb_speed_pitch_failed), utterance)
                return
            }
            activeTtsRate = effectiveRate
            activeTtsPitch = effectivePitch
        }
        if (BuildConfig.DEBUG) {
            Log.d(TAG_TTS, "Submit speech part request=${speechParts?.requestId ?: utterance} id=$utterance " +
                "selection=$selection sentence=$index chars=${speakText.length} " +
                "limit=${SpeechInputBudget.limit(segment.family, TextToSpeech.getMaxSpeechInputLength())} " +
                "source=${resumeOffset + mappedSpeech.sourceOffset(0)}..${resumeOffset + mappedSpeech.sourceEndOffset(speakText.length)} " +
                "rate=$effectiveRate pitch=$effectivePitch")
        }
        if (!selection) {
            activeChunkUtteranceId = utterance
            activeChunkIndex = index
            activeChunkSpeechText = rawChunkText
            activeChunkBaseOffset = resumeOffset
            activeSpokenText = mappedSpeech
            activeRunOn = if (!usesCloudVoice() && speechParts == null && segment.family == SpeechEngineFamily.ANDROID)
                runOnAfter(index, speakText, segment.voice, effectiveRate, effectivePitch) else null
            activeSpokenShift = 0
            spokenCharOffset = (resumeOffset + mappedSpeech.sourceOffset(0)).coerceIn(0, rawChunkText.length)
            spokenOffsetEstimated = false
            spokenWordCount = wordCountBefore(rawChunkText, spokenCharOffset)
            updateCurrentSentenceBounds(spokenCharOffset)
        }
        if (usesCloudVoice()) {
            val config = CloudVoiceStore.load(applicationContext)
            val documentId = activeDocument?.id
            fun stillCurrent() = if (selection) speechParts?.accepts(utterance) == true else
                activeChunkUtteranceId == utterance && activeDocument?.id == documentId && PlaybackStateStore.isPlaying
            cloudVoicePlayer.setVolume(sleepFadeVolume)
            cloudVoicePlayer.play(config, speakText, effectiveRate, effectivePitch, onStarted = {
                if (stillCurrent()) {
                    if (!selection && documentId != null) {
                        ReadingSessionTracker.get(applicationContext).audioStarted(documentId,index,utterance)
                        val start = (resumeOffset + mappedSpeech.sourceOffset(0)).coerceIn(0,rawChunkText.length)
                        val end = (resumeOffset + mappedSpeech.sourceEndOffset(speakText.length)).coerceIn(start,rawChunkText.length)
                        PlaybackStateStore.speechPosition = SpeechPosition(documentId,index,start,end,SpeechPositionTiming.SENTENCE,utterance)
                    }
                    playbackAudioStarted()
                }
            }, onFinished = {
                if (stillCurrent()) {
                    if (!completeSpeechPart(utterance)) {
                        recordListeningEnded(utterance)
                        clearResumePoint()
                        advanceAfterSection()
                    }
                }
            }, onError = { messageId ->
                if (stillCurrent()) {
                    if (config.fallbackToPhone) {
                        cloudFallbackForSession = true
                        PlaybackStateStore.statusMessage = getString(R.string.cloud_fallback_active)
                        val offset = (resumeOffset + mappedSpeech.sourceOffset(0)).coerceIn(0,rawChunkText.length)
                        if (selection) speakSelectionText(rawChunkText.substring(offset)) else {
                            pendingJumpCharOffset = offset
                            speakCurrent()
                        }
                    } else {
                        val offset = (resumeOffset + mappedSpeech.sourceOffset(0)).coerceIn(0,rawChunkText.length)
                        handleTtsFailure(getString(messageId),utterance)
                        if(!selection && documentId != null && offset > 0) {
                            resumeDocumentId = documentId; resumeChunkIndex = index; resumeCharOffset = offset
                            resumeWordCount = maxOf(RESUME_WORD_THRESHOLD,wordCountBefore(rawChunkText,offset))
                            repository.savePersistedResumePoint(documentId,index,offset,resumeWordCount)
                        }
                    }
                }
            })
            return
        }
        if (segment.family != SpeechEngineFamily.ANDROID) {
            val veritasBuffer = veritasBufferFor(segment.voice)
            // Prepare the next sentences too, but only those this voice will read at this pace: a cast
            // sentence can change model or delivery, and must never reuse another role's audio.
            val ahead = if (!selection && speechParts == null) {
                val aheadSettings = narrationSettings()
                val sourceChunks = chunks
                val sourceCues = narrationCues
                val rules = repository.compiledPronunciationRules()
                val base = playbackVoiceSettings()
                val baseRate = PlaybackStateStore.rate
                val basePitch = PlaybackStateStore.pitch
                val stripLabels = curatedSpeakerLabels || (aheadSettings.enabled && aheadSettings.dialogueDetection)
                com.veritas.reader.tts.VeritasAudioBuffer.LookAhead(sourceChunks.size, 4,
                    runsOn = { next -> leadingSilenceMsFor(next) == 0L }) { chunkIndex ->
                    SpeechPlan.segments(segment.documentId, segment.contentRevision, chunkIndex, sourceChunks[chunkIndex],
                        base, aheadSettings, baseRate, basePitch, rules, sourceCues.getOrNull(chunkIndex), stripSpeakerLabel = stripLabels)
                        .singleOrNull()?.takeIf { it.voice.voiceName == segment.voice.voiceName &&
                            it.voice.enginePackage == segment.voice.enginePackage && it.rate == effectiveRate && it.pitch == effectivePitch }
                        ?.spoken?.text?.takeIf { it.length <= SpeechInputBudget.OFFLINE_TEXT }.orEmpty()
                }
            } else null
            if (ahead == null) veritasBuffer.clearLookAhead()
            val documentId = activeDocument?.id
            fun stillCurrent() = if (selection) speechParts?.accepts(utterance) == true else
                activeChunkUtteranceId == utterance && activeDocument?.id == documentId && PlaybackStateStore.isPlaying
            val estimatedTiming = SpeechTimingEstimate(speakText)
            veritasBuffer.playSentencePcm(index, speakText, effectiveRate, effectivePitch, segment.leadingPauseMs, onStarted = {
                if (stillCurrent() && !selection) {
                    if (documentId != null) ReadingSessionTracker.get(applicationContext).audioStarted(documentId, index, utterance)
                    playbackAudioStarted()
                }
            }, onProgress = { rendered, total, _ ->
                if (stillCurrent() && !selection && documentId != null) {
                    estimatedTiming.rangeAt(rendered, total)?.let { range ->
                        val start = (resumeOffset + mappedSpeech.sourceOffset(range.first)).coerceIn(0, rawChunkText.length)
                        val end = (resumeOffset + mappedSpeech.sourceEndOffset(range.last + 1)).coerceIn(start, rawChunkText.length)
                        PlaybackStateStore.speechPosition = SpeechPosition(documentId, index, start, end,
                            SpeechPositionTiming.ESTIMATED_PCM, utterance)
                        spokenCharOffset = start
                        spokenOffsetEstimated = true
                        spokenWordCount = wordCountBefore(rawChunkText, start)
                    }
                }
            }, onAudioLevel = { level ->
                if (stillCurrent())
                    PlaybackStateStore.voiceAmplitude = level
            }, lookAhead = ahead) { success ->
                if (!stillCurrent() || (!selection && PlaybackStateStore.currentIndex != index)) return@playSentencePcm
                if (success) {
                    if (completeSpeechPart(utterance)) return@playSentencePcm
                    recordListeningEnded()
                    clearResumePoint()
                    advanceAfterSection()
                } else {
                    handleTtsFailure(pbText(R.string.pb_voice_failed), utterance)
                }
            }
            return
        }

        // Slide decks get a breathing beat at slide changes and after titles, so the
        // narration has a presenter's cadence instead of an unbroken stream.
        val silenceMs = segment.leadingPauseMs
        val silenceQueued = silenceMs > 0L && tts?.playSilentUtterance(
            silenceMs, TextToSpeech.QUEUE_FLUSH, "silence-${UUID.randomUUID()}"
        ) == TextToSpeech.SUCCESS
        val queueMode = if (silenceQueued || continuation) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
        val joined = activeRunOn?.takeIf { !selection }?.text
        val result = tts?.speak(joined ?: speakText, queueMode, ttsParams(utterance), utterance)
            ?: TextToSpeech.ERROR
        if (result == TextToSpeech.ERROR) {
            handleTtsFailure(pbText(R.string.pb_passage_rejected), utterance)
        } else if (!selection && silenceMs == 0L) {
            maybePrequeueNext(index)
        }
    }

    internal fun speakSelectionText(rawText: String) {
        cancelSpeechParts()
        val narrationSettings = narrationSettings()
        val segment = SpeechPlan.segment(activeDocument?.id.orEmpty(), SpeechPlan.revision(listOf(rawText)),
            -1, rawText, playbackVoiceSettings(), narrationSettings, PlaybackStateStore.rate,
            PlaybackStateStore.pitch, repository.compiledPronunciationRules())
        if (!prepareSpeechEngine(segment.voice, rawText)) return
        val speakText = segment.spoken.text
        if (speakText.isBlank()) { finishSelection(); return }
        val parts = boundedSpeechParts(segment) ?: return
        if (parts.isEmpty()) { finishSelection(); return }
        PlaybackStateStore.statusMessage = pbText(R.string.pb_reading_selection)
        updateMediaSessionState()
        refreshForegroundNotification()
        val sequence = SpeechPartSequence(parts, true, SELECTION_UTTERANCE_PREFIX)
        speechParts = sequence
        playResolvedSpeechPart(parts.first(), requireNotNull(sequence.utteranceId), selection = true)
    }

    private fun finishSelection(message: String = pbText(R.string.pb_selection_finished)) {
        PlaybackStateStore.finishPreparing()
        PlaybackStateStore.voiceAmplitude = 0f
        PlaybackStateStore.statusMessage = message
        updateMediaSessionState()
        leaveForeground()
        abandonAudioFocus()
    }

    private fun skipSpeechSection(index: Int) {
        activeChunkIndex = index
        PlaybackStateStore.currentIndex = index
        clearResumePoint()
        skippedSectionAdvance?.let(mainHandler::removeCallbacks)
        val documentId = activeDocument?.id
        val setup = engineSetupGeneration
        val next = Runnable {
            skippedSectionAdvance = null
            if (PlaybackStateStore.isPlaying && activeDocument?.id == documentId &&
                PlaybackStateStore.currentIndex == index && engineSetupGeneration == setup) advanceAfterSection()
        }
        skippedSectionAdvance = next
        // A long run of excluded chunks must yield to pause/seek instead of recursing on main.
        mainHandler.post(next)
    }

    /** True when the sleep timer waits for the end of the section and sentence [index] is its last. */
    private fun sleepsAfter(index: Int): Boolean {
        if (!PlaybackStateStore.sleepTimerStopAtEndOfSection) return false
        val doc = activeDocument ?: return false
        val model = activeReadingModel ?: ReaderTextModelCache.get(doc.id, repository.readText(doc), doc.pageCount)
        return model.partForSentence(index)?.sentenceEndIndexExclusive == index + 1
    }

    private fun advanceAfterSection() {
        activeDocument?.let { if (!loadedOrLater(it.id, ::advanceAfterSection)) return }
        if (!PlaybackStateStore.isPlaying || chunks.isEmpty()) return

        // Fallback check: Did the sleep timer expire during deep sleep?
        val now = System.currentTimeMillis()
        val timer = PlaybackStateStore.armedSleepTimerSnapshot()
        if (timer != null && !timer.stopAtEndOfSection && now >= timer.endsAtMillis) {
            fireSleepTimer()
            return
        }

        // Advance from the sentence we ACTUALLY just spoke (activeChunkIndex), not the
        // UI-shared PlaybackStateStore.currentIndex.
        val current = PlaybackAdvance.resolveCurrentIndex(
            activeChunkIndex = activeChunkIndex,
            sharedIndex = PlaybackStateStore.currentIndex,
            lastIndex = chunks.lastIndex
        )

        if (sleepsAfter(current)) {
            fireSleepTimer()
            return
        }

        if (current < chunks.lastIndex) {
            PlaybackStateStore.currentIndex = current + 1
            persistProgress(PlaybackStateStore.currentIndex)
            speakCurrent()
        } else {
            val completedId = activeDocument?.id
            activeDocument?.let { repository.recordEndReached(it) }
            persistProgress(current)
            if (PlaybackStateStore.autoPlayQueue) {
                playNextQueuedOrFinish(completedId, completedCurrent = true)
            } else {
                finishPlayback(pbText(R.string.pb_finished))
            }
        }
    }

    private fun playNextQueuedOrFinish(currentDocumentId: String?, completedCurrent: Boolean) {
        val next = repository.advanceQueue(currentDocumentId)
        PlaybackStateStore.queueCount = repository.loadQueueDocuments().size
        if (next == null) {
            if (!completedCurrent) pauseSpeech()
            finishPlayback(pbText(if (completedCurrent) R.string.pb_finished_queue_empty else R.string.pb_queue_empty))
            return
        }

        val startIndex = next.currentIndex.coerceAtLeast(0)
        whenDocumentReady(next.id) { continueWithQueued(next, startIndex, completedCurrent) }
    }

    private fun continueWithQueued(next: SavedDocument, startIndex: Int, completedCurrent: Boolean) {
        if (!loadDocument(next.id, startIndex)) {
            if (!completedCurrent) pauseSpeech()
            finishPlayback(pbText(R.string.pb_next_queued_failed))
            return
        }

        PlaybackStateStore.isPlaying = true
        PlaybackStateStore.statusMessage = pbText(R.string.pb_next_queued)
        startForegroundNow()
        ensureTtsReadyAndSpeak()
    }

    private fun finishPlayback(message: String) {
        releasePlaybackWakeLock()
        // Other apps stay quiet for as long as this is held: give it back before anything says playback has ended.
        abandonAudioFocus()
        PlaybackStateStore.isPlaying = false
        PlaybackStateStore.statusMessage = message
        updateMediaSessionState()
        leaveForeground()
    }

    /** Keeps the notification, showing Play: before Android 13 its buttons are drawn from the notification itself. */
    private fun leaveForeground() {
        if (!PlaybackStateStore.isForegroundActive) return
        startForegroundNow()
        PlaybackStateStore.isForegroundActive = false
        stopForeground(STOP_FOREGROUND_DETACH)
    }

    private fun moveBy(delta: Int) {
        ReadingSessionTracker.get(applicationContext).seek()
        if (chunks.isEmpty()) {
            val documentId = PlaybackStateStore.activeDocumentId ?: return
            whenDocumentReady(documentId) {
                if (loadDocument(documentId, PlaybackStateStore.currentIndex)) moveLoadedBy(delta)
            }
            return
        }
        moveLoadedBy(delta)
    }

    private fun moveLoadedBy(delta: Int) {
        if (delta > 0 && PlaybackStateStore.currentIndex >= chunks.lastIndex && PlaybackStateStore.autoPlayQueue) {
            playNextQueuedOrFinish(activeDocument?.id, completedCurrent = false)
            return
        }

        val newIndex = (PlaybackStateStore.currentIndex + delta).coerceIn(0, chunks.lastIndex)
        clearResumePoint()
        PlaybackStateStore.currentIndex = newIndex
        persistProgress(newIndex)
        if (PlaybackStateStore.isPlaying) {
            speakCurrent()
        } else {
            refreshForegroundNotification()
        }
    }

    internal fun pauseSpeech(message: String = pbText(R.string.pb_paused)) {
        releasePlaybackWakeLock()
        cancelPendingDocumentLoad()
        pendingSpeak = false
        pendingSelectionText = null
        pausedDueToTransientFocusLoss = false
        rememberPausePoint()
        cancelSpeechParts()
        tts?.stop()
        veritasAudioBuffer?.flush()
        PlaybackStateStore.isPlaying = false
        PlaybackStateStore.statusMessage = message
        persistProgress(PlaybackStateStore.currentIndex)
        updateMediaSessionState()
        leaveForeground()
        abandonAudioFocus()
    }

    internal fun pauseSpeechTransiently(message: String) {
        releasePlaybackWakeLock()
        pendingSpeak = false
        pendingSelectionText = null
        rememberPausePoint()
        cancelSpeechParts()
        tts?.stop()
        veritasAudioBuffer?.flush()
        PlaybackStateStore.isPlaying = false
        // Keep foreground service active with a paused notification during transient interruptions
        // so that when audio focus returns (AUDIOFOCUS_GAIN), resuming playback does not trigger
        // ForegroundServiceStartNotAllowedException on Android 12+/14+.
        PlaybackStateStore.statusMessage = message
        persistProgress(PlaybackStateStore.currentIndex)
        updateMediaSessionState()
        refreshForegroundNotification()
        // Do NOT call abandonAudioFocus() here
    }

    internal fun stopSpeechAndService(message: String = pbText(R.string.pb_stopped)) {
        releasePlaybackWakeLock()
        cancelPendingDocumentLoad()
        pausedDueToTransientFocusLoss = false
        pendingSpeak = false
        pendingSelectionText = null
        clearResumePoint()
        tts?.stop()
        veritasAudioBuffer?.flush()
        cancelSleepTimerCallback() // Restores the volume, so only once the voice is silent.
        PlaybackStateStore.clearSleepTimer()
        repository.clearSleepTimerState()
        persistProgress(PlaybackStateStore.currentIndex)
        PlaybackStateStore.isPlaying = false
        PlaybackStateStore.isForegroundActive = false
        PlaybackStateStore.statusMessage = message
        updateMediaSessionState()
        stopForeground(STOP_FOREGROUND_REMOVE)
        abandonAudioFocus()
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(noisyReceiver) }
        releasePlaybackWakeLock()
        speechMeter.clear()
        ReadingSessionTracker.get(applicationContext).playbackRequested(false)
        PlaybackStateStore.finishPreparing()
        serviceJob.cancel()
        engineSetupGeneration++
        pendingSpeak = false
        pendingSelectionText = null
        cancelSpeechParts()
        tts?.stop()
        tts?.shutdown()
        releaseVoiceShaping()
        releaseLocalSpeech()
        cancelSleepTimerCallback()
        tts = null
        ttsReady = false
        mediaSession?.release()
        mediaSession = null
        mediaSessionPlayer?.release()
        mediaSessionPlayer = null
        abandonAudioFocus()
        super.onDestroy()
    }

    companion object {
        internal const val TAG = "PlaybackService"
        internal const val CHANNEL_ID = "reader_playback"
        internal const val NOTIFICATION_ID = 41
        internal const val SELECTION_UTTERANCE_PREFIX = "selection:"
        internal const val CHUNK_UTTERANCE_PREFIX = "chunk:"
        // Slide-deck cadence: a beat when a new slide starts, a shorter one after
        // its title line. Snappy on purpose — the user asked for rhythm, not lag.
        internal const val SLIDE_TRANSITION_SILENCE_MS = 300L
        internal const val TITLE_BEAT_SILENCE_MS = 250L
        internal const val TABLE_ROW_SILENCE_MS = 350L
        internal const val RESUME_WORD_THRESHOLD = 8
        internal const val RESUME_SKIP_CHARS = ".,;:!?)]}\"'»›—–-"

        /**
         * Silence to queue ahead of the chunk at [index], given the slide each chunk
         * belongs to or if it is a table row. Pure so the cadence can be checked without a running service:
         * a breathing pause for table rows, a full beat when the slide changes, a shorter one after the title line,
         * nothing thereafter. A null [pages] means the document is not a deck.
         */
        fun leadingSilenceMs(pages: IntArray?, index: Int, chunkText: String? = null): Long {
            if (chunkText != null && SpeechSanitizer.isTableRow(chunkText)) {
                return TABLE_ROW_SILENCE_MS
            }
            if (pages == null || index !in pages.indices) return 0L
            val page = pages[index]
            val firstOfSlide = index == 0 || pages[index - 1] != page
            if (firstOfSlide) return SLIDE_TRANSITION_SILENCE_MS
            val secondOfSlide = index == 1 || pages[index - 2] != page
            if (secondOfSlide) return TITLE_BEAT_SILENCE_MS
            return 0L
        }
    }
}

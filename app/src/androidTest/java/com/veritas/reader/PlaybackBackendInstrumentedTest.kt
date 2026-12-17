package com.veritas.reader

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.veritas.reader.tts.VoiceModelManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/**
 * The real service, voices, audio focus and notification on a phone, in an isolated ".checks" build only.
 * Run with `am instrument --no-hidden-api-checks`: some checks look inside the running service.
 * Vern voice checks need piper_en_us_ryan and kitten_0 installed in that build, and are skipped without them.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PlaybackBackendInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val repository = DocumentRepository(context)
    private val ryan = VoiceSettings(enginePackage = VoiceManager.VERITAS_LITE, voiceName = "piper_en_us_ryan", localeTag = "en-US")
    private val kitten = VoiceSettings(enginePackage = VoiceManager.KITTEN, voiceName = "kitten_0", localeTag = "en-US")
    private val phone = VoiceSettings(localeTag = "en-US")
    private val long = "One two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty, " +
        "and after that the count goes on slowly through the thirties and the forties until everybody has had enough of it."
    private lateinit var activity: ActivityScenario<MainActivity>
    private val books = mutableListOf<String>()

    @Before fun setUp() {
        check(context.packageName.endsWith(".checks"))
        repository.markOnboardingComplete("Check")
        repository.saveNarrationSettings(NarrationSettings(enabled = false))
        activity = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        stop()
    }

    @After fun tearDown() {
        stop()
        books.forEach(repository::deleteDocument)
        repository.saveVoiceSettings(VoiceSettings())
        activity.close()
    }

    private fun stop() {
        instrumentation.runOnMainSync { context.stopService(Intent(context, PlaybackService::class.java)); PlaybackStateStore.reset() }
        SystemClock.sleep(300)
    }
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }
    private fun await(label: String, seconds: Int = 25, test: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + seconds * 1000L
        while (!test()) {
            if (SystemClock.elapsedRealtime() > end) fail("$label. Status: ${PlaybackStateStore.statusMessage}; failure: ${PlaybackStateStore.playbackFailure}; " +
                "playing=${PlaybackStateStore.isPlaying} sentence=${PlaybackStateStore.currentIndex}")
            SystemClock.sleep(50)
        }
    }
    private fun voice(settings: VoiceSettings) {
        if (settings.voiceName.isNotEmpty())
            assumeTrue("${settings.voiceName} is not installed", VoiceModelManager.isVoiceInstalled(context, settings.voiceName))
        repository.saveVoiceSettings(settings)
    }
    private fun book(text: String, pages: Int = 0) = (if (pages > 0) repository.createDocument("Check", text, "OCR", pageCount = pages)
        else repository.createDocument("Check", text, "TXT")).also { books += it.id }
    private fun play(id: String, index: Int = 0, rate: Float = 1f) {
        instrumentation.runOnMainSync { sendPlaybackIntent(context, PlaybackActions.ACTION_PLAY, id, index, rate = rate, pitch = 1f) }
        speaking()
    }
    private fun speaking() = await("The voice never started") { PlaybackStateStore.isPlaying && !PlaybackStateStore.isPreparing }
    private fun send(action: String, extras: Intent.() -> Unit = {}) = instrumentation.runOnMainSync {
        context.startService(PlaybackCommandSecurity.authorize(context, Intent(context, PlaybackService::class.java).setAction(action).apply(extras)))
    }
    private fun service(): PlaybackService {
        val thread = Class.forName("android.app.ActivityThread")
        val field = runCatching { thread.getDeclaredField("mServices").apply { isAccessible = true } }.getOrNull()
        assumeTrue("Run with --no-hidden-api-checks", field != null)
        return (field!!.get(thread.getMethod("currentActivityThread").invoke(null)) as Map<*, *>).values.filterIsInstance<PlaybackService>().single()
    }
    /** Android's own log of sound requests. Samsung's focus stack dump stays empty, so the last entry decides. */
    private fun holdsSound(): Boolean {
        val mine = shell("dumpsys audio").lineSequence().filter { "from uid/pid ${android.os.Process.myUid()}/${android.os.Process.myPid()} " in it &&
            ("requestAudioFocus()" in it || "abandonAudioFocus()" in it) }.toList()
        assertTrue("The phone logged no sound request from this app", mine.isNotEmpty())
        return "requestAudioFocus()" in mine.last()
    }
    private fun notificationButtons() = context.getSystemService(NotificationManager::class.java).activeNotifications
        .firstOrNull { it.id == PlaybackService.NOTIFICATION_ID }?.notification?.actions?.map { it.title.toString() }.orEmpty()

    private fun readsPastOrnaments(settings: VoiceSettings) {
        voice(settings)
        val doc = book("The road was quiet.\n\n~ ~ ~\n\nShe moved to the US.\n\n§\n\n😀\n\nThat was all.")
        play(doc.id)
        assertTrue("Playing must hold the sound", holdsSound())
        await("The book did not finish", 60) { !PlaybackStateStore.isPlaying }
        assertNull(PlaybackStateStore.playbackFailure)
        assertTrue(PlaybackStateStore.statusMessage, PlaybackStateStore.statusMessage.startsWith("Finished reading"))
        assertEquals(PlaybackStateStore.chunkCount - 1, PlaybackStateStore.currentIndex)
        assertFalse("The finished book still holds the sound", holdsSound())
    }
    @Test fun ornamentsWithRyan() = readsPastOrnaments(ryan)
    @Test fun ornamentsWithKitten() = readsPastOrnaments(kitten)
    @Test fun ornamentsWithThePhoneVoice() = readsPastOrnaments(phone)

    @Test fun exportSurvivesOrnaments() = runBlocking {
        for (settings in listOf(ryan, kitten)) {
            voice(settings)
            val segments = listOf("The road was quiet.", "~ ~ ~", "Name " + "_ ".repeat(900) + "signature", "That was all.").mapIndexed { i, text ->
                SpeechPlan.segment("export", "r", i, text, settings, NarrationSettings(enabled = false), 1f, 1f, emptyList())
            }
            val result = MixedAudioExporter(context).export("Ornaments", segments)
            try { assertTrue("${result.file.length()}", result.file.length() > 50_000) } finally { result.file.delete() }
        }
    }

    /** Logs the audio system's own view of the voice every few seconds, under the tag VernFade. */
    private fun fades(settings: VoiceSettings) {
        voice(settings)
        val doc = book((1..12).joinToString(" ") { long })
        play(doc.id)
        send(PlaybackActions.ACTION_SET_SLEEP_TIMER) {
            putExtra(PlaybackActions.EXTRA_SLEEP_TIMER_DURATION_MILLIS, 60_000L)
            putExtra(PlaybackActions.EXTRA_SLEEP_TIMER_ACTION, VeritasSleepTimerAction.PAUSE.name)
        }
        val heard = mutableListOf<Float>()
        val end = SystemClock.elapsedRealtime() + 75_000
        while (PlaybackStateStore.isPlaying && SystemClock.elapsedRealtime() < end) {
            heard += service().sleepFadeVolume
            val pid = android.os.Process.myPid().toString()
            shell("dumpsys media.audio_flinger").lineSequence().filter { " $pid/" in it || "Client(pid/uid)" in it }.distinct()
                .forEach { Log.i("VernFade", "${settings.voiceName.ifEmpty { "phone" }} fade=${heard.last()} $it") }
            SystemClock.sleep(3_000)
        }
        assertFalse("The timer did not stop the voice", PlaybackStateStore.isPlaying)
        assertNull(PlaybackStateStore.playbackFailure)
        assertTrue("$heard", heard.size > 5 && heard.zipWithNext().all { (a, b) -> b <= a } && heard.last() < .2f)
        assertFalse(holdsSound())
        assertEquals("The next listen must be at full volume", 1f, service().sleepFadeVolume, 0f)
    }
    @Test fun sleepTimerFadesRyan() = fades(ryan)

    @Test fun aSelectionBorrowsTheSound() {
        for (settings in listOf(phone, ryan)) {
            voice(settings)
            val doc = book(long); play(doc.id); send(PlaybackActions.ACTION_PAUSE)
            await("Did not pause") { !PlaybackStateStore.isPlaying }
            await("Paused but still holds the sound") { !holdsSound() }
            send(PlaybackActions.ACTION_SPEAK_SELECTION) { putExtra(PlaybackActions.EXTRA_SELECTION_TEXT, "Read these few selected words aloud, please, and then stop.") }
            await("The selection never took the sound") { holdsSound() }
            await("The selection never ended") { PlaybackStateStore.statusMessage == "Selected text finished." }
            assertFalse("The selection kept the sound", holdsSound())
            stop()
        }
    }

    /** A call or a satnav prompt: another owner takes the sound for a moment, then gives it back. */
    @Test fun anInterruptionPausesABookAndEndsASelection() {
        voice(ryan)
        val audio = context.getSystemService(android.media.AudioManager::class.java)
        val other = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setOnAudioFocusChangeListener({ }, android.os.Handler(android.os.Looper.getMainLooper())).build()
        val doc = book("$long $long"); play(doc.id)
        audio.requestAudioFocus(other)
        await("The book kept talking over the other app") { !PlaybackStateStore.isPlaying }
        audio.abandonAudioFocusRequest(other)
        speaking()
        send(PlaybackActions.ACTION_PAUSE)
        await("Did not pause") { !PlaybackStateStore.isPlaying }
        send(PlaybackActions.ACTION_SPEAK_SELECTION) { putExtra(PlaybackActions.EXTRA_SELECTION_TEXT, long) }
        await("The selection never started") { service().speechParts?.selection == true }
        SystemClock.sleep(1500)
        audio.requestAudioFocus(other)
        try { await("The selection kept talking over the other app", 5) { service().speechParts == null && service().audioFocusRequest == null } }
        finally { audio.abandonAudioFocusRequest(other) }
    }

    @Test fun pausedNotificationOffersPlay() {
        assumeTrue("Notifications are off for this build", context.getSystemService(NotificationManager::class.java).areNotificationsEnabled())
        voice(phone)
        val doc = book(long); play(doc.id)
        await("No Pause button while playing: ${notificationButtons()}") { "Pause" in notificationButtons() }
        send(PlaybackActions.ACTION_PAUSE)
        await("No Play button after pausing: ${notificationButtons()}") { "Play" in notificationButtons() && "Pause" !in notificationButtons() }
    }

    @Test fun readingSpeedSurvivesANewEngine() {
        voice(phone)
        val doc = book("$long The end.")
        fun seconds(): Float {
            play(doc.id, rate = 2f)
            val started = SystemClock.elapsedRealtime()
            await("Sentence never ended") { PlaybackStateStore.currentIndex > 0 || !PlaybackStateStore.isPlaying }
            return ((SystemClock.elapsedRealtime() - started) / 1000f).also { send(PlaybackActions.ACTION_PAUSE); await("No pause") { !PlaybackStateStore.isPlaying } }
        }
        val before = seconds()
        instrumentation.runOnMainSync { service().run { tts?.shutdown(); tts = null; ttsReady = false } } // as a cloud voice does
        val after = seconds()
        Log.i("VernSpeed", "before=$before after=$after")
        assertEquals(before, after, before * .25f)
    }

    @Test fun aLostAudioTrackDoesNotBreakTheNextPlay() {
        voice(ryan)
        val doc = book("$long $long"); play(doc.id)
        SystemClock.sleep(1500)
        val output = requireNotNull(service().veritasAudioOutput)
        val field = output.javaClass.getDeclaredField("ownership").apply { isAccessible = true }
        (field.get(output) as com.veritas.reader.tts.PcmOutputOwnership<*>).withTrack { (it as android.media.AudioTrack).release() }
        await("The lost track was never noticed") { PlaybackStateStore.playbackFailure != null || PlaybackStateStore.currentIndex > 0 }
        play(doc.id)
        SystemClock.sleep(1500)
        assertTrue(PlaybackStateStore.statusMessage, PlaybackStateStore.isPlaying)
        assertTrue(requireNotNull(PlaybackStateStore.speechPosition).sourceStart >= 0)
    }

    @Test fun aBookDeletedWhilePlayingStops() {
        voice(phone)
        val doc = book("The first one is short. $long"); play(doc.id)
        repository.deleteDocument(doc.id)
        await("Still marked as playing") { !PlaybackStateStore.isPlaying }
        assertFalse(holdsSound())
    }

    @Test fun theVoiceCountsSentencesAsThePageDoes() {
        voice(phone)
        val text = (1..60).joinToString(" ") { "“This is spoken line number $it, which is long enough to matter.” \n\nSentence $it runs on without any stop, " + "word ".repeat(90) }
        val doc = book(text, pages = 1); play(doc.id, 40)
        val page = buildReaderDocument(doc, repository.readText(doc)).chunks
        assertEquals(page, service().chunks)
        assertEquals(page.size, PlaybackStateStore.chunkCount)
    }

    /** Run alone, then run z2 in a new process: the place inside the sentence must still be there. */
    @Test fun z1PauseInsideASentence() {
        voice(ryan)
        val doc = book(long); play(doc.id)
        await("Never got far enough") { (PlaybackStateStore.speechPosition?.sourceStart ?: 0) > long.indexOf("eleven") }
        send(PlaybackActions.ACTION_PAUSE)
        await("Did not pause") { !PlaybackStateStore.isPlaying }
        val place = requireNotNull(repository.loadPersistedResumePoint())
        context.getSharedPreferences("backend_check", 0).edit().putString("book", doc.id).putInt("place", place.charOffset).commit()
        books -= doc.id
    }
    @Test fun z2ContinueAfterARestart() {
        val saved = context.getSharedPreferences("backend_check", 0)
        val id = saved.getString("book", null); assumeTrue("Run z1 first", id != null)
        books += id!!
        voice(ryan); play(id)
        val place = saved.getInt("place", -1)
        Log.i("VernResume", "saved=$place started=${service().activeChunkBaseOffset} text='${long.substring(place).take(30)}'")
        saved.edit().clear().commit()
        assertEquals(place, service().activeChunkBaseOffset)
    }

    /** Files for a listener: the country and the pronoun, as a Vern voice reads them. */
    @Test fun theCountryIsSpelledOut() = runBlocking {
        voice(ryan)
        val engine = com.veritas.reader.tts.PiperEngine(context, ryan.voiceName)
        try {
            for ((name, text) in listOf("country" to "He moved to the US last year.", "pronoun" to "He moved to us last year.", "old" to null)) {
                val spoken = text?.let { SpeechPlan.segment("us", "r", 0, it, ryan, NarrationSettings(enabled = false), 1f, 1f, emptyList()).spoken.text }
                    ?: "He moved to the us last year."
                val audio = requireNotNull(engine.synthesizeFloat(spoken, 1f, 1f))
                Log.i("VernUS", "$name '$spoken' ${audio.samples.size * 1000L / audio.sampleRate} ms")
                PcmWavWriter(java.io.File(context.filesDir, "check-$name.wav"), audio.sampleRate).use { it.append(audio.pcm16()) }
            }
        } finally { engine.shutdown(); engine.awaitShutdown() }
    }
}

package com.veritas.reader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat

internal fun readerPlaybackAudioAttributes(): AudioAttributes =
    AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        // Android exempts CONTENT_TYPE_SPEECH players from automatic ducking.
        .setContentType(AudioAttributes.CONTENT_TYPE_UNKNOWN)
        .build()

internal fun PlaybackService.requestAudioFocus(): Boolean {
    // Reuse the same focus client. A new listener on every Play competes with
    // our previous request and delivers a duck/loss callback back to ourselves.
    audioFocusRequest?.let { return audioManager.requestAudioFocus(it) == android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED }
    lateinit var req: android.media.AudioFocusRequest
    val focusChangeListener = android.media.AudioManager.OnAudioFocusChangeListener { focusChange ->
        if (audioFocusRequest !== req) return@OnAudioFocusChangeListener
        when (focusChange) {
            android.media.AudioManager.AUDIOFOCUS_LOSS -> {
                pausedDueToTransientFocusLoss = false
                pauseSpeech(pbText(R.string.pb_paused_focus_lost))
            }
            android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (PlaybackStateStore.isPlaying) {
                    pausedDueToTransientFocusLoss = true
                    pauseSpeechTransiently(pbText(R.string.pb_paused_interrupted))
                } else if (speechParts?.selection == true || pendingSelectionText != null) {
                    pauseSpeech(pbText(R.string.pb_paused_interrupted))
                }
            }
            android.media.AudioManager.AUDIOFOCUS_GAIN -> {
                if (pausedDueToTransientFocusLoss) {
                    pausedDueToTransientFocusLoss = false
                    handlePlay(null)
                }
            }
        }
    }
    req = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(readerPlaybackAudioAttributes())
        .setWillPauseWhenDucked(false)
        .setOnAudioFocusChangeListener(focusChangeListener, mainHandler)
        .build()
    audioFocusRequest = req
    return audioManager.requestAudioFocus(req) == android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED
}

internal fun PlaybackService.abandonAudioFocus() {
    val previous = audioFocusRequest
    audioFocusRequest = null
    previous?.let { audioManager.abandonAudioFocusRequest(it) }
}

/** Bluetooth or wired headphones went away: stop instead of reading on through the phone's speaker. */
internal fun PlaybackService.createNoisyReceiver(): BroadcastReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
        // A book paused for a call must not start again on the speaker either, and pauseSpeech clears that.
        if (PlaybackStateStore.isPlaying || pausedDueToTransientFocusLoss || pendingSpeak ||
            speechParts != null || pendingSelectionText != null || documentLoadJob?.isActive == true) pauseSpeech()
    }
}

internal fun PlaybackService.registerNoisyReceiver() {
    ContextCompat.registerReceiver(this, noisyReceiver,
        IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
}

internal fun PlaybackService.createShakeEventListener(): SensorEventListener = object : SensorEventListener {
    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        lastAcceleration = currentAcceleration
        currentAcceleration = kotlin.math.sqrt((x * x + y * y + z * z).toDouble()).toFloat()
        val delta = currentAcceleration - lastAcceleration
        shakeAcceleration = shakeAcceleration * 0.9f + delta
        if (shakeAcceleration > 11.5f) {
            val now = System.currentTimeMillis()
            if (now - lastShakeTimestamp > 2000L) {
                lastShakeTimestamp = now
                onShakeDetected()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}

internal fun PlaybackService.registerShakeListenerIfNeeded() {
    if (isShakeListenerRegistered) return
    val settings = runCatching { repository.loadReaderSettings() }.getOrNull()
    if (settings?.shakeToExtendSleepTimer != false) {
        if (sensorManager == null) {
            sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        }
        accelerometer?.let { sensor ->
            sensorManager?.registerListener(shakeEventListener, sensor, SensorManager.SENSOR_DELAY_UI)
            isShakeListenerRegistered = true
        }
    }
}

internal fun PlaybackService.unregisterShakeListener() {
    if (isShakeListenerRegistered) {
        sensorManager?.unregisterListener(shakeEventListener)
        isShakeListenerRegistered = false
    }
}

internal fun PlaybackService.onShakeDetected() {
    val snapshot = PlaybackStateStore.activeSleepTimerSnapshot()
    val settings = runCatching { repository.loadReaderSettings() }.getOrNull()
    if (settings?.shakeToExtendSleepTimer == false) return

    // If sleep timer is active and near end (<= 3 min remaining):
    if (snapshot != null && snapshot.remainingMillis() <= 3 * 60 * 1000L) {
        val extendMillis = 10 * 60 * 1000L
        val action = snapshot.action
        val newSnapshot = VeritasSleepTimerRequest(
            durationMillis = extendMillis,
            action = action,
            stopAtEndOfSection = false
        )
        PlaybackStateStore.setSleepTimer(newSnapshot)
        repository.saveSleepTimerState(
            durationMillis = extendMillis,
            endsAtMillis = System.currentTimeMillis() + extendMillis,
            actionName = action.name,
            stopAtEndOfSection = false
        )
        scheduleSleepTimerFromStore()
        vibrateShake()
        PlaybackStateStore.statusMessage = pbText(R.string.pb_sleep_extended)
        updateMediaSessionState()
        refreshForegroundNotification()
    }
}

internal fun PlaybackService.vibrateShake() {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator?.vibrate(VibrationEffect.createOneShot(120L, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            vibrator?.vibrate(VibrationEffect.createOneShot(120L, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}

internal fun PlaybackService.createSleepTimerTicker(): Runnable = object : Runnable {
    override fun run() {
        val snapshot = PlaybackStateStore.armedSleepTimerSnapshot()
        if (snapshot == null) {
            applySleepVolume(1f)
            return
        }
        if (snapshot.stopAtEndOfSection) {
            return
        }
        val remaining = snapshot.remainingMillis()
        if (remaining <= 0) {
            fireSleepTimer()
        } else {
            applySleepVolume(if (remaining <= 60_000L) (remaining.toFloat() / 60_000f).coerceIn(0.05f, 1.0f) else 1f)
            mainHandler.postDelayed(this, 1000L)
        }
    }
}

/** The last minute fades every kind of voice. Android's own engines take the new level from their next sentence. */
internal fun PlaybackService.applySleepVolume(volume: Float) {
    sleepFadeVolume = volume
    cloudVoicePlayer.setVolume(volume)
    veritasAudioOutput?.setVolume(volume)
}

internal fun PlaybackService.scheduleSleepTimerFromStore() {
    cancelSleepTimerCallback()
    val snapshot = PlaybackStateStore.armedSleepTimerSnapshot() ?: return
    registerShakeListenerIfNeeded()
    if (snapshot.stopAtEndOfSection) {
        return
    }
    mainHandler.post(sleepTimerTicker)
}

internal fun PlaybackService.cancelSleepTimerCallback() {
    removeSleepTimerCallbacks()
    applySleepVolume(1f)
}

private fun PlaybackService.removeSleepTimerCallbacks() {
    mainHandler.removeCallbacks(sleepTimerTicker)
    sleepTimerRunnable?.let(mainHandler::removeCallbacks)
    sleepTimerRunnable = null
    unregisterShakeListener()
}

internal fun PlaybackService.cancelSleepTimer(message: String) {
    cancelSleepTimerCallback()
    PlaybackStateStore.clearSleepTimer()
    repository.clearSleepTimerState()
    PlaybackStateStore.statusMessage = message
    updateMediaSessionState()
    refreshForegroundNotification()
}

internal fun PlaybackService.fireSleepTimer() {
    val snapshot = PlaybackStateStore.armedSleepTimerSnapshot() ?: return
    val action = snapshot.action
    removeSleepTimerCallbacks()
    repository.clearSleepTimerState()
    PlaybackStateStore.clearSleepTimer()
    when (action) {
        VeritasSleepTimerAction.PAUSE -> pauseSpeech(pbText(R.string.pb_sleep_paused))
        VeritasSleepTimerAction.STOP  -> stopSpeechAndService(pbText(R.string.pb_sleep_stopped))
    }
    // Only now: raising it earlier would end the fade with a burst at full volume.
    applySleepVolume(1f)
}

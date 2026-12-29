package com.veritas.reader

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The speed and pitch of the open book. A book keeps the ones changed in it; until then it follows the general ones of
 * Settings (owner, 29 December 2026). Another book may hold the player meanwhile, and its speed stays as it is.
 */
internal class BookDelivery(private val context: Context, private val repository: DocumentRepository, private val scope: CoroutineScope) {
    private var own by mutableStateOf(1f to 1f)
    private var telling: Job? = null

    /** Rate and pitch to show for the book. */
    fun of(documentId: String?): Pair<Float, Float> =
        if (documentId == null || PlaybackStateStore.activeDocumentId == documentId) PlaybackStateStore.rate to PlaybackStateStore.pitch else own

    fun opened(documentId: String?) {
        own = repository.deliveryFor(documentId)
        if (PlaybackStateStore.isPlaying || (PlaybackStateStore.activeDocumentId ?: documentId) != documentId) return
        PlaybackStateStore.rate = own.first
        PlaybackStateStore.pitch = own.second
    }

    fun change(documentId: String, rate: Float = of(documentId).first, pitch: Float = of(documentId).second) {
        own = SpeechDelivery.userRate(rate) to SpeechDelivery.userPitch(pitch)
        val chosen = own
        writer.launch { repository.saveDocVoiceMemory(documentId, chosen.first, chosen.second) }
        if (PlaybackStateStore.activeDocumentId != documentId) return
        PlaybackStateStore.rate = chosen.first
        PlaybackStateStore.pitch = chosen.second
        // The voice takes up only the value settled on, not every step of a slider.
        telling?.cancel()
        telling = scope.launch(Dispatchers.Main) {
            delay(150)
            if (PlaybackStateStore.activeDocumentId == documentId) sendPlaybackIntent(context,
                PlaybackActions.ACTION_UPDATE_PLAYBACK_SETTINGS, rate = chosen.first, pitch = chosen.second)
        }
    }

    private companion object {
        /** One at a time, in the order of the changes, and not cut off when the book closes. */
        val writer = CoroutineScope(Dispatchers.IO.limitedParallelism(1))
    }
}

/** The book's own speed and pitch, else the general ones of Settings. */
internal fun DocumentRepository.deliveryFor(documentId: String?): Pair<Float, Float> =
    documentId?.let(::loadDocVoiceMemory) ?: loadVoiceSettings().let { it.preferredRate to it.preferredPitch }

/** The settings with the speed and pitch of the book. */
internal fun VoiceSettings.withDelivery(delivery: Pair<Float, Float>): VoiceSettings = copy(
    preferredRate = delivery.first, preferredPitch = delivery.second,
    profileName = voicePresets().firstOrNull { it.rate == delivery.first && it.pitch == delivery.second }?.name ?: profileName
)

/** Before 3.2.0 every book that was heard got a speed of its own; one equal to the general speed was never chosen. */
internal fun DocumentRepository.releaseUnchangedSpeeds() {
    if (prefs.getBoolean("book_speeds_released", false)) return
    val general = loadVoiceSettings()
    synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
        val kept = keepOwnSpeeds(prefs.getString("doc_voice_memory", "{}") ?: "{}", general.preferredRate, general.preferredPitch)
        prefs.edit().putString("doc_voice_memory", kept).putBoolean("book_speeds_released", true).apply()
    }
}

internal fun keepOwnSpeeds(raw: String, rate: Float, pitch: Float): String {
    val books = runCatching { org.json.JSONObject(raw) }.getOrDefault(org.json.JSONObject())
    books.keys().asSequence().toList().forEach { id ->
        val book = books.optJSONObject(id)
        if (book == null || (kotlin.math.abs(book.optDouble("rate", 1.0) - rate) < .001 && kotlin.math.abs(book.optDouble("pitch", 1.0) - pitch) < .001))
            books.remove(id)
    }
    return books.toString()
}

package com.veritas.reader

import com.google.mlkit.nl.languageid.LanguageIdentification
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

object LanguageDetector {
    suspend fun detectLanguage(text: String): String = identify(text) ?: "en"

    /** Null when the language can't be told, rather than guessing English. */
    suspend fun identify(text: String): String? {
        if (text.isBlank()) return null
        return runCatching {
            withTimeoutOrNull(1000L) {
                suspendCancellableCoroutine { continuation ->
                    fun finish(language: String?) { if (continuation.isActive) continuation.resume(language) }
                    runCatching {
                        LanguageIdentification.getClient().identifyLanguage(text.take(2000))
                            .addOnSuccessListener { finish(it.takeIf { code -> code != "und" }) }
                            .addOnFailureListener { finish(null) }
                    }.onFailure { finish(null) }
                }
            }
        }.getOrNull()
    }
}

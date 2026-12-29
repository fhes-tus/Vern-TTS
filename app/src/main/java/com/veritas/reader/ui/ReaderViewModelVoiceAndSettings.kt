package com.veritas.reader.ui

import com.veritas.reader.SpeechDelivery

import android.app.Application
import android.content.Intent
import androidx.lifecycle.viewModelScope
import com.veritas.reader.AskAiSettings
import com.veritas.reader.DocumentRepository
import com.veritas.reader.NarrationSettings
import com.veritas.reader.PlaybackActions
import com.veritas.reader.PlaybackStateStore
import com.veritas.reader.PronunciationRule
import com.veritas.reader.ReaderSettings
import com.veritas.reader.TtsVoiceOption
import com.veritas.reader.VoiceManager
import com.veritas.reader.VoiceSettings
import com.veritas.reader.VernSettingsProfile
import com.veritas.reader.R
import com.veritas.reader.addAiPromptHistory
import com.veritas.reader.addAiPromptTemplate
import com.veritas.reader.addPronunciationRule
import com.veritas.reader.clearAiPromptHistory
import com.veritas.reader.deleteAiPromptTemplate
import com.veritas.reader.deliveryFor
import com.veritas.reader.loadPronunciationRules
import com.veritas.reader.removePronunciationRule
import com.veritas.reader.sendPlaybackIntent
import com.veritas.reader.togglePronunciationRule
import com.veritas.reader.withEngine
import com.veritas.reader.withSystemVoice
import com.veritas.reader.withVoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

fun ReaderViewModel.saveReaderSettings(update: ReaderSettings) = saveReaderSettings(update, importingProfile = false)

internal fun ReaderViewModel.applySettingsProfile(profile: VernSettingsProfile) =
    saveReaderSettings(profile.applyTo(uiState.value.readerSettings), importingProfile = true)

private fun ReaderViewModel.saveReaderSettings(update: ReaderSettings, importingProfile: Boolean) {
    val previous = uiState.value.readerSettings
    val revision = ++readerSettingsSaveRevision
    val normalized = update.copy(fontSizeSp = update.fontSizeSp.coerceIn(10, 28),
        sectionSpacingDp = update.sectionSpacingDp.coerceIn(6, 24),
        themeId = com.veritas.reader.VeritasThemeCatalog.normalizeThemeId(update.themeId),
        themePackId = com.veritas.reader.VeritasThemePackCatalog.normalizePackId(update.themePackId),
        customAccentColor = com.veritas.reader.normalizeCustomAccent(update.customAccentColor))
    _uiState.update { it.copy(readerSettings = normalized) }
    PlaybackStateStore.autoPlayQueue = normalized.autoPlayQueue
    viewModelScope.launch {
        try {
            val saved = withContext(Dispatchers.IO) {
                synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
                    if (revision != readerSettingsSaveRevision) return@synchronized null
                    repository.saveReaderSettings(normalized, reconcileBackupSchedule = true, requireDurableWrite = importingProfile)
                }
            } ?: return@launch
            if (revision == readerSettingsSaveRevision) _uiState.update {
                it.copy(
                    readerSettings = saved,
                    importMessage = if (importingProfile) getApplication<Application>().getString(R.string.vern_settings_import_saved)
                    else it.importMessage
                )
            }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            if (revision == readerSettingsSaveRevision) {
                val message = if (importingProfile) getApplication<Application>().getString(R.string.vern_settings_import_save_failed)
                else "Could not save display preferences. Please try again."
                _uiState.update { it.copy(readerSettings = previous, importMessage = message) }
                PlaybackStateStore.autoPlayQueue = previous.autoPlayQueue
            }
        }
    }
}

fun ReaderViewModel.reloadReaderSettings() {
    val revision = readerSettingsSaveRevision
    viewModelScope.launch(Dispatchers.IO) {
        val loaded = repository.loadReaderSettings()
        withContext(Dispatchers.Main) {
            if (revision == readerSettingsSaveRevision) _uiState.update { it.copy(readerSettings = loaded) }
        }
    }
}

/** The PDF viewer saves voice, speed and pitch on its own; take them up on return, so they are not saved over. */
fun ReaderViewModel.reloadVoiceSettings() {
    val revision = voiceSettingsSaveRevision
    if (voiceSettingsSaveJob?.isActive == true) return
    viewModelScope.launch(Dispatchers.IO) {
        val loaded = repository.loadVoiceSettings()
        withContext(Dispatchers.Main) {
            if (revision == voiceSettingsSaveRevision) _uiState.update { it.copy(voiceSettings = loaded) }
        }
    }
}

fun ReaderViewModel.saveNotesSettings(update: NotesSettings) {
    val previous = uiState.value.notesSettings
    val normalized = update.normalized()
    _uiState.update { it.copy(notesSettings = normalized) }
    viewModelScope.launch(Dispatchers.IO) {
        notesSettingsSaveMutex.withLock {
            if (uiState.value.notesSettings != normalized) return@withLock
            runCatching { NotesSettingsStore.save(getApplication(), normalized) }.onFailure {
                _uiState.update { state ->
                    if (state.notesSettings == normalized) state.copy(notesSettings = previous) else state
                }
                withContext(Dispatchers.Main) { android.widget.Toast.makeText(getApplication(), com.veritas.reader.AppText.get(getApplication(), com.veritas.reader.R.string.toast_notes_prefs_failed), android.widget.Toast.LENGTH_LONG).show() }
            }
        }
    }
}

fun ReaderViewModel.addPronunciationRule() {
    val draft = uiState.value
    if (draft.newRuleFind.isBlank()) return
    val editor = com.veritas.reader.SpeechRuleDraft(draft.newRuleFind, draft.newRuleReplaceWith,
        draft.newRuleKind, draft.newRuleCaseSensitive, draft.newRuleSkip, draft.editingRuleId)
    val candidate = editor.rule()
    val validation = editor.error()
    if (validation != null) {
        _uiState.update { it.copy(newRuleError = validation) }
        return
    }
    viewModelScope.launch(Dispatchers.IO) {
        try {
            val rules = repository.addPronunciationRule(candidate.find, candidate.replaceWith, candidate.matchKind,
                candidate.caseSensitive, draft.editingRuleId)
            withContext(Dispatchers.Main) {
                _uiState.update {
                    val unchanged = it.newRuleFind == draft.newRuleFind && it.newRuleReplaceWith == draft.newRuleReplaceWith &&
                        it.newRuleKind == draft.newRuleKind && it.newRuleSkip == draft.newRuleSkip &&
                        it.newRuleCaseSensitive == draft.newRuleCaseSensitive && it.editingRuleId == draft.editingRuleId
                    val updated = it.copy(pronunciationRules = rules, newRuleError = null)
                    if (unchanged) updated.copy(newRuleFind = "", newRuleReplaceWith = "", editingRuleId = null,
                        newRuleKind = com.veritas.reader.SpeechRuleKind.LITERAL, newRuleSkip = false, newRuleCaseSensitive = false)
                    else updated
                }
                restartCurrentSectionIfPlaying()
            }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            withContext(Dispatchers.Main) { _uiState.update { it.copy(newRuleError = error.message ?: "Could not save this rule. Try again.") } }
        }
    }
}

fun ReaderViewModel.togglePronunciationRule(rule: PronunciationRule) {
    viewModelScope.launch(Dispatchers.IO) {
        val rules = repository.togglePronunciationRule(rule.id)
        withContext(Dispatchers.Main) {
            _uiState.update { if (it.editingRuleId == rule.id) it.copy(pronunciationRules = rules,
                editingRuleId = null, newRuleFind = "", newRuleReplaceWith = "", newRuleError = null) else it.copy(pronunciationRules = rules) }
            restartCurrentSectionIfPlaying()
        }
    }
}

fun ReaderViewModel.removePronunciationRule(rule: PronunciationRule) {
    viewModelScope.launch(Dispatchers.IO) {
        val rules = repository.removePronunciationRule(rule.id)
        withContext(Dispatchers.Main) {
            _uiState.update { if (it.editingRuleId == rule.id) it.copy(pronunciationRules = rules,
                editingRuleId = null, newRuleFind = "", newRuleReplaceWith = "", newRuleError = null) else it.copy(pronunciationRules = rules) }
            restartCurrentSectionIfPlaying()
        }
    }
}

fun ReaderViewModel.restartCurrentSectionIfPlaying() {
    val doc = uiState.value.activeDocument ?: return
    val docId = doc.id ?: return
    if (isReaderPlaying) {
        requestNotificationPermissionForPlayback()
        sendPlaybackIntent(
            context = getApplication(),
            action = PlaybackActions.ACTION_PLAY,
            documentId = docId,
            startIndex = currentReaderIndex
        )
    }
}

fun ReaderViewModel.saveVoiceSettings(update: VoiceSettings) {
    val revision = ++voiceSettingsSaveRevision
    voiceSettingsSaveJob?.cancel()
    // Show every gesture immediately; apply only the latest settled value to
    // speech, rather than flushing the sentence for each slider movement.
    _uiState.update { it.copy(voiceSettings = update) }
    voiceSettingsSaveJob = viewModelScope.launch {
        kotlinx.coroutines.delay(150)
        val (saved, delivery) = withContext(Dispatchers.IO) {
            synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
                if (revision != voiceSettingsSaveRevision) return@synchronized null
                val previousRate = repository.loadVoiceSettings().preferredRate
                val result = repository.saveVoiceSettings(update)
                if (previousRate != result.preferredRate) completeQuestSpeed()
                // A book with a speed of its own keeps it; the others take up the general one.
                result to repository.deliveryFor(PlaybackStateStore.activeDocumentId)
            }
        } ?: return@launch
        if (revision != voiceSettingsSaveRevision) return@launch
        withContext(Dispatchers.Main) {
            _uiState.update { it.copy(voiceSettings = saved) }
            PlaybackStateStore.rate = delivery.first
            PlaybackStateStore.pitch = delivery.second
            PlaybackStateStore.statusMessage = com.veritas.reader.AppText.get(getApplication(), com.veritas.reader.R.string.pb_voice_updated, saved.displayName)
            sendPlaybackIntent(
                context = getApplication(),
                action = PlaybackActions.ACTION_UPDATE_PLAYBACK_SETTINGS,
                rate = delivery.first,
                pitch = delivery.second
            )
        }
    }
}

/** Speed and pitch belong to the open book; with none open they are the general ones. */
internal fun ReaderViewModel.changeDelivery(profileName: String? = null, rate: Float? = null, pitch: Float? = null) {
    val docId = uiState.value.activeDocument?.id
    if (docId == null) {
        val settings = uiState.value.voiceSettings
        saveVoiceSettings(settings.copy(profileName = profileName ?: settings.profileName,
            preferredRate = rate ?: settings.preferredRate, preferredPitch = pitch ?: settings.preferredPitch))
        return
    }
    val (shownRate, shownPitch) = bookDelivery.of(docId)
    bookDelivery.change(docId, rate ?: shownRate, pitch ?: shownPitch)
    if (rate != null && rate != shownRate) completeQuestSpeed()
}

fun ReaderViewModel.saveNarrationSettings(update: NarrationSettings) {
    _uiState.update { it.copy(narrationSettings = update) }
    viewModelScope.launch(Dispatchers.IO) {
        val saved = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
            if (uiState.value.narrationSettings != update) return@synchronized null
            repository.saveNarrationSettings(update)
        } ?: return@launch
        withContext(Dispatchers.Main) {
            if (uiState.value.narrationSettings != update) return@withContext
            _uiState.update { it.copy(narrationSettings = saved) }
            restartCurrentSectionIfPlaying()
        }
    }
}

fun ReaderViewModel.saveAskAiSettings(update: AskAiSettings) {
    _uiState.update { it.copy(askAiSettings = update) }
    viewModelScope.launch(Dispatchers.IO) {
        val saved = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
            if (uiState.value.askAiSettings != update) return@synchronized null
            repository.saveAskAiSettings(update)
        } ?: return@launch
        withContext(Dispatchers.Main) {
            _uiState.update {
                it.copy(
                    askAiSettings = if (it.askAiSettings == update) saved else it.askAiSettings,
                    importMessage = "Ask AI preference updated: ${saved.assistantLabel}."
                )
            }
        }
    }
}

fun ReaderViewModel.deleteAiPromptTemplate(id: String) {
    viewModelScope.launch(Dispatchers.IO) {
        val templates = repository.deleteAiPromptTemplate(id)
        withContext(Dispatchers.Main) {
            _uiState.update { it.copy(aiPromptTemplates = templates) }
        }
    }
}

fun ReaderViewModel.recordAiPrompt(documentTitle: String, promptType: String, scope: String, prompt: String) {
    viewModelScope.launch(Dispatchers.IO) {
        val history = repository.addAiPromptHistory(documentTitle, promptType, scope, prompt)
        withContext(Dispatchers.Main) {
            _uiState.update { it.copy(aiPromptHistory = history) }
        }
    }
}

fun ReaderViewModel.clearAiPromptHistory() {
    viewModelScope.launch(Dispatchers.IO) {
        val history = repository.clearAiPromptHistory()
        withContext(Dispatchers.Main) {
            _uiState.update { it.copy(aiPromptHistory = history) }
        }
    }
}

fun ReaderViewModel.loadVoicesForEngine(enginePackage: String = uiState.value.voiceSettings.enginePackage) {
    _uiState.update { it.copy(voiceLoadInProgress = true, voiceMessage = null) }
    voiceJob?.cancel()
    voiceJob = viewModelScope.launch(Dispatchers.IO) {
        val result = runCatching { VoiceManager.loadVoices(getApplication(), enginePackage) }
        withContext(Dispatchers.Main) {
            _uiState.update { it.copy(voiceLoadInProgress = false) }
            result.onSuccess { options ->
                _uiState.update { state ->
                    state.copy(
                        ttsVoices = options,
                        voiceMessage = if (options.isEmpty()) "No selectable voices were reported by this TTS engine. Try installing voice data or choosing another engine." else null
                    )
                }
            }.onFailure { error ->
                _uiState.update { state ->
                    state.copy(
                        ttsVoices = emptyList(),
                        voiceMessage = "Could not load voices: ${error.message ?: "unknown error"}"
                    )
                }
            }
        }
    }
}

fun ReaderViewModel.previewVoice(voice: TtsVoiceOption) =
    com.veritas.reader.previewVoiceOption(getApplication(), voice, uiState.value.voiceSettings.voiceShaping)

fun ReaderViewModel.previewActiveVoiceWithPreset(rate: Float, pitch: Float) =
    com.veritas.reader.previewVoiceSettings(getApplication(), uiState.value.voiceSettings, rate, pitch)

fun ReaderViewModel.openSystemTtsSettings() = com.veritas.reader.openSystemTtsSettings(getApplication())

fun ReaderViewModel.selectVoice(voice: TtsVoiceOption) =
    saveVoiceSettings(uiState.value.let { it.voiceSettings.withVoice(voice, it.ttsEngines) })

fun ReaderViewModel.selectVoiceEngine(engine: com.veritas.reader.TtsEngineOption) =
    saveVoiceSettings(uiState.value.voiceSettings.withEngine(getApplication(), engine))

fun ReaderViewModel.useSystemDefaultVoice() = saveVoiceSettings(uiState.value.voiceSettings.withSystemVoice())

fun ReaderViewModel.refreshVoiceEngines() {
    updateState { it.copy(ttsEngines = VoiceManager.loadInstalledEngines(getApplication())) }
}

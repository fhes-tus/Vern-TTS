package com.veritas.reader

import com.veritas.reader.ui.currentReaderIndex

import com.veritas.reader.ui.withVisibility

import android.content.Context
import com.veritas.reader.VernAlertDialog as AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.veritas.reader.ui.OnboardingController
import com.veritas.reader.ui.ReaderUi
import com.veritas.reader.ui.ReaderViewModel
import com.veritas.reader.ui.addPronunciationRule
import com.veritas.reader.ui.checkForUpdates
import com.veritas.reader.ui.cleanupOriginals
import com.veritas.reader.ui.clearAppCache
import com.veritas.reader.ui.computeStorage
import com.veritas.reader.ui.saveUserName
import com.veritas.reader.ui.createWelcomeDocumentSilently
import com.veritas.reader.ui.loadVoicesForEngine
import com.veritas.reader.ui.openCurrentPageTextEditor
import com.veritas.reader.ui.openFileBrowser
import com.veritas.reader.ui.openSystemTtsSettings
import com.veritas.reader.ui.openTtsDataInstaller
import com.veritas.reader.ui.previewActiveVoiceWithPreset
import com.veritas.reader.ui.previewVoice
import com.veritas.reader.ui.refreshVoiceEngines
import com.veritas.reader.ui.useSystemDefaultVoice
import com.veritas.reader.ui.selectVoiceEngine
import com.veritas.reader.ui.selectVoice
import com.veritas.reader.ui.removePronunciationRule
import com.veritas.reader.ui.resetQuestProgress
import com.veritas.reader.ui.saveReaderSettings
import com.veritas.reader.ui.saveVoiceSettings
import com.veritas.reader.ui.screens.AccessibilitySettingsDialog
import com.veritas.reader.ui.screens.PronunciationSheet
import com.veritas.reader.ui.screens.ReaderSettingsDialog
import com.veritas.reader.ui.screens.SettingsHubDialog
import com.veritas.reader.ui.screens.StorageDialog
import com.veritas.reader.ui.screens.VoiceStudioDialog
import com.veritas.reader.ui.screens.formatVeritasBytes
import com.veritas.reader.ui.screens.menuString
import com.veritas.reader.ui.startRecordSoundFile
import com.veritas.reader.ui.togglePronunciationRule
import kotlinx.coroutines.launch
import com.veritas.reader.ui.kit.TextButton


@Composable
internal fun MainSettingsDialogsHost(
    viewModel: ReaderViewModel,
    uiState: ReaderUi,
    showUnrestrictedBatteryDialog: Boolean,
    onDismissUnrestrictedBatteryDialog: () -> Unit
) {
    val context = LocalContext.current
    var showStorageTools by remember { mutableStateOf(false) }
    var showBatteryDialog by remember(showUnrestrictedBatteryDialog) { mutableStateOf(showUnrestrictedBatteryDialog) }
    val batteryPrefs = remember(context) { context.getSharedPreferences("veritas_reader_library", Context.MODE_PRIVATE) }

    if (PlaybackStateStore.playbackVoiceNotInstalled) {
        AlertDialog(
            onDismissRequest = { PlaybackStateStore.playbackVoiceNotInstalled = false },
            title = { Text(menuString(R.string.playback_voice_not_installed_title)) },
            text = { Text(menuString(R.string.playback_voice_not_installed_message)) },
            confirmButton = {
                TextButton(onClick = {
                    PlaybackStateStore.playbackVoiceNotInstalled = false
                    viewModel.updateState { it.withVisibility(VeritasScreen.VOICE_STUDIO, true) }
                }) { Text(menuString(R.string.ui_voice_studio)) }
            },
            dismissButton = {
                TextButton(onClick = { PlaybackStateStore.playbackVoiceNotInstalled = false }) {
                    Text(menuString(R.string.ui_close))
                }
            }
        )
    }

        if (uiState.showSettingsHub) {
            SettingsHubDialog(
                uiState = uiState,
                onDismiss = { viewModel.updateState { it.withVisibility(VeritasScreen.SETTINGS_HUB, false) } },
                onOpenReaderSettings = { viewModel.updateState { it.withVisibility(VeritasScreen.READER_SETTINGS, true) } },
                onOpenVoiceStudio = { viewModel.updateState { it.withVisibility(VeritasScreen.VOICE_STUDIO, true) } },
                onOpenNarrationStudio = { viewModel.updateState { it.withVisibility(VeritasScreen.NARRATION_STUDIO, true) } },
                onOpenPronunciationRules = { viewModel.updateState { it.withVisibility(VeritasScreen.PRONUNCIATION_RULES, true) } },
                onOpenBackupRestore = { viewModel.updateState { it.withVisibility(VeritasScreen.BACKUP_TOOLS, true) } },
                onOpenSyncCenter = { viewModel.updateState { it.withVisibility(VeritasScreen.SYNC_CENTER, true) } },
                onOpenAiCenter = { viewModel.updateState { it.withVisibility(VeritasScreen.AI_CENTER, true) } },
                onOpenAskAiSettings = { viewModel.updateState { it.withVisibility(VeritasScreen.ASK_AI_SETTINGS, true) } },
                onStartRecord = { viewModel.startRecordSoundFile() },
                onOpenTextEditor = { viewModel.openCurrentPageTextEditor() },
                onOpenTutorial = {
                    // The welcome closes Settings itself, once it is drawn underneath.
                    viewModel.resetQuestProgress()
                    viewModel.createWelcomeDocumentSilently()
                    OnboardingController.activeStep = null
                },
                onOpenPdfTools = { viewModel.updateState { it.withVisibility(VeritasScreen.PDF_IMPORT_TOOLS, true) } },
                onOpenFileBrowser = { viewModel.openFileBrowser() },
                onOpenSleepTimer = { viewModel.updateState { it.withVisibility(VeritasScreen.SLEEP_TIMER, true) } },
                onOpenReadingLists = { viewModel.updateState { it.withVisibility(VeritasScreen.READING_LISTS, true) } },
                onOpenStorage = { showStorageTools = true },
                onOpenAccessibility = { viewModel.updateState { it.withVisibility(VeritasScreen.ACCESSIBILITY_SETTINGS, true) } },
                onCheckForUpdates = { viewModel.checkForUpdates(isManual = true) },
                onSaveCustomization = { viewModel.saveReaderSettings(it) }
            )
        }

        if (showStorageTools) {
            var breakdown by remember { mutableStateOf<StorageBreakdown?>(null) }
            var candidates by remember { mutableStateOf<List<Pair<SavedDocument, Long>>>(emptyList()) }
            var cleanupMessage by remember { mutableStateOf<String?>(null) }
            var refreshTick by remember { mutableIntStateOf(0) }
            var cleaning by remember { mutableStateOf(false) }
            val storageScope = rememberCoroutineScope()
            val resources = LocalResources.current
            LaunchedEffect(refreshTick) {
                val (computedBreakdown, computedCandidates) = viewModel.computeStorage()
                breakdown = computedBreakdown
                candidates = computedCandidates
            }
            StorageDialog(
                breakdown = breakdown,
                candidates = candidates,
                cleanupMessage = cleanupMessage,
                cleaning = cleaning,
                onNoteMediaCleaned = { refreshTick++ },
                onSmartCleanup = { ids ->
                    cleaning = true
                    storageScope.launch {
                        try {
                            val result = viewModel.cleanupOriginals(ids)
                            cleanupMessage = resources.getString(R.string.settings_storage_freed,
                                formatVeritasBytes(result.freedBytes), result.removedFiles)
                            refreshTick++
                        } finally {
                            cleaning = false
                        }
                    }
                },
                onClearCache = {
                    cleaning = true
                    storageScope.launch {
                        try {
                            val freed = viewModel.clearAppCache()
                            cleanupMessage = resources.getString(R.string.settings_cache_cleared, formatVeritasBytes(freed))
                            refreshTick++
                        } finally {
                            cleaning = false
                        }
                    }
                },
                onClearData = {
                    runCatching {
                        context.getSystemService(android.app.ActivityManager::class.java)?.clearApplicationUserData() == true
                    }.getOrDefault(false)
                },
                onDismiss = { showStorageTools = false }
            )
        }

        if (showBatteryDialog) {
            UnrestrictedBatteryDialog(
                onDismiss = { showBatteryDialog = false; onDismissUnrestrictedBatteryDialog() },
                onOpenSettings = {
                    requestIgnoreBatteryOptimizations(context)
                },
                onNeverAskAgain = {
                    batteryPrefs.edit().putBoolean("battery_unrestricted_never_ask", true).apply()
                }
            )
        }

        if (uiState.showVoiceStudio) {
            VoiceStudioDialog(
                settings = uiState.voiceSettings,
                onVoiceShapingChange = { enabled -> viewModel.saveVoiceSettings(uiState.voiceSettings.copy(voiceShaping = enabled)) },
                engines = uiState.ttsEngines,
                voices = uiState.ttsVoices,
                loadingVoices = uiState.voiceLoadInProgress,
                onRefreshEngines = { viewModel.refreshVoiceEngines() },
                onLoadVoices = { viewModel.loadVoicesForEngine() },
                onUseSystemDefault = { viewModel.useSystemDefaultVoice() },
                onEngineSelected = { engine -> viewModel.selectVoiceEngine(engine) },
                onLanguageSelected = { localeTag ->
                    viewModel.saveVoiceSettings(
                        uiState.voiceSettings.copy(
                            enginePackage = "",
                            engineLabel = "System default",
                            localeTag = localeTag,
                            voiceName = "",
                            voiceLabel = "System default voice"
                        )
                    )
                },
                onShowNetworkVoicesChange = { showNetwork ->
                    viewModel.saveVoiceSettings(
                        uiState.voiceSettings.copy(
                            showNetworkVoices = showNetwork
                        )
                    )
                },
                onVoiceSelected = { voice -> viewModel.selectVoice(voice) },
                onPreviewVoice = { voice -> viewModel.previewVoice(voice) },
                onPreviewActiveVoiceWithPreset = { rate, pitch -> viewModel.previewActiveVoiceWithPreset(rate, pitch) },
                onPresetSelected = { name, rate, pitch ->
                    viewModel.saveVoiceSettings(
                        uiState.voiceSettings.copy(
                            profileName = name,
                            preferredRate = rate,
                            preferredPitch = pitch
                        )
                    )
                },
                onAddLanguageVoice = { viewModel.openTtsDataInstaller() },
                onOpenSystemTtsSettings = { viewModel.openSystemTtsSettings() },
                onDismiss = { viewModel.updateState { it.withVisibility(VeritasScreen.VOICE_STUDIO, false) } }
            )
        }

        if (uiState.showReaderSettings) {
            val activeDoc = uiState.activeDocument
            val textModel = activeDoc?.let { ReaderTextModelCache.get(it.id, it.rawText, it.pageCount) }
            val totalPages = textModel?.pageCount?.coerceAtLeast(1) ?: 1
            val currentPage = textModel?.sentences?.getOrNull(uiState.currentReaderIndex)?.pageNumber ?: 1

            ReaderSettingsDialog(
                settings = uiState.readerSettings,
                userName = uiState.userName,
                onUserNameChange = viewModel::saveUserName,
                onReadingSettingsChange = { viewModel.saveReaderSettings(it) },
                onToggleGlassFloatingControls = {
                    viewModel.saveReaderSettings(uiState.readerSettings.copy(glassFloatingControls = !uiState.readerSettings.glassFloatingControls))
                },
                onDismiss = { viewModel.updateState { it.withVisibility(VeritasScreen.READER_SETTINGS, false) } },
                currentPage = currentPage,
                totalPages = totalPages,
                onJumpToPage = if (activeDoc != null) {
                    { pageNo ->
                        textModel?.sentences?.firstOrNull { it.pageNumber >= pageNo }?.let {
                            viewModel.moveTo(it.index, false)
                        }
                    }
                } else null,
                onFontSizeChange = { size ->
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(
                            fontSizeSp = size
                        )
                    )
                },
                onSpacingChange = { spacing ->
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(
                            sectionSpacingDp = spacing
                        )
                    )
                },
                onThemeChange = { themeId ->
                    val isHc = themeId == "dark_high_contrast" || themeId == "white_high_contrast"
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(
                            themeId = themeId,
                            previousThemeId = if (isHc) uiState.readerSettings.previousThemeId else null
                        )
                    )
                },
                onThemePackChange = { packId ->
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(
                            themePackId = packId
                        )
                    )
                },
                onToggleVibrantHero = {
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(
                            vibrantHero = !uiState.readerSettings.vibrantHero
                        )
                    )
                },
                onToggleAutoPlayQueue = {
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(
                            autoPlayQueue = !uiState.readerSettings.autoPlayQueue
                        )
                    )
                },
                onUiFontChange = { fontId ->
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(
                            uiFontId = fontId
                        )
                    )
                },
                onPaperToneModeChange = { mode ->
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(
                            paperToneMode = mode.name.lowercase()
                        )
                    )
                },
                onToggleAmoledMode = {
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(
                            amoledMode = !uiState.readerSettings.amoledMode
                        )
                    )
                }
            )
        }

        if (uiState.showAccessibilitySettings) {
            AccessibilitySettingsDialog(
                settings = uiState.readerSettings,
                onDismiss = { viewModel.updateState { it.withVisibility(VeritasScreen.ACCESSIBILITY_SETTINGS, false) } },
                onThemeChange = { themeId ->
                    viewModel.saveReaderSettings(uiState.readerSettings.copy(themeId = themeId))
                },
                onToggleContrastTheme = { themeId, previousThemeId ->
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(
                            themeId = themeId,
                            previousThemeId = previousThemeId
                        )
                    )
                },
                onToggleAdaptiveCover = {
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(adaptiveCover = !uiState.readerSettings.adaptiveCover)
                    )
                },
                onToggleSectionNumbers = {
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(showSectionNumbers = !uiState.readerSettings.showSectionNumbers)
                    )
                },
                onGoalMinutesChange = { minutes ->
                    viewModel.saveReaderSettings(uiState.readerSettings.copy(dailyGoalMinutes = minutes))
                },
                onToggleStreakReminder = {
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(streakReminderEnabled = !uiState.readerSettings.streakReminderEnabled)
                    )
                },
                onToggleReduceTransparency = {
                    viewModel.saveReaderSettings(uiState.readerSettings.copy(reduceTransparency = !uiState.readerSettings.reduceTransparency))
                },
                onToggleReduceMotion = {
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(reduceMotion = !uiState.readerSettings.reduceMotion)
                    )
                },
                onToggleBionicReading = {
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(bionicReading = !uiState.readerSettings.bionicReading)
                    )
                },
                onToggleShakeToExtend = {
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(shakeToExtendSleepTimer = !uiState.readerSettings.shakeToExtendSleepTimer)
                    )
                },
                onToggleCollapsibleBars = {
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(collapsibleReaderBars = !uiState.readerSettings.collapsibleReaderBars)
                    )
                },
                onRestoreDefaults = {
                    val defaults = ReaderSettings()
                    val current = viewModel.uiState.value.readerSettings
                    viewModel.saveReaderSettings(current.copy(
                        adaptiveCover = defaults.adaptiveCover,
                        showSectionNumbers = defaults.showSectionNumbers,
                        dailyGoalMinutes = defaults.dailyGoalMinutes,
                        streakReminderEnabled = defaults.streakReminderEnabled,
                        reduceMotion = defaults.reduceMotion,
                        reduceTransparency = defaults.reduceTransparency,
                        bionicReading = defaults.bionicReading,
                        shakeToExtendSleepTimer = defaults.shakeToExtendSleepTimer,
                        collapsibleReaderBars = defaults.collapsibleReaderBars,
                        showNavLabels = defaults.showNavLabels,
                        themeId = current.previousThemeId ?: current.themeId,
                        previousThemeId = null
                    ))
                },
                onToggleNavLabels = {
                    viewModel.saveReaderSettings(
                        uiState.readerSettings.copy(showNavLabels = !uiState.readerSettings.showNavLabels)
                    )
                }
            )
        }

        if (uiState.showPronunciationRules) {
            PronunciationSheet(
                rules = uiState.pronunciationRules,
                voiceSettings = uiState.voiceSettings,
                draft = SpeechRuleDraft(uiState.newRuleFind, uiState.newRuleReplaceWith, uiState.newRuleKind,
                    uiState.newRuleCaseSensitive, uiState.newRuleSkip, uiState.editingRuleId),
                saveError = uiState.newRuleError,
                onDraftChange = { draft ->
                    viewModel.updateState { it.copy(newRuleFind = draft.find, newRuleReplaceWith = draft.replaceWith,
                        newRuleKind = draft.kind, newRuleCaseSensitive = draft.caseSensitive,
                        newRuleSkip = draft.skip, editingRuleId = draft.id, newRuleError = null) }
                },
                onAddRule = { viewModel.addPronunciationRule() },
                onToggleRule = { rule -> viewModel.togglePronunciationRule(rule) },
                onRemoveRule = { rule -> viewModel.removePronunciationRule(rule) },
                onDismiss = { viewModel.updateState { it.withVisibility(VeritasScreen.PRONUNCIATION_RULES, false) } }
            )
        }


}

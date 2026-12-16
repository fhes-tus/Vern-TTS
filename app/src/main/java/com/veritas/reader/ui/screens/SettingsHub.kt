package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.derivedStateOf
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.LocalVernCardEntrance
import com.veritas.reader.R
import com.veritas.reader.ReaderSettings
import com.veritas.reader.ResolvedVeritasFeature
import com.veritas.reader.SavedDocument
import com.veritas.reader.StorageBreakdown
import com.veritas.reader.VeritasFeatureContext
import com.veritas.reader.VeritasFeatureId
import com.veritas.reader.VeritasFeatureRegistry
import com.veritas.reader.VeritasFeatureSurface
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.VernDialog as Dialog
import com.veritas.reader.openAppBatterySettings
import com.veritas.reader.rememberBatteryOptimizationIgnored
import com.veritas.reader.ui.OnboardingController
import com.veritas.reader.ui.OnboardingStep
import com.veritas.reader.ui.ReaderUi
import com.veritas.reader.ui.VeritasSleekSlider
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.Checkbox
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.DropdownMenuItem
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.dangerTextColors
import com.veritas.reader.vernScatteredCard
import java.util.Locale

@Composable
fun SettingsHubDialog(
    uiState: ReaderUi,
    onDismiss: () -> Unit,
    onOpenReaderSettings: () -> Unit,
    onOpenVoiceStudio: () -> Unit,
    onOpenNarrationStudio: () -> Unit,
    onOpenPronunciationRules: () -> Unit,
    onOpenBackupRestore: () -> Unit,
    onOpenSyncCenter: () -> Unit,
    onOpenAiCenter: () -> Unit,
    onOpenAskAiSettings: () -> Unit,
    onStartRecord: () -> Unit,
    onOpenTextEditor: () -> Unit,
    onOpenTutorial: () -> Unit,
    onOpenPdfTools: () -> Unit,
    onOpenFileBrowser: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenReadingLists: () -> Unit,
    onOpenUserManual: () -> Unit,
    onOpenStorage: () -> Unit = {},
    onOpenAccessibility: () -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onSaveCustomization: (ReaderSettings) -> Unit = {}
) {
    val context = LocalContext.current
    val selectedAppLanguage = rememberAppLanguageSelection()
    val documentCount = uiState.documents.size
    val hasActiveDocument = uiState.activeDocument != null
    val queueCount = uiState.queuedDocuments.size
    val settingsFeatures = remember(hasActiveDocument, documentCount, queueCount) {
        VeritasFeatureRegistry.resolve(
            VeritasFeatureSurface.SETTINGS_HUB,
            VeritasFeatureContext(
                hasActiveDocument = hasActiveDocument,
                hasSavedDocument = documentCount > 0,
                queueCount = queueCount
            )
        ).associateBy { it.definition.id }
    }

    fun settingsFeature(id: VeritasFeatureId): ResolvedVeritasFeature =
        settingsFeatures.requireResolvedFeature(id)

    var showAboutDialog by remember { mutableStateOf(false) }
    var showCustomization by remember { mutableStateOf(false) }
    var showAppLanguage by remember { mutableStateOf(false) }
    var showListenLook by remember { mutableStateOf(false) }
    val batteryExempt = rememberBatteryOptimizationIgnored()

    SettingsPage(menuString(R.string.ui_settings), onDismiss, overlay = {
        // The tour card sits inside this dialog's own window.
        if (OnboardingController.activeStep == OnboardingStep.SETTINGS_SPOTLIGHT) SettingsTourCard(onDismiss)
    }) {
        SettingsTranslationStatus(showBadge = false)
        SettingsHubSection(R.string.ui_voice_audio, listOf(
            featureRowSpec(settingsFeature(VeritasFeatureId.VOICE_STUDIO), menuString(R.string.vc_title), "",
                Icons.Outlined.RecordVoiceOver, onOpenVoiceStudio),
            SettingsRowSpec(menuString(R.string.ui_narration_studio), "", Icons.Outlined.TheaterComedy, onOpenNarrationStudio),
            featureRowSpec(settingsFeature(VeritasFeatureId.PRONUNCIATION_RULES), menuString(R.string.ui_pronunciation), "",
                Icons.Outlined.Spellcheck, onOpenPronunciationRules),
            featureRowSpec(settingsFeature(VeritasFeatureId.SLEEP_TIMER), menuString(R.string.ui_sleep_timer), "",
                Icons.Outlined.Timer, onOpenSleepTimer),
            featureRowSpec(settingsFeature(VeritasFeatureId.QUEUE_AUDIO_EXPORT), menuString(R.string.ui_record_sound_file), "",
                Icons.Outlined.GraphicEq, onStartRecord)
        ))
        SettingsHubSection(R.string.ui_appearance, listOf(
            SettingsRowSpec(menuString(R.string.ui_display_theme), "", Icons.Outlined.Palette, onOpenReaderSettings),
            SettingsRowSpec(menuString(R.string.ui_customization), menuString(R.string.ui_icon_colours_startup_motion_funky_cards),
                Icons.Outlined.AutoAwesome, { showCustomization = true }),
            SettingsRowSpec(menuString(R.string.listen_look_title), menuString(R.string.listen_look_summary),
                Icons.Outlined.GraphicEq, { showListenLook = true }),
            SettingsRowSpec(menuString(R.string.ui_accessibility), menuString(R.string.ui_reading_goal_reduce_motion_contrast),
                Icons.Outlined.Accessibility, onOpenAccessibility),
            SettingsRowSpec(menuString(R.string.ui_background_playback),
                menuString(if (batteryExempt) R.string.ui_battery_exemption_enabled_tap_to_manage else R.string.ui_battery_optimized_tap_to_manage),
                Icons.Outlined.PowerSettingsNew, { openAppBatterySettings(context) })
        ))
        SettingsHubSection(R.string.ui_ai_language, listOf(
            SettingsRowSpec(menuString(R.string.app_language), appLanguageSummary(selectedAppLanguage),
                Icons.Outlined.Translate, { showAppLanguage = true }),
            featureRowSpec(settingsFeature(VeritasFeatureId.AI_APP_HANDOFF), menuString(R.string.ai_title),
                menuString(R.string.ui_choose_assistant_selected_text_prompt), Icons.Outlined.Psychology, onOpenAskAiSettings)
        ))
        SettingsHubSection(R.string.ui_import_defaults, listOf(
            featureRowSpec(settingsFeature(VeritasFeatureId.PDF_IMPORT_CONTROLS), menuString(R.string.ui_pdf_and_import_tools), "",
                Icons.Outlined.PictureAsPdf, onOpenPdfTools),
            featureRowSpec(settingsFeature(VeritasFeatureId.FILE_BROWSER), menuString(R.string.ui_file_browser), "",
                Icons.Outlined.Folder, onOpenFileBrowser),
            featureRowSpec(settingsFeature(VeritasFeatureId.EXTRACTED_TEXT_EDITOR), menuString(R.string.ui_edit_extracted_text), "",
                Icons.Outlined.EditNote, onOpenTextEditor)
        ))
        SettingsHubSection(R.string.ui_data_backup, listOf(
            featureRowSpec(settingsFeature(VeritasFeatureId.LOCAL_SYNC_PACK), menuString(R.string.bk_title), menuString(R.string.bk_hub),
                Icons.Filled.Sync, onOpenSyncCenter),
            featureRowSpec(settingsFeature(VeritasFeatureId.READING_LISTS), menuString(R.string.ui_collections), "",
                Icons.AutoMirrored.Filled.List, onOpenReadingLists),
            SettingsRowSpec(menuString(R.string.ui_storage), "", Icons.Outlined.Storage, onOpenStorage)
        ))
        SettingsHubSection(R.string.ui_help, listOf(
            SettingsRowSpec(menuString(R.string.ui_check_for_updates), uiState.updateStatusMessage.orEmpty(), Icons.Filled.Sync, onCheckForUpdates),
            SettingsRowSpec(menuString(R.string.ui_user_manual), "", Icons.AutoMirrored.Outlined.HelpOutline, onOpenUserManual),
            SettingsRowSpec(menuString(R.string.ui_tutorial), "", Icons.Outlined.School, onOpenTutorial),
            SettingsRowSpec(menuString(R.string.ui_about), "", Icons.Outlined.Info, { showAboutDialog = true })
        ))
    }

    if (showAppLanguage) {
        AppLanguageDialog(onDismiss = { showAppLanguage = false })
    }
    if (showListenLook) ListenLookSheet(onDismiss = { showListenLook = false })
    if (showCustomization) {
        CustomizationSettingsDialog(uiState.readerSettings, onSaveCustomization, { showCustomization = false })
    }
    if (showAboutDialog) {
        AboutDialog(
            uiState = uiState,
            onCheckForUpdates = onCheckForUpdates,
            onDismiss = { showAboutDialog = false }
        )
    }
}

@Composable
private fun BoxScope.SettingsTourCard(onDismiss: () -> Unit) {
    Card(
        modifier = Modifier.align(Alignment.BottomCenter).padding(PageMargin).navigationBarsPadding().widthIn(max = 420.dp).fillMaxWidth()
            .shadow(16.dp, VeritasPackStyle.cardShape()),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(menuString(OnboardingStep.SETTINGS_SPOTLIGHT.titleRes), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = {
                    OnboardingController.activeStep = null
                    onDismiss()
                }) {
                    Icon(Icons.Default.Close, menuString(R.string.ui_dismiss_tour), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(menuString(OnboardingStep.SETTINGS_SPOTLIGHT.bodyRes), Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth().padding(end = 12.dp), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) {
                TextButton(onClick = {
                    onDismiss()
                    OnboardingController.activeStep = OnboardingStep.STUDY_TAB_SPOTLIGHT
                }) { Text(menuString(R.string.ui_back)) }
                Button(onClick = {
                    onDismiss()
                    OnboardingController.activeStep = OnboardingStep.DOCUMENT_SPOTLIGHT
                }) { Text(menuString(R.string.ui_next)) }
            }
        }
    }
}

fun formatVeritasBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return when {
        mb >= 1024 -> String.format(Locale.getDefault(), "%.2f GB", mb / 1024.0)
        mb >= 1.0 -> String.format(Locale.getDefault(), "%.1f MB", mb)
        bytes >= 1024 -> String.format(Locale.getDefault(), "%.0f KB", bytes / 1024.0)
        else -> String.format(Locale.getDefault(), "%d B", bytes)
    }
}

@Composable
fun StorageDialog(
    breakdown: StorageBreakdown?,
    candidates: List<Pair<SavedDocument, Long>>,
    cleanupMessage: String?,
    onSmartCleanup: (Set<String>) -> Unit,
    onClearCache: (() -> Unit)? = null,
    onClearData: (() -> Boolean)? = null,
    onNoteMediaCleaned: () -> Unit = {},
    cleaning: Boolean = false,
    onDismiss: () -> Unit
) {
    var selected by remember { mutableStateOf<Set<String>?>(null) }
    selected?.let { ids ->
        val bytes = candidates.filter { it.first.id in ids }.sumOf { it.second }
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(menuString(R.string.settings_smart_cleanup, formatVeritasBytes(bytes))) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(menuString(R.string.settings_cleanup_explanation, ids.size))
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(candidates, key = { it.first.id }) { (document, size) ->
                            val checked = document.id in ids
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = checked, onCheckedChange = { include ->
                                    selected = if (include) ids + document.id else ids - document.id
                                })
                                Column(Modifier.weight(1f)) {
                                    Text(document.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(formatVeritasBytes(size), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = ids.isNotEmpty(), onClick = { selected = null; onSmartCleanup(ids) }) {
                    Text(menuString(R.string.ui_remove))
                }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text(menuString(R.string.ui_cancel)) } }
        )
    }
    var confirmClearData by remember { mutableStateOf(false) }
    var clearDataFailed by remember { mutableStateOf(false) }
    FullScreenSettingsScaffold(title = menuString(R.string.ui_storage), onBack = onDismiss) {
        if (breakdown == null) {
            Text(menuString(R.string.ui_measuring), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            // Redesigned 16 December 2026: one picture of where the space goes, the largest first, then what can be freed.
            StorageOverview(breakdown)
            SettingsSection(
                menuString(R.string.ui_free_up_space),
                if (candidates.isEmpty()) menuString(R.string.ui_smart_cleanup_removes_original_files_of_fully_read_or_90_day_dorm)
                else menuString(R.string.settings_cleanup_explanation, candidates.size)
            ) {
                SheetGroup {
                    SheetItem(
                        if (candidates.isEmpty()) menuString(R.string.ui_nothing_to_clean_up)
                        else menuString(R.string.settings_smart_cleanup, formatVeritasBytes(candidates.sumOf { it.second })),
                        enabled = !cleaning && candidates.isNotEmpty(), onClick = { selected = candidates.map { it.first.id }.toSet() },
                        leading = { ColourfulIcon(androidx.compose.material.icons.Icons.Filled.CleaningServices, 2) })
                    if (onClearCache != null) SheetItem(
                        if (breakdown.cacheBytes <= 0L) menuString(R.string.ui_temporary_cache_is_clean)
                        else menuString(R.string.settings_clear_cache, formatVeritasBytes(breakdown.cacheBytes)),
                        enabled = !cleaning && breakdown.cacheBytes > 0L, onClick = onClearCache,
                        leading = { ColourfulIcon(androidx.compose.material.icons.Icons.Filled.Autorenew, 4) })
                }
            }
            val storageContext = androidx.compose.ui.platform.LocalContext.current
            var cacheLimit by remember { mutableIntStateOf(com.veritas.reader.CacheJanitor.limitMb(storageContext)) }
            SettingsSection(menuString(R.string.storage_cache_limit), menuString(R.string.storage_cache_limit_note)) {
                SheetGroup {
                    PickItem(menuString(R.string.storage_cache_limit), formatVeritasBytes(cacheLimit * 1024L * 1024L)) { close ->
                        com.veritas.reader.CacheJanitor.LIMIT_CHOICES_MB.forEach { megabytes ->
                            DropdownMenuItem(
                                text = { Text(formatVeritasBytes(megabytes * 1024L * 1024L)) },
                                trailingIcon = { if (megabytes == cacheLimit) Icon(Icons.Default.Check, null, tint = VernMaterial.ink()) },
                                onClick = {
                                    cacheLimit = megabytes
                                    com.veritas.reader.CacheJanitor.setLimitMb(storageContext, megabytes)
                                    close()
                                }
                            )
                        }
                    }
                }
            }
            if (!cleanupMessage.isNullOrBlank()) Text(cleanupMessage, color = VernMaterial.ink())
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { NoteMediaCleanupControl(onNoteMediaCleaned) }
        }
        if (onClearData != null) Column {
            TextButton(
                onClick = { clearDataFailed = false; confirmClearData = true },
                enabled = breakdown != null && !cleaning, colors = dangerTextColors()
            ) { Text(menuString(R.string.storage_clear_app_data)) }
            if (clearDataFailed) Text(menuString(R.string.storage_clear_app_data_failed), color = MaterialTheme.colorScheme.error)
        }
    }
    if (confirmClearData && onClearData != null) {
        AlertDialog(
            onDismissRequest = { confirmClearData = false },
            title = { Text(menuString(R.string.storage_clear_app_data)) },
            text = { Text(menuString(R.string.storage_clear_app_data_description)) },
            dismissButton = {
                TextButton(onClick = { confirmClearData = false }) { Text(menuString(R.string.ui_cancel)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearData = false
                    clearDataFailed = !onClearData()
                }, enabled = !cleaning, modifier = Modifier.testTag("storage_confirm_clear_data")) {
                    Text(menuString(R.string.storage_clear_app_data), color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }
}

private class StoragePart(@StringRes val label: Int, val bytes: Long, val icon: ImageVector, val hue: Int)

/** The total, a bar split by what uses the space, and each part with its share, largest first. */
@Composable
private fun StorageOverview(breakdown: StorageBreakdown) {
    val context = LocalContext.current
    val free = remember { runCatching { android.os.StatFs(context.filesDir.absolutePath).availableBytes }.getOrNull() }
    val icons = androidx.compose.material.icons.Icons.Outlined
    val parts = listOf(
        StoragePart(R.string.storage_originals, breakdown.originalsBytes, icons.Description, 0),
        StoragePart(R.string.storage_text, breakdown.textBytes, androidx.compose.material.icons.Icons.AutoMirrored.Outlined.Article, 1),
        StoragePart(R.string.storage_covers, breakdown.coversBytes, icons.Image, 3),
        StoragePart(R.string.storage_database, breakdown.databaseBytes, icons.Storage, 2),
        StoragePart(R.string.storage_cache, breakdown.cacheBytes, androidx.compose.material.icons.Icons.Filled.Autorenew, 4),
        StoragePart(R.string.ui_voices, breakdown.voiceBytes, icons.RecordVoiceOver, 5),
        StoragePart(R.string.dict_title, breakdown.dictionaryBytes, icons.MenuBook, 1),
        StoragePart(R.string.ui_notes, breakdown.noteMediaBytes, icons.EditNote, 3),
        StoragePart(R.string.ui_automatic_weekly_backups, breakdown.backupBytes, icons.Backup, 0),
        StoragePart(R.string.storage_other_app_data, breakdown.otherBytes, icons.Folder, -1)
    ).sortedByDescending { it.bytes }
    val total = breakdown.totalBytes.coerceAtLeast(1L)
    val percent = java.text.NumberFormat.getPercentInstance(androidx.compose.ui.platform.LocalConfiguration.current.locales[0])
    SheetGroup { Column(Modifier.fillMaxWidth().sheetRow().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(formatVeritasBytes(breakdown.totalBytes), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("storage-total"))
        Text(menuString(R.string.settings_storage_summary, formatVeritasBytes(breakdown.totalBytes), breakdown.documentCount),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().height(12.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)) {
            parts.filter { it.bytes > 0L }.forEach { part ->
                Box(Modifier.weight((part.bytes.toFloat() / total).coerceAtLeast(.004f)).fillMaxHeight().background(if (part.hue < 0) MaterialTheme.colorScheme.outline else vernIconHue(part.hue)))
            }
        }
        if (free != null && free > 0L) Text(menuString(R.string.storage_phone_free, formatVeritasBytes(free)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } }
    SheetGroup {
        parts.forEach { part ->
            val empty = part.bytes <= 0L
            Row(Modifier.fillMaxWidth().sheetRow().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp)
                .graphicsLayer { alpha = if (empty) .5f else 1f }
                .clearAndSetSemantics { contentDescription = context.getString(part.label) + ", " + formatVeritasBytes(part.bytes) },
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (part.hue < 0) Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.surfaceVariant, com.veritas.reader.VeritasPackStyle.compactShape()), Alignment.Center) {
                    Icon(part.icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                } else ColourfulIcon(part.icon, part.hue, tile = 36.dp, glyph = 20.dp)
                Column(Modifier.weight(1f)) {
                    Text(menuString(part.label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                    if (!empty) Text(percent.format(part.bytes.toDouble() / total), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(formatVeritasBytes(part.bytes), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The name of a group on a settings page. */
@Composable
fun SettingsHubSectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading() })
}

/** One named group on a settings page, with an optional quiet line under it. Pages put 24 dp between these. */
@Composable
internal fun SettingsSection(title: String, note: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingsHubSectionTitle(title)
        content()
        if (note != null) SettingsNote(note)
    }
}

@Composable
internal fun SettingsNote(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** One option of a [SheetGroup] where exactly one is on. The current one carries a check. */
@Composable
internal fun ChoiceItem(
    title: String, detail: String? = null, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null, onClick: () -> Unit
) = SheetItem(
    title, detail, modifier.semantics { this.selected = selected; role = Role.RadioButton }, enabled, leading, onClick,
    trailing = { if (selected) Icon(Icons.Default.Check, null, Modifier.size(22.dp), tint = VernMaterial.ink()) }
)

/** A [SheetGroup] row that shows what is chosen and opens a menu to change it. */
@Composable
internal fun PickItem(
    title: String, value: String, modifier: Modifier = Modifier, enabled: Boolean = true,
    menu: @Composable ColumnScope.(close: () -> Unit) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        SheetItem(title, value, modifier, enabled, onClick = { open = true }) {
            Icon(Icons.Default.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(open, { open = false }) { menu { open = false } }
    }
}

/** A [SheetGroup] row that only tells you something. */
@Composable
internal fun InfoItem(label: String, value: String) {
    Row(Modifier.fillMaxWidth().sheetRow().padding(horizontal = 16.dp, vertical = 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
    }
}

/** One row of the main settings list. An empty [subtitle] leaves the title to speak for itself. */
data class SettingsRowSpec(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val disabledReason: String? = null
)

fun featureRowSpec(
    feature: ResolvedVeritasFeature,
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) = SettingsRowSpec(title, subtitle, icon, onClick, feature.enabled, feature.disabledReason)

private val oneUiIcons = listOf(0xFF1A5FD0, 0xFF7A4BE0, 0xFF0D8578, 0xFFC2336B, 0xFFC95F12, 0xFF23823F).map { Color(it) }
private val oneUiIconsDark = listOf(0xFF6FA3FF, 0xFFB79BFF, 0xFF5FD0C2, 0xFFFF8DB5, 0xFFFFB070, 0xFF7FD898).map { Color(it) }

@Composable
private fun SettingsHubSection(@StringRes title: Int, rows: List<SettingsRowSpec>) = SettingsSection(menuString(title)) {
    Box(Modifier.vernScatteredCard("settings-$title", amount = .35f)) {
        SheetGroup {
            rows.forEachIndexed { index, row ->
                SheetItem(
                    row.title, row.disabledReason?.let { localizedSettingsOption(it) } ?: row.subtitle, enabled = row.enabled, onClick = row.onClick,
                    leading = {
                        // Every row its own colour, in every pack (owner, 15 December 2026); One UI draws the icon bare,
                        // the other packs keep their tile, tinted to match. High contrast stays in the theme's colours.
                        val hues = if (MaterialTheme.colorScheme.background.luminance() > .5f) oneUiIcons else oneUiIconsDark
                        val hue = hues[(index + (title and 0xff)) % hues.size]
                        if (VernMaterial.highContrast) Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, VeritasPackStyle.compactShape()), Alignment.Center) {
                            Icon(row.icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        } else if (VeritasPackStyle.currentPackId() == "one_ui") {
                            Icon(row.icon, null, Modifier.size(26.dp), tint = hue)
                        } else Box(Modifier.size(40.dp).background(hue.copy(alpha = .16f), VeritasPackStyle.compactShape()), Alignment.Center) {
                            Icon(row.icon, null, Modifier.size(22.dp), tint = hue)
                        }
                    }
                )
            }
        }
    }
}

/** The page frame every settings screen uses. Give it [SettingsSection]s, or turn [scrollable] off for a page that fills itself. */
@Composable
internal fun FullScreenSettingsScaffold(
    title: String,
    onBack: () -> Unit,
    scrollable: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) = SettingsPage(title, onBack, scrollable, modifier, content = content)

@Composable
internal fun SettingsPage(
    title: String, onBack: () -> Unit, scrollable: Boolean = true, modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}, overlay: @Composable BoxScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        VernDialogBars(scheme.background)
        CompositionLocalProvider(
            LocalContentColor provides scheme.onBackground,
            LocalVernCardEntrance provides remember(title) { SystemClock.uptimeMillis() }
        ) {
            val scroll = rememberScrollState()
            // Both systems open a page on a large title that folds into the bar once you scroll. Samsung centres it lower down.
            val large = VeritasPackStyle.currentPackId().takeIf { scrollable && (it == "one_ui" || it == "material_you") && !VernMaterial.highContrast }
            val threshold = with(LocalDensity.current) { (if (large == "one_ui") 96.dp else 44.dp).roundToPx() }
            val folded by remember(threshold) { derivedStateOf { scroll.value > threshold } }
            Box(Modifier.fillMaxSize().background(scheme.background).background(VeritasPackStyle.backgroundBrush(scheme))) {
                Column(Modifier.align(Alignment.TopCenter).then(modifier).widthIn(max = 840.dp).fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                    Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 60.dp).padding(horizontal = 8.dp),
                        Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, menuString(R.string.ui_back)) }
                        if (large == null || folded) Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).semantics { heading() })
                        else Spacer(Modifier.weight(1f))
                        actions()
                    }
                    Box(Modifier.padding(horizontal = PageMargin)) { AppMenuTranslationBadge() }
                    Column(
                        modifier = Modifier.fillMaxSize().testTag("settings-content")
                            .then(if (scrollable) Modifier.verticalScroll(scroll) else Modifier)
                            .padding(start = PageMargin, end = PageMargin, top = 8.dp, bottom = if (scrollable) 32.dp else 8.dp)
                            .navigationBarsPadding().imePadding(),
                        verticalArrangement = Arrangement.spacedBy(if (scrollable) 24.dp else 12.dp)
                    ) {
                        if (large == "one_ui") Text(title, Modifier.fillMaxWidth().padding(top = 44.dp, bottom = 40.dp).semantics { if (!folded) heading() },
                            style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
                        else if (large != null) Text(title, Modifier.fillMaxWidth().semantics { if (!folded) heading() }, style = MaterialTheme.typography.displaySmall)
                        content()
                    }
                }
                overlay()
            }
        }
    }
}

@Composable
fun VeritasRoundSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    VeritasSleekSlider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        steps = steps,
        modifier = modifier,
        enabled = enabled
    )
}

@Composable
internal fun RestorePageDefaults(onRestore: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    TextButton(onClick = { confirm = true }) { Text(menuString(R.string.settings_restore_defaults)) }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(menuString(R.string.settings_restore_defaults)) },
        text = { Text(menuString(R.string.settings_restore_defaults_description)) },
        confirmButton = {
            TextButton(onClick = { confirm = false; onRestore() }) { Text(menuString(R.string.settings_restore_defaults)) }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(menuString(R.string.ui_cancel)) } }
    )
}

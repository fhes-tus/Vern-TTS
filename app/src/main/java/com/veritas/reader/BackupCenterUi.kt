package com.veritas.reader

import androidx.compose.foundation.layout.navigationBarsPadding
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.screens.ChoiceItem
import com.veritas.reader.ui.screens.FullScreenSettingsScaffold
import com.veritas.reader.ui.screens.InfoItem
import com.veritas.reader.ui.screens.PagedSheet
import com.veritas.reader.ui.screens.SettingsSection
import com.veritas.reader.ui.screens.SheetGroup
import com.veritas.reader.ui.screens.SheetHeader
import com.veritas.reader.ui.screens.SheetHeading
import com.veritas.reader.ui.screens.SheetItem
import com.veritas.reader.ui.screens.SheetNote
import com.veritas.reader.ui.screens.SheetSwitchItem
import com.veritas.reader.ui.screens.formatVeritasBytes
import com.veritas.reader.ui.screens.menuString
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Backup answers three questions in order: is my library safe, how do I move phones, how do I use two devices.
 * File types stay out of sight; what a copy holds is said in words.
 */

internal enum class BackupHealth { WORKING, SAVED, OLD, FAILED, NONE }

/** A weekly backup that has missed two turns is old. */
internal fun backupHealth(latest: LocalDate?, status: AutomaticBackupStatus?, working: Boolean, today: LocalDate = LocalDate.now()): BackupHealth = when {
    working -> BackupHealth.WORKING
    status == AutomaticBackupStatus.FAILED || status == AutomaticBackupStatus.RETRYING -> BackupHealth.FAILED
    latest == null -> BackupHealth.NONE
    latest.isBefore(today.minusDays(14)) -> BackupHealth.OLD
    else -> BackupHealth.SAVED
}

private data class BackupOverview(
    val files: List<AutomaticBackupEntry>,
    val lastResult: AutomaticBackupStatus?,
    val weeklyRegistered: Boolean,
    val running: Boolean,
    val manualPending: Boolean,
    val retryPending: Boolean
)

@Composable
private fun rememberBackupOverview(refresh: Int = 0): BackupOverview? {
    val context = LocalContext.current.applicationContext
    val workManager = remember(context) { WorkManager.getInstance(context) }
    return produceState<BackupOverview?>(null, workManager, refresh) {
        combine(
            workManager.getWorkInfosForUniqueWorkFlow(AutoBackupWorker.WORK_NAME),
            workManager.getWorkInfosForUniqueWorkFlow(AutoBackupWorker.MANUAL_WORK_NAME)
        ) { weekly, manual ->
            withContext(Dispatchers.IO) {
                val pending = (weekly + manual).filter { !it.state.isFinished }
                BackupOverview(
                    files = AutomaticBackupFiles.list(context),
                    lastResult = AutoBackupWorker.lastStatus(context),
                    weeklyRegistered = weekly.any { !it.state.isFinished },
                    running = pending.any { it.state == WorkInfo.State.RUNNING },
                    manualPending = manual.any { !it.state.isFinished },
                    retryPending = pending.any { it.runAttemptCount > 0 }
                )
            }
        }.collect { value = it }
    }.value
}

private enum class BackupSheet { NOW, EARLIER, SAVE, FOLDER, SETTINGS }

@Composable
internal fun SyncAndBackupCenterDialog(
    documentCount: Int,
    annotationCount: Int,
    inProgress: Boolean,
    message: String?,
    onRestoreAutomatic: (AutomaticBackupEntry) -> Unit,
    onSaveAutomaticCopy: (AutomaticBackupEntry, Uri) -> Unit,
    onSendShared: (Uri) -> Unit,
    onReviewShared: (SharedBackupFolderEntry) -> Unit,
    onReviewSettings: (Uri) -> Unit,
    onExportSyncPack: () -> Unit,
    onShareSyncPack: () -> Unit,
    onImportSyncPack: () -> Unit,
    onDismiss: () -> Unit,
    fullBackupEstimateBytes: Long = 0L,
    autoBackupEnabled: Boolean = true,
    onToggleAutoBackup: () -> Unit = {},
    onExportFull: () -> Unit = {}
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
    val dates = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    var refresh by remember { mutableStateOf(0) }
    val overview = rememberBackupOverview(refresh)
    val files = overview?.files.orEmpty()
    var sheet by rememberSaveable { mutableStateOf<BackupSheet?>(null) }
    var pcPage by rememberSaveable { mutableStateOf(false) }
    var requesting by remember { mutableStateOf(false) }
    var requestFailed by remember { mutableStateOf(false) }
    val working = inProgress || requesting || overview?.running == true || overview?.manualPending == true && !overview.retryPending
    fun backUpNow() {
        requesting = true
        requestFailed = false
        scope.launch {
            try {
                withContext(Dispatchers.IO) { AutoBackupWorker.backUpNow(context).result.get() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                requestFailed = true
            } finally {
                requesting = false
            }
        }
    }

    com.veritas.reader.ui.screens.SettingsPage(menuString(R.string.bk_title), onDismiss, overlay = {
        com.veritas.reader.ui.screens.VernTipCard(com.veritas.reader.ui.screens.VernTip.BACKUP, here = sheet == null, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }) {
        if (overview != null) BackupPanel(
            health = if (requestFailed) BackupHealth.FAILED else backupHealth(files.firstOrNull()?.date, overview.lastResult, working),
            latest = files.firstOrNull()?.date?.format(dates),
            problem = when {
                requestFailed -> menuString(R.string.auto_backup_request_failed)
                overview.retryPending -> menuString(R.string.auto_backup_retrying)
                else -> menuString(R.string.auto_backup_failed)
            },
            // Back up now asks which kind first (owner, 21 December 2026).
            onBackUp = { sheet = BackupSheet.NOW }
        )
        if (!message.isNullOrBlank()) SheetNote(message)

        SheetGroup {
            SheetSwitchItem(menuString(R.string.bk_weekly), menuString(
                if (autoBackupEnabled && overview?.weeklyRegistered == false) R.string.auto_backup_weekly_unavailable else R.string.bk_weekly_detail),
                autoBackupEnabled, enabled = !inProgress) { onToggleAutoBackup() }
            if (files.isNotEmpty()) SheetItem(menuString(R.string.bk_manage), files.map { it.date }.distinct().take(3).joinToString(", ") { it.format(dates) },
                Modifier.testTag("backup-manage"), onClick = { sheet = BackupSheet.EARLIER })
        }

        SettingsSection(menuString(R.string.bk_moving), menuString(R.string.bk_moving_note)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                MoveTile(R.drawable.ic_cloud_upload, R.string.bk_save_file, R.string.bk_save_detail, !inProgress, "backup-save") { sheet = BackupSheet.SAVE }
                MoveTile(R.drawable.ic_cloud_download, R.string.bk_restore_file, R.string.bk_bring_detail, !inProgress, "backup-restore", onImportSyncPack)
            }
        }

        SettingsSection(menuString(R.string.bk_two)) {
            SheetGroup {
                SheetItem(menuString(R.string.sync_pc_title), menuString(R.string.sync_pc_row), Modifier.testTag("sync-pc"), onClick = { pcPage = true })
                SheetItem(menuString(R.string.shared_sync_title), menuString(R.string.bk_folder_detail), enabled = !inProgress, onClick = { sheet = BackupSheet.FOLDER })
                SheetItem(menuString(R.string.bk_settings_only), enabled = !inProgress, onClick = { sheet = BackupSheet.SETTINGS })
            }
        }
    }

    if (pcPage) com.veritas.reader.ui.screens.SyncPage { pcPage = false }
    when (sheet) {
        BackupSheet.NOW -> BackUpNowSheet(fullBackupEstimateBytes,
            onQuick = { sheet = null; backUpNow() }, onFull = { sheet = null; onExportFull() }, onDismiss = { sheet = null })
        BackupSheet.EARLIER -> EarlierBackupsSheet(files, dates, inProgress || working, onRestoreAutomatic, onSaveAutomaticCopy,
            onDelete = { doomed ->
                scope.launch {
                    withContext(Dispatchers.IO) { doomed.forEach { runCatching { AutomaticBackupFiles.delete(context, it) } } }
                    refresh++
                    if (doomed.size >= files.size) sheet = null
                }
            }) { sheet = null }
        BackupSheet.SAVE -> SaveCopySheet(documentCount, annotationCount, fullBackupEstimateBytes,
            onSave = { everything -> sheet = null; if (everything) onExportFull() else onExportSyncPack() },
            onShare = { sheet = null; onShareSyncPack() }, onDismiss = { sheet = null })
        BackupSheet.FOLDER -> SharedBackupFolderSheet(inProgress, onSendShared, onReviewShared) { sheet = null }
        BackupSheet.SETTINGS -> PagedSheet("backup-settings-sheet", Unit, null, { sheet = null }) {
            SheetHeader(menuString(R.string.bk_settings_only), menuString(R.string.vern_settings_share_description))
            VernSettingsSharingActions(inProgress) { uri -> sheet = null; onReviewSettings(uri) }
        }
        null -> Unit
    }
}

/** The answer to "is my library safe?", in colour and in words. */
@Composable
private fun BackupPanel(health: BackupHealth, latest: String?, problem: String, onBackUp: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val calm = health == BackupHealth.SAVED || health == BackupHealth.WORKING
    val ground = if (VernMaterial.highContrast) scheme.surface else if (calm) scheme.primary else Color(0xFFF2BD55)
    val ink = if (VernMaterial.highContrast) scheme.onSurface else if (calm) scheme.onPrimary else Color(0xFF2B1D00)
    Card(Modifier.fillMaxWidth().testTag("backup-panel"), shape = VeritasPackStyle.cardShape(), colors = CardDefaults.cardColors(containerColor = ground, contentColor = ink)) {
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (calm) Icons.Filled.Check else Icons.Filled.Warning, null, Modifier.size(32.dp), tint = ink)
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    Text(menuString(when (health) {
                        BackupHealth.WORKING -> R.string.auto_backup_running
                        BackupHealth.SAVED -> R.string.bk_safe
                        BackupHealth.OLD -> R.string.bk_old
                        BackupHealth.FAILED -> R.string.bk_failed
                        BackupHealth.NONE -> R.string.bk_none
                    }), style = MaterialTheme.typography.titleLarge, color = ink)
                    val detail = when {
                        health == BackupHealth.FAILED -> problem
                        latest != null -> menuString(R.string.bk_safe_detail, latest)
                        health == BackupHealth.NONE -> menuString(R.string.bk_none_detail)
                        else -> null
                    }
                    if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = ink)
                }
            }
            if (health == BackupHealth.WORKING) LinearProgressIndicator(Modifier.fillMaxWidth(), color = ink, trackColor = ink.copy(alpha = .25f))
            else Button(onClick = onBackUp, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("backup-now"),
                colors = ButtonDefaults.buttonColors(containerColor = ink, contentColor = ground)) { Text(menuString(R.string.auto_backup_now)) }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.MoveTile(icon: Int, title: Int, detail: Int, enabled: Boolean, tag: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.weight(1f).fillMaxHeight().testTag(tag), enabled = enabled, shape = VeritasPackStyle.compactShape()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(4.dp)) {
            Icon(painterResource(icon), null, Modifier.padding(bottom = 4.dp).size(26.dp), tint = VernMaterial.ink())
            Text(menuString(title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(menuString(detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SaveCopySheet(books: Int, notes: Int, fullBytes: Long, onSave: (Boolean) -> Unit, onShare: () -> Unit, onDismiss: () -> Unit) {
    var everything by rememberSaveable { mutableStateOf(true) }
    PagedSheet("backup-save-sheet", Unit, null, onDismiss, footer = {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            if (!everything) FilledTonalButton(onShare, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(menuString(R.string.ui_share)) }
            Button({ onSave(everything) }, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(menuString(R.string.bk_save_phone)) }
        }
    }) {
        SheetHeader(menuString(R.string.bk_save_file))
        SheetGroup {
            ChoiceItem(menuString(R.string.bk_all), listOfNotNull(menuString(R.string.bk_all_detail),
                fullBytes.takeIf { it > 0 }?.let(::formatVeritasBytes)).joinToString(" · "), everything, Modifier.testTag("backup-everything")) { everything = true }
            ChoiceItem(menuString(R.string.bk_text), menuString(R.string.bk_text_detail), !everything, Modifier.testTag("backup-text-only")) { everything = false }
        }
        SheetNote(menuString(R.string.bk_includes, books, notes))
    }
}

/** Back up now: the quick one kept on this phone, or everything saved as a file the reader picks. */
@Composable
private fun BackUpNowSheet(fullBytes: Long, onQuick: () -> Unit, onFull: () -> Unit, onDismiss: () -> Unit) {
    var everything by rememberSaveable { mutableStateOf(false) }
    PagedSheet("backup-now-sheet", Unit, null, onDismiss, footer = {
        Button({ if (everything) onFull() else onQuick() }, Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("backup-now-start")) {
            Text(menuString(R.string.auto_backup_now))
        }
    }) {
        SheetHeader(menuString(R.string.auto_backup_now))
        SheetGroup {
            ChoiceItem(menuString(R.string.bk_quick), menuString(R.string.bk_quick_detail), !everything, Modifier.testTag("backup-now-quick")) { everything = false }
            ChoiceItem(menuString(R.string.bk_full), listOfNotNull(menuString(R.string.bk_full_detail),
                fullBytes.takeIf { it > 0 }?.let(::formatVeritasBytes)).joinToString(" · "), everything, Modifier.testTag("backup-now-full")) { everything = true }
        }
    }
}

@Composable
private fun EarlierBackupsSheet(
    files: List<AutomaticBackupEntry>, dates: DateTimeFormatter, busy: Boolean, onRestore: (AutomaticBackupEntry) -> Unit,
    onSaveCopy: (AutomaticBackupEntry, Uri) -> Unit, onDelete: (List<AutomaticBackupEntry>) -> Unit, onDismiss: () -> Unit
) {
    var chosen by rememberSaveable { mutableStateOf<AutomaticBackupEntry?>(null) }
    var confirm by remember { mutableStateOf<List<AutomaticBackupEntry>?>(null) }
    confirm?.let { doomed ->
        VernAlertDialog(onDismissRequest = { confirm = null },
            title = { Text(menuString(if (doomed.size == 1) R.string.bk_delete_one_title else R.string.bk_delete_all_title)) },
            text = { Text(menuString(R.string.bk_delete_message)) },
            confirmButton = { Button({ confirm = null; chosen = null; onDelete(doomed) }, colors = com.veritas.reader.ui.kit.dangerButtonColors(),
                modifier = Modifier.testTag("backup-delete-confirm")) { Text(menuString(R.string.ui_delete)) } },
            dismissButton = { TextButton({ confirm = null }) { Text(menuString(R.string.ui_cancel)) } })
    }
    val copy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val entry = chosen
        if (uri != null && entry != null) { onSaveCopy(entry, uri); onDismiss() }
    }
    val entry = chosen
    PagedSheet("backup-earlier-sheet", entry ?: Unit, onBack = if (entry == null) null else ({ chosen = null }), onDismiss = onDismiss) {
        @Composable
        fun where(item: AutomaticBackupEntry) = menuString(R.string.auto_backup_file_details, menuString(when (item.location) {
            AutomaticBackupLocation.APP_STORAGE -> R.string.auto_backup_app_storage
            AutomaticBackupLocation.EXTERNAL_COPY -> R.string.auto_backup_device_copy
        }), formatVeritasBytes(item.size))
        if (entry == null) {
            SheetHeader(menuString(R.string.bk_manage), menuString(R.string.bk_manage_detail))
            SheetGroup { files.forEach { item -> SheetItem(item.date.format(dates), where(item), onClick = { chosen = item }) } }
            if (files.size > 1) TextButton({ confirm = files }, enabled = !busy, modifier = Modifier.testTag("backup-delete-all")) {
                Text(menuString(R.string.bk_delete_all), color = MaterialTheme.colorScheme.error)
            }
        } else {
            SheetHeader(entry.date.format(dates), where(entry), onBack = { chosen = null })
            SheetGroup {
                SheetItem(menuString(R.string.bk_bring), enabled = !busy, onClick = { onDismiss(); onRestore(entry) })
                SheetItem(menuString(R.string.auto_backup_save_copy), enabled = !busy, onClick = { copy.launch(entry.name) })
                SheetItem(menuString(R.string.ui_delete), null, Modifier.testTag("backup-delete-one"), enabled = !busy,
                    onClick = { confirm = listOf(entry) }, trailing = null)
            }
        }
    }
}

/** What a backup would change, said before it changes anything. */
@Composable
internal fun BackupReviewDialog(
    review: BackupRestoreInspection,
    checking: Boolean,
    message: String?,
    libraryIsEmpty: Boolean,
    onConfirm: (applySettings: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val locale = LocalConfiguration.current.locales[0]
    // On a new phone people want their old set-up back; on one already in use, their current one.
    var settings by rememberSaveable(review.sourceName) { mutableStateOf(libraryIsEmpty) }
    PagedSheet("backup-review-sheet", Unit, null, onDismiss, footer = {
        Button({ onConfirm(settings) }, Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("backup-review-add"), enabled = !checking) {
            Text(menuString(R.string.bk_review_add))
        }
    }) {
        val saved = review.createdAt?.let {
            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, locale).format(java.util.Date(it))
        } ?: review.sourceName
        SheetHeader(menuString(R.string.bk_review_title), menuString(R.string.auto_backup_file_details, saved, formatVeritasBytes(review.byteCount)))
        if (message != null) SheetNote(message)
        SheetGroup {
            InfoItem(menuString(R.string.bk_review_new), review.newReadings.toString())
            InfoItem(menuString(R.string.bk_review_same), review.matchingReadings.toString())
            if (review.conflictCount > 0) InfoItem(menuString(R.string.bk_review_conflict), review.conflictCount.toString())
            if (review.includesSettings) SheetSwitchItem(menuString(R.string.bk_review_settings), null, settings, Modifier.testTag("backup-review-settings")) { settings = it }
        }
        if (review.conflictCount > 0) {
            SheetHeading(menuString(R.string.bk_review_conflict))
            review.conflictTitles.forEach { SheetNote(it.ifBlank { menuString(R.string.backup_review_untitled) }) }
            if (review.conflictTitles.size < review.conflictCount)
                SheetNote(menuString(R.string.backup_review_other_conflicts, review.conflictCount - review.conflictTitles.size))
        }
        SheetNote(menuString(R.string.bk_review_safe))
    }
}

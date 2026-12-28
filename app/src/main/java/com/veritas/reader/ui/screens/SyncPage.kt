package com.veritas.reader.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.veritas.reader.R
import com.veritas.reader.SavedDocument
import com.veritas.reader.SyncCenter
import com.veritas.reader.SyncGone
import com.veritas.reader.SyncInvitation
import com.veritas.reader.SyncProblem
import com.veritas.reader.SyncState
import com.veritas.reader.SyncSummary
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.VernAlertDialog
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.DropdownMenuItem
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.dangerTextColors

/** What the shared list calls its items, in the order they are shown, with the reader's word for each. */
private val SYNC_KINDS = listOf(
    listOf("book") to R.string.sync_kind_books, listOf("place") to R.string.sync_kind_places, listOf("mark") to R.string.sync_kind_marks,
    listOf("note", "booknote") to R.string.sync_kind_notes, listOf("card") to R.string.sync_kind_cards, listOf("quiz") to R.string.sync_kind_quizzes,
    listOf("word") to R.string.sync_kind_words, listOf("list") to R.string.sync_kind_lists, listOf("session", "day", "done") to R.string.sync_kind_time
)

/** Sync with Vern on a PC over Wi-Fi. */
@Composable
internal fun SyncPage(onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val state by SyncCenter.state.collectAsState()
    SyncPageContent(state, onDismiss,
        onInvitation = { SyncCenter.pair(context, it) },
        onSync = { yes -> SyncCenter.sync(context, yes) },
        onForgetPreview = SyncCenter::forgetPreview,
        onLeave = { SyncCenter.leave(context) },
        onRestore = { SyncCenter.restore(context, it) })
}

@Composable
internal fun SyncPageContent(
    state: SyncState, onDismiss: () -> Unit, onInvitation: (SyncInvitation) -> Unit, onSync: (Boolean) -> Unit,
    onForgetPreview: () -> Unit, onLeave: () -> Unit, onRestore: (String) -> Unit
) {
    val context = LocalContext.current
    var typing by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }
    var badCode by remember { mutableStateOf(false) }
    var showGone by rememberSaveable { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    fun use(text: String) {
        val invitation = SyncInvitation.read(text)
        badCode = invitation == null
        if (invitation != null) { typing = false; code = ""; onInvitation(invitation) }
    }
    fun scan() {
        badCode = false
        // Google's own scanner shows the camera, so Vern needs no camera permission. Without Play services the code is typed.
        runCatching {
            GmsBarcodeScanning.getClient(context, GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()).startScan()
                .addOnSuccessListener { use(it.rawValue.orEmpty()) }.addOnFailureListener { typing = true }
        }.onFailure { typing = true }
    }

    SettingsPage(menuString(R.string.sync_pc_title), onDismiss) {
        val pc = state.pc
        val problem = when {
            badCode -> R.string.sync_pc_bad_code
            state.problem == null -> null
            else -> when (state.problem) {
                SyncProblem.Why.NOT_FOUND -> R.string.sync_pc_not_found
                SyncProblem.Why.REMOVED -> R.string.sync_pc_removed
                SyncProblem.Why.WRONG_CODE -> R.string.sync_pc_bad_code
                SyncProblem.Why.CHANGED, SyncProblem.Why.BROKEN -> R.string.sync_pc_failed
            }
        }
        Card(Modifier.fillMaxWidth().testTag("sync-pc-panel"), shape = VeritasPackStyle.cardShape(), colors = CardDefaults.cardColors()) {
            Column(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(pc?.name ?: menuString(R.string.sync_pc_row), style = MaterialTheme.typography.titleLarge)
                    Text(when {
                        pc == null -> menuString(R.string.sync_pc_steps)
                        pc.lastAt == 0L -> menuString(R.string.sync_pc_never)
                        else -> menuString(R.string.sync_pc_last, DateUtils.getRelativeTimeSpanString(pc.lastAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString())
                    }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (problem != null && !state.busy) SheetNote(menuString(problem), error = true)
                if (state.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    SheetNote(menuString(R.string.sync_pc_busy))
                } else if (pc == null) {
                    Button(::scan, Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("sync-pc-scan")) { Text(menuString(R.string.sync_pc_scan)) }
                    TextButton({ badCode = false; typing = true }, Modifier.fillMaxWidth()) { Text(menuString(R.string.sync_pc_type)) }
                } else Button({ onSync(false) }, Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("sync-pc-now")) { Text(menuString(R.string.sync_pc_now)) }
            }
        }
        SheetNote(menuString(R.string.sync_pc_intro))
        if (pc != null) SheetGroup {
            if (state.gone.isNotEmpty()) SheetItem(menuString(R.string.sync_pc_gone), menuString(R.string.sync_pc_gone_detail), onClick = { showGone = true })
            SheetItem(menuString(R.string.sync_pc_stop), menuString(R.string.sync_pc_stop_detail), enabled = !state.busy, onClick = { leaving = true }, trailing = null)
        }
        SettingsNote(menuString(R.string.sync_pc_help) + "\n\n" + menuString(R.string.sync_pc_media))
    }

    if (typing) VernAlertDialog(onDismissRequest = { typing = false },
        title = { Text(menuString(R.string.sync_pc_code)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(code, { code = it; badCode = false }, Modifier.fillMaxWidth().testTag("sync-pc-code"), singleLine = true, isError = badCode,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false))
                SheetNote(menuString(if (badCode) R.string.sync_pc_bad_code else R.string.sync_pc_steps), error = badCode)
            }
        },
        confirmButton = { Button({ use(code) }, enabled = code.isNotBlank()) { Text(menuString(R.string.sync_pc_connect)) } },
        dismissButton = { TextButton({ typing = false; badCode = false }) { Text(menuString(R.string.ui_cancel)) } })
    if (leaving) VernAlertDialog(onDismissRequest = { leaving = false },
        title = { Text(menuString(R.string.sync_pc_stop)) }, text = { Text(menuString(R.string.sync_pc_stop_detail)) },
        confirmButton = { TextButton({ leaving = false; onLeave() }, colors = dangerTextColors()) { Text(menuString(R.string.sync_pc_stop_yes)) } },
        dismissButton = { TextButton({ leaving = false }) { Text(menuString(R.string.ui_cancel)) } })
    state.preview?.let { FirstSyncSheet(it, onYes = { onForgetPreview(); onSync(true) }, onDismiss = onForgetPreview) }
    if (showGone && state.gone.isNotEmpty()) PagedSheet("sync-gone-sheet", Unit, null, { showGone = false }) {
        SheetHeader(menuString(R.string.sync_pc_gone), menuString(R.string.sync_pc_gone_detail))
        SheetGroup { state.gone.take(200).forEach { GoneItem(it, enabled = !state.busy) { onRestore(it.key) } } }
    }
}

@Composable
private fun GoneItem(gone: SyncGone, enabled: Boolean, onRestore: () -> Unit) {
    val kind = menuString(SYNC_KINDS.firstOrNull { gone.kind in it.first }?.second ?: R.string.sync_kind_lists)
    SheetItem(gone.text.ifBlank { kind }, kind, enabled = enabled, onClick = onRestore,
        trailing = { Text(menuString(R.string.sync_pc_restore), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) })
}

/** What the first sync will do, before anything is changed. */
@Composable
private fun FirstSyncSheet(summary: SyncSummary, onYes: () -> Unit, onDismiss: () -> Unit) {
    PagedSheet("sync-first-sheet", Unit, null, onDismiss, footer = {
        Button(onYes, Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("sync-first-yes")) { Text(menuString(R.string.sync_pc_join)) }
    }) {
        SheetHeader(menuString(R.string.sync_pc_first), menuString(R.string.sync_pc_first_detail))
        for ((title, counts) in listOf(R.string.sync_pc_to_phone to summary.toPhone, R.string.sync_pc_to_pc to summary.toPc)) {
            SheetHeading(menuString(title))
            val rows = SYNC_KINDS.map { (kinds, name) -> name to kinds.sumOf { counts[it] ?: 0 } }.filter { it.second > 0 }
            if (rows.isEmpty()) SheetNote(menuString(R.string.sync_pc_nothing)) else SheetGroup {
                rows.forEach { (name, count) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 16.dp, vertical = 10.dp).semantics(mergeDescendants = true) {}, Arrangement.SpaceBetween) {
                        Text(menuString(name), style = MaterialTheme.typography.bodyLarge)
                        Text(localizedUiValue(count), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** The head of the shelf with books that are on the PC only. */
@Composable
internal fun PcShelfHead() = Column(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 4.dp), Arrangement.spacedBy(2.dp)) {
    Text(menuString(R.string.sync_pc_shelf), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    Text(menuString(R.string.sync_pc_shelf_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A book of the PC: its cover and place are here, its text comes over when it is opened. */
@Composable
internal fun PcBook(book: SavedDocument, arriving: Boolean, asTile: Boolean, onOpen: () -> Unit, onHide: () -> Unit, modifier: Modifier = Modifier) {
    var menu by remember { mutableStateOf(false) }
    val detail = when {
        arriving -> menuString(R.string.sync_pc_arriving)
        book.currentIndex > 0 -> menuString(R.string.sync_pc_read, book.currentIndex / 100)
        else -> book.sourceLabel
    }
    Box(modifier) {
        val touch = Modifier.combinedClickable(enabled = !arriving, role = Role.Button, onLongClickLabel = menuString(R.string.sync_pc_hide), onLongClick = { menu = true }, onClick = onOpen)
        if (asTile) Column(touch.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            BookCover(book, Modifier.fillMaxWidth())
            BookText(book, detail, titleStyle = MaterialTheme.typography.titleSmall)
            if (arriving) LinearProgressIndicator(Modifier.fillMaxWidth()) else ReadingProgress(book)
        } else BookLine(book, detail, touch)
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text(menuString(R.string.sync_pc_hide)) }, onClick = { menu = false; onHide() })
        }
    }
}

/** Says why a book of the PC did not come, once. */
@Composable
internal fun PcBookProblem(state: SyncState, asked: Boolean, onSaid: () -> Unit) {
    if (asked && !state.busy && state.problem != null) VernAlertDialog(onDismissRequest = onSaid,
        title = { Text(menuString(R.string.sync_pc_shelf)) }, text = { Text(menuString(R.string.sync_pc_book_away)) },
        confirmButton = { Button(onSaid) { Text(menuString(R.string.sync_pc_ok)) } })
}

package com.veritas.reader.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.EditNote
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.AnnotationType
import com.veritas.reader.ReaderAnnotation
import com.veritas.reader.SavedDocument
import com.veritas.reader.StudyGuidePdfExporter
import com.veritas.reader.copyTextToClipboard
import com.veritas.reader.documentNoteStableKey
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.R
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.dangerButtonColors


internal data class DonutSlice(
    val label: String,
    val value: Float,
    val color: Color,
    val description: String
)

/** A ring with its numbers written beside it. Tap a part to single it out, or the card for every part explained. */
@Composable
internal fun DashboardDonutChart(title: String, slices: List<DonutSlice>, totalLabel: String, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val total = slices.sumOf { it.value.toDouble() }.toFloat()
    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    var showDetails by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(false) }
    val reveal by animateFloatAsState(if (entered) 1f else 0f, com.veritas.reader.ui.VeritasMotion.spatialSlow(), label = "donutReveal")
    LaunchedEffect(Unit) { entered = true }
    fun select(index: Int) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        selectedIndex = if (selectedIndex == index) null else index
    }

    Card(onClick = { showDetails = true }, modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium.asBookTitle())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize().pointerInput(slices, total) {
                        detectTapGestures { offset ->
                            val fromCentre = offset - Offset(size.width / 2f, size.height / 2f)
                            if (total <= 0f || fromCentre.getDistance() < size.width * .3f) showDetails = true
                            else {
                                val angle = (Math.toDegrees(kotlin.math.atan2(fromCentre.y, fromCentre.x).toDouble()).toFloat() + 450f) % 360f
                                var end = 0f
                                select(slices.indexOfFirst { end += it.value / total * 360f; angle <= end }.coerceAtLeast(0))
                            }
                        }
                    }) {
                        val stroke = 10.dp.toPx()
                        val origin = Offset(stroke / 2, stroke / 2)
                        val ring = Size(size.width - stroke, size.height - stroke)
                        if (total <= 0f) drawArc(scheme.outlineVariant, 0f, 360f, false, origin, ring, style = Stroke(stroke))
                        var start = -90f
                        slices.forEachIndexed { index, slice ->
                            val sweep = if (total > 0f) slice.value / total * 360f else 0f
                            val gap = if (sweep in .1f..359f) 2f else 0f
                            if (sweep > 0f) drawArc(slice.color.copy(alpha = slice.color.alpha * if (selectedIndex == null || selectedIndex == index) 1f else .35f),
                                start, (sweep - gap) * reveal, false, origin, ring, style = Stroke(stroke))
                            start += sweep
                        }
                    }
                    val shown = selectedIndex?.let(slices::get)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(localizedUiValue((shown?.value ?: total).toInt()), style = MaterialTheme.typography.titleLarge)
                        if (shown == null) Text(totalLabel, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1)
                    }
                }
                Column(Modifier.weight(1f)) {
                    slices.forEachIndexed { index, slice ->
                        Row(Modifier.fillMaxWidth().clickable { select(index) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.size(10.dp).background(slice.color, CircleShape))
                            Text(slice.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                                fontWeight = if (selectedIndex == index) FontWeight.Bold else FontWeight.Normal)
                            Text(localizedUiValue(slice.value.toInt()), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (showDetails) AlertDialog(
        onDismissRequest = { showDetails = false },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                slices.forEach { slice ->
                    val share = if (total > 0f) slice.value / total else 0f
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(slice.label, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface, modifier = Modifier.weight(1f))
                            Text("${localizedUiValue((share * 100).toInt())}%", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
                        }
                        LinearProgressIndicator({ share }, Modifier.fillMaxWidth().height(4.dp))
                        Text(slice.description, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showDetails = false }) { Text(menuString(R.string.ui_close)) } }
    )
}

@Composable
internal fun AnnotationDocumentCard(
    document: SavedDocument,
    annotations: List<ReaderAnnotation>,
    documentNote: String,
    selectedKeys: Set<String>,
    selectionMode: Boolean,
    onToggleDocumentNoteSelected: () -> Unit,
    onLongPressDocumentNote: () -> Unit,
    onToggleSelected: (ReaderAnnotation) -> Unit,
    onLongPressAnnotation: (ReaderAnnotation) -> Unit,
    onOpenDocumentNote: () -> Unit,
    onOpenAt: (Int) -> Unit,
    sentenceTextLookup: (Int) -> String?,
    onDeleteAnnotations: (Set<String>) -> Unit
) {
    val hasDocumentNote = documentNote.isNotBlank()
    val documentNoteKey = documentNoteStableKey(document.id)
    val selectedDocumentNote = documentNoteKey in selectedKeys
    val noteAnnotations = remember(annotations) { annotations.filter { it.type == AnnotationType.NOTE } }

    var expanded by rememberSaveable(document.id) { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text(menuString(R.string.ui_delete_all_notes)) },
            text = { Text(menuString(R.string.l10n_dynamic_089, localizedUiValue(noteAnnotations.size + if (hasDocumentNote) 1 else 0), localizedUiValue(document.title))) },
            confirmButton = {
                Button(
                    colors = dangerButtonColors(),
                    onClick = {
                        val keysToDelete = noteAnnotations.map { it.stableKey }.toSet() + if (hasDocumentNote) setOf(documentNoteKey) else emptySet()
                        onDeleteAnnotations(keysToDelete)
                        showDeleteConfirmDialog = false
                    }
                ) {
                    Text(menuString(R.string.ui_delete_all))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text(menuString(R.string.ui_cancel))
                }
            }
        )
    }

    Column(Modifier.fillMaxWidth()) {
        StudyRow(document, document.title, menuString(R.string.l10n_dynamic_206, localizedUiValue(noteAnnotations.size + if (hasDocumentNote) 1 else 0)),
            Modifier.clickable { expanded = !expanded }) {
            var showBatchMenu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { showBatchMenu = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = menuString(R.string.ui_batch_actions),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = showBatchMenu,
                    onDismissRequest = { showBatchMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(menuString(R.string.ui_share_as_pdf)) },
                        onClick = {
                            showBatchMenu = false
                            val pdf = StudyGuidePdfExporter.generateNotesBatchPdf(
                                context = context,
                                documentTitle = document.title,
                                documentNote = documentNote,
                                notes = noteAnnotations,
                                sentenceTextLookup = sentenceTextLookup
                            )
                            if (pdf != null) {
                                StudyGuidePdfExporter.sharePdfFile(context, pdf, "Share Notes PDF")
                            }
                        },
                        leadingIcon = { Icon(Icons.Outlined.EditNote, contentDescription = null) }
                    )
                    DropdownMenuItem(
                        text = { Text(menuString(R.string.ui_copy_all)) },
                        onClick = {
                            showBatchMenu = false
                            val allText = buildString {
                                append("=== ").append(document.title).append(" ===\n\n")
                                if (documentNote.isNotBlank()) {
                                    append("DOCUMENT NOTE:\n").append(documentNote).append("\n\n")
                                }
                                noteAnnotations.forEach { ann ->
                                    append("• ").append(ann.note)
                                    val ctx = sentenceTextLookup(ann.chunkIndex)
                                    if (!ctx.isNullOrBlank()) {
                                        append("\n  Context: \"").append(ctx).append("\"")
                                    }
                                    append("\n\n")
                                }
                            }
                            copyTextToClipboard(context, "Notes Batch", allText)
                        },
                        leadingIcon = { Icon(Icons.Filled.ContentPaste, contentDescription = null) }
                    )
                    DropdownMenuItem(
                        text = { Text(menuString(R.string.ui_delete_all_0817058), color = MaterialTheme.colorScheme.error) },
                        onClick = {
                            showBatchMenu = false
                            showDeleteConfirmDialog = true
                        },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) }
                    )
                }
            }
            ExpandIcon(expanded) { expanded = !expanded }
        }

        if (expanded) Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasDocumentNote) SheetGroup {
                Row(
                    Modifier.fillMaxWidth().sheetRow()
                        .semantics { selected = selectedDocumentNote }
                        .combinedClickable(onLongClick = onLongPressDocumentNote) {
                            if (selectionMode) onToggleDocumentNoteSelected() else onOpenDocumentNote()
                        }
                        .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(menuString(R.string.ui_general_document_note), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text(documentNote, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (selectedDocumentNote) Icon(Icons.Filled.CheckCircle, menuString(R.string.ui_selected), tint = MaterialTheme.colorScheme.primary)
                    else if (!selectionMode) SheetChevron()
                }
            }
            val noteGroups = remember(noteAnnotations) { groupNotes(document, noteAnnotations) }
            noteGroups.forEach { noteGroup ->
                NoteGroupCard(
                    group = noteGroup,
                    sentenceTextLookup = sentenceTextLookup,
                    onOpenAt = onOpenAt,
                    onDeleteGroup = { onDeleteAnnotations(noteGroup.annotations.map { it.stableKey }.toSet()) }
                )
            }
        }
    }
}

@Composable
internal fun AudioVoiceMemoWaveform(
    durationLabel: String,
    isPlaying: Boolean,
    progress: Float = 0f,
    onTogglePlay: () -> Unit,
    onSeek: ((Float) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var waveformWidthPx by remember { mutableFloatStateOf(1f) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape)
                .clickable { onTogglePlay() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isPlaying) menuString(R.string.ui_pause) else menuString(R.string.ui_play),
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(20.dp)
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .height(34.dp)
                .onGloballyPositioned { coordinates ->
                    waveformWidthPx = coordinates.size.width.toFloat().coerceAtLeast(1f)
                }
                .pointerInput(onSeek) {
                    if (onSeek != null) {
                        detectTapGestures { offset ->
                            val frac = (offset.x / waveformWidthPx).coerceIn(0f, 1f)
                            onSeek(frac)
                        }
                    }
                }
                .pointerInput(onSeek) {
                    if (onSeek != null) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val frac = (change.position.x / waveformWidthPx).coerceIn(0f, 1f)
                            onSeek(frac)
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            val primaryColor = MaterialTheme.colorScheme.primary
            val unplayedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val canvasW = size.width
                val canvasH = size.height
                val barW = 2.5.dp.toPx()
                val barGap = 2.dp.toPx()
                val step = barW + barGap
                val count = (canvasW / step).toInt().coerceAtLeast(12)
                val startX = (canvasW - (count * step - barGap)) / 2f
                val centerY = canvasH / 2f
                val progressX = (progress * canvasW).coerceIn(0f, canvasW)

                for (i in 0 until count) {
                    val x = startX + i * step + barW / 2f
                    val normalizedIdx = i.toFloat() / count.toFloat()
                    val waveBase = kotlin.math.sin(normalizedIdx * Math.PI.toFloat())
                    val ripple = kotlin.math.sin(i * 0.85f) * 0.28f + kotlin.math.cos(i * 1.6f) * 0.18f
                    val heightRatio = (waveBase * 0.65f + ripple + 0.35f).coerceIn(0.18f, 0.95f)
                    val currentH = if (isPlaying && x <= progressX) {
                        val animWave = kotlin.math.sin(System.currentTimeMillis() / 150.0 + i * 0.5).toFloat() * 0.15f
                        ((heightRatio + animWave) * (canvasH - 4.dp.toPx())).coerceIn(4.dp.toPx(), canvasH - 2.dp.toPx())
                    } else {
                        (heightRatio * (canvasH - 4.dp.toPx())).coerceIn(4.dp.toPx(), canvasH - 2.dp.toPx())
                    }
                    val halfH = currentH / 2f
                    drawLine(
                        color = if (x <= progressX) primaryColor else unplayedColor,
                        start = Offset(x, centerY - halfH),
                        end = Offset(x, centerY + halfH),
                        strokeWidth = barW,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
                }
            }
        }

        Text(
            text = durationLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

package com.veritas.reader.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.ReaderAnnotation
import com.veritas.reader.SavedDocument
import com.veritas.reader.VoiceNoteRecorder
import com.veritas.reader.VoiceRecordingState
import com.veritas.reader.copyTextToClipboard
import com.veritas.reader.getBookAndAuthor
import com.veritas.reader.shareBookmarkAsImage
import com.veritas.reader.shareNoteAsWords
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.readableInk

data class NoteGroup(
    val id: String,
    val document: SavedDocument,
    val annotations: List<ReaderAnnotation>,
    val noteText: String,
    val highlightColor: String?,
    val startSentence: Int,
    val endSentence: Int,
    val audioPath: String? = null,
    val audioDurationSeconds: Int = 0
)

fun groupNotes(
    document: SavedDocument,
    annotations: List<ReaderAnnotation>
): List<NoteGroup> {
    val sorted = annotations.sortedBy { it.chunkIndex }
    val groups = mutableListOf<NoteGroup>()

    val withGroup = sorted.filter { !it.selectionGroupId.isNullOrBlank() }
    val withoutGroup = sorted.filter { it.selectionGroupId.isNullOrBlank() }

    val groupedById = withGroup.groupBy { it.selectionGroupId }
    groupedById.forEach { (groupId, groupAnnots) ->
        val sortedAnnots = groupAnnots.sortedBy { it.chunkIndex }
        val start = sortedAnnots.first().chunkIndex
        val end = sortedAnnots.last().chunkIndex
        val text = sortedAnnots.first().note
        val color = sortedAnnots.first().highlightColor
        val audio = sortedAnnots.firstOrNull { !it.audioPath.isNullOrBlank() }?.audioPath
        val duration = sortedAnnots.firstOrNull { it.audioDurationSeconds > 0 }?.audioDurationSeconds ?: 0
        groups.add(
            NoteGroup(
                id = groupId ?: java.util.UUID.randomUUID().toString(),
                document = document,
                annotations = sortedAnnots,
                noteText = text,
                highlightColor = color,
                startSentence = start,
                endSentence = end,
                audioPath = audio,
                audioDurationSeconds = duration
            )
        )
    }

    withoutGroup.forEach { ann ->
        groups.add(
            NoteGroup(
                id = "single-${document.id}-${ann.chunkIndex}",
                document = document,
                annotations = listOf(ann),
                noteText = ann.note,
                highlightColor = ann.highlightColor,
                startSentence = ann.chunkIndex,
                endSentence = ann.chunkIndex,
                audioPath = ann.audioPath,
                audioDurationSeconds = ann.audioDurationSeconds
            )
        )
    }

    return groups.sortedBy { it.startSentence }
}


internal const val DefaultHighlight = "#FFE082"

private fun parseHexColor(hex: String?): Color? =
    hex?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }

/** The colour a reader gave a note, laid over [paper] as a tint. The saved colour itself never changes. */
@Composable
internal fun notePaper(hex: String?, paper: Color = VernMaterial.card()): Color {
    val tint = parseHexColor(hex) ?: return paper
    return lerp(paper, tint, if (paper.luminance() < .3f) .18f else .35f)
}

/** Where a quotation's words start, so what belongs to it can line up under them. */
internal val QuotationIndent = 16.dp

/** Words from a book: the book face, with the ribbon at the start. A highlight colour the reader picked colours the ribbon. */
@Composable
internal fun Quotation(
    text: String, modifier: Modifier = Modifier, highlight: String? = null,
    maxLines: Int = Int.MAX_VALUE, onTextLayout: (TextLayoutResult) -> Unit = {}
) {
    val ribbon = MaterialTheme.colorScheme.tertiary
    val page = VernMaterial.page()
    val bar = remember(highlight, ribbon, page) {
        parseHexColor(highlight?.takeUnless { it.equals(DefaultHighlight, ignoreCase = true) })?.let { readableInk(it, page, 2f) } ?: ribbon
    }
    Text(
        text, style = MaterialTheme.typography.bodyLarge.asBookTitle(FontWeight.Normal), color = MaterialTheme.colorScheme.onSurface,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis, onTextLayout = onTextLayout,
        modifier = modifier.fillMaxWidth().drawBehind {
            val width = 3.dp.toPx()
            drawRoundRect(bar, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f, 0f),
                Size(width, size.height), CornerRadius(width / 2))
        }.padding(start = QuotationIndent)
    )
}

/** A marked passage: the book's words, what the reader added, and the way back to the page. [source] names the book where the page around it does not. */
@Composable
internal fun Passage(
    id: String, first: Int, last: Int, quote: String, highlight: String?, onOpen: () -> Unit,
    menu: @Composable () -> Unit, source: (@Composable RowScope.() -> Unit)? = null, added: @Composable ColumnScope.() -> Unit = {}
) {
    var expanded by rememberSaveable(id) { mutableStateOf(false) }
    var clipped by remember(quote) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp).animateContentSize(VeritasMotion.spatial()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (quote.isNotBlank()) Quotation(
            quote,
            Modifier.clickable(enabled = clipped || expanded,
                onClickLabel = menuString(if (expanded) R.string.ui_collapse else R.string.ui_expand)) { expanded = !expanded },
            highlight, maxLines = if (expanded) Int.MAX_VALUE else 6
        ) { if (!expanded) clipped = it.hasVisualOverflow }
        Column(Modifier.padding(start = QuotationIndent), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            added()
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (source != null) source() else {
                    Text(sentenceLabel(first, last), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TextButton(onClick = onOpen) { Text(menuString(R.string.ui_open)) }
                }
                menu()
            }
        }
    }
}

/** Where a quotation comes from: a tiny cover, the book's name and the place in it. Opens the book there. */
@Composable
internal fun RowScope.PassageSource(book: SavedDocument, place: String, onOpen: () -> Unit) {
    Row(
        Modifier.weight(1f).clickable(onClickLabel = menuString(R.string.ui_open), onClick = onOpen).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BookCover(book, Modifier.width(26.dp), elevation = 2.dp)
        Column {
            Text(book.title, style = MaterialTheme.typography.bodyMedium.asBookTitle(), color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(place, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Sentence 5", or "Sentence 5–7" for a passage. */
@Composable
internal fun sentenceLabel(first: Int, last: Int = first): String = menuString(R.string.l10n_dynamic_142,
    if (first == last) localizedUiValue(first + 1) else "${localizedUiValue(first + 1)}–${localizedUiValue(last + 1)}")

@Composable
internal fun PassageMenu(onShareText: () -> Unit, onShareImage: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, menuString(R.string.ui_actions), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(menuString(R.string.ui_share_as_text)) }, onClick = { open = false; onShareText() },
                leadingIcon = { Icon(Icons.Filled.Share, null) })
            DropdownMenuItem(text = { Text(menuString(R.string.ui_share_as_image)) }, onClick = { open = false; onShareImage() },
                leadingIcon = { Icon(Icons.Filled.Image, null) })
            DropdownMenuItem(text = { Text(menuString(R.string.ui_copy)) }, onClick = { open = false; onCopy() },
                leadingIcon = { Icon(Icons.Filled.ContentPaste, null) })
            DropdownMenuItem(text = { Text(menuString(R.string.ui_delete), color = MaterialTheme.colorScheme.error) },
                onClick = { open = false; onDelete() },
                leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) })
        }
    }
}

@Composable
internal fun NoteGroupCard(
    group: NoteGroup,
    sentenceTextLookup: (Int) -> String?,
    onOpenAt: (Int) -> Unit,
    onDeleteGroup: () -> Unit,
    source: (@Composable RowScope.() -> Unit)? = null
) {
    val context = LocalContext.current
    val (title, author) = remember(group.document.title) { getBookAndAuthor(group.document.title) }
    val quote = group.annotations.mapNotNull { sentenceTextLookup(it.chunkIndex) }.joinToString(" ")

    Passage(
        id = group.id, first = group.startSentence, last = group.endSentence, quote = quote, highlight = group.highlightColor,
        onOpen = { onOpenAt(group.startSentence) },
        menu = {
            val quoteAndNote = if (group.noteText.isBlank()) quote else "$quote\n\nNote: ${group.noteText}"
            PassageMenu(
                onShareText = { shareNoteAsWords(context = context, bookTitle = title, sentenceText = quote, noteText = group.noteText) },
                onShareImage = {
                    shareBookmarkAsImage(context = context, bookTitle = title, authorName = author, highlightedText = quoteAndNote,
                        highlightColorHex = group.highlightColor ?: DefaultHighlight)
                },
                onCopy = { copyTextToClipboard(context, "Note & Context Text", quoteAndNote) },
                onDelete = onDeleteGroup
            )
        },
        source = source
    ) {
        if (group.noteText.isNotBlank()) Text(group.noteText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        group.annotations.firstOrNull { it.audioPaths.isNotEmpty() }?.audioPaths?.let { paths ->
            // The stored length is the sum of all memos, so it is only right for a single one.
            paths.forEach { PassageMemo(group, it, knownSeconds = if (paths.size == 1) group.audioDurationSeconds else 0) }
        }
    }
}

@Composable
private fun PassageMemo(group: NoteGroup, path: String, knownSeconds: Int) {
    val length = rememberNoteAudioDurationMillis(path, knownMillis = knownSeconds * 1000L,
        revision = group.annotations.maxOfOrNull { it.updatedAt } ?: 0)?.let { formatNoteAudioDuration(it) } ?: "0:00"
    val state by VoiceNoteRecorder.recordingState.collectAsState()
    val activePath by VoiceNoteRecorder.activeAudioPath.collectAsState()
    val progress by VoiceNoteRecorder.playbackProgress.collectAsState()
    val position by VoiceNoteRecorder.playbackPositionMs.collectAsState()
    val playing = state == VoiceRecordingState.PLAYING && activePath == path
    AudioVoiceMemoWaveform(
        durationLabel = if (playing) "${formatNoteAudioDuration(position.toLong())} / $length" else length,
        isPlaying = playing,
        progress = if (playing) progress else 0f,
        onTogglePlay = { if (playing) VoiceNoteRecorder.stopPlayback() else VoiceNoteRecorder.playAudio(path) },
        onSeek = { fraction ->
            if (!playing) VoiceNoteRecorder.playAudio(path)
            VoiceNoteRecorder.seekTo(fraction)
        }
    )
}

/** An empty page says what will be here and offers the one thing that fills it. */
@Composable
internal fun NotesEmptyState(title: String, detail: String, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        action?.invoke()
    }
}

package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.veritas.reader.LocalVeritasBackdrop
import com.veritas.reader.R
import com.veritas.reader.ReaderTextModel
import com.veritas.reader.SentenceSpan
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.DropdownMenuItem
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.TextButton

/**
 * Takes the dock's place while a selection runs past the screen: first it asks for the last sentence, then ([span] set)
 * it says how much is selected and offers the same actions as the selection menu.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderSpanBar(
    model: ReaderTextModel,
    span: ReaderTextSelection?,
    onClose: () -> Unit,
    onCopy: (ReaderTextSelection) -> Unit,
    onHighlight: (ReaderTextSelection) -> Unit,
    onNote: (ReaderTextSelection) -> Unit,
    onListen: (ReaderTextSelection) -> Unit,
    onTranslate: (ReaderTextSelection) -> Unit,
    onShare: (ReaderTextSelection) -> Unit,
    onAskAi: (ReaderTextSelection) -> Unit,
    pageColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    OnPageGlass(pageColor) {
        // Solid: glass here would sample the page it sits on (see ReturnToPlacePill).
        CompositionLocalProvider(LocalVeritasBackdrop provides null) {
            val chrome = rememberDockChrome()
            Column(
                modifier.widthIn(max = 560.dp).fillMaxWidth().dockSurface(RoundedCornerShape(22.dp), chrome)
                    .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 10.dp).testTag("reader-span-bar")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (span == null) menuString(R.string.reader_select_last_sentence) else spanLabel(model, span),
                        Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                    )
                    if (span == null) TextButton(onClick = onClose) { Text(menuString(R.string.ui_cancel)) }
                    else IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Close, menuString(R.string.ui_close), tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
                if (span != null) {
                    val short = span.sentenceIndexes.size <= SentenceSpan.MAX_FOR_ACTIONS
                    if (!short) Text(menuString(R.string.reader_span_too_long), Modifier.padding(end = 8.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SpanAction(R.string.ui_copy) { onCopy(span) }
                        if (short) {
                            SpanAction(R.string.reader_highlight) { onHighlight(span) }
                            SpanAction(R.string.ui_note) { onNote(span) }
                            SpanAction(R.string.ui_listen) { onListen(span) }
                            var more by remember { mutableStateOf(false) }
                            SpanAction(R.string.ui_more) { more = true }
                            DropdownMenu(more, { more = false }) {
                                for ((label, action) in listOf(R.string.translate_title to onTranslate, R.string.ui_share to onShare, R.string.ui_ask_ai to onAskAi))
                                    DropdownMenuItem({ Text(menuString(label)) }, { more = false; action(span) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpanAction(label: Int, onClick: () -> Unit) =
    FilledTonalButton(onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) { Text(menuString(label), maxLines = 1) }

@Composable
private fun spanLabel(model: ReaderTextModel, span: ReaderTextSelection): String {
    val sentences = SentenceSpan.readable(model, span)
    val count = pluralStringResource(R.plurals.reading_sentences, sentences, sentences)
    val first = model.sentences[span.sentenceIndexes.first()].pageNumber
    val last = model.sentences[span.sentenceIndexes.last()].pageNumber
    return if (first == last) menuString(R.string.reader_span_page, count, first) else menuString(R.string.reader_span_pages, count, first, last)
}

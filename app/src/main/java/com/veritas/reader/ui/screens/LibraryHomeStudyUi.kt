package com.veritas.reader.ui.screens

import com.veritas.reader.vernScatteredCard


import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import com.veritas.reader.VernAlertDialog as AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veritas.reader.VernDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.FlashcardProgress
import com.veritas.reader.FlashcardSet
import com.veritas.reader.SpacedRepetitionScheduler
import com.veritas.reader.MathText
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import com.veritas.reader.VeritasPackStyle
import kotlinx.coroutines.launch
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.R
import com.veritas.reader.SavedDocument
import com.veritas.reader.VeritasHeroColors
import com.veritas.reader.veritasHeroColors
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.ui.semantics.Role
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.dangerButtonColors


/** What will be on this page, and the one action that fills it. */
@Composable
internal fun StudyEmptyState(
    title: String, description: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier,
    otherAction: String? = null, onOtherAction: () -> Unit = {}
) {
    Column(modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        Text(description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAction) { Text(action) }
            if (otherAction != null) TextButton(onClick = onOtherAction) { Text(otherAction) }
        }
    }
}

/** An empty page that reading fills: open a book, or add the first one. */
@Composable
internal fun StudyBookEmptyState(title: String, description: String, hasBooks: Boolean, onGoToLibrary: () -> Unit, onImportFile: () -> Unit) =
    StudyEmptyState(title, description, menuString(if (hasBooks) R.string.ui_go_to_library else R.string.l10n_import_file),
        if (hasBooks) onGoToLibrary else onImportFile)

internal fun renderMarkdown(text: String): androidx.compose.ui.text.AnnotatedString {
    // Defensive slice: a marker's closing delimiter can, in malformed input, resolve
    // to a position at or before the opening one. An unguarded substring(begin, end)
    // with begin > end throws StringIndexOutOfBounds during the tap/draw pass that
    // builds this AnnotatedString — the crash this guards against.
    fun String.safeSlice(begin: Int, end: Int): String {
        val a = begin.coerceIn(0, length)
        val b = end.coerceIn(a, length)
        return substring(a, b)
    }
    return androidx.compose.ui.text.buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end != -1) {
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold))
                        append(text.safeSlice(i + 2, end))
                        pop()
                        i = end + 2
                    } else {
                        append("**")
                        i += 2
                    }
                }
                text.startsWith("*", i) -> {
                    val end = text.indexOf("*", i + 1)
                    if (end != -1) {
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontStyle = FontStyle.Italic))
                        append(text.safeSlice(i + 1, end))
                        pop()
                        i = end + 1
                    } else {
                        append("*")
                        i += 1
                    }
                }
                text.startsWith("##", i) -> {
                    pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.ExtraBold, fontSize = 15.sp))
                    val end = text.indexOf("\n", i)
                    if (end != -1) {
                        append(text.safeSlice(i + 2, end).trim())
                        pop()
                        i = end
                    } else {
                        append(text.safeSlice(i + 2, text.length).trim())
                        pop()
                        i = text.length
                    }
                }
                text.startsWith("__", i) -> {
                    val end = text.indexOf("__", i + 2)
                    if (end != -1) {
                        pushStyle(androidx.compose.ui.text.SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))
                        append(text.safeSlice(i + 2, end))
                        pop()
                        i = end + 2
                    } else {
                        append("__")
                        i += 2
                    }
                }
                else -> {
                    append(text[i])
                    i++
                }
            }
        }
    }
}

/**
 * A flashcard set as a row: the book it comes from, its name, its size and how much is due. The menu
 * also opens the cards of one recall rating.
 */
@Composable
internal fun FlashcardSetTile(
    set: FlashcardSet,
    modifier: Modifier = Modifier,
    document: SavedDocument? = null,
    onOpen: () -> Unit,
    onViewBucket: (String) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    var showDeleteDeckConfirm by remember { mutableStateOf(false) }
    val counts = set.recallCounts

    if (showDeleteDeckConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteDeckConfirm = false },
            title = { Text(menuString(R.string.ui_delete_flashcard_deck)) },
            text = { Text(menuString(R.string.l10n_dynamic_091, localizedUiValue(set.name), localizedUiValue(set.cards.size))) },
            confirmButton = {
                Button(onClick = { showDeleteDeckConfirm = false; onDelete() }, colors = dangerButtonColors()) { Text(menuString(R.string.ui_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDeckConfirm = false }) { Text(menuString(R.string.ui_cancel)) }
            }
        )
    }
    StudyRow(document, set.name, menuString(R.string.l10n_dynamic_093, localizedUiValue(set.cards.size)),
        modifier.vernScatteredCard("study-deck-${set.name}", amount = .5f).clickable(role = Role.Button, onClick = onOpen)) {
        DeckDue(set)
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Default.MoreVert, menuString(R.string.ui_set_options), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                FLASHCARD_RECALL_META.forEach { (key, label) ->
                    val count = counts[key] ?: 0
                    if (count > 0) DropdownMenuItem(
                        text = { Text(menuString(label)) },
                        trailingIcon = { Text(localizedUiValue(count), style = MaterialTheme.typography.bodyMedium) },
                        onClick = { menuOpen = false; onViewBucket(key) }
                    )
                }
                DropdownMenuItem(text = { Text(menuString(R.string.ui_rename)) }, onClick = { menuOpen = false; onRename() })
                DropdownMenuItem(text = { Text(menuString(R.string.ui_delete_set), color = MaterialTheme.colorScheme.error) }, onClick = { menuOpen = false; showDeleteDeckConfirm = true })
            }
        }
    }
}

private val FLASHCARD_RECALL_META = listOf(
    "again" to R.string.ui_again,
    "hard" to R.string.ui_hard,
    "good" to R.string.ui_good,
    "easy" to R.string.ui_easy
)

/** The Study tab's one hero: the next review, beside the book it starts with. */
@Composable
internal fun StudyDailyReviewHeroCard(
    cardsToReview: Int,
    onStartReview: () -> Unit,
    modifier: Modifier = Modifier,
    document: SavedDocument? = null,
    decks: String = "",
    heroColors: VeritasHeroColors = veritasHeroColors(MaterialTheme.colorScheme, vibrant = false)
) {
    if (cardsToReview == 0) {
        Column(modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(menuString(R.string.ui_all_caught_up), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            Text(menuString(R.string.ui_no_cards_are_due_you_can_still_browse_your_flashcards),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilledTonalButton(onClick = onStartReview, modifier = Modifier.padding(top = 8.dp)) { Text(menuString(R.string.ui_browse_cards)) }
        }
        return
    }
    Card(
        modifier = modifier.fillMaxWidth().vernScatteredCard("study-review", amount = .45f),
        shape = VeritasPackStyle.cardShape(),
        colors = CardDefaults.cardColors(containerColor = heroColors.container)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                if (document != null) BookCover(document, Modifier.width(84.dp), elevation = 8.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(menuString(R.string.ui_your_next_review), style = MaterialTheme.typography.labelLarge, color = heroColors.secondaryContent)
                    Text(menuString(R.string.l10n_dynamic_208, localizedUiValue(cardsToReview)),
                        style = MaterialTheme.typography.headlineSmall, color = heroColors.content)
                    if (decks.isNotBlank()) Text(decks, style = MaterialTheme.typography.bodyMedium, color = heroColors.secondaryContent,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Button(onClick = onStartReview, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = heroColors.actionContainer, contentColor = heroColors.actionContent)) {
                Text(menuString(R.string.ui_start_review))
            }
        }
    }
}

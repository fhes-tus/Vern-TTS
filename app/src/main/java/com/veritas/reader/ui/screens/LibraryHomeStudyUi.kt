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
import com.veritas.reader.FlashcardReviewQueue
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
import com.veritas.reader.PracticeHeader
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

/**
 * Full-screen card viewer: one card at a time, tap to turn it over, forward and back through the set.
 * "Show answer" is the one main button; once the answer is showing, the four recall ratings take its
 * place. Cards are passed pre-filtered when one rating was chosen.
 */
@Composable
internal fun FlashcardViewerDialog(
    setName: String,
    cards: List<FlashcardProgress>,
    onRate: (String, String, (Boolean) -> Unit) -> Unit,
    onDeleteCard: (String) -> Unit,
    practiceOnly: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var baseCards by remember(cards) { mutableStateOf(cards) }
    var queue by remember(cards) { mutableStateOf(FlashcardReviewQueue()) }
    val cardsById = baseCards.associateBy { it.id }
    val order = baseCards + queue.retryIds.mapNotNull(cardsById::get)
    var index by remember { mutableIntStateOf(0) }
    var flipped by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val dragOffsetX = remember { Animatable(0f) }
    val dragOffsetY = remember { Animatable(0f) }
    var isSwipingOut by remember { mutableStateOf(false) }
    var showDeleteCardConfirm by remember { mutableStateOf(false) }

    if (order.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val safeIndex = index.coerceIn(0, order.lastIndex)
    val card = order[safeIndex]
    val reviewingRetry = safeIndex >= baseCards.size

    val reduceMotion = com.veritas.reader.ui.VeritasMotion.scheme.reduceMotion
    val swipeMotion = com.veritas.reader.ui.VeritasMotion.spatial<Float>()
    val resetMotion = com.veritas.reader.ui.VeritasMotion.spatialFast<Float>()
    val animatedRotation by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = swipeMotion,
        label = "flashcardFlip"
    )
    val isShowingBack = animatedRotation > 90f

    fun goTo(next: Int) {
        index = next.coerceIn(0, order.lastIndex)
        flipped = false
    }

    // One transition owns a card until it settles; repeated taps cannot rate twice.
    fun advanceCard(next: Int, x: Float = 0f, y: Float = 0f, recall: String? = null) {
        if (isSwipingOut) return
        isSwipingOut = true
        fun animateAfterReview() {
            coroutineScope.launch {
                try {
                    if (y != 0f) dragOffsetY.animateTo(y, swipeMotion)
                    else dragOffsetX.animateTo(x, swipeMotion)
                    if (recall != null) {
                        if (queue.shouldSchedule(card.id)) {
                            baseCards = baseCards.map { if (it.id == card.id) it.copy(recall = recall) else it }
                        }
                        queue = queue.rate(card.id, recall, reviewingRetry)
                    }
                    val lastIndex = baseCards.size + queue.retryIds.size - 1
                    index = (if (recall != null && reviewingRetry) safeIndex else next).coerceIn(0, lastIndex)
                    flipped = false
                    dragOffsetX.snapTo(0f)
                    dragOffsetY.snapTo(0f)
                } finally { isSwipingOut = false }
            }
        }

        if (recall != null && !practiceOnly && queue.shouldSchedule(card.id)) {
            onRate(card.id, recall) { saved ->
                if (saved) animateAfterReview()
                else {
                    isSwipingOut = false
                    Toast.makeText(context, R.string.study_flashcard_rating_failed, Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            animateAfterReview()
        }
    }

    if (showDeleteCardConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteCardConfirm = false },
            title = { Text(menuString(R.string.ui_delete_flashcard)) },
            text = { Text(menuString(R.string.ui_are_you_sure_you_want_to_delete_this_card_this_action_cannot_be_u)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteCardConfirm = false
                        val removedId = card.id
                        onDeleteCard(removedId)
                        baseCards = baseCards.filterNot { it.id == removedId }
                        queue = queue.remove(removedId)
                        val lastIndex = baseCards.size + queue.retryIds.size - 1
                        if (lastIndex >= 0) index = safeIndex.coerceIn(0, lastIndex)
                        flipped = false
                    },
                    colors = dangerButtonColors()
                ) {
                    Text(menuString(R.string.ui_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteCardConfirm = false }) { Text(menuString(R.string.ui_cancel)) }
            }
        )
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = PageMargin, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PracticeHeader(setName, menuString(R.string.l10n_dynamic_092, localizedUiValue(safeIndex + 1), localizedUiValue(order.size)),
                    (safeIndex + 1f) / order.size, menuString(R.string.ui_exit_card), onDismiss)

                Box(modifier = Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().padding(vertical = 8.dp)) {
                    Card(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                rotationY = animatedRotation
                                cameraDistance = 12f * density
                                translationX = if (reduceMotion) 0f else dragOffsetX.value
                                translationY = if (reduceMotion) 0f else dragOffsetY.value
                                rotationZ = if (reduceMotion) 0f else (dragOffsetX.value / 35f).coerceIn(-12f, 12f)
                                alpha = if (isSwipingOut) (1f - (kotlin.math.abs(dragOffsetX.value) / 1600f)).coerceIn(0.1f, 1f) else 1f
                            }
                            .pointerInput(safeIndex, reduceMotion) {
                                detectTapGestures(
                                    onTap = { if (!isSwipingOut) flipped = !flipped }
                                )
                            }
                            .pointerInput(safeIndex, reduceMotion) {
                                var accumulatedX = 0f
                                var accumulatedY = 0f
                                detectDragGestures(
                                    onDragStart = {
                                        accumulatedX = 0f
                                        accumulatedY = 0f
                                    },
                                    onDrag = drag@ { change, dragAmount ->
                                        if (isSwipingOut) return@drag
                                        change.consume()
                                        accumulatedX += dragAmount.x
                                        accumulatedY += dragAmount.y
                                        if (!reduceMotion) coroutineScope.launch {
                                            dragOffsetX.snapTo(accumulatedX.coerceIn(-500f, 500f))
                                            dragOffsetY.snapTo(accumulatedY.coerceIn(-500f, 80f))
                                        }
                                    },
                                    onDragEnd = {
                                        if (!isSwipingOut) {
                                            val threshold = 90f
                                            when {
                                                accumulatedY < -threshold && kotlin.math.abs(accumulatedY) > kotlin.math.abs(accumulatedX) ->
                                                    advanceCard(safeIndex + 1, y = -1600f)
                                                accumulatedX < -threshold && safeIndex < order.lastIndex ->
                                                    advanceCard(safeIndex + 1, x = -1800f)
                                                accumulatedX > threshold && safeIndex > 0 ->
                                                    advanceCard(safeIndex - 1, x = 1800f)
                                                else -> coroutineScope.launch {
                                                    dragOffsetX.animateTo(0f, resetMotion)
                                                    dragOffsetY.animateTo(0f, resetMotion)
                                                }
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        if (!isSwipingOut) coroutineScope.launch {
                                            dragOffsetX.animateTo(0f, resetMotion)
                                            dragOffsetY.animateTo(0f, resetMotion)
                                        }
                                    }
                                )
                            },
                        shape = VeritasPackStyle.cardShape()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { if (isShowingBack) rotationY = 180f }
                                .padding(16.dp)
                        ) {
                            Text(
                                menuString(if (isShowingBack) R.string.ui_answer else R.string.ui_question),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isShowingBack) VernMaterial.ink() else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.TopStart).padding(top = 12.dp)
                            )
                            if (!practiceOnly) IconButton(
                                onClick = { if (!isSwipingOut) showDeleteCardConfirm = true },
                                modifier = Modifier.align(Alignment.TopEnd)
                            ) {
                                Icon(Icons.Outlined.Delete, menuString(R.string.ui_delete_this_card), Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Box(
                                modifier = Modifier.fillMaxSize().padding(vertical = 48.dp).verticalScroll(rememberScrollState()),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = MathText.beautify(if (isShowingBack) card.back else card.front),
                                    style = MaterialTheme.typography.headlineMedium,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Icon(
                                Icons.Filled.Autorenew,
                                contentDescription = menuString(R.string.ui_tap_card_to_flip),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(20.dp)
                            )
                        }
                    }
                }

                Row(Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (!isSwipingOut) goTo(safeIndex - 1) }, enabled = !isSwipingOut && safeIndex > 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, menuString(R.string.ui_previous_card))
                    }
                    Text(
                        menuString(when {
                            !flipped -> R.string.ui_swipe_to_move_swipe_to_skip_tap_to_flip
                            practiceOnly -> R.string.study_flashcard_practice
                            reviewingRetry || !queue.shouldSchedule(card.id) -> R.string.study_flashcard_retry
                            else -> R.string.ui_rate_your_recall_spaced_repetition
                        }),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center, minLines = 2, modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { if (!isSwipingOut) goTo(safeIndex + 1) }, enabled = !isSwipingOut && safeIndex < order.lastIndex) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, menuString(R.string.ui_next_card))
                    }
                }

                if (!flipped) Button(onClick = { if (!isSwipingOut) flipped = true }, enabled = !isSwipingOut,
                    modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().heightIn(min = 60.dp)) { Text(menuString(R.string.ui_show_answer)) }
                else Row(Modifier.widthIn(max = 640.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FLASHCARD_RECALL_META.forEach { (key, label) ->
                        val intervalHint = when {
                            key == SpacedRepetitionScheduler.BUCKET_AGAIN -> menuString(R.string.study_flashcard_retry_now)
                            practiceOnly || !queue.shouldSchedule(card.id) -> ""
                            else -> SpacedRepetitionScheduler.previewNextInterval(card, key)
                        }
                        FilledTonalButton(
                            onClick = { advanceCard(safeIndex + 1, x = if (key == "again") -1800f else 1800f, recall = key) },
                            enabled = !isSwipingOut,
                            modifier = Modifier.weight(1f).heightIn(min = 60.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text((if (card.recall == key) "✓ " else "") + menuString(label), maxLines = 1)
                                if (intervalHint.isNotEmpty()) Text(intervalHint, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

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

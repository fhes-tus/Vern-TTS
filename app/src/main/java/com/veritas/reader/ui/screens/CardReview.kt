package com.veritas.reader.ui.screens

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.veritas.reader.CardSession
import com.veritas.reader.FlashcardProgress
import com.veritas.reader.MathText
import com.veritas.reader.PaperToneMode
import com.veritas.reader.R
import com.veritas.reader.SavedDocument
import com.veritas.reader.SpacedRepetitionScheduler
import com.veritas.reader.StudySessions
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.ui.NotesPaperTemplate
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.DropdownMenuItem
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.dangerButtonColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs
import kotlinx.coroutines.launch

private val RATINGS = listOf(
    SpacedRepetitionScheduler.BUCKET_AGAIN to R.string.ui_again,
    SpacedRepetitionScheduler.BUCKET_HARD to R.string.ui_hard,
    SpacedRepetitionScheduler.BUCKET_GOOD to R.string.ui_good,
    SpacedRepetitionScheduler.BUCKET_EASY to R.string.ui_easy
)

/**
 * A deck, one card at a time. The answer keeps its question in sight, a rating can be taken back,
 * and the deck ends on how it went, with the cards that need another look. [library] holds every
 * saved card, so a sitting that was left can go on with the cards already rated.
 */
@Composable
internal fun FlashcardViewerDialog(
    setName: String,
    cards: List<FlashcardProgress>,
    onRate: (String, String, (Boolean) -> Unit) -> Unit,
    onDeleteCard: (String) -> Unit,
    practiceOnly: Boolean = false,
    library: List<FlashcardProgress> = emptyList(),
    documents: List<SavedDocument> = emptyList(),
    onRestoreCard: (FlashcardProgress) -> Unit = {},
    onOpenPage: ((String, Int) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sessions = remember { StudySessions(context) }
    val sessionKey = "cards:$setName"
    // As they were when the deck was opened, so taking a rating back returns the earlier dates.
    val byId = remember { (library + cards).associateBy { it.id } }
    var session by remember {
        val opened = CardSession.open(cards.map { it.id }, if (practiceOnly) null else sessions.load(sessionKey))
        mutableStateOf(if (opened.deck.all(byId::containsKey)) opened else CardSession(cards.map { it.id }))
    }
    val ratedBefore = remember { mutableStateListOf<Pair<CardSession, FlashcardProgress?>>() }
    LaunchedEffect(session) {
        if (!practiceOnly) sessions.save(sessionKey, session.takeIf { !it.finished && it.scheduled.isNotEmpty() }?.toJson())
    }
    if (session.deck.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val speaker = rememberPracticeSpeaker()
    var flipped by remember(session) { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var lookOpen by remember { mutableStateOf(false) }
    var look by remember { mutableStateOf(CardLook.load(context)) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val dragX = remember { Animatable(0f) }
    val dragY = remember { Animatable(0f) }
    val still = VeritasMotion.scheme.reduceMotion
    val leave = VeritasMotion.spatial<Float>()
    val settle = VeritasMotion.spatialFast<Float>()
    val card = session.current?.let(byId::get)
    val book = documents.firstOrNull { it.id == (card ?: byId[session.deck.first()])?.documentId }

    /** Sends the card off the side it is going to, then shows the next one. */
    fun leaveTo(x: Float = 0f, y: Float = 0f, next: CardSession) {
        speaker.stop()
        scope.launch {
            try {
                if (!still) { if (y != 0f) dragY.animateTo(y, leave) else dragX.animateTo(x, leave) }
                session = next
                dragX.snapTo(0f); dragY.snapTo(0f)
            } finally { moving = false }
        }
    }
    fun rate(recall: String) {
        val rated = card ?: return
        if (moving) return
        moving = true
        val before = session
        val schedules = !practiceOnly && rated.id !in before.scheduled
        fun go() {
            ratedBefore += before to rated.takeIf { schedules }
            leaveTo(if (recall == SpacedRepetitionScheduler.BUCKET_AGAIN) -1800f else 1800f, next = before.rate(rated.id, recall))
        }
        // One rating owns the card until it is saved, so a second tap cannot rate it twice.
        if (!schedules) go() else onRate(rated.id, recall) { saved ->
            if (saved) go() else {
                moving = false
                Toast.makeText(context, R.string.study_flashcard_rating_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    if (confirmDelete && card != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(menuString(R.string.ui_delete_flashcard)) },
        text = { Text(menuString(R.string.ui_are_you_sure_you_want_to_delete_this_card_this_action_cannot_be_u)) },
        confirmButton = {
            Button(onClick = {
                confirmDelete = false
                onDeleteCard(card.id)
                ratedBefore.clear()
                session = session.without(card.id)
            }, colors = dangerButtonColors()) { Text(menuString(R.string.ui_delete)) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(menuString(R.string.ui_cancel)) } }
    )

    if (lookOpen) CardLookSheet(look, { look = it; it.save(context) }) { lookOpen = false }

    PracticePage(
        title = setName, closeLabel = menuString(R.string.ui_exit_card), onClose = onDismiss,
        position = menuString(R.string.l10n_dynamic_092, localizedUiValue((session.index + 1).coerceAtMost(session.round.size)), localizedUiValue(session.round.size)),
        marks = session.round.mapIndexed { i, id ->
            when {
                i == session.index -> PracticeMark.CURRENT
                session.results[id] == null -> PracticeMark.TO_COME
                session.results[id] == SpacedRepetitionScheduler.BUCKET_AGAIN -> PracticeMark.WRONG
                else -> PracticeMark.RIGHT
            }
        },
        actions = {
            if (ratedBefore.isNotEmpty()) IconButton(onClick = {
                if (!moving) ratedBefore.removeAt(ratedBefore.lastIndex).let { (before, saved) ->
                    if (saved != null) onRestoreCard(saved)
                    session = before
                }
            }) { Icon(Icons.AutoMirrored.Filled.Undo, menuString(R.string.ui_undo)) }
            if (card != null) Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, menuString(R.string.ui_more_options_86c0a35)) }
                DropdownMenu(menuOpen, { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(menuString(R.string.practice_look)) }, onClick = { menuOpen = false; lookOpen = true })
                    if (!practiceOnly) DropdownMenuItem(text = { Text(menuString(R.string.ui_delete_this_card), color = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; confirmDelete = true })
                }
            }
        }
    ) {
        if (card == null) {
            DeckEnd(session, byId, book, practiceOnly, onAgain = { ratedBefore.clear(); session = session.again() }, onDismiss)
            return@PracticePage
        }
        val turn by animateFloatAsState(if (flipped) 180f else 0f, leave, label = "flashcardTurn")
        val back = turn > 90f
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = PageMargin)) {
            // The rest of the deck lies under the card: two edges, then one, then none.
            val under = (session.round.size - session.index - 1).coerceIn(0, 2)
            val shape = VeritasPackStyle.cardShape()
            for (depth in under downTo 1) Card(
                Modifier.fillMaxSize().drawWithContent {
                    // Through a glass card the edges of the ones under it would show; they are left out while it lies still.
                    if (dragX.value != 0f || dragY.value != 0f || turn % 180f != 0f) { drawContent(); return@drawWithContent }
                    val top = (10 * under).dp.toPx()
                    val front = Path().apply { addOutline(shape.createOutline(Size(size.width, size.height - top - 8.dp.toPx()), layoutDirection, this@drawWithContent)); translate(Offset(0f, top)) }
                    clipPath(front, ClipOp.Difference) { this@drawWithContent.drawContent() }
                }.padding(top = (10 * (under - depth)).dp, start = (10 * depth).dp, end = (10 * depth).dp, bottom = 24.dp),
                shape = shape) {}
            key(card.id) {
                Card(
                    Modifier.fillMaxSize().padding(top = (10 * under).dp, bottom = 8.dp)
                        // Before the turn: on the back of a turned card left and right are changed over.
                        .pointerInput(session, still) {
                            var x = 0f; var y = 0f
                            detectDragGestures(
                                onDragStart = { x = 0f; y = 0f },
                                onDrag = drag@{ change, by ->
                                    if (moving) return@drag
                                    change.consume(); x += by.x; y += by.y
                                    if (!still) scope.launch { dragX.snapTo(x.coerceIn(-500f, 500f)); dragY.snapTo(y.coerceIn(-500f, 80f)) }
                                },
                                onDragCancel = { if (!moving) scope.launch { dragX.animateTo(0f, settle); dragY.animateTo(0f, settle) } },
                                onDragEnd = {
                                    if (!moving) {
                                        val up = y < -90f && abs(y) > abs(x)
                                        when {
                                            up -> { moving = true; leaveTo(y = -1600f, next = session.at(session.index + 1)) }
                                            x < -90f -> { moving = true; leaveTo(-1800f, next = session.at(session.index + 1)) }
                                            x > 90f && session.index > 0 -> { moving = true; leaveTo(1800f, next = session.at(session.index - 1)) }
                                            else -> scope.launch { dragX.animateTo(0f, settle); dragY.animateTo(0f, settle) }
                                        }
                                    }
                                }
                            )
                        }
                        .graphicsLayer {
                            rotationY = turn; cameraDistance = 14f * density
                            translationX = dragX.value; translationY = dragY.value
                            rotationZ = (dragX.value / 60f).coerceIn(-8f, 8f)
                        }
                        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = menuString(R.string.ui_tap_card_to_flip), role = Role.Button) {
                            if (!moving) flipped = !flipped
                        }.testTag("flashcard"),
                    shape = shape
                ) {
                    Column(Modifier.fillMaxSize().graphicsLayer { if (back) rotationY = 180f }
                        .then(if (look.face == CardFaceStyle.PAPER) Modifier.paperTexture(PaperToneMode.AGED_PAPER, pageEdges = false) else Modifier).padding(horizontal = 24.dp, vertical = 20.dp)) {
                        CardFace(card, back, look)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                PracticeSource(book, card.page, onOpenPage)
                                if (book == null && card.page > 0) Text(menuString(R.string.study_with_page, localizedUiValue(card.page)),
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HearButton(speaker, if (back) card.back else card.front, book)
                        }
                    }
                }
            }
        }
        if (speaker.noVoice) Text(menuString(R.string.practice_no_voice), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = PageMargin))
        if (!flipped) Button(onClick = { if (!moving) flipped = true }, modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin).heightIn(min = 60.dp)) {
            Text(menuString(R.string.ui_show_answer))
        } else Row(Modifier.fillMaxWidth().padding(horizontal = PageMargin), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RATINGS.forEach { (recall, label) ->
                val dated = !practiceOnly && card.id !in session.scheduled
                val words: @Composable () -> Unit = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(menuString(label), maxLines = 1)
                        if (dated) Text(
                            if (recall == SpacedRepetitionScheduler.BUCKET_AGAIN) menuString(R.string.practice_now)
                            else SpacedRepetitionScheduler.daysAfter(card, recall).let { menuPlural(R.plurals.practice_days, it, localizedUiValue(it)) },
                            style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                }
                val size = Modifier.weight(1f).heightIn(min = 60.dp)
                val inset = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                if (recall == SpacedRepetitionScheduler.BUCKET_GOOD) Button({ rate(recall) }, size, contentPadding = inset) { words() }
                else FilledTonalButton({ rate(recall) }, size, contentPadding = inset) { words() }
            }
        }
    }
}

/** The question alone, or the answer with its question kept small above it. */
@Composable
private fun ColumnScope.CardFace(card: FlashcardProgress, back: Boolean, look: CardLook) {
    val scheme = MaterialTheme.colorScheme
    if (back) {
        Text(MathText.beautify(card.front), style = MaterialTheme.typography.bodyLarge.asBookTitle(androidx.compose.ui.text.font.FontWeight.Normal), color = scheme.onSurfaceVariant,
            maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        HorizontalDivider(Modifier.padding(top = 16.dp), color = scheme.outlineVariant)
    }
    val text = MathText.beautify(if (back) card.back else card.front)
    // A long answer is something to read; a short one can stand large.
    val style = (if (text.length > 160) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium)
        .let { it.copy(fontSize = it.fontSize * look.size.scale, lineHeight = it.lineHeight * look.size.scale) }
    val lined = look.face == CardFaceStyle.LINED
    var measured by remember(text, back) { mutableStateOf<TextLayoutResult?>(null) }
    // Ruled lines start at the top, as on an index card; plain cards hold their words in the middle.
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = if (lined) Alignment.TopStart else Alignment.CenterStart) {
        Text(text, Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp)
            .then(if (lined) Modifier.heightIn(min = maxHeight - 32.dp).notesTextPaper(NotesPaperTemplate.RULED, scheme.outlineVariant, measured) else Modifier),
            style = style.asBookTitle(androidx.compose.ui.text.font.FontWeight.Normal), color = scheme.onSurface,
            textAlign = if (look.centred) TextAlign.Center else TextAlign.Start, onTextLayout = { if (lined) measured = it })
    }
}

@Composable
private fun ColumnScope.DeckEnd(session: CardSession, cards: Map<String, FlashcardProgress>, book: SavedDocument?, practiceOnly: Boolean, onAgain: () -> Unit, onDone: () -> Unit) {
    val left = session.toGoOver.mapNotNull(cards::get)
    val known = session.deck.size - left.size
    // The soonest date among the cards rated now; the ratings are worked out again from the cards as they were.
    val next = if (practiceOnly) null else session.results.filterKeys(session.scheduled::contains)
        .mapNotNull { (id, recall) -> cards[id]?.let { SpacedRepetitionScheduler.rateCard(it, recall).nextReviewDueTimestamp } }.minOrNull()
        ?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
    val due = next?.let { day ->
        if (day == LocalDate.now().plusDays(1)) menuString(R.string.practice_due_tomorrow)
        else menuString(R.string.practice_due_on, day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)))
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = PageMargin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PracticeResult(menuString(R.string.practice_remembered, localizedUiValue(known), localizedUiValue(session.deck.size)), due, book, award = left.isEmpty() && session.deck.size > 4)
        if (left.isNotEmpty()) {
            SheetHeading(menuString(R.string.practice_to_go_over))
            left.forEach { card ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(MathText.beautify(card.front), style = MaterialTheme.typography.bodyLarge.asBookTitle(), color = MaterialTheme.colorScheme.onBackground)
                    Text(MathText.beautify(card.back), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = PageMargin), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (left.isNotEmpty()) {
            Button(onAgain, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(menuPlural(R.plurals.practice_go_over_again, left.size, localizedUiValue(left.size))) }
            TextButton(onDone, Modifier.fillMaxWidth()) { Text(menuString(R.string.ui_done)) }
        } else Button(onDone, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(menuString(R.string.ui_done)) }
    }
}

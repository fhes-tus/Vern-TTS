package com.veritas.reader

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ALL_DECKS = "__ALL__"

private data class FlashcardWidgetDeck(val id: String, val title: String, val totalCount: Int, val dueCount: Int)

/** [deck] is null while the reader chooses one. */
private data class CardsNow(
    val decks: List<FlashcardWidgetDeck>, val deck: FlashcardWidgetDeck?, val card: FlashcardProgress?,
    val place: Int, val count: Int, val showAnswer: Boolean
)

private fun cardsNow(context: Context, id: GlanceId): CardsNow {
    val all = DocumentRepository(context).loadAllFlashcards()
    val prefs = flashcardWidgetPreferences(context, id)
    val stored = prefs.getString("selected_deck_id", "").orEmpty()
    // Adopt a legacy deck name only when it identifies exactly one set.
    val selected = if (stored.isBlank() || stored == ALL_DECKS || all.any { it.setId == stored }) stored
        else all.filter { it.setName == stored }.map { it.setId }.distinct().singleOrNull().orEmpty()
    if (selected != stored) prefs.edit().putString("selected_deck_id", selected).putBoolean("show_answer", false).commit()
    fun deck(id: String, title: String, cards: List<FlashcardProgress>) = FlashcardWidgetDeck(id, title, cards.size, cards.count { it.isDue() })
    val sets = all.groupBy { it.setId }.map { (set, cards) -> deck(set, cards.first().setName, cards) }.sortedByDescending { it.dueCount }
    val decks = if (sets.size > 1) listOf(deck(ALL_DECKS, "", all)) + sets else sets
    val cards = all.filter { selected == ALL_DECKS || it.setId == selected }.let { if (prefs.getBoolean("practice_mode", false)) it else it.filter { card -> card.isDue() } }
    val at = if (cards.isEmpty()) 0 else Math.floorMod(prefs.getInt("card_index", 0), cards.size)
    val card = cards.getOrNull(at)
    val chosen = if (selected == ALL_DECKS) deck(ALL_DECKS, "", all) else sets.firstOrNull { it.id == selected }
    return CardsNow(decks, chosen.takeIf { all.isNotEmpty() }, card, at + 1, cards.size,
        prefs.getBoolean("show_answer", false) && prefs.getString("answer_card_id", "") == card?.id)
}

class FlashcardWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FlashcardWidget()
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        removeFlashcardWidgetState(context, appWidgetIds)
        super.onDeleted(context, appWidgetIds)
    }
}

/** Choose a deck, then turn and rate its cards without opening Vern. */
class FlashcardWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) = showWidget(context, { cardsNow(context, id) }) { now, colors ->
        val open = actionStartActivity(widgetActivityIntent(context, MainActivity.ACTION_SHOW_FLASHCARDS))
        val small = widgetSize().height < 156.dp
        WidgetPage(colors, open, padding = if (small) 10.dp else 14.dp) {
            when {
                now.decks.isEmpty() -> Message(widgetString(R.string.l10n_widget_1), widgetString(R.string.l10n_widget_2), colors)
                now.deck == null -> Decks(now.decks, colors)
                small -> SmallCard(now, colors)
                else -> BigCard(now, now.deck, colors)
            }
        }
    }
}

@Composable
private fun FlashcardWidgetDeck.name(): String = if (id == ALL_DECKS) widgetString(R.string.ui_flashcards) else title.ifBlank { widgetString(R.string.ui_flashcards) }

@Composable
private fun Message(title: String, detail: String, colors: WidgetColors) =
    Column(GlanceModifier.fillMaxSize(), Alignment.CenterVertically, Alignment.CenterHorizontally) {
        WidgetText(title, colors.ink, 16.sp, book = true)
        GapTall(4.dp)
        WidgetText(detail, colors.quiet, 12.sp, lines = 2, align = androidx.glance.text.TextAlign.Center)
    }

@Composable
private fun ColumnScope.Decks(decks: List<FlashcardWidgetDeck>, colors: WidgetColors) {
    WidgetText(widgetString(R.string.ui_your_decks), colors.ink, 18.sp, GlanceModifier.padding(horizontal = 4.dp), book = true)
    GapTall(8.dp)
    LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
        items(decks, { it.id.hashCode().toLong() }) { deck ->
            val choose = actionRunCallback<FlashcardSelectDeckCallback>(actionParametersOf(FlashcardSelectDeckCallback.DeckIdKey to deck.id))
            Box(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Row(GlanceModifier.fillMaxWidth().face(colors.tile, 18.dp).clickable(choose).padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) {
                        WidgetText(deck.name(), colors.ink, 14.sp, strong = true)
                        WidgetText(widgetString(R.string.l10n_widget_dynamic_1, widgetValue(deck.totalCount), widgetValue(deck.dueCount)),
                            if (deck.dueCount > 0) colors.accentInk else colors.quiet, 12.sp)
                    }
                    WidgetIcon(R.drawable.ic_m3_chevron_right, null, colors.quiet, 20.dp)
                }
            }
        }
    }
}

@Composable
private fun CardFace(now: CardsNow, colors: WidgetColors, modifier: GlanceModifier, label: Boolean, lines: Int) {
    val card = now.card
    val turn = if (card == null) actionRunCallback<FlashcardPracticeCallback>()
        else actionRunCallback<FlashcardFlipCallback>(actionParametersOf(FlashcardRateCallback.CardIdKey to card.id))
    Column(modifier.face(if (now.showAnswer) colors.soft else colors.tile, 20.dp).clickable(turn).padding(horizontal = 14.dp, vertical = 10.dp),
        Alignment.CenterVertically, Alignment.CenterHorizontally) {
        if (card == null) WidgetText(widgetString(R.string.l10n_widget_7), colors.ink, 14.sp, lines = 3, align = androidx.glance.text.TextAlign.Center)
        else {
            if (label) {
                WidgetText(widgetString(if (now.showAnswer) R.string.ui_answer else R.string.ui_question), colors.accentInk, 11.sp, strong = true)
                GapTall(4.dp)
            }
            val text = if (now.showAnswer) card.back else card.front
            WidgetText(text, colors.ink, if (text.length > 90 || !label) 14.sp else 17.sp, book = true, lines = lines, align = androidx.glance.text.TextAlign.Center)
        }
    }
}

private fun rate(card: FlashcardProgress, rating: String) = actionRunCallback<FlashcardRateCallback>(
    actionParametersOf(FlashcardRateCallback.RatingKey to rating, FlashcardRateCallback.CardIdKey to card.id))

@Composable
private fun SmallCard(now: CardsNow, colors: WidgetColors) = Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
    CardFace(now, colors, GlanceModifier.defaultWeight().fillMaxHeight(), label = false, lines = 4)
    GapWide(8.dp)
    Column(GlanceModifier.fillMaxHeight(), Alignment.CenterVertically) {
        if (now.card != null && now.showAnswer) {
            WidgetKey(colors, R.drawable.ic_widget_again, widgetString(R.string.ui_again), rate(now.card, "again"), size = 40.dp)
            GapTall(6.dp)
            WidgetKey(colors, R.drawable.ic_widget_check, widgetString(R.string.ui_good), rate(now.card, "good"), main = true, size = 40.dp)
        } else {
            WidgetKey(colors, R.drawable.ic_widget_checklist, widgetString(R.string.ui_your_decks), actionRunCallback<FlashcardClearDeckCallback>(), size = 40.dp)
            if (now.count > 1) {
                GapTall(6.dp)
                WidgetKey(colors, R.drawable.ic_m3_chevron_right, widgetString(R.string.ui_next), actionRunCallback<FlashcardNextCallback>(), size = 40.dp)
            }
        }
    }
}

@Composable
private fun ColumnScope.BigCard(now: CardsNow, deck: FlashcardWidgetDeck, colors: WidgetColors) {
    val size = widgetSize()
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        WidgetKey(colors, R.drawable.ic_m3_chevron_left, widgetString(R.string.ui_your_decks), actionRunCallback<FlashcardClearDeckCallback>(), size = 36.dp)
        GapWide(10.dp)
        WidgetText(deck.name(), colors.ink, 15.sp, GlanceModifier.defaultWeight(), book = true)
        if (now.count > 0) { GapWide(8.dp); WidgetText("${widgetValue(now.place)}/${widgetValue(now.count)}", colors.quiet, 12.sp) }
    }
    GapTall(8.dp)
    CardFace(now, colors, GlanceModifier.fillMaxWidth().defaultWeight(), label = size.height >= 200.dp, lines = ((size.height.value - 140f) / 22f).toInt().coerceIn(2, 9))
    if (now.card != null) {
        GapTall(8.dp)
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (now.showAnswer) {
                WidgetButton(colors, widgetString(R.string.ui_again), rate(now.card, "again"), GlanceModifier.defaultWeight(), main = false)
                GapWide(8.dp)
                WidgetButton(colors, widgetString(R.string.ui_good), rate(now.card, "good"), GlanceModifier.defaultWeight())
            } else {
                if (now.count > 1) { WidgetKey(colors, R.drawable.ic_m3_chevron_left, widgetString(R.string.ui_previous), actionRunCallback<FlashcardPrevCallback>(), size = 40.dp); GapWide(8.dp) }
                WidgetButton(colors, widgetString(R.string.ui_show_answer), actionRunCallback<FlashcardFlipCallback>(actionParametersOf(FlashcardRateCallback.CardIdKey to now.card.id)), GlanceModifier.defaultWeight())
                if (now.count > 1) { GapWide(8.dp); WidgetKey(colors, R.drawable.ic_m3_chevron_right, widgetString(R.string.ui_next), actionRunCallback<FlashcardNextCallback>(), size = 40.dp) }
            }
        }
    }
}

/** A running session reads the choice again at once; a finished one is started. */
private suspend fun showCards(context: Context, id: GlanceId) {
    WidgetData.changed()
    FlashcardWidget().update(context, id)
}

class FlashcardSelectDeckCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val deckId = parameters[DeckIdKey] ?: return
        val prefs = flashcardWidgetPreferences(context, glanceId)
        prefs.edit()
            .putString("selected_deck_id", deckId)
            .putInt("card_index", 0)
            .putBoolean("practice_mode", false)
            .putBoolean("show_answer", false)
            .commit()
        showCards(context, glanceId)
    }

    companion object {
        val DeckIdKey = ActionParameters.Key<String>("deck_id")
    }
}

class FlashcardClearDeckCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val prefs = flashcardWidgetPreferences(context, glanceId)
        prefs.edit()
            .putString("selected_deck_id", "")
            .putBoolean("show_answer", false)
            .commit()
        showCards(context, glanceId)
    }
}

class FlashcardPrevCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val prefs = flashcardWidgetPreferences(context, glanceId)
        val count = withContext(Dispatchers.IO) { flashcardWidgetDeck(DocumentRepository(context), prefs).size }
        val currentIdx = prefs.getInt("card_index", 0)
        prefs.edit()
            .putInt("card_index", if (count > 0) Math.floorMod(currentIdx - 1, count) else 0)
            .putBoolean("show_answer", false)
            .commit()
        showCards(context, glanceId)
    }
}

class FlashcardFlipCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val prefs = flashcardWidgetPreferences(context, glanceId)
        val card = withContext(Dispatchers.IO) {
            val deck = flashcardWidgetDeck(DocumentRepository(context), prefs)
            deck.getOrNull(if (deck.isEmpty()) 0 else Math.floorMod(prefs.getInt("card_index", 0), deck.size))
        } ?: return
        if (parameters[FlashcardRateCallback.CardIdKey]?.let { it != card.id } == true) return
        val current = prefs.getBoolean("show_answer", false) && prefs.getString("answer_card_id", "") == card.id
        prefs.edit().putBoolean("show_answer", !current).putString("answer_card_id", card.id).commit()
        showCards(context, glanceId)
    }
}

class FlashcardNextCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val prefs = flashcardWidgetPreferences(context, glanceId)
        val currentIdx = prefs.getInt("card_index", 0)
        prefs.edit()
            .putInt("card_index", currentIdx + 1)
            .putBoolean("show_answer", false)
            .commit()
        showCards(context, glanceId)
    }
}

class FlashcardRateCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val rating = parameters[RatingKey] ?: "good"
        val cardId = parameters[CardIdKey] ?: return
        if (rating !in setOf("again", "good")) return
        val prefs = flashcardWidgetPreferences(context, glanceId)
        withContext(Dispatchers.IO) {
            synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
                if (!prefs.getBoolean("show_answer", false) || prefs.getString("answer_card_id", "") != cardId) return@synchronized
                DocumentRepository(context).mutateStudyFlashcards { cards ->
                    cards.map { if (it.id == cardId) SpacedRepetitionScheduler.rateCard(it, rating) else it }
                }
                // Due review shrinks after a rating. Keep the index so the next card is not skipped.
                val index = prefs.getInt("card_index", 0)
                prefs.edit().putInt("card_index", if (prefs.getBoolean("practice_mode", false)) index + 1 else index)
                    .putBoolean("show_answer", false).putString("answer_card_id", "").commit()
            }
        }
        showCards(context, glanceId)
    }

    companion object {
        val RatingKey = ActionParameters.Key<String>("rating")
        val CardIdKey = ActionParameters.Key<String>("card_id")
    }
}

class FlashcardPracticeCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        flashcardWidgetPreferences(context, glanceId).edit().putBoolean("practice_mode", true).putInt("card_index", 0).putBoolean("show_answer", false).commit()
        showCards(context, glanceId)
    }
}

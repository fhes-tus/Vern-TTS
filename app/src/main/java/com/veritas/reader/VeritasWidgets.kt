package com.veritas.reader

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class VeritasPlayerWidgetProvider : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = VeritasPlayerWidget()
}

internal data class WidgetBook(val state: WidgetReadingState, val cover: Bitmap?)
internal fun widgetBook(context: Context): WidgetBook =
    DocumentRepository(context).widgetReadingState().let { WidgetBook(it, widgetCover(context, it.document)) }

/** Opens the book being read, or the library when there is none. */
internal fun openBook(context: Context, state: WidgetReadingState): Action = actionStartActivity(widgetActivityIntent(context,
    if (state.document == null) MainActivity.ACTION_OPEN_LIBRARY else MainActivity.ACTION_CONTINUE_READING, state.document?.id))

/** What is being read: its cover, how far, and the keys that read it aloud. */
class VeritasPlayerWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) = showWidget(context, { widgetBook(context) }) { book, colors ->
        val size = widgetSize()
        val open = openBook(context, book.state)
        val tall = size.height >= 128.dp && size.width >= 220.dp
        if (tall) WidgetPage(colors, open) {
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                val cover = minOf(size.height.value - 28f, 168f, (size.width.value - 200f) * 1.5f).coerceAtLeast(72f).dp
                WidgetCover(book.cover, book.title(), colors, cover, open)
                GapWide(16.dp)
                Column(GlanceModifier.defaultWeight().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                    WidgetText(book.title(), colors.ink, 17.sp, book = true, lines = if (size.height >= 156.dp) 2 else 1)
                    GapTall(3.dp)
                    WidgetText(book.detail(), colors.quiet, 12.sp)
                    if (book.state.document != null) {
                        GapTall(8.dp)
                        WidgetProgress(colors, book.state.progress, (size.width - cover * .67f - 44.dp).coerceAtLeast(60.dp))
                        GapTall(10.dp)
                        PlayerKeys(context, book.state, colors, all = true)
                    }
                }
            }
        } else WidgetPage(colors, open, padding = 0.dp) {
            Row(GlanceModifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (size.width >= 190.dp) {
                    WidgetCover(book.cover, book.title(), colors, (size.height - 18.dp).coerceIn(40.dp, 72.dp), open)
                    GapWide(12.dp)
                }
                Column(GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    if (size.width < 190.dp) WidgetText(book.title(), colors.ink, 13.sp, book = true, lines = 2)
                    else {
                        WidgetText(book.title(), colors.ink, 15.sp, book = true)
                        WidgetText(book.detail(), colors.quiet, 12.sp)
                    }
                }
                if (book.state.document != null) {
                    GapWide(8.dp)
                    PlayerKeys(context, book.state, colors, all = size.width >= 300.dp)
                }
            }
        }
    }
}

@Composable
internal fun WidgetBook.title(): String = state.document?.title ?: widgetString(R.string.ui_open_library)

@Composable
private fun WidgetBook.detail(): String = when {
    state.document == null -> widgetString(R.string.app_name)
    state.isPreparing -> widgetString(R.string.pb_preparing)
    state.isPlaying || state.index == 0 -> widgetPercent(state.progress)
    else -> "${widgetPercent(state.progress)} · ${widgetString(R.string.l10n_fragment_paused)}"
}

@Composable
private fun PlayerKeys(context: Context, state: WidgetReadingState, colors: WidgetColors, all: Boolean) {
    if (state.document == null || state.document.chunkCount <= 0) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (all) {
            WidgetKey(colors, R.drawable.ic_widget_previous, widgetString(R.string.ui_previous_sentence), playerAction(state, PlaybackActions.ACTION_PREVIOUS))
            GapWide(8.dp)
        }
        PlayKey(state, colors)
        if (all) {
            GapWide(8.dp)
            WidgetKey(colors, R.drawable.ic_widget_next, widgetString(R.string.ui_next_sentence), playerAction(state, PlaybackActions.ACTION_NEXT))
        }
    }
}

@Composable
internal fun PlayKey(state: WidgetReadingState, colors: WidgetColors) {
    val running = state.isPlaying || state.isPreparing
    WidgetKey(colors, when {
        state.isPreparing -> R.drawable.ic_widget_loading
        state.isPlaying -> R.drawable.ic_widget_pause
        else -> R.drawable.ic_widget_play
    }, widgetString(when {
        state.isPreparing -> R.string.l10n_widget_37
        state.isPlaying -> R.string.ui_pause
        else -> R.string.ui_play
    }), playerAction(state, if (running) PlaybackActions.ACTION_PAUSE else PlaybackActions.ACTION_PLAY), main = true, size = 48.dp)
}

private fun playerAction(state: WidgetReadingState, action: String): Action = actionRunCallback<PlayerActionCallback>(
    actionParametersOf(PlayerActionCallback.ActionKey to action, PlayerActionCallback.DocumentKey to state.document!!.id))

class PlayerActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val action = parameters[ActionKey] ?: return
        if (action !in setOf(PlaybackActions.ACTION_PLAY, PlaybackActions.ACTION_PAUSE, PlaybackActions.ACTION_NEXT, PlaybackActions.ACTION_PREVIOUS)) return
        val state = kotlinx.coroutines.withContext(Dispatchers.IO) { DocumentRepository(context).widgetReadingState() }
        val document = state.document ?: return
        if (parameters[DocumentKey] != document.id) { updateVeritasWidgets(context); return }
        // Only Play starts a cold foreground service. Skip cannot retarget an unrelated session.
        if (action != PlaybackActions.ACTION_PLAY && PlaybackStateStore.activeDocumentId != document.id &&
            !PlaybackStateStore.isPreparingFor(document.id)) return
        runCatching { sendPlaybackIntent(context, action, document.id, state.index) }
            .onFailure { android.widget.Toast.makeText(context, com.veritas.reader.AppText.get(context, com.veritas.reader.R.string.toast_open_vern_to_resume), android.widget.Toast.LENGTH_SHORT).show() }
        refreshWidgetsNow(context)
    }

    companion object {
        val ActionKey = ActionParameters.Key<String>("playback_action")
        val DocumentKey = ActionParameters.Key<String>("playback_document")
    }
}

/**
 * Widget refreshes are fire-and-forget and outlive whatever triggered them — a receiver,
 * a service callback, a screen leaving composition. They belong to the process, so they
 * get a named process-lifetime scope rather than GlobalScope.
 */
private val widgetRefreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private val widgetRefreshRequests = kotlinx.coroutines.channels.Channel<Context>(kotlinx.coroutines.channels.Channel.CONFLATED)
private val widgetRefreshWorker = widgetRefreshScope.launch {
    for (appContext in widgetRefreshRequests) {
        // Merge bursts of saves/progress without overlapping six expensive widget renders.
        kotlinx.coroutines.delay(200)
        val latest = widgetRefreshRequests.tryReceive().getOrNull() ?: appContext
        // Widgets with a running session read again from this; updateAll wakes the others.
        WidgetData.changed()
        runCatching { VeritasPlayerWidget().updateAll(latest) }
        runCatching { QuickNoteWidget().updateAll(latest) }
        runCatching { FlashcardWidget().updateAll(latest) }
        runCatching { QuickCaptureWidget().updateAll(latest) }
        runCatching { ReadingProgressWidget().updateAll(latest) }
        runCatching { StudyDashboardWidget().updateAll(latest) }
    }
}

/** After a tap in a widget: what is on screen changes at once, the rest with the next refresh. */
internal fun refreshWidgetsNow(context: Context) {
    WidgetData.changed()
    updateVeritasWidgets(context)
}

fun updateVeritasWidgets(context: Context) {
    widgetRefreshRequests.trySend(context.applicationContext)
}

// Coalesce sentence progress into one refresh a minute: a widget is seldom looked at while reading. Library
// edits still call updateVeritasWidgets immediately.
private val readingWidgetRefreshPending = java.util.concurrent.atomic.AtomicBoolean(false)
fun scheduleReadingWidgetRefresh(context: Context) {
    if (!readingWidgetRefreshPending.compareAndSet(false, true)) return
    val appContext = context.applicationContext
    widgetRefreshScope.launch {
        try {
            kotlinx.coroutines.delay(60_000)
            updateVeritasWidgets(appContext)
        } finally { readingWidgetRefreshPending.set(false) }
    }
}

package com.veritas.reader

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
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

/**
 * What is being read, and the keys that read it aloud: one slim bar that lets the wallpaper through. It keeps its height
 * however tall the widget is made; the owner wants it light, so it must not grow into a card.
 */
class VeritasPlayerWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) = showWidget(context, { widgetBook(context) }) { book, colors ->
        val size = widgetSize()
        val open = openBook(context, book.state)
        val short = size.height < 84.dp
        val all = size.width >= 320.dp
        val largeText = context.resources.configuration.fontScale >= 1.3f
        val covered = size.width >= 210.dp
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Row(GlanceModifier.fillMaxWidth().height(if (short) 64.dp else 80.dp).face(colors.bar, 28.dp).clickable(open)
                .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (covered) {
                    WidgetCover(book.cover, book.title(), colors, if (short) 46.dp else 60.dp, open)
                    GapWide(12.dp)
                }
                Column(GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    WidgetText(book.title(), colors.ink, 14.sp, strong = true)
                    if (!short || !largeText) {
                        GapTall(2.dp)
                        WidgetText(book.detail(), colors.quiet, 11.sp)
                    }
                    if (!short && !largeText && all && book.state.document != null) {
                        GapTall(6.dp)
                        WidgetProgress(colors, book.state.progress, size.width - 24.dp - 52.dp - 8.dp - 144.dp, 3.dp)
                    }
                }
                if (book.state.document != null) {
                    GapWide(8.dp)
                    PlayerKeys(context, book.state, colors, all)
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
            WidgetKey(colors, R.drawable.ic_widget_previous, widgetString(R.string.ui_previous_sentence), playerAction(state, PlaybackActions.ACTION_PREVIOUS), size = 48.dp)
        }
        PlayKey(state, colors)
        if (all) WidgetKey(colors, R.drawable.ic_widget_next, widgetString(R.string.ui_next_sentence), playerAction(state, PlaybackActions.ACTION_NEXT), size = 48.dp)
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

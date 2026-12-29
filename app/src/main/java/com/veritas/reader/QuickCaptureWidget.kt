package com.veritas.reader

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.TextAlign

class QuickCaptureWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickCaptureWidget()
}

/** One tap to a new note, a checklist, a picture note or the open book. */
class QuickCaptureWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) = showWidget(context, { Unit }) { _, colors ->
        val size = widgetSize()
        fun go(action: String): Action = actionStartActivity(widgetActivityIntent(context, action))
        val note = go(MainActivity.ACTION_NEW_NOTE)
        val more = listOf(
            Triple(R.drawable.ic_widget_checklist, R.string.ui_checklist, MainActivity.ACTION_NEW_CHECKLIST_NOTE),
            Triple(R.drawable.ic_widget_image, R.string.ui_image, MainActivity.ACTION_NEW_IMAGE_NOTE),
            Triple(R.drawable.ic_widget_reading, R.string.ui_read, MainActivity.ACTION_ACTIVE_READING))
        if (size.height < 112.dp) WidgetPage(colors, note, padding = 0.dp) {
            Row(GlanceModifier.fillMaxSize().padding(horizontal = 10.dp), Alignment.CenterHorizontally, Alignment.CenterVertically) {
                val bar = size.width >= 300.dp
                // The last keys go first when there is no room.
                val keys = ((size.width.value - 20f - if (bar) 190f else 56f) / 52f).toInt().coerceIn(0, more.size)
                if (bar) NoteBar(colors, note, GlanceModifier.defaultWeight())
                else WidgetKey(colors, R.drawable.ic_widget_notes, widgetString(R.string.ui_new_note), note, main = true)
                more.take(keys).forEach { (icon, label, action) -> GapWide(8.dp); WidgetKey(colors, icon, widgetString(label), go(action)) }
            }
        } else WidgetPage(colors, note) {
            NoteBar(colors, note, GlanceModifier.fillMaxWidth())
            GapTall(10.dp)
            Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                more.take(if (size.width < 180.dp) 2 else 3).forEachIndexed { at, (icon, label, action) ->
                    if (at > 0) GapWide(8.dp)
                    Tile(colors, icon, widgetString(label), go(action), GlanceModifier.defaultWeight())
                }
            }
        }
    }
}

@Composable
private fun NoteBar(colors: WidgetColors, open: Action, modifier: GlanceModifier) =
    Row(modifier.height(44.dp).face(colors.accent, 60.dp).clickable(open).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        WidgetIcon(R.drawable.ic_widget_notes, null, colors.onAccent, 20.dp)
        GapWide(10.dp)
        WidgetText(widgetString(R.string.l10n_widget_16), colors.onAccent, 14.sp, strong = true)
    }

@Composable
private fun Tile(colors: WidgetColors, icon: Int, label: String, open: Action, modifier: GlanceModifier) =
    Column(modifier.fillMaxHeight().face(colors.tile, 18.dp).clickable(open).padding(6.dp), Alignment.CenterVertically, Alignment.CenterHorizontally) {
        WidgetIcon(icon, null, colors.accentInk, 24.dp)
        GapTall(4.dp)
        WidgetText(label, colors.ink, 11.sp, align = TextAlign.Center)
    }

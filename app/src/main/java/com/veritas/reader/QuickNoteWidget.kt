package com.veritas.reader

import android.content.Context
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
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import com.veritas.reader.ui.screens.renderMarkdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class QuickNoteWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickNoteWidget()
}

private data class NoteLine(val id: String, val title: String, val text: String, val pinned: Boolean, val checklist: Boolean, val sound: Boolean, val picture: Boolean)

private val DONE = Regex("""^\s*(?:[-*]\s+)?\[[xX]]""")
private val OPEN = Regex("""^\s*(?:[-*]\s+)?\[ ]\s*""")
private fun noteLines(context: Context): List<NoteLine> = DocumentRepository(context).loadGeneralNotes()
    .sortedWith(compareByDescending<GeneralNote> { it.pinned }.thenByDescending { it.updatedAt }).take(12).map { note ->
        // Of a checklist, what is still to be done.
        val words = note.content.take(600).let { if (note.isChecklist) it.lineSequence().filterNot { line -> DONE.containsMatchIn(line) }.joinToString(", ") { line -> line.replace(OPEN, "").trim() } else it }
        NoteLine(note.id, note.title.trim(), renderMarkdown(words).text.replace(Regex("\\s+"), " ").trim(),
            note.pinned, note.isChecklist, note.allAudioUrls.isNotEmpty(), note.allImageUrls.isNotEmpty())
    }

/** The latest notes, pinned ones first. */
class QuickNoteWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) = showWidget(context, { noteLines(context) }) { notes, colors ->
        val write = actionStartActivity(widgetActivityIntent(context, MainActivity.ACTION_NEW_NOTE))
        val all = actionStartActivity(widgetActivityIntent(context, MainActivity.ACTION_SHOW_NOTES))
        WidgetPage(colors, if (notes.isEmpty()) write else all, padding = 12.dp) {
            Row(GlanceModifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                WidgetText(widgetString(R.string.ui_notes), colors.ink, 18.sp, GlanceModifier.defaultWeight(), book = true)
                WidgetKey(colors, R.drawable.ic_widget_add, widgetString(R.string.ui_new_note), write, main = true, size = 40.dp)
            }
            GapTall(8.dp)
            if (notes.isEmpty()) Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                WidgetText(widgetString(R.string.notes_empty_title), colors.quiet, 14.sp)
            } else LazyColumn(GlanceModifier.fillMaxSize()) {
                items(notes, { it.id.hashCode().toLong() }) { note ->
                    val open = actionStartActivity(widgetActivityIntent(context, MainActivity.ACTION_EDIT_NOTE, noteId = note.id))
                    val pin = actionRunCallback<TogglePinActionCallback>(actionParametersOf(TogglePinActionCallback.NoteIdKey to note.id))
                    Box(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                        Row(GlanceModifier.fillMaxWidth().face(colors.tile, 18.dp).clickable(open).padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (note.checklist) { WidgetIcon(R.drawable.ic_widget_checklist, widgetString(R.string.ui_checklist), colors.accentInk, 18.dp); GapWide(10.dp) }
                            Column(GlanceModifier.defaultWeight()) {
                                WidgetText(note.title.ifBlank { note.text }.ifBlank { widgetString(R.string.ui_untitled_note) }, colors.ink, 14.sp, strong = true)
                                val more = if (note.title.isNotBlank() && note.text.isNotBlank()) note.text else when {
                                    note.text.isNotBlank() -> ""
                                    note.sound -> widgetString(R.string.filter_voice_memos)
                                    note.picture -> widgetString(R.string.ui_image)
                                    else -> ""
                                }
                                if (more.isNotEmpty()) WidgetText(more, colors.quiet, 12.sp)
                            }
                            Box(GlanceModifier.size(40.dp).clickable(pin), contentAlignment = Alignment.Center) {
                                WidgetIcon(if (note.pinned) R.drawable.ic_widget_pin else R.drawable.ic_widget_pin_off,
                                    widgetString(if (note.pinned) R.string.ui_unpin else R.string.ui_pin), if (note.pinned) colors.accentInk else colors.quiet, 18.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

class TogglePinActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val noteId = parameters[NoteIdKey] ?: return
        withContext(Dispatchers.IO) {
            DocumentRepository(context).mutateGeneralNotes { notes -> notes.map { if (it.id == noteId) it.copy(pinned = !it.pinned) else it } }
        }
        refreshWidgetsNow(context)
    }

    companion object {
        val NoteIdKey = ActionParameters.Key<String>("note_id")
    }
}

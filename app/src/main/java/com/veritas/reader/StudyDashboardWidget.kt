package com.veritas.reader

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding

class StudyDashboardWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StudyDashboardWidget()
}

private data class StudyToday(val cards: Int, val due: Int, val recall: Int, val decks: Int, val next: FlashcardProgress?)

private fun studyToday(context: Context): StudyToday {
    val repository = DocumentRepository(context)
    val cards = repository.loadAllFlashcards()
    val due = cards.filter { it.isDue() }
    val known = cards.count { it.recall == "good" || it.recall == "easy" }
    return StudyToday(cards.size, due.size, if (cards.isEmpty()) 0 else known * 100 / cards.size, repository.loadFlashcardSets().size, due.firstOrNull())
}

/** How much there is to review today, and the next card. */
class StudyDashboardWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) = showWidget(context, { studyToday(context) }) { study, colors ->
        val size = widgetSize()
        val open = actionStartActivity(widgetActivityIntent(context, MainActivity.ACTION_SHOW_STUDY_DASHBOARD))
        val tall = size.height >= 150.dp
        WidgetPage(colors, open) {
            Row(GlanceModifier.fillMaxWidth().then(if (tall) GlanceModifier else GlanceModifier.defaultWeight()), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight()) {
                    WidgetText(headline(study), colors.ink, 18.sp, book = true, lines = if (study.due > 0 && tall) 1 else 2)
                    if (study.cards == 0) WidgetText(widgetString(R.string.l10n_widget_2), colors.quiet, 12.sp, lines = 2)
                    else if (!tall) WidgetText("${widgetString(R.string.l10n_widget_30)} ${widgetPercent(study.recall / 100f)}", colors.quiet, 12.sp)
                }
                if (study.due > 0) { GapWide(10.dp); WidgetButton(colors, widgetString(R.string.ui_review), open) }
            }
            if (tall && study.cards > 0) {
                GapTall(10.dp)
                Row(GlanceModifier.fillMaxWidth()) {
                    Fact(widgetPercent(study.recall / 100f), widgetString(R.string.l10n_widget_30), colors, GlanceModifier.defaultWeight())
                    GapWide(8.dp)
                    Fact(widgetValue(study.decks), widgetString(R.string.l10n_widget_31), colors, GlanceModifier.defaultWeight())
                    GapWide(8.dp)
                    Fact(widgetValue(study.cards), widgetString(R.string.ui_table_view_cards), colors, GlanceModifier.defaultWeight())
                }
                if (study.next != null && size.height >= 190.dp) {
                    GapTall(8.dp)
                    Box(GlanceModifier.fillMaxWidth().defaultWeight().face(colors.tile, 18.dp).padding(14.dp), contentAlignment = Alignment.CenterStart) {
                        WidgetText(study.next.front, colors.ink, 15.sp, book = true, lines = if (size.height >= 240.dp) 4 else 2)
                    }
                }
            }
        }
    }
}

@Composable
private fun headline(study: StudyToday): String = when {
    study.cards == 0 -> widgetString(R.string.l10n_widget_1)
    study.due > 0 -> widgetString(R.string.l10n_widget_dynamic_14, widgetValue(study.due))
    else -> widgetString(R.string.l10n_widget_33)
}

@Composable
private fun Fact(value: String, label: String, colors: WidgetColors, modifier: GlanceModifier) =
    Column(modifier.face(colors.tile, 18.dp).padding(horizontal = 12.dp, vertical = 8.dp)) {
        WidgetText(value, colors.ink, 17.sp, strong = true)
        WidgetText(label, colors.quiet, 11.sp)
    }

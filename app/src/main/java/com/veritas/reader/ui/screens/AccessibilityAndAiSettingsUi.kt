package com.veritas.reader.ui.screens

import com.veritas.reader.ui.kit.Card
import com.veritas.reader.VeritasPackStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.platform.testTag
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.ReaderSettings
import com.veritas.reader.ui.VeritasSleekSlider
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernSegments

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AccessibilitySettingsDialog(
    settings: ReaderSettings,
    onDismiss: () -> Unit,
    onThemeChange: (String) -> Unit,
    onToggleContrastTheme: (String, String?) -> Unit = { theme, _ -> onThemeChange(theme) },
    onToggleAdaptiveCover: () -> Unit,
    onToggleSectionNumbers: () -> Unit,
    onGoalMinutesChange: (Int) -> Unit,
    onToggleStreakReminder: () -> Unit,
    onToggleReduceMotion: () -> Unit,
    onToggleReduceTransparency: () -> Unit,
    onToggleBionicReading: () -> Unit = {},
    onToggleShakeToExtend: () -> Unit = {},
    onToggleCollapsibleBars: () -> Unit = {},
    onToggleNavLabels: () -> Unit = {},
    onRestoreDefaults: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var showNotificationAccess by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    fun notificationsBlocked(): Boolean = !androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        showNotificationAccess = settings.streakReminderEnabled && notificationsBlocked()
    }
    if (showNotificationAccess) {
        com.veritas.reader.VernAlertDialog(
            onDismissRequest = { showNotificationAccess = false },
            title = { Text(menuString(R.string.streak_notification_title)) },
            text = { Text(menuString(R.string.streak_notification_description)) },
            confirmButton = {
                TextButton(onClick = {
                    showNotificationAccess = false
                    val intent = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                    runCatching { context.startActivity(intent) }
                }) { Text(menuString(R.string.streak_notification_open)) }
            },
            dismissButton = { TextButton(onClick = { showNotificationAccess = false }) { Text(menuString(R.string.ui_cancel)) } }
        )
    }
    val contrastThemes = mapOf("dark_high_contrast" to R.string.ui_dark, "white_high_contrast" to R.string.ui_light, "amoled" to R.string.settings_amoled)
    FullScreenSettingsScaffold(title = menuString(R.string.ui_accessibility), onBack = onDismiss) {
        // The same words change as the switches below do.
        Card(Modifier.fillMaxWidth().testTag("accessibility-sample"), shape = VeritasPackStyle.compactShape()) {
            val sample = menuString(R.string.ax_sample)
            Text(buildAnnotatedString {
                if (settings.bionicReading) sample.split(' ').forEachIndexed { index, word ->
                    if (index > 0) append(' ')
                    val strong = (word.length + 1) / 2
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(word.take(strong)) }
                    append(word.drop(strong))
                } else append(sample)
            }, Modifier.padding(18.dp), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 28.sp))
        }
        SettingsSection(menuString(R.string.ax_read)) {
            SheetGroup {
                SheetSwitchItem(menuString(R.string.settings_bionic_reading), menuString(R.string.settings_emphasise_the_first_letters_of_each_word), settings.bionicReading) { onToggleBionicReading() }
                SheetSwitchItem(menuString(R.string.settings_section_labels), menuString(R.string.reader_show_labels_detail), settings.showSectionNumbers) { onToggleSectionNumbers() }
                SheetSwitchItem(menuString(R.string.settings_collapsible_reader_bars), menuString(R.string.settings_tap_the_page_to_hide_or_show_reader_controls), settings.collapsibleReaderBars) { onToggleCollapsibleBars() }
            }
        }
        SettingsSection(menuString(R.string.ax_see)) {
            SheetGroup {
                Column(Modifier.fillMaxWidth().sheetRow().padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp)) {
                    Text(menuString(R.string.ui_high_contrast), style = MaterialTheme.typography.bodyLarge)
                    val current = settings.themeId.takeIf { it in contrastThemes }.orEmpty()
                    VernSegments(listOf("") + contrastThemes.keys, current, { id ->
                        if (id.isNotEmpty()) onToggleContrastTheme(id, if (current.isNotEmpty()) settings.previousThemeId else settings.themeId)
                        else if (current.isNotEmpty()) onToggleContrastTheme(settings.previousThemeId?.takeUnless { it in contrastThemes || it.isBlank() }
                            ?: if (current == "white_high_contrast") "light" else "dark", null)
                    }, itemModifier = { Modifier.testTag("contrast-${it.ifEmpty { "off" }}") }) { id ->
                        Text(menuString(contrastThemes[id] ?: R.string.ax_off), maxLines = 1)
                    }
                }
                SheetSwitchItem(menuString(R.string.settings_reduce_motion), menuString(R.string.settings_keep_decorative_animations_still), settings.reduceMotion) { onToggleReduceMotion() }
                SheetSwitchItem(menuString(R.string.settings_reduce_transparency), menuString(R.string.settings_use_solid_panels_for_clearer_text_and_controls), settings.reduceTransparency) { onToggleReduceTransparency() }
            }
        }
        SettingsSection(menuString(R.string.settings_daily_rhythm)) {
            val goalOn = settings.dailyGoalMinutes > 0
            SheetGroup {
                SheetSwitchItem(menuString(R.string.ui_daily_reading_goal), menuString(R.string.settings_a_small_target_to_help_make_reading_a_habit), goalOn) {
                    onGoalMinutesChange(if (goalOn) 0 else 20)
                }
                if (goalOn) {
                    Column(Modifier.fillMaxWidth().sheetRow().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(pluralStringResource(R.plurals.reading_minutes_daily, settings.dailyGoalMinutes, settings.dailyGoalMinutes),
                            style = MaterialTheme.typography.bodyLarge)
                        VeritasSleekSlider(value = settings.dailyGoalMinutes.coerceIn(5, 180).toFloat(),
                            onValueChange = { onGoalMinutesChange(it.toInt().coerceIn(5, 180)) }, valueRange = 5f..180f, steps = 34)
                    }
                    SheetSwitchItem(menuString(R.string.settings_streak_reminder), menuString(R.string.settings_an_evening_nudge_when_your_goal_is_at_risk), settings.streakReminderEnabled) {
                        if (!settings.streakReminderEnabled && notificationsBlocked()) showNotificationAccess = true
                        onToggleStreakReminder()
                    }
                }
                SheetSwitchItem(menuString(R.string.settings_shake_to_extend_timer), menuString(R.string.settings_shake_in_the_final_minute_to_add_ten_minutes), settings.shakeToExtendSleepTimer) { onToggleShakeToExtend() }
            }
        }
        SettingsSection(menuString(R.string.ui_appearance)) {
            SheetGroup {
                SheetSwitchItem(menuString(R.string.settings_adaptive_cover_theme), menuString(R.string.settings_let_your_current_book_colour_the_reading_space), settings.adaptiveCover) { onToggleAdaptiveCover() }
                SheetSwitchItem(menuString(R.string.settings_navigation_labels), menuString(R.string.settings_show_names_beneath_navigation_icons), settings.showNavLabels) { onToggleNavLabels() }
            }
        }
        RestorePageDefaults(onRestoreDefaults)
    }
}

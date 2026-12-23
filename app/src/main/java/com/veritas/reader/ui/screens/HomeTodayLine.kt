package com.veritas.reader.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.ui.kit.LinearProgressIndicator

/**
 * Home's single "today" line: recorded reading minutes against the daily goal, and the reading-day
 * streak. Replaces the rotating statistics card. The minutes open the goal picker; the streak opens
 * Insights. The streak is shown from 2 days, never for a single day.
 */
@Composable
internal fun HomeTodayLine(
    todayMillis: Long,
    goalMinutes: Int,
    currentStreak: Int,
    onEditGoal: () -> Unit,
    onOpenInsights: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val minutes = (todayMillis.coerceAtLeast(0L) / 60_000L).toInt()
    val hasGoal = goalMinutes > 0
    val fraction by animateFloatAsState(
        if (hasGoal) (minutes.toFloat() / goalMinutes).coerceIn(0f, 1f) else 0f,
        animationSpec = com.veritas.reader.ui.VeritasMotion.spatial(),
        label = "homeTodayGoal"
    )
    val minutesValue = localizedUiValue(minutes)
    val minutesText = if (hasGoal) menuString(R.string.home_today_minutes_of_goal, minutesValue, localizedUiValue(goalMinutes))
        else menuString(R.string.home_today_minutes, minutesValue)
    val label = buildAnnotatedString {
        append(minutesText)
        val start = minutesText.indexOf(minutesValue)
        if (start >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = scheme.onSurface), start, start + minutesValue.length)
    }
    Column(modifier.fillMaxWidth().testTag("home-today-line")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TeachButton(VernTip.DAILY_GOAL, modifier = Modifier.weight(1f)) { Row(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
                    .clickable(onClickLabel = menuString(if (hasGoal) R.string.ui_edit_goal else R.string.ui_set_a_goal), onClick = onEditGoal),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (hasGoal) {
                    LinearProgressIndicator(progress = { fraction },
                        modifier = Modifier.width(64.dp).height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = scheme.primary, trackColor = scheme.primary.copy(alpha = .18f))
                } else {
                    Text(menuString(R.string.ui_set_a_goal), style = MaterialTheme.typography.labelLarge,
                        color = com.veritas.reader.blendColors(scheme.primary, scheme.onSurface, .3f), maxLines = 1)
                }
            } }
            if (currentStreak >= 2) {
                Box(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
                        .clickable(onClickLabel = menuString(R.string.ui_insights), onClick = onOpenInsights),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        StreakFlame()
                        Text(menuString(R.string.home_day_streak, localizedUiValue(currentStreak)),
                            style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
    }
}

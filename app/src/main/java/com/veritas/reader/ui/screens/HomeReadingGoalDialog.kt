package com.veritas.reader.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import com.veritas.reader.VernAlertDialog as AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial

@Composable
internal fun HomeReadingGoalDialog(goalMinutes: Int, onGoalMinutesChange: (Int) -> Unit, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_daily_reading_goal)) },
        text = {
            // Five choices are taller than a phone on its side.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_choose_a_target_or_track_your_reading_without_one),
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
                val options = (listOf(0, 15, 30, 45, 60) + listOfNotNull(goalMinutes.takeIf { it > 0 })).distinct().sorted()
                options.forEach { minutes ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable {
                                onGoalMinutesChange(minutes)
                                onDismiss()
                            }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (minutes == 0) com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_no_goal)
                            else androidx.compose.ui.res.pluralStringResource(com.veritas.reader.R.plurals.reading_minutes_daily, minutes, minutes),
                            Modifier.weight(1f),
                            color = if (minutes == goalMinutes) VernMaterial.ink() else scheme.onSurface
                        )
                        if (minutes == goalMinutes) {
                            Icon(
                                Icons.Filled.Check,
                                com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_selected),
                                tint = scheme.primary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_done))
            }
        }
    )
}

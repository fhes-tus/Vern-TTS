package com.veritas.reader.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.VeritasSleepTimerAction
import com.veritas.reader.VeritasSleepTimerFormatter
import com.veritas.reader.VeritasSleepTimerPresets
import com.veritas.reader.VeritasSleepTimerRequest
import com.veritas.reader.VeritasSleepTimerSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.ModalBottomSheet
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.RadioButton
import com.veritas.reader.ui.kit.vernTextFieldColors

/*
 * Sleep timer, in the same filled cards as the Tt sheet:
 *   [ 12:40 left · Pause playback   Cancel timer ]   only while one is running
 *   [ (o) Countdown  |  ( ) End of section ]
 *   [ 5 | 10 | 15 ]
 *   [ 30 | 45 | 1h ]
 *   [ Custom minutes ]
 *   When the timer ends
 *   [ Pause playback (o) ]
 *   [ Stop playback  ( ) ]
 *            Start timer
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(
    activeTimer: VeritasSleepTimerSnapshot?,
    onSetTimer: (VeritasSleepTimerRequest) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    var tickerNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(activeTimer) {
        if (activeTimer != null && (activeTimer.stopAtEndOfSection || activeTimer.isActive())) {
            while (true) {
                delay(1000L)
                tickerNow = System.currentTimeMillis()
            }
        }
    }

    var selectedDurationMillis by remember {
        mutableLongStateOf(activeTimer?.durationMillis?.takeIf { it > 0L } ?: (15L * 60L * 1000L))
    }
    var selectedAction by remember { mutableStateOf(activeTimer?.action ?: VeritasSleepTimerAction.PAUSE) }
    var modeBySection by remember { mutableStateOf(activeTimer?.stopAtEndOfSection ?: false) }
    var customMinutes by remember { mutableStateOf("") }
    val customDuration = customMinutes.toLongOrNull()?.times(60_000)
    val durationValid = customMinutes.isEmpty() || (customDuration != null && customDuration in 60_000L..43_200_000L)
    val runningTimer = activeTimer?.takeIf { it.stopAtEndOfSection || it.isActive(tickerNow) }

    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = scheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp)
                .testTag("sleep-timer-sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(menuString(R.string.ui_sleep_timer), style = MaterialTheme.typography.titleLarge, color = scheme.onSurface)

            if (runningTimer != null) {
                SheetGroup {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(VernCard.color())
                            .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                if (runningTimer.stopAtEndOfSection) {
                                    menuString(R.string.reader_dock_timer_end_of_section)
                                } else {
                                    menuString(
                                        R.string.reader_dock_timer_left,
                                        VeritasSleepTimerFormatter.formatRemaining(androidx.compose.ui.platform.LocalContext.current, runningTimer.remainingMillis(tickerNow))
                                    )
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = scheme.onSurface
                            )
                            Text(
                                localizedCatalogLabel(runningTimer.action.label),
                                color = scheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        FilledTonalButton(onClick = onCancelTimer) {
                            Text(menuString(R.string.ui_cancel_timer))
                        }
                    }
                }
            }

            SheetGroup {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(SheetGroupSeam)) {
                    listOf(false to R.string.ui_countdown, true to R.string.ui_end_of_section).forEach { (bySection, label) ->
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(VernCard.color())
                                .selectable(selected = modeBySection == bySection, role = Role.RadioButton) {
                                    modeBySection = bySection
                                }
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RadioButton(selected = modeBySection == bySection, onClick = null)
                            Text(
                                menuString(label),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Normal,
                                color = scheme.onSurface
                            )
                        }
                    }
                }
            }

            if (!modeBySection) {
                SheetTiles {
                    VeritasSleepTimerPresets.durationsMillis.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SheetSeam)) {
                            row.forEach { duration ->
                                val isSelected = customMinutes.isEmpty() && selectedDurationMillis == duration
                                val label = VeritasSleepTimerFormatter.formatDuration(androidx.compose.ui.platform.LocalContext.current, duration)
                                SheetTile(
                                    modifier = Modifier.weight(1f).semantics { selected = isSelected },
                                    label = label,
                                    onClick = { selectedDurationMillis = duration; customMinutes = "" },
                                    shape = RoundedCornerShape(SheetTileInnerCorner),
                                    selected = isSelected
                                ) {
                                    Text(label, style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = customMinutes,
                    onValueChange = { customMinutes = it.filter(Char::isDigit).take(3) },
                    label = { Text(menuString(R.string.timer_custom_minutes)) },
                    supportingText = { Text(menuString(R.string.timer_custom_range)) },
                    singleLine = true,
                    isError = !durationValid,
                    colors = vernTextFieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    menuString(R.string.timer_finish_action),
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurfaceVariant
                )
                SheetGroup {
                    VeritasSleepTimerAction.entries.forEach { action ->
                        SheetRow(
                            localizedCatalogLabel(action.label),
                            Modifier.fillMaxWidth().semantics { selected = selectedAction == action },
                            onClick = { selectedAction = action }
                        ) {
                            RadioButton(selected = selectedAction == action, onClick = null)
                        }
                    }
                }
            }

            Button(
                onClick = {
                    onSetTimer(
                        VeritasSleepTimerRequest(
                            durationMillis = if (modeBySection) 0L else customDuration ?: selectedDurationMillis,
                            action = selectedAction,
                            stopAtEndOfSection = modeBySection
                        )
                    )
                    scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
                },
                enabled = modeBySection || durationValid,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("sleep-timer-start")
            ) {
                Text(menuString(if (runningTimer != null) R.string.ui_update_timer else R.string.ui_start_timer))
            }
        }
    }
}

package com.veritas.reader

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.dangerTextColors
import com.veritas.reader.ui.screens.localizedUiValue
import com.veritas.reader.ui.screens.menuString
import kotlin.math.roundToInt

data class VoicePreset(
    val name: String,
    val rate: Float,
    val pitch: Float,
    @androidx.annotation.StringRes val summaryRes: Int
)

fun voicePresets(): List<VoicePreset> = listOf(
    VoicePreset("Balanced", 1f, 1f, R.string.voice_studio_preset_balanced),
    VoicePreset("Study focus", .88f, 1f, R.string.voice_studio_preset_study),
    VoicePreset("Quick scan", 1.25f, 1f, R.string.voice_studio_preset_scan),
    VoicePreset("Storyteller", .95f, .95f, R.string.voice_studio_preset_story),
    VoicePreset("Lecture bright", 1.05f, 1.04f, R.string.voice_studio_preset_lecture),
    VoicePreset("Bedtime calm", .80f, .96f, R.string.voice_studio_preset_bedtime)
)

internal fun openOriginalDocument(
    context: Context,
    repository: DocumentRepository,
    document: SavedDocument
) {
    val original = repository.originalFile(document)
    if (original == null) {
        Toast.makeText(
            context,
            com.veritas.reader.AppText.get(context, com.veritas.reader.R.string.toast_no_original),
            Toast.LENGTH_SHORT
        ).show()
        return
    }
    val uri = runCatching {
        com.veritas.reader.SafeFileSharing.uri(context, "${context.packageName}.fileprovider", original)
    }.getOrNull()
    if (uri == null) {
        Toast.makeText(context, com.veritas.reader.AppText.get(context, com.veritas.reader.R.string.toast_original_prepare_failed), Toast.LENGTH_SHORT).show()
        return
    }
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, document.originalMimeType.ifBlank { "application/octet-stream" })
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Open original document"))
    }.onFailure {
        Toast.makeText(context, com.veritas.reader.AppText.get(context, com.veritas.reader.R.string.toast_no_app_for_original), Toast.LENGTH_SHORT)
            .show()
    }
}

internal fun openAllFilesAccessSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        Toast.makeText(
            context,
            com.veritas.reader.AppText.get(context, com.veritas.reader.R.string.toast_all_files_already),
            Toast.LENGTH_SHORT
        ).show()
        return
    }
    val appIntent = Intent(
        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
        "package:${context.packageName}".toUri()
    )
    val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
    runCatching {
        context.startActivity(appIntent)
    }.onFailure {
        runCatching { context.startActivity(fallback) }
            .onFailure {
                Toast.makeText(
                    context,
                    com.veritas.reader.AppText.get(context, com.veritas.reader.R.string.toast_all_files_settings_failed),
                    Toast.LENGTH_LONG
                ).show()
            }
    }
}

@Composable
internal fun FloatingRecordOverlay(
    inProgress: Boolean,
    fileReady: Boolean,
    awaitingDecision: Boolean,
    elapsedSeconds: Long,
    onStopRecording: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit
) {
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var pillSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val elapsed = formatRecordElapsed(elapsedSeconds)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(22.dp),
        contentAlignment = Alignment.BottomEnd
    ) {
        val travelX = (with(density) { maxWidth.toPx() } - pillSize.width).coerceAtLeast(0f)
        val travelY = (with(density) { maxHeight.toPx() } - pillSize.height).coerceAtLeast(0f)
        val minX = if (rtl) 0f else -travelX
        val maxX = if (rtl) travelX else 0f
        LaunchedEffect(minX, maxX, travelY) {
            offsetX = offsetX.coerceIn(minX, maxX)
            offsetY = offsetY.coerceIn(-travelY, 0f)
        }
        Surface(
            modifier = Modifier
                .absoluteOffset { IntOffset(offsetX.coerceIn(minX, maxX).roundToInt(), offsetY.coerceIn(-travelY, 0f).roundToInt()) }
                .onSizeChanged { pillSize = it }
                .testTag("recording-floater")
                .pointerInput(minX, maxX, travelY) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX = (offsetX + dragAmount.x).coerceIn(minX, maxX)
                        offsetY = (offsetY + dragAmount.y).coerceIn(-travelY, 0f)
                    }
                },
            shape = if (awaitingDecision) MaterialTheme.shapes.large else MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp
        ) {
            if (awaitingDecision) {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RecordPillDot(inProgress = inProgress)
                    if (fileReady) {
                        TextButton(onClick = onSave, enabled = !inProgress) { Text(menuString(R.string.ui_save)) }
                        TextButton(onClick = onDiscard, enabled = !inProgress, colors = dangerTextColors()) { Text(menuString(R.string.ui_discard)) }
                    } else {
                        Text(
                            if (inProgress) menuString(R.string.ui_finishing) else menuString(R.string.ui_no_audio_yet),
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(onClick = onDiscard, colors = dangerTextColors()) { Text(menuString(R.string.ui_discard)) }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                        .clickable { onStopRecording() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RecordPillDot(
                        inProgress = inProgress,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        elapsed,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
internal fun RecordPillDot(
    inProgress: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(28.dp)
            .background(
                if (inProgress) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (inProgress) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .background(MaterialTheme.colorScheme.onError, CircleShape)
            )
        } else {
            Text(
                "✓",
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

internal fun formatRecordElapsed(seconds: Long): String {
    val safeSeconds = seconds.coerceAtLeast(0L)
    val minutes = safeSeconds / 60L
    val remainingSeconds = safeSeconds % 60L
    return "%02d:%02d".format(minutes, remainingSeconds)
}

@Composable
internal fun AppHealthDialog(
    documentCount: Int,
    queueCount: Int,
    themePackName: String,
    themeName: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val appVersion = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "2.0.0"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(menuString(R.string.ui_close)) } },
        title = { Text(menuString(R.string.ui_app_health)) },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(menuString(R.string.l10n_dynamic_004, localizedUiValue(appVersion)))
                    Text(menuString(R.string.l10n_dynamic_193, localizedUiValue(documentCount), localizedUiValue(queueCount)))
                    Text(menuString(R.string.l10n_dynamic_005, localizedUiValue(themePackName), localizedUiValue(themeName)))
                }
                ReadinessBlock(
                    title = menuString(R.string.l10n_permissions_review),
                    items = listOf(
                        "Notifications are only used for media playback controls.",
                        "Foreground service is used for reading aloud while the app is outside the screen.",
                        "Books open through Android's file picker. All files access is optional and only used by the file browser.",
                        "Reading works offline. Internet is used for catalogs, downloads, updates and any AI or cloud voice you set up."
                    )
                )
            }
        }
    )
}

@Composable
internal fun ReadinessBlock(title: String, items: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        items.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

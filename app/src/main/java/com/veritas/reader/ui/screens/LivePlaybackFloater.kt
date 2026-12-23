package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.offset

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.*
import com.veritas.reader.ui.kit.FilledIconButton
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.VernBar

@Composable
internal fun LivePlaybackFloater(document: SavedDocument, onOpen: () -> Unit, onPlayPause: () -> Unit,
    collapsed: Boolean = false, expansion: Float = 1f, onToggleCollapsed: () -> Unit = {}, widest: androidx.compose.ui.unit.Dp = 728.dp) {
    val context = LocalContext.current
    val playing = PlaybackStateStore.isPlaying
    val count = PlaybackStateStore.chunkCount
    val index = PlaybackStateStore.currentIndex.coerceIn(0, (count - 1).coerceAtLeast(0))
    val status = PlaybackStateStore.statusMessage
    // Decided by the kind of status, not its words, which are in the reader's language.
    val needsStatus = status.isNotBlank() && PlaybackStateStore.statusKind != PlaybackStatusKind.INFO
    val progress = expansion.coerceIn(0f, 1f)
    val packShape = VeritasPackStyle.cardShape()
    val playerHeight = VeritasPackStyle.libraryPlayerHeight
    val density = androidx.compose.ui.platform.LocalDensity.current
    val isGlassCapable = isDeviceGlassCapable() && LocalVeritasBackdrop.current != null
    val isLiquidGlass = VeritasPackStyle.glassChromeEnabled() && isGlassCapable
    BoxWithConstraints(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        .padding(horizontal = 16.dp, vertical = 4.dp)) {
    val fullWidth = minOf(maxWidth, widest)
    val regularStart = (maxWidth - fullWidth) / 2f
    val compactDock = regularStart >= 52.dp
    val packCorner = packShape.topStart.toPx(androidx.compose.ui.geometry.Size(
        with(density) { fullWidth.toPx() }, with(density) { playerHeight.toPx() }), density) / density.density
    val collapsedSize = if (compactDock) 44.dp else playerHeight
    val surfaceHeight = collapsedSize + (playerHeight - collapsedSize) * progress
    val start = if (compactDock) regularStart * progress else regularStart
    val corner = (collapsedSize.value / 2f + (packCorner.coerceAtMost(collapsedSize.value / 2f) - collapsedSize.value / 2f) * progress).dp
    val playerShape = androidx.compose.foundation.shape.RoundedCornerShape(corner)
    VernBar(playerShape, isLiquidGlass, Modifier.offset(x = start).width(collapsedSize + (fullWidth - collapsedSize) * progress).height(surfaceHeight)
        .veritasPlayerGlassBackdrop(playerShape, isLiquidGlass, outline = false)
        .testTag("live_playback_floater")) {
        Box(Modifier.fillMaxSize().clipToBounds()) {
        if (progress > 0f) Column(Modifier.requiredWidth(fullWidth).align(Alignment.CenterStart)
            .graphicsLayer { alpha = ((progress - .25f) / .75f).coerceIn(0f, 1f) }
            .then(if (collapsed || progress < 1f) Modifier.clearAndSetSemantics {} else Modifier)) {
            Row(Modifier.fillMaxWidth().height(playerHeight - 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onToggleCollapsed, Modifier.width(28.dp).height(40.dp).testTag("floater_collapse"), enabled = !collapsed) {
                    val chevronTint = if (VeritasPackStyle.currentPackId() == "material_you") MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                    Icon(Icons.Default.ChevronLeft, com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_collapse_player), Modifier.size(18.dp), tint = chevronTint)
                }
                // Remembers where the finger went down, so the Listen page can rise from that spot.
                var rowInWindow by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
                var touch by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
                val view = androidx.compose.ui.platform.LocalView.current
                Row(Modifier.weight(1f).testTag("floater_open_book")
                    .onGloballyPositioned { rowInWindow = it.positionInWindow() }
                    .pointerInput(Unit) { awaitEachGesture { touch = awaitFirstDown(requireUnconsumed = false).position } }
                    .clickable(role = Role.Button, onClickLabel = "Open ${document.title}") {
                        val point = rowInWindow + (touch ?: androidx.compose.ui.geometry.Offset.Zero)
                        if (view.width > 0 && view.height > 0) com.veritas.reader.ui.PageOpenOrigin.fraction =
                            androidx.compose.ui.geometry.Offset(point.x / view.width, point.y / view.height)
                        onOpen()
                    }
                    .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DocumentArtwork(document, Modifier.size(38.dp).clearAndSetSemantics {}, compact = true)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(document.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (count > 0 && !needsStatus) com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_214, com.veritas.reader.ui.screens.localizedUiValue(if (playing) com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_fragment_listening) else com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_fragment_paused)), com.veritas.reader.ui.screens.localizedUiValue(index + 1), com.veritas.reader.ui.screens.localizedUiValue(count)) else status,
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton({ if (PlaybackStateStore.activeDocumentId == document.id) sendPlaybackIntent(context, PlaybackActions.ACTION_PREVIOUS) },
                    Modifier.size(36.dp).testTag("floater_previous"), enabled = count > 0 && index > 0) {
                    val isMaterialYou = VeritasPackStyle.currentPackId() == "material_you"
                    val btnBg = if (isMaterialYou) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .65f)
                    val iconTint = if (isMaterialYou) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                    Icon(Icons.Default.SkipPrevious, com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_previous_sentence), Modifier.background(btnBg, CircleShape).padding(6.dp).size(20.dp), tint = iconTint)
                }
                FilledIconButton(onPlayPause, Modifier.size(if (VeritasPackStyle.currentPackId() == "one_ui") 50.dp else 44.dp).testTag("floater_play_pause"), shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) {
                    PlaybackControlIcon(playing, PlaybackStateStore.isPreparingFor(document.id))
                }
                IconButton({ if (PlaybackStateStore.activeDocumentId == document.id) sendPlaybackIntent(context, PlaybackActions.ACTION_NEXT) },
                    Modifier.size(40.dp).testTag("floater_next"), enabled = count > 0 && index < count - 1) {
                    val isMaterialYou = VeritasPackStyle.currentPackId() == "material_you"
                    val btnBg = if (isMaterialYou) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .65f)
                    val iconTint = if (isMaterialYou) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                    Icon(Icons.Default.SkipNext, com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_next_sentence), Modifier.background(btnBg, CircleShape).padding(6.dp).size(20.dp), tint = iconTint)
                }
            }
            if (count > 0) {
                val isMaterialYou = VeritasPackStyle.currentPackId() == "material_you"
                LinearProgressIndicator(
                    progress = { (index + 1f) / count }, active = playing,
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = if (isMaterialYou) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary)
            }
        }
        if (progress < 1f) Box(Modifier.size(collapsedSize).graphicsLayer { alpha = (1f - progress * 2f).coerceIn(0f, 1f) }
            .testTag("floater_expand").clickable(enabled = collapsed, role = Role.Button, onClickLabel = "Expand player", onClick = onToggleCollapsed),
            contentAlignment = Alignment.Center) { PlaybackWave(playing) }
        }
    }
    }
}

@Composable
private fun PlaybackWave(playing: Boolean) {
    val color = if (VeritasPackStyle.currentPackId() == "material_you") MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val animateWave = playing && !com.veritas.reader.ui.VeritasMotion.scheme.reduceMotion
    val target = if (animateWave) PlaybackStateStore.voiceAmplitude else 0f
    val level by animateFloatAsState(target,
        animationSpec = if (com.veritas.reader.ui.VeritasMotion.scheme.reduceMotion) snap()
            else tween(if (target > .1f) 180 else 360, easing = LinearOutSlowInEasing), label = "speechWaveLevel")
    Canvas(Modifier.size(36.dp).clearAndSetSemantics {}) {
        repeat(5) { i ->
            val profile = 1f - kotlin.math.abs(i - 2) * .18f
            val amount = if (animateWave) .14f + .76f * level * profile else .25f + .15f * (2 - kotlin.math.abs(i - 2))
            val x = size.width * (i + 1) / 6f
            drawLine(color, Offset(x, size.height * (1f - amount) / 2), Offset(x, size.height * (1f + amount) / 2),
                strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

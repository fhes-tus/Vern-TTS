package com.veritas.reader.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.veritas.reader.ui.kit.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.veritas.reader.PlaybackControlIcon
import com.veritas.reader.R
import com.veritas.reader.ui.LocalVeritasMotion
import com.veritas.reader.ui.rememberPageOnTop
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.ModalBottomSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The Listen page's look (16 December 2026), matched to the owner's LastWave player: its three seek bars, its five
 * playback-button designs and its artwork backgrounds, with the same sizes, colours, timings and motion. Written for
 * Vern from reading LastWave's source; LastWave is GPL-3.0 and Vern Apache-2.0, so none of its code is copied.
 */

/** True while the Listen page lies on a dark artwork background: its words turn white and its controls become white veils, or glass. */
internal val LocalListenOnArtwork = androidx.compose.runtime.compositionLocalOf { false }

internal enum class ListenSeekbarStyle(@StringRes val label: Int) {
    DEFAULT(R.string.listen_look_seek_plain), WAVY(R.string.listen_look_seek_wavy), WAVEFORM(R.string.listen_look_seek_waveform)
}

internal enum class ListenButtonStyle(@StringRes val label: Int) {
    CLASSIC(R.string.listen_look_buttons_classic), ORBIT(R.string.listen_look_buttons_orbit), MOSAIC(R.string.listen_look_buttons_mosaic),
    FOCUS(R.string.listen_look_buttons_focus), GALLERY(R.string.listen_look_buttons_gallery)
}

internal enum class ListenBackdropStyle(@StringRes val label: Int, val onArtwork: Boolean) {
    THEME(R.string.listen_look_back_theme, false), FLUID(R.string.listen_look_back_fluid, true),
    BLURRED(R.string.listen_look_back_blur, true), MONET(R.string.listen_look_back_monet, false)
}

/** The reader's choices, kept on the phone and shared by every Listen page. */
internal object ListenLook {
    private const val PREFS = "listen_look"
    var seekbar by mutableStateOf(ListenSeekbarStyle.WAVY); private set
    var buttons by mutableStateOf(ListenButtonStyle.CLASSIC); private set
    var backdrop by mutableStateOf(ListenBackdropStyle.THEME); private set
    @Volatile private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        seekbar = ListenSeekbarStyle.entries.firstOrNull { it.name == prefs.getString("seekbar", null) } ?: ListenSeekbarStyle.WAVY
        buttons = ListenButtonStyle.entries.firstOrNull { it.name == prefs.getString("buttons", null) } ?: ListenButtonStyle.CLASSIC
        backdrop = ListenBackdropStyle.entries.firstOrNull { it.name == prefs.getString("backdrop", null) } ?: ListenBackdropStyle.THEME
    }

    private fun save(context: Context, key: String, value: String) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, value).apply()

    fun choose(context: Context, style: ListenSeekbarStyle) { seekbar = style; save(context, "seekbar", style.name) }
    fun choose(context: Context, style: ListenButtonStyle) { buttons = style; save(context, "buttons", style.name) }
    fun choose(context: Context, style: ListenBackdropStyle) { backdrop = style; save(context, "backdrop", style.name) }
}

@Composable
internal fun rememberListenLook(): ListenLook {
    val context = LocalContext.current
    remember { ListenLook.load(context) }
    return ListenLook
}

/** The three choices with live samples; opened from Settings and from the Listen page's menu. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ListenLookSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val look = rememberListenLook()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(menuString(R.string.listen_look_title), style = MaterialTheme.typography.titleLarge)
            var sample by remember { mutableFloatStateOf(14f) }
            var playing by remember { mutableStateOf(true) }
            ListenSeekbar(look.seekbar, sample, { sample = it }, 0f..40f, enabled = true, playing = playing,
                height = 44.dp, modifier = Modifier.testTag("listen-look-sample"))
            LookChoices(R.string.listen_look_seekbar, ListenSeekbarStyle.entries, look.seekbar, { it.label }) { look.choose(context, it) }
            ListenTransport(look.buttons, playing, preparing = false, compact = false, playLabel = menuString(if (playing) R.string.ui_pause else R.string.ui_play),
                playDescription = menuString(if (playing) R.string.ui_pause else R.string.ui_play),
                previousDescription = menuString(R.string.ui_previous_sentence), nextDescription = menuString(R.string.ui_next_sentence),
                onPrevious = {}, onPlayPause = { playing = !playing }, onNext = {})
            LookChoices(R.string.listen_look_buttons, ListenButtonStyle.entries, look.buttons, { it.label }) { look.choose(context, it) }
            LookChoices(R.string.listen_look_background, ListenBackdropStyle.entries, look.backdrop, { it.label }) { look.choose(context, it) }
        }
    }
}

@Composable
private fun <T> LookChoices(@StringRes title: Int, options: List<T>, chosen: T, label: (T) -> Int, onChoose: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(menuString(title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                FilterChip(selected = option == chosen, onClick = { onChoose(option) }, label = { Text(menuString(label(option))) })
            }
        }
    }
}

// ---------------------------------------------------------------- colour helpers

/** Moves a colour's brightness by [lightness] and scales its saturation, keeping some colour in coloured inputs. */
internal fun Color.tonal(lightness: Float, saturation: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((red * 255).roundToInt(), (green * 255).roundToInt(), (blue * 255).roundToInt(), hsv)
    val coloured = hsv[1] > .05f
    hsv[1] = (hsv[1] * saturation).coerceIn(if (coloured) .15f else 0f, 1f)
    hsv[2] = (hsv[2] + lightness).coerceIn(.25f, 1f)
    return Color(android.graphics.Color.HSVToColor(hsv)).copy(alpha = alpha)
}

/** On a dark backdrop a dark accent disappears; lift it until it reads. */
internal fun Color.luminousOnDark(minimum: Float): Color {
    var c = this
    var guard = 0
    while ((c).luminance() < minimum && guard++ < 12) c = c.tonal(.06f, 1f)
    return c
}


// ---------------------------------------------------------------- seek bars

/** The seek bar in the chosen style. The caller gives it its reading-position semantics. */
@Composable
internal fun ListenSeekbar(
    style: ListenSeekbarStyle, value: Float, onValueChange: (Float) -> Unit, valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean, playing: Boolean, height: Dp, modifier: Modifier = Modifier, onValueChangeFinished: (() -> Unit)? = null,
    onArtwork: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val dark = onArtwork || (scheme.background).luminance() < .5f
    val foreground = if (onArtwork) Color.White else scheme.onSurface
    val primary = if (dark) scheme.primary.luminousOnDark(.38f) else scheme.primary
    val secondary = if (dark) scheme.secondary.luminousOnDark(.32f) else scheme.secondary
    val tertiary = if (dark) scheme.tertiary.luminousOnDark(.28f) else scheme.tertiary
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(.0001f)
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val fraction = if (dragging) dragFraction else ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val view = LocalView.current
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    var lastStep by remember { mutableIntStateOf(Int.MIN_VALUE) }
    fun seek(f: Float) {
        dragFraction = f.coerceIn(0f, 1f)
        val step = (valueRange.start + dragFraction * span).roundToInt()
        // A tick for each sentence passed, as LastWave ticks every 2 % of a song.
        if (step != lastStep) { if (lastStep != Int.MIN_VALUE) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); lastStep = step }
        change(step.toFloat().coerceIn(valueRange.start, valueRange.endInclusive))
    }
    val gestures = Modifier
        .pointerInput(enabled, valueRange) {
            if (!enabled) return@pointerInput
            detectTapGestures { seek(it.x / size.width.coerceAtLeast(1)); finished?.invoke(); lastStep = Int.MIN_VALUE }
        }
        .pointerInput(enabled, valueRange) {
            if (!enabled) return@pointerInput
            detectHorizontalDragGestures(
                onDragStart = { dragging = true; view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); seek(it.x / size.width.coerceAtLeast(1)) },
                onDragEnd = { dragging = false; lastStep = Int.MIN_VALUE; view.performHapticFeedback(HapticFeedbackConstants.CONFIRM); finished?.invoke() },
                onDragCancel = { dragging = false; lastStep = Int.MIN_VALUE; finished?.invoke() }
            ) { input, _ -> seek(input.position.x / size.width.coerceAtLeast(1)); input.consume() }
        }
    val box = modifier.fillMaxWidth().height(height).then(gestures)
    when (style) {
        ListenSeekbarStyle.DEFAULT -> ThickSeekTrack(fraction, enabled, primary, tertiary, foreground, box)
        ListenSeekbarStyle.WAVY -> RollingWaveTrack(fraction, playing && enabled, dragging, primary, secondary, tertiary, foreground, box)
        ListenSeekbarStyle.WAVEFORM -> FluidWaveformTrack(fraction, playing && enabled, dragging, primary, secondary, tertiary, foreground, box)
    }
}

/** A thick 14 dp track in an accent gradient, split by an upright 5 × 38 dp handle, with a dot marking the end. */
@Composable
private fun ThickSeekTrack(fraction: Float, enabled: Boolean, primary: Color, tertiary: Color, foreground: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val mid = size.height / 2f
        val track = 14.dp.toPx()
        val round = CornerRadius(track / 2, track / 2)
        val handleW = 5.dp.toPx()
        val handleH = minOf(38.dp.toPx(), size.height - 2.dp.toPx())
        val gap = 9.dp.toPx()
        val handleX = if (w > handleW) (fraction * w).coerceIn(handleW / 2, w - handleW / 2) else w / 2
        val playedEnd = (handleX - gap).coerceIn(0f, w)
        val restStart = (handleX + gap).coerceIn(0f, w)
        val handleColor = if (enabled) primary else foreground.copy(alpha = .34f)
        if (playedEnd > 0f) drawRoundRect(
            Brush.horizontalGradient(listOf(primary.copy(alpha = if (enabled) 1f else .42f), tertiary.copy(alpha = if (enabled) .95f else .36f)), 0f, playedEnd),
            Offset(0f, mid - track / 2), Size(playedEnd, track), round)
        if (restStart < w) drawRoundRect(foreground.copy(alpha = if (enabled) .24f else .14f), Offset(restStart, mid - track / 2), Size(w - restStart, track), round)
        val endX = w - track / 2
        if (restStart < endX) drawCircle(handleColor.copy(alpha = .9f), 2.dp.toPx(), Offset(endX, mid))
        val shadow = 2.dp.toPx()
        drawRoundRect(Color.Black.copy(alpha = .35f), Offset(handleX - (handleW + shadow) / 2, mid - (handleH + shadow) / 2),
            Size(handleW + shadow, handleH + shadow), CornerRadius((handleW + shadow) / 2, (handleW + shadow) / 2))
        drawRoundRect(handleColor, Offset(handleX - handleW / 2, mid - handleH / 2), Size(handleW, handleH), CornerRadius(handleW / 2, handleW / 2))
    }
}

/** Seconds since the motion started, stepped at about 20 frames a second; 0 while still or covered, so each start glides from rest. */
@Composable
private fun rememberMotionClock(running: Boolean, wrapSeconds: Float): Float {
    var seconds by remember { mutableFloatStateOf(0f) }
    val moving = running && rememberPageOnTop()
    LaunchedEffect(moving) {
        if (!moving) { seconds = 0f; return@LaunchedEffect }
        var start = -1L
        while (true) {
            withFrameNanos { now -> if (start < 0) start = now; seconds = ((now - start) / 1_000_000_000.0 % wrapSeconds).toFloat() }
            delay(45)
        }
    }
    return seconds
}

private fun smoother(t: Float): Float { val c = t.coerceIn(0f, 1f); return c * c * c * (c * (c * 6f - 15f) + 10f) }
private fun cyclePhase(seconds: Float, period: Float): Float { val c = seconds / period; return (c - floor(c)) * (2 * PI).toFloat() }

/** Three rolling gradient waves over the played part of a thin track; they flatten while you drag. */
@Composable
private fun RollingWaveTrack(fraction: Float, playing: Boolean, dragging: Boolean, primary: Color, secondary: Color, tertiary: Color,
    foreground: Color, modifier: Modifier) {
    val reduce = LocalVeritasMotion.current.reduceMotion
    // 93.6 s holds a whole number of the 2.4, 1.8 and 1.3 s periods, so the clock wraps without a jump.
    val seconds = rememberMotionClock(playing && !dragging && !reduce, 93.6f)
    val a1 by animateFloatAsState(if (dragging) 1.2f else 13f, tween(180), label = "wave1")
    val a2 by animateFloatAsState(if (dragging) 1.2f else 10f, tween(180), label = "wave2")
    val a3 by animateFloatAsState(if (dragging) 1.2f else 7.5f, tween(180), label = "wave3")
    val back = remember(tertiary) { listOf(tertiary.tonal(.18f, .85f).copy(alpha = .44f), tertiary.tonal(-.06f, 1.15f).copy(alpha = .34f)) }
    val middle = remember(secondary) { listOf(secondary.tonal(-.08f, 1.15f).copy(alpha = .74f), secondary.tonal(.18f, .85f).copy(alpha = .64f)) }
    val base = remember(primary) { listOf(primary.tonal(.20f, .90f), primary.tonal(-.05f, 1.15f)) }
    val front = remember(base) { listOf(base[0].copy(alpha = .98f), base[1].copy(alpha = .92f)) }
    val knob = remember(primary) { primary.tonal(.06f, 1.05f) }
    val p1 = remember { Path() }; val p2 = remember { Path() }; val p3 = remember { Path() }
    Canvas(modifier) {
        val w = size.width
        val lineY = size.height / 2f + 7.dp.toPx()
        val x = (fraction * w).coerceIn(0f, w)
        val track = 4.5.dp.toPx()
        val top = lineY - track / 2
        drawLine(foreground.copy(alpha = .24f), Offset(0f, lineY), Offset(w, lineY), track, StrokeCap.Round)
        if (x > 0f) {
            val ramp = minOf(44.dp.toPx(), x * .48f)
            val step = 1.5.dp.toPx()
            fun contour(path: Path, wavelength: Dp, amplitude: Float, phase: Float) {
                val k = (2 * PI / wavelength.toPx()).toFloat()
                val amp = amplitude.dp.toPx()
                path.reset(); path.moveTo(0f, top)
                var at = 0f
                while (at < x) {
                    val fade = if (ramp > 0f) smoother(at / ramp) * smoother((x - at) / ramp) else 1f
                    path.lineTo(at, top - (.5f + .5f * sin(at * k - phase)) * amp * fade)
                    at += step
                }
                path.lineTo(x, top)
            }
            contour(p1, 160.dp, a1, cyclePhase(seconds, 2.4f) + 2.2f)
            contour(p2, 125.dp, a2, cyclePhase(seconds, 1.8f) + 1.2f)
            contour(p3, 95.dp, a3, cyclePhase(seconds, 1.3f))
            val wide = x.coerceAtLeast(1f)
            clipRect(left = -track / 2, right = x + track / 2) {
                drawPath(p1, Brush.horizontalGradient(back, 0f, wide), style = Stroke(1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(p2, Brush.horizontalGradient(middle, 0f, wide), style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(p3, Brush.horizontalGradient(front, 0f, wide), style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawLine(Brush.horizontalGradient(base, 0f, wide), Offset(0f, lineY), Offset(x, lineY), track, StrokeCap.Round)
            }
        }
        val r = 7.5.dp.toPx()
        drawCircle(knob.copy(alpha = .35f), r + 3.5.dp.toPx(), Offset(x, lineY))
        drawCircle(knob, r, Offset(x, lineY))
        drawCircle(foreground.copy(alpha = .55f), r, Offset(x, lineY), style = Stroke(1.2.dp.toPx()))
    }
}

/** Four filled, breathing waves rising out of a 9 dp track over the played part; they sink when paused or dragged. */
@Composable
private fun FluidWaveformTrack(fraction: Float, playing: Boolean, dragging: Boolean, primary: Color, secondary: Color, tertiary: Color,
    foreground: Color, modifier: Modifier) {
    val reduce = LocalVeritasMotion.current.reduceMotion
    val seconds = rememberMotionClock(playing && !dragging && !reduce, 30f)
    val phase = seconds / 30f * (2 * PI).toFloat()
    val rise by animateFloatAsState(if (playing && !dragging) 1f else 0f, tween(350, easing = LinearEasing), label = "waveRise")
    val active = remember(primary) { listOf(primary.tonal(.20f, .90f).copy(alpha = .98f), primary.tonal(-.05f, 1.15f).copy(alpha = .92f)) }
    val shadow = remember(primary) { listOf(primary.tonal(-.10f, 1.08f).copy(alpha = .82f), primary.tonal(.06f, .95f).copy(alpha = .74f)) }
    val accent = remember(secondary) { listOf(secondary.tonal(.14f, .95f).copy(alpha = .84f), secondary.tonal(.04f, 1.05f).copy(alpha = .74f)) }
    val light = remember(tertiary) { listOf(lerp(Color.White, tertiary, .12f).copy(alpha = .78f), lerp(Color.White, tertiary, .20f).copy(alpha = .66f)) }
    val knob = remember(primary) { primary.tonal(.06f, 1.05f) }
    val mask = remember { Path() }; val above = remember { Path() }; val pill = remember { Path() }
    val waves = remember { List(4) { Path() } }
    Canvas(modifier) {
        val w = size.width
        val mid = size.height / 2f
        val x = (fraction * w).coerceIn(0f, w)
        val baseH = 9.dp.toPx()
        val round = CornerRadius(baseH / 2, baseH / 2)
        val top = mid - baseH / 2
        val ring = 10.dp.toPx()
        val start = w * .04f
        val end = (x - ring * .75f).coerceAtLeast(start)
        val spanW = end - start
        // Low progress stays flat; the waves grow to full height over the first 28 % of the track.
        val gain = smoother(((spanW - baseH * .5f) / (w * .28f)).coerceIn(0f, 1f))
        val amp = minOf(17.dp.toPx(), top.coerceAtLeast(0f)) * rise * gain
        drawRoundRect(foreground.copy(alpha = .22f), Offset(0f, top), Size(w, baseH), round)
        if (x > 0f) {
            above.reset(); above.addRect(Rect(0f, -1000f, w, top))
            pill.reset(); pill.addRoundRect(RoundRect(0f, top, w, top + baseH, round))
            mask.reset(); mask.op(above, pill, PathOperation.Union)
            val wide = x.coerceAtLeast(1f)
            val main = Brush.horizontalGradient(active, 0f, wide)
            val showWaves = amp > .1f && spanW > 2f
            if (showWaves) {
                val leftRamp = minOf(w * .16f, spanW * .48f)
                val rightRamp = minOf(w * .18f, spanW * .50f)
                // Wave layers: relative height, wavelength as a share of the width, travel speed, offset and breathing.
                val layers = listOf(
                    floatArrayOf(.78f, .31f, 23f, 1.8f, 5f), floatArrayOf(1f, .35f, 25f, .1f, 7f),
                    floatArrayOf(.70f, .28f, 27f, 3.1f, 8f), floatArrayOf(.68f, .25f, 26f, 4.7f, 9f))
                layers.forEachIndexed { i, l ->
                    val path = waves[i]
                    path.reset(); path.moveTo(start, top)
                    val k = (2 * PI / (w * l[1])).toFloat()
                    val travel = phase * l[2] + l[3]
                    val height = amp * l[0] * (.90f + .10f * sin(phase * l[4] + l[3]))
                    val step = minOf(1.5.dp.toPx(), leftRamp / 8f, rightRamp / 8f).coerceAtLeast(1f)
                    var at = start
                    while (at < end) {
                        val edge = smoother((at - start) / leftRamp) * smoother((end - at) / rightRamp)
                        path.lineTo(at, top - height * (.02f + .98f * (.5f + .5f * cos(k * at - travel))) * edge)
                        at += step
                    }
                    path.lineTo(end, top); path.close()
                }
            }
            clipPath(mask) {
                clipRect(left = 0f, right = x) {
                    drawRect(main, Offset(0f, top), Size(x, baseH))
                    if (showWaves) {
                        drawPath(waves[0], Brush.horizontalGradient(shadow, 0f, wide))
                        drawPath(waves[1], main)
                        drawPath(waves[2], Brush.horizontalGradient(accent, 0f, wide))
                        drawPath(waves[3], Brush.horizontalGradient(light, 0f, wide))
                    }
                }
            }
        }
        val core = 6.5.dp.toPx()
        drawCircle(knob.copy(alpha = .35f), ring + 3.dp.toPx(), Offset(x, mid))
        drawCircle(Color.White.copy(alpha = .95f), ring, Offset(x, mid))
        drawCircle(knob, core, Offset(x, mid))
        drawCircle(Color.White.copy(alpha = .5f), core, Offset(x, mid), style = Stroke(1.dp.toPx()))
    }
}

// ---------------------------------------------------------------- playback buttons

/**
 * Previous, play and next in the chosen design. Classic: round skips and a wide play pill whose corners tighten
 * while playing. Orbit: all round with a bold centre. Mosaic: opposite corners rounded. Focus: compact tonal pills.
 * Gallery: soft squares. Every button squeezes when pressed, play pulses when tapped and the skip arrows nudge.
 */
@Composable
internal fun ListenTransport(
    style: ListenButtonStyle, playing: Boolean, preparing: Boolean, compact: Boolean, playLabel: String, playDescription: String,
    previousDescription: String, nextDescription: String, onPrevious: () -> Unit, onPlayPause: () -> Unit, onNext: () -> Unit,
    modifier: Modifier = Modifier, onArtwork: Boolean = false, glassOn: Boolean = false, glass: @Composable (Shape) -> Modifier = { Modifier }
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val veil = if (onArtwork) Color.White.copy(alpha = .14f) else com.veritas.reader.ui.screens.VernCard.color(scheme.background)
    val veilInk = if (onArtwork) Color.White else scheme.onSurface
    val playFill = if (onArtwork) Color.White.copy(alpha = .14f) else scheme.primary
    // On glass the pill is clear, so its icon takes the accent, as LastWave's glass play button does.
    val playInk = if (onArtwork) Color.White else if (glassOn) scheme.primary else scheme.onPrimary
    val sideShape: Shape = when (style) {
        ListenButtonStyle.CLASSIC, ListenButtonStyle.ORBIT -> CircleShape
        ListenButtonStyle.MOSAIC -> RoundedCornerShape(topStart = 32.dp, topEnd = 8.dp, bottomEnd = 32.dp, bottomStart = 8.dp)
        ListenButtonStyle.FOCUS -> RoundedCornerShape(50)
        ListenButtonStyle.GALLERY -> RoundedCornerShape(24.dp)
    }
    val corner by animateDpAsState(
        when { style == ListenButtonStyle.ORBIT -> 50.dp; playing -> 18.dp; style == ListenButtonStyle.CLASSIC -> 30.dp; else -> 32.dp },
        spring(dampingRatio = .8f, stiffness = 380f), label = "playCorner")
    val playShape: Shape = when (style) {
        ListenButtonStyle.ORBIT -> CircleShape
        ListenButtonStyle.MOSAIC -> RoundedCornerShape(topStart = corner, topEnd = 10.dp, bottomEnd = corner, bottomStart = 10.dp)
        else -> RoundedCornerShape(corner)
    }
    val pulse = remember { Animatable(1f) }
    val prevNudge = remember { Animatable(0f) }
    val nextNudge = remember { Animatable(0f) }
    val sideSize = when { style == ListenButtonStyle.CLASSIC -> if (compact) 52.dp else 58.dp; else -> if (compact) 48.dp else 52.dp }
    val gap = 16.dp
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val classicWidth = (maxWidth - sideSize * 2 - gap * 2).coerceIn(112.dp, 188.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            TransportButton(sideShape, veil, veilInk, .85f, Modifier.size(sideSize), glassOn, glass, previousDescription, {
                scope.launch { prevNudge.snapTo(-10f); prevNudge.animateTo(0f, spring(stiffness = Spring.StiffnessMedium)) }
                onPrevious()
            }) { Icon(Icons.Default.SkipPrevious, null, Modifier.size(if (style == ListenButtonStyle.CLASSIC) 31.dp else 28.dp).graphicsLayer { translationX = prevNudge.value }) }
            val playModifier = when (style) {
                ListenButtonStyle.CLASSIC -> Modifier.width(classicWidth).height(if (compact) 56.dp else 60.dp)
                ListenButtonStyle.ORBIT -> Modifier.size(if (compact) 68.dp else 76.dp)
                ListenButtonStyle.FOCUS -> Modifier.widthIn(min = 64.dp).width(112.dp).height(if (compact) 58.dp else 64.dp)
                else -> Modifier.width(if (compact) 132.dp else 160.dp).height(if (compact) 64.dp else 72.dp)
            }
            TransportButton(playShape, playFill, playInk, .88f, playModifier.graphicsLayer { scaleX = pulse.value; scaleY = pulse.value }, glassOn, glass,
                playDescription, {
                    scope.launch { pulse.snapTo(1.07f); pulse.animateTo(1f, spring(dampingRatio = .5f, stiffness = 420f)) }
                    onPlayPause()
                }, bouncy = true) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    PlaybackControlIcon(playing, preparing, tint = playInk, size = if (style == ListenButtonStyle.CLASSIC) 30.dp else 36.dp)
                    if (style == ListenButtonStyle.CLASSIC) {
                        Spacer(Modifier.width(8.dp))
                        Text(playLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = playInk, maxLines = 1)
                    }
                }
            }
            TransportButton(sideShape, veil, veilInk, .85f, Modifier.size(sideSize), glassOn, glass, nextDescription, {
                scope.launch { nextNudge.snapTo(10f); nextNudge.animateTo(0f, spring(stiffness = Spring.StiffnessMedium)) }
                onNext()
            }) { Icon(Icons.Default.SkipNext, null, Modifier.size(if (style == ListenButtonStyle.CLASSIC) 31.dp else 28.dp).graphicsLayer { translationX = nextNudge.value }) }
        }
    }
}

@Composable
private fun TransportButton(shape: Shape, fill: Color, ink: Color, pressedScale: Float, modifier: Modifier, glassOn: Boolean, glass: @Composable (Shape) -> Modifier,
    description: String, onClick: () -> Unit, bouncy: Boolean = false, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val view = LocalView.current
    val scale by animateFloatAsState(if (pressed) pressedScale else 1f,
        if (bouncy) spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow) else spring(dampingRatio = .8f, stiffness = 380f), label = "press")
    val glassLayer = glass(shape)
    Surface(onClick = { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onClick() },
        modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale }.then(glassLayer).semantics { contentDescription = description },
        shape = shape, color = if (glassOn) Color.Transparent else fill, contentColor = ink, interactionSource = interaction) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    }
}

// ---------------------------------------------------------------- backgrounds

/** The cover of the book in view, from the artwork's cache: a 256 px copy for the moving background and its colours. */
internal class ListenCover(val texture: ImageBitmap, val soft: ImageBitmap, val colours: List<Color>)

@Composable
internal fun rememberListenCover(cacheKey: String, wanted: Boolean): ListenCover? {
    val cover by produceState<ListenCover?>(null, cacheKey, wanted) {
        if (!wanted) { value = null; return@produceState }
        // The artwork loads the cover; wait for it rather than decode it twice.
        repeat(40) {
            AudioCoverCache.get(cacheKey)?.let { (bitmap, palette) ->
                value = withContext(Dispatchers.Default) {
                    val longest = maxOf(bitmap.width, bitmap.height).coerceAtLeast(1)
                    val scale = 256f / longest
                    val texture = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).roundToInt().coerceAtLeast(1), (bitmap.height * scale).roundToInt().coerceAtLeast(1), true)
                    val small = softCover(Bitmap.createScaledBitmap(bitmap, 48, (48f * bitmap.height / bitmap.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1), true), 6)
                    ListenCover(texture.asImageBitmap(), small.asImageBitmap(), coverColours(palette))
                }
                return@produceState
            }
            delay(250)
        }
    }
    return cover
}

private fun coverColours(palette: androidx.palette.graphics.Palette?): List<Color> =
    listOfNotNull(palette?.vibrantSwatch, palette?.darkVibrantSwatch, palette?.mutedSwatch, palette?.dominantSwatch, palette?.darkMutedSwatch)
        .map { Color(it.rgb) }.distinct()

/** The Listen background standing still, [aspect] wide for its height: the silk, or the cover itself out of focus. For pictures made of lines. */
internal fun listenPicture(cover: Bitmap, style: ListenBackdropStyle, seed: Int, aspect: Float): Bitmap {
    val w = if (aspect < 1f) (320 * aspect).roundToInt() else 320
    val h = (w / aspect).roundToInt()
    val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val size = Size(w.toFloat(), h.toFloat())
    val image = softCover(Bitmap.createScaledBitmap(cover, 48, (48f * cover.height / cover.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1), true), 6).asImageBitmap()
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr,
        androidx.compose.ui.graphics.Canvas(picture.asImageBitmap()), size) {
        if (style == ListenBackdropStyle.BLURRED) {
            val side = maxOf(w, h)
            drawImage(image, IntOffset.Zero, IntSize(image.width, image.height), IntOffset((w - side) / 2, (h - side) / 2), IntSize(side, side), colorFilter = artworkGrade)
        } else {
            drawSilk(silkTones(coverColours(androidx.palette.graphics.Palette.from(cover).generate())), 0f, seed, Path(), Path())
        }
        // A little darker than the page, so that a fold's bright edge never runs through a word.
        drawRect(Color.Black.copy(alpha = .16f))
    }
    return softCover(picture, 2)
}

/** Saturation 1.9, brightness 0.52 and contrast 0.3 on the cover, as LastWave's artwork backdrop grades it. */
private val artworkGrade: ColorFilter = run {
    val s = 1.9f; val b = .52f; val c = .3f
    val lr = .2126f * (1 - s); val lg = .7152f * (1 - s); val lb = .0722f * (1 - s)
    val sat = floatArrayOf(lr + s, lg, lb, 0f, 0f, lr, lg + s, lb, 0f, 0f, lr, lg, lb + s, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
    val m = ColorMatrix(sat)
    val k = b * (1 + c)
    val shift = -.5f * c * 255f
    m.timesAssign(ColorMatrix(floatArrayOf(k, 0f, 0f, 0f, shift, 0f, k, 0f, 0f, shift, 0f, 0f, k, 0f, shift, 0f, 0f, 0f, 1f, 0f)))
    ColorFilter.colorMatrix(m)
}

/** One fold of the silk: where it lies (0 the top, 1 the bottom), how deep it falls, its waves, how fast they run and its colour. */
private class SilkFold(val at: Float, val deep: Float, val wave: Float, val turns: Float, val speed: Float, val tone: Int)

private val silkFolds = listOf(
    SilkFold(.08f, .36f, .050f, 1.10f, .27f, 1), SilkFold(.26f, .30f, .065f, .85f, -.21f, 2), SilkFold(.44f, .33f, .055f, 1.30f, .24f, 0),
    SilkFold(.61f, .28f, .070f, .95f, -.29f, 3), SilkFold(.79f, .34f, .050f, 1.20f, .19f, 1))

/** Four colours for the moving background, from the cover: dark enough for white words, light enough to be told apart. */
internal fun silkTones(colours: List<Color>): List<Color> {
    val found = colours.ifEmpty { listOf(Color(0xFF3D5A80)) }
    return List(4) { i ->
        // A cover of one or two colours gives its own lighter and darker shades.
        var c = found.getOrNull(i) ?: lerp(found[i % found.size], if (i % 2 == 0) Color.White else Color.Black, .35f)
        while (c.luminance() > .13f) c = lerp(c, Color.Black, .1f)
        while (c.luminance() < .03f) c = lerp(c, Color.White, .06f)
        c
    }
}

/** Slanted folds of silk that run slowly past each other, each with a thin light along its edge. */
private fun DrawScope.drawSilk(tones: List<Color>, seconds: Float, seed: Int, body: Path, edge: Path) {
    drawRect(Brush.verticalGradient(listOf(lerp(tones[0], Color.Black, .45f), lerp(tones[2], Color.Black, .65f), lerp(tones[1], Color.Black, .55f))))
    val long = hypot(size.width, size.height)
    val left = (size.width - long) / 2; val top = (size.height - long) / 2
    val circle = (2 * PI).toFloat()
    val steps = 36
    rotate(-28f) {
        silkFolds.forEachIndexed { i, fold ->
            val start = ((seed ushr (i * 5)) and 0x1F) / 32f * circle
            val run = seconds * fold.speed
            fun wave(x: Float): Float {
                val turn = x * fold.turns * circle + run + start
                return fold.wave * (sin(turn) + .45f * sin(turn * 1.9f - run * 1.3f + i))
            }
            body.rewind(); edge.rewind()
            for (s in 0..steps) {
                val x = s / steps.toFloat()
                val y = top + long * (fold.at + wave(x))
                if (s == 0) { body.moveTo(left, y); edge.moveTo(left, y) } else { body.lineTo(left + long * x, y); edge.lineTo(left + long * x, y) }
            }
            for (s in steps downTo 0) {
                val x = s / steps.toFloat()
                body.lineTo(left + long * x, top + long * (fold.at + fold.deep + .6f * wave(x + .15f)))
            }
            body.close()
            val tone = tones[fold.tone]
            // The shadow each fold throws on the one behind it.
            drawPath(edge, Color.Black.copy(alpha = .3f), style = Stroke(long * .05f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(body, Brush.verticalGradient(0f to lerp(tone, Color.White, .14f), .4f to tone, 1f to tone.copy(alpha = 0f),
                startY = top + long * (fold.at - fold.wave), endY = top + long * (fold.at + fold.deep)))
            drawPath(edge, lerp(tone, Color.White, .65f).copy(alpha = .6f), style = Stroke(long * .007f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/**
 * Draws its content on a canvas about 100 dp across, blurred, then scales it up to the full size: the blur hides the
 * low resolution, and it costs a fraction of a full-size blur. Android 12 and later; older phones get the soft copy.
 */
private fun Modifier.smallBlurredLayer(sigma: (w: Int, h: Int) -> Float): Modifier = layout { measurable, constraints ->
    val w = constraints.maxWidth; val h = constraints.maxHeight
    val scale = (maxOf(w, h) / 100.dp.toPx()).coerceAtLeast(1f)
    val sw = (w / scale).toInt().coerceAtLeast(1); val sh = (h / scale).toInt().coerceAtLeast(1)
    val placeable = measurable.measure(Constraints.fixed(sw, sh))
    val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val s = sigma(w, h) / scale
        runCatching { RenderEffect.createBlurEffect(s, s, Shader.TileMode.CLAMP).asComposeRenderEffect() }.getOrNull()
    } else null
    layout(w, h) {
        placeable.placeWithLayer(0, 0) {
            scaleX = w.toFloat() / sw; scaleY = h.toFloat() / sh
            transformOrigin = TransformOrigin(0f, 0f)
            renderEffect = effect
        }
    }
}

/** The page behind the Listen controls in the chosen style. Moves only while reading aloud and motion is allowed. */
@Composable
internal fun ListenBackdrop(style: ListenBackdropStyle, cover: ListenCover?, playing: Boolean, seed: Int, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    when (style) {
        ListenBackdropStyle.THEME -> Unit
        ListenBackdropStyle.MONET -> {
            val colours = cover?.colours?.takeIf { it.isNotEmpty() } ?: listOf(scheme.primary, scheme.tertiary)
            val dark = (scheme.background).luminance() < .5f
            val top = lerp(scheme.background, colours[0], if (dark) .42f else .30f)
            val middle = lerp(scheme.background, colours.getOrElse(1) { colours[0] }, if (dark) .26f else .16f)
            Box(modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient(listOf(top, middle, scheme.background))) })
        }
        ListenBackdropStyle.FLUID, ListenBackdropStyle.BLURRED -> {
            val appear = remember { Animatable(0f) }
            LaunchedEffect(cover != null) { if (cover != null) appear.animateTo(1f, tween(800)) }
            // A book without a cover moves in the theme's colours.
            val wanted = remember(cover, scheme) {
                silkTones(cover?.colours?.takeIf { it.isNotEmpty() } ?: listOf(scheme.primary, scheme.tertiary, scheme.secondary))
            }
            val tones = wanted.mapIndexed { i, tone -> animateColorAsState(tone, tween(800), label = "silk$i").value }
            val fluid = style == ListenBackdropStyle.FLUID
            val still = !fluid || LocalVeritasMotion.current.reduceMotion || !rememberPageOnTop()
            var seconds by remember { mutableFloatStateOf(0f) }
            val pace = remember { floatArrayOf(0f) }
            LaunchedEffect(playing, still) {
                if (still) { pace[0] = 0f; return@LaunchedEffect }
                // Twenty steps a second: this slowly, and this soft, more would only cost battery.
                var last = withFrameNanos { it }
                while (playing || pace[0] > .02f) {
                    delay(50)
                    val now = withFrameNanos { it }
                    val step = ((now - last) / 1_000_000_000f).coerceIn(0f, .2f)
                    // It gathers speed when reading starts and comes to rest when it stops.
                    pace[0] += ((if (playing) 1f else 0f) - pace[0]) * (step * 2.2f)
                    seconds += step * pace[0]
                    last = now
                }
            }
            val body = remember { Path() }; val edge = remember { Path() }
            Box(modifier.fillMaxSize()
                .smallBlurredLayer { w, h -> (minOf(w, h) * .022f).coerceIn(12f, 48f) }
                .drawBehind { drawSilk(tones, if (fluid) seconds else 0f, seed, body, edge) })
            if (!fluid && cover != null) {
                val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                Box(modifier.fillMaxSize().graphicsLayer { alpha = appear.value }
                    .then(if (modern) Modifier.smallBlurredLayer { w, h -> (minOf(w, h) * .18f).coerceIn(80f, 360f) * 1.4f } else Modifier)
                    .drawBehind {
                        val image = if (modern) cover.texture else cover.soft
                        val side = maxOf(size.width, size.height) * 1.15f
                        drawImage(image, IntOffset.Zero, IntSize(image.width, image.height),
                            IntOffset(((size.width - side) / 2).roundToInt(), ((size.height - side) / 2).roundToInt()),
                            IntSize(side.roundToInt(), side.roundToInt()), colorFilter = artworkGrade, filterQuality = FilterQuality.Low)
                    })
            }
        }
    }
}

/** Three box blurs, across and down, on a small picture: close to a Gaussian blur, with no RenderScript or API 31 effect. */
internal fun softCover(source: Bitmap, radius: Int = 4): Bitmap {
    val w = source.width; val h = source.height
    val pixels = IntArray(w * h).also { source.getPixels(it, 0, w, 0, 0, w, h) }
    val scratch = IntArray(w * h)
    fun pass(from: IntArray, to: IntArray, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val length = if (horizontal) w else h
        for (line in 0 until lines) {
            for (i in 0 until length) {
                var a = 0; var r = 0; var g = 0; var b = 0; var n = 0
                for (k in -radius..radius) {
                    val j = (i + k).coerceIn(0, length - 1)
                    val c = from[if (horizontal) line * w + j else j * w + line]
                    a += c ushr 24; r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF; n++
                }
                to[if (horizontal) line * w + i else i * w + line] = ((a / n) shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
    }
    repeat(3) { pass(pixels, scratch, true); pass(scratch, pixels, false) }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}

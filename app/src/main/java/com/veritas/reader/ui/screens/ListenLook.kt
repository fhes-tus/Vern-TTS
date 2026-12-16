package com.veritas.reader.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.ui.LocalVeritasMotion
import com.veritas.reader.ui.VeritasSleekSlider
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.ModalBottomSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * How the Listen page looks (16 December 2026): the seek bar, the play buttons and the page behind them. Ideas from
 * the owner's LastWave study, drawn afresh for Vern; no LastWave code is used.
 */

internal enum class ListenSeekbarStyle(@StringRes val label: Int) {
    PLAIN(R.string.listen_look_seek_plain), WAVY(R.string.listen_look_seek_wavy), WAVEFORM(R.string.listen_look_seek_waveform)
}

internal enum class ListenButtonStyle(@StringRes val label: Int) {
    CLASSIC(R.string.listen_look_buttons_classic), ROUND(R.string.listen_look_buttons_round), SQUARE(R.string.listen_look_buttons_square)
}

internal enum class ListenBackdropStyle(@StringRes val label: Int) {
    THEME(R.string.listen_look_back_theme), COVER_COLOURS(R.string.listen_look_back_colours), COVER_BLUR(R.string.listen_look_back_blur)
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

/** The three choices with a live seek bar to try them on; opened from Settings and from the Listen page's menu. */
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
            ListenSeekbar(look.seekbar, sample, { sample = it }, 0f..40f, enabled = true, playing = true,
                height = 40.dp, modifier = Modifier.testTag("listen-look-sample"))
            LookChoices(R.string.listen_look_seekbar, ListenSeekbarStyle.entries, look.seekbar, { it.label }) { look.choose(context, it) }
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

/** The seek bar in the chosen style. Plain and wavy are Vern's own slider; the waveform is drawn here. */
@Composable
internal fun ListenSeekbar(
    style: ListenSeekbarStyle, value: Float, onValueChange: (Float) -> Unit, valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean, playing: Boolean, height: Dp, modifier: Modifier = Modifier, onValueChangeFinished: (() -> Unit)? = null, seed: Int = 7
) {
    when (style) {
        ListenSeekbarStyle.WAVEFORM -> WaveformSeekbar(value, onValueChange, valueRange, enabled, playing, height, modifier, onValueChangeFinished, seed)
        else -> VeritasSleekSlider(value, onValueChange, modifier = modifier, valueRange = valueRange, stepIncrement = 1f, enabled = enabled,
            sliderHeight = height, trackHeight = if (style == ListenSeekbarStyle.WAVY) 3.dp else 4.dp, thumbSize = 14.dp,
            wavy = style == ListenSeekbarStyle.WAVY, isPlaying = playing, onValueChangeFinished = onValueChangeFinished)
    }
}

/** Bar heights for a book, the same each time it is opened: a made-up shape, as there is no sound file to measure. */
internal fun waveformHeights(count: Int, seed: Int): FloatArray {
    var state = seed.toLong() * 6364136223846793005L + 1442695040888963407L
    val raw = FloatArray(count) {
        state = state * 6364136223846793005L + 1442695040888963407L
        ((state ushr 33) and 0xFFFF).toFloat() / 0xFFFF
    }
    // Neighbouring bars are smoothed so it reads as speech, rising and falling, rather than noise.
    return FloatArray(count) { i ->
        val near = (-2..2).mapNotNull { raw.getOrNull(i + it) }
        (.22f + .78f * near.average().toFloat()).coerceIn(.18f, 1f)
    }
}

@Composable
private fun WaveformSeekbar(
    value: Float, onValueChange: (Float) -> Unit, valueRange: ClosedFloatingPointRange<Float>, enabled: Boolean, playing: Boolean,
    height: Dp, modifier: Modifier, onValueChangeFinished: (() -> Unit)?, seed: Int
) {
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current
    val reduceMotion = LocalVeritasMotion.current.reduceMotion
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val shown by animateFloatAsState(((value - valueRange.start) / span).coerceIn(0f, 1f), tween(220), label = "waveformProgress")
    val phase = if (playing && !reduceMotion && enabled) {
        val transition = rememberInfiniteTransition(label = "waveform")
        transition.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "waveformPhase").value
    } else 0f
    val lift by animateFloatAsState(if (playing && !reduceMotion) 1f else 0f, tween(400), label = "waveformLift")
    var lastStep by remember { mutableStateOf(Int.MIN_VALUE) }
    fun at(x: Float, width: Float) {
        val raw = valueRange.start + (x / width.coerceAtLeast(1f)).coerceIn(0f, 1f) * span
        val step = raw.roundToInt()
        if (step != lastStep) { lastStep = step; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
        change(step.toFloat().coerceIn(valueRange.start, valueRange.endInclusive))
    }
    Canvas(modifier.fillMaxWidth().height(height)
        .pointerInput(enabled, valueRange) {
            if (!enabled) return@pointerInput
            detectTapGestures { at(it.x, size.width.toFloat()); finished?.invoke() }
        }
        .pointerInput(enabled, valueRange) {
            if (!enabled) return@pointerInput
            detectHorizontalDragGestures(onDragStart = { at(it.x, size.width.toFloat()) }, onDragEnd = { finished?.invoke() },
                onDragCancel = { finished?.invoke() }) { input, _ -> at(input.position.x, size.width.toFloat()); input.consume() }
        }) {
        val bar = 3.dp.toPx()
        val gap = 2.5.dp.toPx()
        val count = ((size.width + gap) / (bar + gap)).toInt().coerceAtLeast(1)
        val heights = waveformHeights(count, seed)
        val played = scheme.primary.copy(alpha = if (enabled) 1f else .4f)
        val waiting = scheme.onSurfaceVariant.copy(alpha = .28f)
        val playhead = shown * size.width
        for (i in 0 until count) {
            val x = i * (bar + gap) + bar / 2
            // Bars near the voice sway while it speaks; the rest stay still.
            val near = (1f - abs(x - playhead) / (size.width * .18f)).coerceIn(0f, 1f)
            val sway = 1f + lift * near * .28f * sin(phase + i * .7f)
            val h = (heights[i] * sway).coerceIn(.12f, 1.1f) * size.height * .82f
            drawLine(if (x <= playhead) played else waiting, Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2), bar, StrokeCap.Round)
        }
        drawCircle(scheme.primary, 6.dp.toPx(), Offset(playhead.coerceIn(6.dp.toPx(), size.width - 6.dp.toPx()), size.height / 2))
    }
}

/** The cover of the book in view, once the artwork has loaded it, for the backdrop. */
@Composable
internal fun rememberListenCover(cacheKey: String, wanted: Boolean): Pair<ImageBitmap, List<Color>>? {
    val cover by produceState<Pair<ImageBitmap, List<Color>>?>(null, cacheKey, wanted) {
        if (!wanted) { value = null; return@produceState }
        // The artwork loads the cover; wait for it rather than decode it twice.
        repeat(40) {
            AudioCoverCache.get(cacheKey)?.let { (bitmap, palette) ->
                value = withContext(Dispatchers.Default) {
                    // A small copy, blurred and drawn large, is a soft cover on every Android version and costs almost nothing.
                    val small = softCover(Bitmap.createScaledBitmap(bitmap, 48, (48f * bitmap.height / bitmap.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1), true))
                    val colours = listOfNotNull(palette?.vibrantSwatch, palette?.darkVibrantSwatch, palette?.mutedSwatch, palette?.dominantSwatch)
                        .map { Color(it.rgb) }.distinct()
                    small.asImageBitmap() to colours
                }
                return@produceState
            }
            delay(250)
        }
    }
    return cover
}

/** Draws the page behind the Listen controls in the chosen style. [drift] moves the colours slowly; 0 when motion is reduced. */
internal fun DrawScope.drawListenBackdrop(style: ListenBackdropStyle, cover: Pair<ImageBitmap, List<Color>>?, background: Color, primary: Color,
    tertiary: Color, dark: Boolean, drift: Float) {
    when (style) {
        ListenBackdropStyle.COVER_BLUR -> {
            val image = cover?.first ?: return
            val scale = maxOf(size.width / image.width, size.height / image.height)
            val w = (size.width / scale).roundToInt().coerceIn(1, image.width)
            val h = (size.height / scale).roundToInt().coerceIn(1, image.height)
            drawImage(image, IntOffset((image.width - w) / 2, (image.height - h) / 2), IntSize(w, h),
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.High)
            // A veil of the page colour keeps the words readable over any cover.
            drawRect(background.copy(alpha = if (dark) .62f else .70f))
        }
        ListenBackdropStyle.COVER_COLOURS -> {
            val colours = cover?.second?.takeIf { it.isNotEmpty() } ?: listOf(primary, tertiary)
            val first = colours[0]
            val second = colours.getOrElse(1) { tertiary }
            val strength = if (dark) .34f else .26f
            val dx = sin(drift) * size.width * .12f
            val dy = sin(drift * .7f + 1f) * size.height * .08f
            drawRect(Brush.radialGradient(listOf(first.copy(alpha = strength), Color.Transparent),
                center = Offset(size.width * .8f + dx, size.height * .18f + dy), radius = size.height * .7f))
            drawRect(Brush.radialGradient(listOf(second.copy(alpha = strength * .85f), Color.Transparent),
                center = Offset(size.width * .15f - dx, size.height * .78f - dy), radius = size.height * .6f))
        }
        ListenBackdropStyle.THEME -> Unit
    }
}

/** The slow drift of the cover colours, a full turn every 24 seconds. */
@Composable
internal fun rememberBackdropDrift(running: Boolean): Float {
    if (!running) return 0f
    val transition = rememberInfiniteTransition(label = "listenBackdrop")
    return transition.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart),
        label = "listenBackdropDrift").value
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

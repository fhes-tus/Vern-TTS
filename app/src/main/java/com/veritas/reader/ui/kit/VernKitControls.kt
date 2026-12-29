@file:OptIn(ExperimentalMaterial3Api::class)

package com.veritas.reader.ui.kit

import androidx.compose.ui.graphics.drawOutline
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.animateFloat

import androidx.compose.ui.graphics.Path
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.veritas.reader.R
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.VeritasSleekSlider
import com.veritas.reader.ui.closedByCover
import com.veritas.reader.ui.screens.menuString
import androidx.compose.material3.DropdownMenu as MaterialDropdownMenu
import androidx.compose.material3.ModalBottomSheet as MaterialModalBottomSheet

/* The second half of the component kit: fields, switches, options, progress, sheets and menus. */

// Fields ------------------------------------------------------------------------------------------

/** Text and label colours for a field. A transparent container asks for a bare field with no well. */
@Composable
internal fun vernTextFieldColors(on: Color = VernMaterial.page()): TextFieldColors {
    val fill = VernMaterial.well(on)
    val accent = VernMaterial.ink(on = fill)
    return TextFieldDefaults.colors(
        focusedContainerColor = fill, unfocusedContainerColor = fill,
        disabledContainerColor = fill, errorContainerColor = fill,
        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent,
        focusedLabelColor = accent, cursorColor = accent
    )
}

@Composable
private fun FieldFrame(
    text: String, inner: @Composable () -> Unit, enabled: Boolean, singleLine: Boolean, isError: Boolean,
    visualTransformation: VisualTransformation, source: MutableInteractionSource, label: (@Composable () -> Unit)?,
    placeholder: (@Composable () -> Unit)?, leadingIcon: (@Composable () -> Unit)?, trailingIcon: (@Composable () -> Unit)?,
    prefix: (@Composable () -> Unit)?, suffix: (@Composable () -> Unit)?, supportingText: (@Composable () -> Unit)?,
    shape: Shape, colors: TextFieldColors
) {
    val focused by source.collectIsFocusedAsState()
    val container = if (focused) colors.focusedContainerColor else colors.unfocusedContainerColor
    val bare = container.alpha == 0f
    // The only line on a field, and only while it means something.
    val ring by animateColorAsState(
        when {
            isError -> MaterialTheme.colorScheme.error
            focused -> VernMaterial.ink()
            else -> Color.Transparent
        }, VeritasMotion.effects(), label = "fieldRing")
    TextFieldDefaults.DecorationBox(
        value = text, innerTextField = inner, enabled = enabled, singleLine = singleLine,
        visualTransformation = visualTransformation, interactionSource = source, isError = isError, label = label,
        placeholder = placeholder, leadingIcon = leadingIcon, trailingIcon = trailingIcon, prefix = prefix, suffix = suffix,
        supportingText = supportingText, shape = shape, colors = colors,
        contentPadding = if (label == null) TextFieldDefaults.contentPaddingWithoutLabel()
            else TextFieldDefaults.contentPaddingWithLabel(),
        container = { Box(if (bare) Modifier else Modifier.vernWell(shape, container).border(2.dp, ring, shape)) }
    )
}

@Composable
fun OutlinedTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    readOnly: Boolean = false, textStyle: TextStyle = LocalTextStyle.current, label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null, leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null, prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null, supportingText: (@Composable () -> Unit)? = null, isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default, singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE, minLines: Int = 1, interactionSource: MutableInteractionSource? = null,
    shape: Shape = VeritasPackStyle.fieldShape(), colors: TextFieldColors = vernTextFieldColors()
) {
    val source = rememberSource(interactionSource)
    val problem = menuString(R.string.kit_field_error)
    BasicTextField(
        value, onValueChange,
        modifier.semantics { if (isError) error(problem) }.defaultMinSize(minWidth = 120.dp, minHeight = 56.dp),
        enabled, readOnly, fieldStyle(textStyle, enabled), keyboardOptions, keyboardActions, singleLine, maxLines, minLines,
        visualTransformation, interactionSource = source, cursorBrush = SolidColor(colors.cursorColor)
    ) { inner ->
        FieldFrame(value, inner, enabled, singleLine, isError, visualTransformation, source, label, placeholder,
            leadingIcon, trailingIcon, prefix, suffix, supportingText, shape, colors)
    }
}

@Composable
fun OutlinedTextField(
    value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    readOnly: Boolean = false, textStyle: TextStyle = LocalTextStyle.current, label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null, leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null, prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null, supportingText: (@Composable () -> Unit)? = null, isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default, singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE, minLines: Int = 1, interactionSource: MutableInteractionSource? = null,
    shape: Shape = VeritasPackStyle.fieldShape(), colors: TextFieldColors = vernTextFieldColors()
) {
    val source = rememberSource(interactionSource)
    val problem = menuString(R.string.kit_field_error)
    BasicTextField(
        value, onValueChange,
        modifier.semantics { if (isError) error(problem) }.defaultMinSize(minWidth = 120.dp, minHeight = 56.dp),
        enabled, readOnly, fieldStyle(textStyle, enabled), keyboardOptions, keyboardActions, singleLine, maxLines, minLines,
        visualTransformation, interactionSource = source, cursorBrush = SolidColor(colors.cursorColor)
    ) { inner ->
        FieldFrame(value.text, inner, enabled, singleLine, isError, visualTransformation, source, label, placeholder,
            leadingIcon, trailingIcon, prefix, suffix, supportingText, shape, colors)
    }
}

@Composable
private fun fieldStyle(style: TextStyle, enabled: Boolean): TextStyle {
    val ink = style.color.takeIf { it != Color.Unspecified } ?: MaterialTheme.colorScheme.onSurface
    return style.copy(color = if (enabled) ink else ink.copy(alpha = .38f))
}

// Switches and options ------------------------------------------------------------------------------

private fun DrawScope.tick(color: Color, width: Dp) {
    val elbow = Offset(size.width * .43f, size.height * .68f)
    drawLine(color, Offset(size.width * .27f, size.height * .52f), elbow, width.toPx(), StrokeCap.Round)
    drawLine(color, elbow, Offset(size.width * .74f, size.height * .34f), width.toPx(), StrokeCap.Round)
}

@Composable
fun Switch(
    checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier,
    enabled: Boolean = true, interactionSource: MutableInteractionSource? = null
) {
    val scheme = MaterialTheme.colorScheme
    val soft = VernMaterial.soft()
    val glass = VernMaterial.glass()
    val source = rememberSource(interactionSource)
    val held by source.collectIsPressedAsState()
    // On and off each have their own feel (16 December 2026): a state changed, so it is not a plain tap.
    val haptics = com.veritas.reader.ui.rememberVeritasHaptics()
    val change: ((Boolean) -> Unit)? = onCheckedChange?.let { action -> { on: Boolean -> haptics.toggle(on); action(on) } }
    val on by animateFloatAsState(if (checked) 1f else 0f, VeritasMotion.spatialFast(), label = "switch")
    // In glass the knob is a wide drop that stretches while it is held.
    val knobWidth by animateDpAsState(if (!glass) 22.dp else if (held) 38.dp else 33.dp, VeritasMotion.spatialFast(), label = "switchKnob")
    val oneUi = VeritasPackStyle.currentPackId() == "one_ui" && !VernMaterial.highContrast
    val width = if (glass) 60.dp else if (oneUi) 46.dp else 52.dp
    val off = if (soft || glass) VernMaterial.well() else lerp(VernMaterial.card(), scheme.onSurface, .22f)
    val track by animateColorAsState(if (checked) scheme.primary else off, VeritasMotion.effects(), label = "switchTrack")
    // A light knob on every track except the pale accents, which need a dark one.
    val knob = if (checked && contrast(Color.White, scheme.primary) < 1.6f) Color(0xFF1B1C1F) else
        if (scheme.surface.luminance() > .5f) Color.White else lerp(scheme.surfaceBright, Color.White, if (checked) .86f else .55f)
    Box(
        modifier
            .then(if (onCheckedChange != null) Modifier.minimumInteractiveComponentSize()
                .toggleable(checked, source, null, enabled, Role.Switch, change!!) else Modifier)
            .graphicsLayer { alpha = if (enabled) 1f else .42f }
            .size(width, if (oneUi) 28.dp else 30.dp)
            .vernWell(CircleShape, track, depth = 2.dp)
    ) {
        Canvas(
            Modifier.align(Alignment.CenterStart).offset { IntOffset((4.dp + (width - knobWidth - 8.dp) * on).roundToPx(), 0) }.size(knobWidth, 22.dp)
                .then(when {
                    soft -> Modifier.softRaised(CircleShape, knob, 1.5.dp, VernMaterial.page())
                    glass -> Modifier.glassPane(CircleShape, knob, lift = 2.dp)
                    else -> Modifier.background(knob, CircleShape)
                })
        ) {
            // Colour is never the only sign that a switch is on. Samsung's has no tick, only the knob's place.
            if (on > .6f && !oneUi) tick(readableInk(scheme.primary, knob, 3f), 2.dp)
        }
    }
}

@Composable
fun RadioButton(
    selected: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null
) {
    val scheme = MaterialTheme.colorScheme
    val soft = VernMaterial.soft()
    val source = rememberSource(interactionSource)
    val dot by animateFloatAsState(if (selected) 1f else 0f, VeritasMotion.spatialFast(), label = "radio")
    val haptics = com.veritas.reader.ui.rememberVeritasHaptics()
    val ink = VernMaterial.ink()
    Canvas(
        modifier
            .then(if (onClick != null) Modifier.minimumInteractiveComponentSize()
                .selectable(selected, source, ripple(bounded = false, radius = 20.dp), enabled, Role.RadioButton) {
                    if (!selected) haptics.select()
                    onClick()
                } else Modifier)
            .graphicsLayer { alpha = if (enabled) 1f else .42f }
            .padding(2.dp).size(20.dp)
            .then(if (soft) Modifier.vernWell(CircleShape, depth = 2.dp) else Modifier)
    ) {
        if (!soft) drawCircle(if (selected) ink else scheme.onSurfaceVariant, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
        if (dot > 0f) drawCircle(ink, size.minDimension * .27f * dot)
    }
}

@Composable
fun Checkbox(
    checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null
) {
    val scheme = MaterialTheme.colorScheme
    val soft = VernMaterial.soft()
    val source = rememberSource(interactionSource)
    val shape = RoundedCornerShape(6.dp)
    val off = if (soft) VernMaterial.well() else Color.Transparent
    val fill by animateColorAsState(if (checked) scheme.primary else off, VeritasMotion.effects(), label = "checkbox")
    val haptics = com.veritas.reader.ui.rememberVeritasHaptics()
    val change: ((Boolean) -> Unit)? = onCheckedChange?.let { action -> { on: Boolean -> haptics.toggle(on); action(on) } }
    Canvas(
        modifier
            .then(if (onCheckedChange != null) Modifier.minimumInteractiveComponentSize()
                .toggleable(checked, source, ripple(bounded = false, radius = 20.dp), enabled, Role.Checkbox, change!!) else Modifier)
            .graphicsLayer { alpha = if (enabled) 1f else .42f }
            .padding(2.dp).size(20.dp)
            .then(if (soft) Modifier.vernWell(shape, fill, depth = 2.dp) else Modifier.background(fill, shape)
                .border(2.dp, if (checked) scheme.primary else scheme.onSurfaceVariant, shape))
    ) { if (checked) tick(scheme.onPrimary, 2.2.dp) }
}

// Sliders and progress ------------------------------------------------------------------------------

@Composable
fun Slider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int = 0, onValueChangeFinished: (() -> Unit)? = null
) = VeritasSleekSlider(value, onValueChange, modifier, valueRange, steps, enabled = enabled, onValueChangeFinished = onValueChangeFinished)

/** Unfilled part of a slider or progress bar. */
@Composable
internal fun trackFill(): Color =
    if (VernMaterial.soft()) VernMaterial.well() else lerp(VernMaterial.page(), MaterialTheme.colorScheme.onSurface, .14f)

@Composable
/**
 * [active] marks progress that is moving right now, such as the book being read aloud. In the Material You pack that
 * progress is a travelling wave, as Material draws it; everything else, and every other pack, is a plain bar.
 */
fun LinearProgressIndicator(
    progress: () -> Float, modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary, trackColor: Color = Color.Unspecified, active: Boolean = false
) {
    val value = progress().let { if (it.isNaN()) 0f else it.coerceIn(0f, 1f) }
    val track = if (trackColor == Color.Unspecified) trackFill() else trackColor
    val wavy = active && VeritasPackStyle.currentPackId() == "material_you" && !VernMaterial.highContrast
    val still = com.veritas.reader.ui.LocalVeritasMotion.current.reduceMotion
    val phase = if (wavy && !still) androidx.compose.animation.core.rememberInfiniteTransition(label = "progressWave").animateFloat(0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1300, easing = androidx.compose.animation.core.LinearEasing)),
        label = "progressWavePhase").value else 0f
    // Not a Canvas: that is 0 dp high, so nothing is drawn, where the caller gives no height.
    Box(
        modifier.semantics(mergeDescendants = true) { progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f) }
            .defaultMinSize(minWidth = 40.dp, minHeight = 5.dp)
            .then(if (VernMaterial.soft() && trackColor == Color.Unspecified) Modifier.softInset(CircleShape, track, 1.5.dp, VernMaterial.page())
                else if (wavy && value > 0f && value < 1f) Modifier else Modifier.background(track, CircleShape))
            .drawBehind {
        if (value <= 0f) return@drawBehind
        if (wavy && value < 1f) {
            // Material's progress line: what is done is a wave, what is left is straight.
            val end = maxOf(size.width * value, size.height)
            val rtl = layoutDirection == LayoutDirection.Rtl
            fun x(at: Float) = if (rtl) size.width - at else at
            val wave = Path().apply {
                var at = 0f
                moveTo(x(0f), size.height / 2)
                while (at < end) {
                    at = minOf(at + 2f, end)
                    lineTo(x(at), size.height / 2 + kotlin.math.sin((at / 22.dp.toPx() - phase) * 2f * Math.PI.toFloat()) * 2.6.dp.toPx())
                }
            }
            drawPath(wave, color, style = Stroke(size.height * .8f, cap = StrokeCap.Round))
            val rest = end + 9.dp.toPx()
            if (rest < size.width) drawLine(track, Offset(x(rest), size.height / 2), Offset(x(size.width), size.height / 2), size.height * .8f, StrokeCap.Round)
            return@drawBehind
        }
        val filled = maxOf(size.width * value, size.height)
        drawRoundRect(color, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - filled else 0f, 0f),
            Size(filled, size.height), CornerRadius(size.height / 2))
    })
}

@Composable
fun LinearProgressIndicator(
    modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, trackColor: Color = Color.Unspecified
) = androidx.compose.material3.LinearProgressIndicator(modifier, color,
    if (trackColor == Color.Unspecified) trackFill() else trackColor, StrokeCap.Round)

// Sheets and menus ----------------------------------------------------------------------------------

/**
 * Scrolling a list inside a sheet must not close the sheet. Material hands whatever the list cannot use to the sheet, so
 * one flick back to the top can throw the sheet away. Once the content has scrolled, only the handle, Back or a tap
 * outside closes it. A short sheet with nothing to scroll can still be swiped down from anywhere.
 */
internal class SheetScrollGuard : NestedScrollConnection {
    private var scrolls = false
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed.y != 0f) scrolls = true
        return if (scrolls && available.y > 0f) Offset(0f, available.y) else Offset.Zero
    }
    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        if (scrolls && available.y > 0f) Velocity(0f, available.y) else Velocity.Zero
}

@Composable
fun ModalBottomSheet(
    onDismissRequest: () -> Unit, modifier: Modifier = Modifier, sheetState: SheetState = rememberModalBottomSheetState(),
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth, shape: Shape = VeritasPackStyle.sheetShape(),
    containerColor: Color = MaterialTheme.colorScheme.surface, contentColor: Color = contentColorFor(containerColor),
    dragHandle: (@Composable () -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.windowInsets },
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(), content: @Composable ColumnScope.() -> Unit
) {
    if (closedByCover(onDismissRequest)) return
    val glass = VernMaterial.glass()
    MaterialModalBottomSheet(
        // The status bar is kept clear outside the sheet. Material pads for it inside, by an amount that depends on where
        // the sheet is; that changes the height of a tall sheet, which moves it again, and it bounces without end.
        onDismissRequest = onDismissRequest, modifier = Modifier.statusBarsPadding().then(modifier), sheetState = sheetState, sheetMaxWidth = sheetMaxWidth,
        shape = if (glass) RectangleShape else shape, containerColor = if (glass) Color.Transparent else containerColor,
        contentColor = contentColor, tonalElevation = 0.dp, dragHandle = if (glass) null else dragHandle,
        // A dark page behind glass only makes grey glass.
        scrimColor = if (glass) Color.Black.copy(alpha = .20f) else BottomSheetDefaults.ScrimColor,
        contentWindowInsets = if (glass) ({ WindowInsets(0, 0, 0, 0) }) else contentWindowInsets, properties = properties
    ) {
        CompositionLocalProvider(LocalVernCardBase provides containerColor.copy(alpha = 1f), LocalVernOuterRadius provides null) {
            val hold = remember { SheetScrollGuard() }
            val content: @Composable ColumnScope.() -> Unit = { Column(Modifier.nestedScroll(hold)) { content() } }
            if (!glass) content() else {
                // The sheet meets the screen's sides and bottom, as in the other packs; floating clear of the edges
                // made it look cut off from the page (owner, 16 December 2026).
                val panel = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
                // A sheet holds reading controls over a page of text: frosted enough that the words behind cannot be read.
                val sheetFill = MaterialTheme.colorScheme.surface
                val navBottom = WindowInsets.navigationBars.getBottom(androidx.compose.ui.platform.LocalDensity.current).toFloat()
                // Clear glass again (owner, 16 December 2026: the frosted version looked cloudy). Two places are filled
                // under it, where nothing is recorded for the glass to blur and the page showed through sharp: a light veil
                // over the whole sheet (the Listen page and dialogs lie outside the recording) and the strip behind the
                // navigation bar, faded in above it.
                VernGlassWindow(Modifier.statusBarsPadding().drawBehind {
                    drawOutline(panel.createOutline(size, layoutDirection, this), sheetFill.copy(alpha = .28f))
                    val strip = navBottom + 32.dp.toPx()
                    drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(sheetFill.copy(alpha = 0f), sheetFill.copy(alpha = .9f)),
                        startY = size.height - strip, endY = size.height - navBottom), topLeft = Offset(0f, size.height - strip),
                        size = androidx.compose.ui.geometry.Size(size.width, strip))
                }.windowGlass(panel).clip(panel)) {
                    Column(Modifier.navigationBarsPadding()) {
                        if (dragHandle != null) Box(Modifier.align(Alignment.CenterHorizontally)) { dragHandle() }
                        content()
                    }
                }
            }
        }
    }
}

/**
 * A short list of actions. It opens as a bottom sheet, within reach of the thumb, and slides away when [expanded] turns
 * false. [modifier] goes on the list itself.
 */
@Composable
fun DropdownMenu(
    expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(), content: @Composable ColumnScope.() -> Unit
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded) shown = true else if (shown) {
            try { sheet.hide() } finally { shown = false }
        }
    }
    if (expanded || shown) ModalBottomSheet(onDismissRequest = onDismissRequest, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().verticalScroll(scrollState).then(modifier).padding(bottom = 16.dp), content = content)
    }
}

/** One action of a [DropdownMenu]. */
@Composable
fun DropdownMenuItem(
    text: @Composable () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier, leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null, enabled: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 54.dp)
            .padding(horizontal = 24.dp, vertical = 8.dp).graphicsLayer { alpha = if (enabled) 1f else .45f },
        Arrangement.spacedBy(18.dp), Alignment.CenterVertically
    ) {
        if (leadingIcon != null) CompositionLocalProvider(LocalContentColor provides scheme.onSurfaceVariant, content = leadingIcon)
        Box(Modifier.weight(1f)) {
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface, LocalTextStyle provides MaterialTheme.typography.bodyLarge, content = text)
        }
        if (trailingIcon != null) CompositionLocalProvider(LocalContentColor provides VernMaterial.ink(), content = trailingIcon)
    }
}

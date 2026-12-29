package com.veritas.reader.ui.kit

import kotlinx.coroutines.launch
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.ui.VeritasMotion
import androidx.compose.ui.graphics.compositeOver

/*
 * Vern's component kit: surfaces, buttons and chips. Fields, switches, sheets and menus are in
 * VernKitControls.kt. Every screen imports these under their usual Material names, so this is the
 * one place that decides how the app looks, and a theme pack reaches all of it. The rules:
 *
 * - Cards are filled, never outlined. A card painted with a plain surface colour takes the card
 *   fill for whatever it sits on; a card with a colour of its own keeps it.
 * - A card inside a card gets concentric corners.
 * - One button shape. Button is the single main action; OutlinedButton and FilledTonalButton are
 *   the quieter filled one; TextButton is for the least important.
 * - Accent text is darkened or lightened until it reads at 4.5:1.
 * - `border` shows a state, such as the current choice. It is never decoration.
 */

/** Fill for a requested colour: plain surfaces become a card, everything else stays. */
@Composable
private fun cardFill(requested: Color): Color =
    if (MaterialTheme.colorScheme.isNeutral(requested)) VernMaterial.card() else requested

/** A card is a solid object, so a see-through tint is mixed with the page rather than shown through. */
@Composable
private fun solidFill(requested: Color): Color = cardFill(requested).let {
    if (it.alpha == 0f) it else it.compositeOver(VernMaterial.page().copy(alpha = 1f))
}

/** Bigger shapes stand a little higher, as they would in one block of clay. */
private fun liftFor(shape: Shape): Dp = if ((radiusOf(shape) ?: 12.dp) >= 20.dp) 6.dp else 4.dp

@Composable
internal fun rememberSource(source: MutableInteractionSource?): MutableInteractionSource =
    source ?: remember { MutableInteractionSource() }

/** The one surface every component here is drawn with. [click] turns it into a control. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VernPanel(
    modifier: Modifier,
    shape: Shape,
    fill: Color,
    contentColor: Color,
    border: BorderStroke? = null,
    lift: Dp = liftFor(shape),
    shadow: Dp = 0.dp,
    source: MutableInteractionSource? = null,
    click: Modifier? = null,
    /** Neumorphic: pressed into the clay instead of standing out of it, for a chosen option. */
    sunk: Boolean = false,
    content: @Composable () -> Unit
) {
    // A translucent panel floats over a picture or glass, where relief has nothing to sit on.
    val floating = LocalVernFloating.current && shape !== RectangleShape
    val relief = VernMaterial.soft() && fill.alpha > .98f && shape !== RectangleShape && !floating
    val face = if (floating && fill == VernMaterial.card()) MaterialTheme.colorScheme.surface else fill
    val line = border ?: if (fill.alpha > .5f && shape !== RectangleShape) VernMaterial.border() else null
    val pressed = source?.collectIsPressedAsState()?.value == true
    val glass = VernMaterial.glass() && fill.alpha > .05f && shape !== RectangleShape
    // A control answers the moment it is touched: glass swells towards the finger, clay sinks (below), the rest give a little.
    val still = VeritasMotion.scheme.reduceMotion
    val held = animateFloatAsState(if (pressed && !still) 1f else 0f, VeritasMotion.spatialFast(), label = "vernPanelHeld")
    // A soft key is pushed into the clay while it is held, and a chosen one stays there.
    val down = animateFloatAsState(if (sunk || pressed) 1f else 0f, VeritasMotion.effectsFast(), label = "vernPanelDown")
    val clay = VernMaterial.page()
    val surface = when {
        relief -> Modifier.softKey(shape, face, lift, clay) { down.value }
        glass && floating -> Modifier.windowGlass(shape)
        glass -> Modifier.glassPane(shape, face, lift = if (shadow > 0.dp) 7.dp else lift)
        shape === RectangleShape && shadow == 0.dp -> Modifier.pageBackground(face)
        // A see-through panel, such as a button on glass bars, would show its own shadow through itself as a grey box.
        shadow > 0.dp && face.alpha > .5f -> Modifier.shadow(shadow, shape, clip = false).background(face, shape)
        else -> Modifier.background(face, shape)
    }
    CompositionLocalProvider(
        LocalContentColor provides contentColor,
        // Glass has its own light under the finger instead of a ripple.
        LocalRippleConfiguration provides if (glass && click != null) null else LocalRippleConfiguration.current,
        LocalVernFloating provides (LocalVernFloating.current && shape === RectangleShape),
        LocalVernCardBase provides if (face.alpha > .5f) face.copy(alpha = 1f) else LocalVernCardBase.current,
        LocalVernOuterRadius provides (radiusOf(shape) ?: LocalVernOuterRadius.current)
    ) {
        Box(
            modifier = modifier
                .then(if (click != null) Modifier.minimumInteractiveComponentSize() else Modifier)
                .then(if (click == null || relief) Modifier else Modifier.graphicsLayer {
                    // The same few pixels on a small key and a wide card, so a card does not lurch.
                    val give = minOf(.04f, 7.dp.toPx() / size.width.coerceAtLeast(1f)) * held.value
                    scaleX = if (glass) 1f + give else 1f - give; scaleY = scaleX
                })
                .then(surface)
                .then(if (line != null) Modifier.border(line, shape) else Modifier)
                .clip(shape)
                .then(if (glass && click != null && source != null) Modifier.glassTouchLight(source, face) else Modifier)
                .then(click ?: Modifier.semantics { isTraversalGroup = true }.pointerInput(Unit) {}),
            propagateMinConstraints = true
        ) { content() }
    }
}

// Cards and surfaces ------------------------------------------------------------------------------

@Composable
fun Card(
    modifier: Modifier = Modifier,
    shape: Shape = VeritasPackStyle.cardShape(),
    colors: CardColors = CardDefaults.cardColors(),
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit
) = VernPanel(modifier, nestedShape(shape), solidFill(colors.containerColor), colors.contentColor, border) {
    Column(content = content)
}

@Composable
fun Card(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = VeritasPackStyle.cardShape(),
    colors: CardColors = CardDefaults.cardColors(),
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val source = rememberSource(interactionSource)
    VernPanel(
        modifier, nestedShape(shape), solidFill(if (enabled) colors.containerColor else colors.disabledContainerColor),
        if (enabled) colors.contentColor else colors.disabledContentColor, border, source = source,
        click = Modifier.clickable(source, ripple(), enabled, onClick = onClick)
    ) { Column(content = content) }
}

/** A page keeps its colour; a shaped plain surface is a card. */
@Composable
private fun surfaceFill(shape: Shape, color: Color): Color = if (shape === RectangleShape) color else cardFill(color)

@Composable
fun Surface(
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    color: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = contentColorFor(color),
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    content: @Composable () -> Unit
) = VernPanel(modifier, nestedShape(shape), surfaceFill(shape, color), contentColor, border, shadow = shadowElevation, content = content)

@Composable
fun Surface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RectangleShape,
    color: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = contentColorFor(color),
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit
) {
    val source = rememberSource(interactionSource)
    VernPanel(modifier, nestedShape(shape), surfaceFill(shape, color), contentColor, border, shadow = shadowElevation,
        source = source, click = Modifier.clickable(source, ripple(), enabled, onClick = onClick), content = content)
}

@Composable
fun Surface(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RectangleShape,
    color: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = contentColorFor(color),
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit
) {
    val source = rememberSource(interactionSource)
    VernPanel(modifier, nestedShape(shape), surfaceFill(shape, color), contentColor, border, source = source,
        click = Modifier.selectable(selected, source, ripple(), enabled, onClick = onClick), content = content)
}

/**
 * A bar floating over the page: the navigation bar, mini player, reading player and side menu. In flat
 * packs it is the sheet colour with a shadow, so it never blends into a card passing underneath.
 *
 * [glass] means the caller already drew blurred glass behind it. [ownWindow] is for one that opens in a
 * window of its own and can blur the page below by itself. Anything else in Liquid Glass is solid: a
 * clear pane here would let the page's text read through the bar's own.
 */
@Composable
internal fun VernBar(shape: Shape, glass: Boolean, modifier: Modifier = Modifier, ownWindow: Boolean = false, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    if (!glass && VernMaterial.glass()) {
        val body = if (ownWindow) Modifier.windowGlass(shape, tint = .82f) else Modifier.shadow(8.dp, shape, clip = false).background(scheme.surface, shape)
        CompositionLocalProvider(LocalVernCardBase provides scheme.surface.copy(alpha = 1f)) {
            VernPanel(modifier.then(body), shape, Color.Transparent, scheme.onSurface, content = content)
        }
        return
    }
    val fill = when {
        glass -> Color.Transparent
        VernMaterial.soft() -> VernMaterial.card(scheme.background)
        else -> scheme.surface
    }
    VernPanel(modifier, shape, fill, scheme.onSurface, lift = 5.dp,
        shadow = if (glass) 0.dp else VeritasPackStyle.chromeElevation(VeritasPackStyle.currentPackId()).coerceAtLeast(4.dp),
        content = content)
}

// Buttons -----------------------------------------------------------------------------------------

private val ButtonPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)

@Composable
private fun VernButton(
    onClick: () -> Unit, modifier: Modifier, enabled: Boolean, shape: Shape, fill: Color, ink: Color,
    border: BorderStroke?, contentPadding: PaddingValues, interactionSource: MutableInteractionSource?,
    minHeight: Dp, content: @Composable RowScope.() -> Unit
) {
    val source = rememberSource(interactionSource)
    VernPanel(
        // Clay that cannot be used is still clay: it keeps a low relief, and only its text fades.
        modifier, shape, if (!enabled && fill.alpha > 0f && VernMaterial.soft()) VernMaterial.card() else fill, ink, border,
        lift = if (enabled) 4.dp else 2.dp, source = source,
        click = Modifier.clickable(source, ripple(), enabled, role = Role.Button, onClick = onClick)
    ) {
        CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.labelLarge) {
            Row(
                Modifier.defaultMinSize(minWidth = 64.dp, minHeight = minHeight).padding(contentPadding),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically, content = content
            )
        }
    }
}

/** The main action. One per screen, sheet or dialog. */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = VeritasPackStyle.chipShape(),
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = ButtonPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit
) = VernButton(onClick, modifier, enabled, shape, if (enabled) colors.containerColor else colors.disabledContainerColor,
    if (enabled) colors.contentColor else colors.disabledContentColor, null, contentPadding, interactionSource, 48.dp, content)

/** For deleting or clearing: the one place the filled button is red. */
@Composable
fun dangerButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError
)

/** Text for a quiet action that deletes or clears. */
@Composable
fun dangerTextColors(): ButtonColors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)

@Composable
private fun quietFill(requested: Color, enabled: Boolean): Color = when {
    !enabled -> VernMaterial.card().let { if (VernMaterial.soft()) it else it.copy(alpha = .5f) }
    requested.alpha == 0f -> VernMaterial.card()
    else -> cardFill(requested)
}

/** A secondary action: a quiet filled button. Keeps Material's name so call sites read normally. */
@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = VeritasPackStyle.chipShape(),
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit
) {
    val fill = quietFill(colors.containerColor, enabled)
    VernButton(onClick, modifier, enabled, shape, fill,
        if (enabled) VernMaterial.ink(colors.contentColor, fill) else colors.disabledContentColor,
        border, contentPadding, interactionSource, 48.dp, content)
}

@Composable
fun FilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = VeritasPackStyle.chipShape(),
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(
        containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface),
    contentPadding: PaddingValues = ButtonPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit
) = OutlinedButton(onClick, modifier, enabled, shape, colors, null, contentPadding, interactionSource, content)

@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = VeritasPackStyle.chipShape(),
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit
) = VernButton(onClick, modifier, enabled, shape, colors.containerColor,
    if (enabled) VernMaterial.ink(colors.contentColor) else colors.disabledContentColor,
    null, contentPadding, interactionSource, 40.dp, content)

@Composable
private fun VernIconButton(
    onClick: () -> Unit, modifier: Modifier, enabled: Boolean, shape: Shape, fill: Color, ink: Color,
    interactionSource: MutableInteractionSource?, content: @Composable () -> Unit
) {
    val source = rememberSource(interactionSource)
    VernPanel(
        modifier, shape, if (!enabled && fill.alpha > 0f && VernMaterial.soft()) VernMaterial.card() else fill, ink,
        lift = if (enabled) 3.dp else 1.5.dp, source = source,
        click = Modifier.clickable(source, ripple(), enabled, role = Role.Button, onClick = onClick)
    ) { Box(Modifier.defaultMinSize(40.dp, 40.dp), contentAlignment = Alignment.Center) { content() } }
}

@Composable
fun FilledIconButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = CircleShape,
    colors: IconButtonColors = IconButtonDefaults.filledIconButtonColors(),
    interactionSource: MutableInteractionSource? = null, content: @Composable () -> Unit
) = VernIconButton(onClick, modifier, enabled, shape, if (enabled) colors.containerColor else colors.disabledContainerColor,
    if (enabled) colors.contentColor else colors.disabledContentColor, interactionSource, content)

@Composable
fun FilledTonalIconButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = CircleShape,
    colors: IconButtonColors = IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface),
    interactionSource: MutableInteractionSource? = null, content: @Composable () -> Unit
) = VernIconButton(onClick, modifier, enabled, shape, quietFill(colors.containerColor, enabled),
    if (enabled) colors.contentColor else colors.disabledContentColor, interactionSource, content)

/** The floating main action on a tab. */
@Composable
fun ExtendedFloatingActionButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, shape: Shape = VeritasPackStyle.compactShape(),
    containerColor: Color = MaterialTheme.colorScheme.primary, contentColor: Color = contentColorFor(containerColor),
    interactionSource: MutableInteractionSource? = null, content: @Composable RowScope.() -> Unit
) {
    val source = rememberSource(interactionSource)
    VernPanel(
        modifier, shape, containerColor, contentColor, lift = 5.dp, shadow = 4.dp, source = source,
        click = Modifier.clickable(source, ripple(), role = Role.Button, onClick = onClick)
    ) {
        CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.labelLarge) {
            Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 20.dp), Arrangement.Center, Alignment.CenterVertically, content = content)
        }
    }
}

// Chips -------------------------------------------------------------------------------------------

@Composable
private fun VernChip(
    selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier, enabled: Boolean,
    leadingIcon: (@Composable () -> Unit)?, trailingIcon: (@Composable () -> Unit)?, shape: Shape, role: Role,
    interactionSource: MutableInteractionSource?
) {
    val scheme = MaterialTheme.colorScheme
    val source = rememberSource(interactionSource)
    // Neumorphic: a chosen chip is pressed into the clay with accent text, not filled with the accent.
    val soft = VernMaterial.soft()
    val fill by animateColorAsState(
        if (selected && !soft) scheme.primary else VernMaterial.card(), VeritasMotion.effects(), label = "chipFill")
    val ink = if (selected) (if (soft) VernMaterial.ink() else scheme.onPrimary) else scheme.onSurface
    val haptics = com.veritas.reader.ui.rememberVeritasHaptics()
    VernPanel(
        modifier, shape, if (enabled || soft) fill else fill.copy(alpha = .5f), if (enabled) ink else ink.copy(alpha = .38f),
        lift = if (enabled) 3.dp else 1.5.dp, source = source, sunk = soft && selected,
        click = if (role == Role.Button) Modifier.clickable(source, ripple(), enabled, role = role, onClick = onClick)
            else Modifier.selectable(selected, source, ripple(), enabled, role) { haptics.select(); onClick() }
    ) {
        CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.labelLarge) {
            Row(
                Modifier.defaultMinSize(minHeight = 38.dp).padding(horizontal = 14.dp, vertical = 6.dp),
                Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically
            ) {
                leadingIcon?.invoke()
                label()
                trailingIcon?.invoke()
            }
        }
    }
}

@Composable
fun FilterChip(
    selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = VeritasPackStyle.chipShape(), interactionSource: MutableInteractionSource? = null
) = VernChip(selected, onClick, label, modifier, enabled, leadingIcon, trailingIcon, shape, Role.Checkbox, interactionSource)

@Composable
fun InputChip(
    selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = VeritasPackStyle.chipShape(), interactionSource: MutableInteractionSource? = null
) = VernChip(selected, onClick, label, modifier, enabled, leadingIcon, trailingIcon, shape, Role.Checkbox, interactionSource)

@Composable
fun AssistChip(
    onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = VeritasPackStyle.chipShape(), interactionSource: MutableInteractionSource? = null
) = VernChip(false, onClick, label, modifier, enabled, leadingIcon, trailingIcon, shape, Role.Button, interactionSource)

@Composable
fun SuggestionChip(
    onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null, shape: Shape = VeritasPackStyle.chipShape(),
    interactionSource: MutableInteractionSource? = null
) = VernChip(false, onClick, label, modifier, enabled, icon, null, shape, Role.Button, interactionSource)

/** A short either/or choice: a well with the current option standing up out of it. */
@Composable
fun <T> VernSegments(
    options: List<T>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier,
    itemModifier: (T) -> Modifier = { Modifier }, label: @Composable (T) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val shape = VeritasPackStyle.chipShape()
    val inner = radiusOf(shape)?.let { RoundedCornerShape((it - 4.dp).coerceAtLeast(6.dp)) } ?: shape
    if (VernMaterial.glass()) {
        GlassSegments(options, selected, onSelect, modifier, itemModifier, label)
        return
    }
    // Neumorphic: the chosen option stands up out of the well as clay with accent text (design-refs/neumorphic/02).
    val soft = VernMaterial.soft()
    val haptics = com.veritas.reader.ui.rememberVeritasHaptics()
    Row(modifier.fillMaxWidth().vernWell(shape).padding(4.dp), Arrangement.spacedBy(4.dp)) {
        options.forEach { option ->
            val current = option == selected
            val source = remember { MutableInteractionSource() }
            VernPanel(
                itemModifier(option).weight(1f), inner,
                if (!current) Color.Transparent else if (soft) VernMaterial.card() else scheme.primary,
                if (!current) (if (soft) scheme.onSurfaceVariant else scheme.onSurface) else if (soft) VernMaterial.ink() else scheme.onPrimary,
                lift = 2.dp, source = source,
                click = Modifier.selectable(current, source, ripple(), role = Role.RadioButton) {
                    if (!current) haptics.select()
                    onSelect(option)
                }
            ) {
                CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.labelLarge) {
                    Box(Modifier.heightIn(min = 40.dp).padding(8.dp), Alignment.Center) { label(option) }
                }
            }
        }
    }
}

/** One pane of clear glass that slides to the option you choose. */
@Composable
private fun <T> GlassSegments(
    options: List<T>, selected: T, onSelect: (T) -> Unit, modifier: Modifier, itemModifier: (T) -> Modifier, label: @Composable (T) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val chosen = options.indexOf(selected).coerceAtLeast(0)
    val at = remember { Animatable(chosen.toFloat()) }
    val travel = VeritasMotion.spatialFast<Float>()
    LaunchedEffect(chosen) { at.animateTo(chosen.toFloat(), travel) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableIntStateOf(1) }
    val glassHaptics = com.veritas.reader.ui.rememberVeritasHaptics()
    val side = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val current by rememberUpdatedState(chosen)
    // The pane can be dragged as well: it keeps to the finger, and a flick carries it on at the finger's speed.
    val drag = Modifier.draggable(
        rememberDraggableState { moved ->
            scope.launch { at.snapTo((at.value + moved * side * options.size / width).coerceIn(0f, options.lastIndex.toFloat())) }
        }, Orientation.Horizontal,
        onDragStopped = { speed ->
            val pace = speed * side * options.size / width
            val landing = flickLanding(at.value, pace, options.lastIndex)
            if (landing != current) { glassHaptics.select(); onSelect(options[landing]) }
            scope.launch {
                at.animateTo(landing.toFloat(), travel, pace)
                // The choice was refused, so the pane goes back to what is really chosen.
                if (landing != current) at.animateTo(current.toFloat(), travel)
            }
        }
    )
    Box(modifier.fillMaxWidth().onSizeChanged { width = it.width.coerceAtLeast(1) }.then(drag).vernWell(CircleShape).padding(3.dp)) {
        Box(Modifier.matchParentSize()) {
            Box(Modifier.fillMaxWidth(1f / options.size).fillMaxHeight()
                .graphicsLayer { translationX = size.width * at.value * side }
                .glassTravel { at.value }
                .glassPane(CircleShape, VernMaterial.card(), strength = 1.25f, lift = 3.dp))
        }
        Row(Modifier.fillMaxWidth()) {
            options.forEach { option ->
                val current = option == selected
                Box(
                    itemModifier(option).weight(1f).clip(CircleShape)
                        .selectable(current, remember { MutableInteractionSource() }, null, role = Role.RadioButton) {
                            if (!current) glassHaptics.select()
                            onSelect(option)
                        }
                        .heightIn(min = 44.dp).padding(horizontal = 8.dp), Alignment.Center
                ) {
                    CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.labelLarge,
                        LocalContentColor provides if (current) VernMaterial.ink() else scheme.onSurfaceVariant) { label(option) }
                }
            }
        }
    }
}

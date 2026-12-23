package com.veritas.reader.ui.screens

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Menu
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.Row
import com.veritas.reader.ui.kit.glassTravel
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.shadow
import androidx.compose.runtime.remember
import androidx.compose.material3.Text
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veritas.reader.*
import com.veritas.reader.R
import com.veritas.reader.ui.OnboardingController
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.kit.VernBar
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.glassPane
import com.veritas.reader.ui.kit.vernWell

@Composable
internal fun LibraryBottomNavBar(
    activeNavTab: VeritasHomeTab,
    showNavLabels: Boolean,
    onNavigateToTab: (VeritasHomeTab) -> Unit,
    modifier: Modifier = Modifier,
    pagerNavPosition: (() -> Float)? = null
) {
    if (!VernMaterial.highContrast) when (VeritasPackStyle.currentPackId()) {
        "material_you" -> { MaterialYouNavBar(activeNavTab, showNavLabels, onNavigateToTab, modifier); return }
        "one_ui" -> { OneUiNavBar(activeNavTab, onNavigateToTab, modifier, pagerNavPosition); return }
    }
    val selectionPosition: () -> Float = pagerNavPosition ?: run {
        val animatedPosition = animateFloatAsState(activeNavTab.pagerIndex.toFloat(),
            animationSpec = VeritasMotion.spatial(), label = "navigationSelectionSlide")
        val position: () -> Float = { animatedPosition.value }
        position
    }
    val separation by animateFloatAsState(
        if (activeNavTab == VeritasHomeTab.NOTES) 1f else 0f,
        animationSpec = VeritasMotion.spatialFast(), label = "notesNavigationSeparation"
    )
    val split = separation.coerceIn(0f, 1f)
    val radius = VeritasPackStyle.navigationCornerRadius()
    val isGlass = VeritasPackStyle.glassChromeEnabled() &&
        isDeviceGlassCapable() && LocalVeritasBackdrop.current != null
    BoxWithConstraints(modifier.fillMaxWidth().navigationBarsPadding()) {
    val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
    val sideGutter = when {
        largeText && maxWidth < 400.dp -> 4.dp
        maxWidth < 360.dp -> 12.dp
        else -> 36.dp
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = sideGutter, vertical = 6.dp),
        contentAlignment = Alignment.Center) {
        Row(Modifier.widthIn(max = if (largeText) 370.dp else 324.dp).fillMaxWidth()
            .height(VeritasPackStyle.navigationHeight(showNavLabels))) {
            if (split < .001f) {
                NavigationCapsule(RoundedCornerShape(radius), isGlass, Modifier.fillMaxSize(),
                    activeNavTab, VeritasHomeTab.orderedDestinations, showNavLabels, selectionPosition) {
                    VeritasHomeTab.orderedDestinations.forEach { tab ->
                        NavigationTab(tab, activeNavTab, showNavLabels, onNavigateToTab)
                    }
                }
            } else {
                // Each rounded glass layer keeps its own lens and edge highlight.
                // Separate outlines leave the page visible through the gap.
                val innerRadius = radius * split
                NavigationCapsule(
                    RoundedCornerShape(topStart = radius, bottomStart = radius, topEnd = innerRadius, bottomEnd = innerRadius),
                    isGlass, Modifier.weight(3f).fillMaxHeight().testTag("navigation-main-capsule"),
                    activeNavTab, VeritasHomeTab.orderedDestinations.filterNot { it == VeritasHomeTab.NOTES }, showNavLabels, selectionPosition
                ) {
                    VeritasHomeTab.orderedDestinations.filterNot { it == VeritasHomeTab.NOTES }.forEach { tab ->
                        NavigationTab(tab, activeNavTab, showNavLabels, onNavigateToTab)
                    }
                }
                Spacer(Modifier.width((if (largeText) 4.dp else 12.dp) * split))
                NavigationCapsule(
                    RoundedCornerShape(topStart = innerRadius, bottomStart = innerRadius, topEnd = radius, bottomEnd = radius),
                    isGlass, Modifier.weight(1f).fillMaxHeight().testTag("navigation-notes-capsule"),
                    activeNavTab, listOf(VeritasHomeTab.NOTES), showNavLabels, selectionPosition
                ) { NavigationTab(VeritasHomeTab.NOTES, activeNavTab, showNavLabels, onNavigateToTab) }
            }
        }
    }
    }
}

/** Google's bar: edge to edge, with a small pill behind the icon of the open tab. */
@Composable
private fun MaterialYouNavBar(active: VeritasHomeTab, labels: Boolean, onNavigate: (VeritasHomeTab) -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().background(scheme.surfaceContainer).navigationBarsPadding().padding(horizontal = 8.dp).heightIn(min = if (labels) 80.dp else 64.dp),
        Arrangement.Center, Alignment.CenterVertically) {
        VeritasHomeTab.orderedDestinations.forEach { tab ->
            val selected = tab == active
            val grow by animateFloatAsState(if (selected) 1f else 0f, VeritasMotion.spatialFast(), label = "materialTab")
            val name = menuString(tab.labelResource)
            Column(
                Modifier.weight(1f).widthIn(max = 160.dp).testTag("navigation-tab-${tab.name}").clip(RoundedCornerShape(20.dp))
                    .selectable(selected, remember { MutableInteractionSource() }, null, role = Role.Tab) { onNavigate(tab) }
                    .semantics(mergeDescendants = true) { contentDescription = name }
                    .onGloballyPositioned { OnboardingController.updateBounds("${tab.name.lowercase()}_tab", it) }.padding(vertical = 8.dp),
                Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally
            ) {
                // A larger pill behind the open tab's icon (owner, 16 December 2026; was 60 × 32).
                Box(Modifier.size(76.dp, 40.dp), Alignment.Center) {
                    Box(Modifier.matchParentSize().graphicsLayer { scaleX = .5f + .5f * grow; alpha = grow }.background(scheme.secondaryContainer, RoundedCornerShape(50)))
                    TabIcon(tab, selected, if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant)
                }
                if (labels) Text(name, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) scheme.onSurface else scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * One UI's bar (owner's reference, 16 December 2026): a dark floating bar of icons; the open tab becomes a white pill
 * with its filled icon and its name to the right, and the other tabs show their icon alone.
 */
@Composable
private fun OneUiNavBar(active: VeritasHomeTab, onNavigate: (VeritasHomeTab) -> Unit, modifier: Modifier, @Suppress("UNUSED_PARAMETER") pagerPosition: (() -> Float)?) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < .5f
    // Matched to the theme (owner, 16 December 2026): a bar a shade off the page — dimmer white in light mode, lifted
    // grey in dark — and the open tab in a softened theme colour rather than stark white on black.
    val bar = if (dark) androidx.compose.ui.graphics.lerp(scheme.background, Color.White, .10f)
        else androidx.compose.ui.graphics.lerp(scheme.background, Color(0xFF8A8FA0), .16f)
    val pill = androidx.compose.ui.graphics.lerp(bar, scheme.primary, if (dark) .42f else .24f)
    val onPill = if (dark) androidx.compose.ui.graphics.lerp(scheme.primary, Color.White, .70f)
        else androidx.compose.ui.graphics.lerp(scheme.primary, Color.Black, .25f)
    val idle = scheme.onSurfaceVariant
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), Alignment.Center) {
        Row(Modifier.widthIn(max = 420.dp).fillMaxWidth().shadow(if (dark) 10.dp else 6.dp, RoundedCornerShape(50)).background(bar, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            VeritasHomeTab.orderedDestinations.forEach { tab ->
                val selected = tab == active
                val name = menuString(tab.labelResource)
                val fill by androidx.compose.animation.animateColorAsState(if (selected) pill else bar.copy(alpha = 0f), VeritasMotion.effects(), label = "oneUiPill")
                Row(Modifier.clip(RoundedCornerShape(50)).background(fill).testTag("navigation-tab-${tab.name}")
                    .selectable(selected, remember { MutableInteractionSource() }, null, role = Role.Tab) { onNavigate(tab) }
                    .semantics(mergeDescendants = true) { contentDescription = name }
                    .onGloballyPositioned { OnboardingController.updateBounds("${tab.name.lowercase()}_tab", it) }
                    .animateContentSize(VeritasMotion.spatialFast())
                    .heightIn(min = 48.dp).padding(horizontal = if (selected) 14.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    TabIcon(tab, selected, if (selected) onPill else idle, 24.dp)
                    if (selected) {
                        Spacer(Modifier.width(8.dp))
                        Text(name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = onPill, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIcon(tab: VeritasHomeTab, selected: Boolean, color: Color, size: Dp = 24.dp) {
    val drawable = when (tab) {
        VeritasHomeTab.HOME -> if (selected) R.drawable.vern_nav_home_filled else R.drawable.vern_nav_home
        VeritasHomeTab.LIBRARY -> if (selected) R.drawable.vern_nav_newsstand_filled else R.drawable.vern_nav_newsstand
        VeritasHomeTab.NOTES -> if (selected) R.drawable.vern_nav_notebook_filled else R.drawable.vern_nav_notebook
        VeritasHomeTab.STUDY -> if (selected) R.drawable.vern_nav_study_filled else R.drawable.vern_nav_study
    }
    Icon(painterResource(drawable), null, Modifier.size(size), tint = color)
}

@Composable
private fun NavigationCapsule(shape: Shape, glass: Boolean, modifier: Modifier,
    active: VeritasHomeTab, tabs: List<VeritasHomeTab>, labels: Boolean, selectionPosition: () -> Float,
    content: @Composable RowScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val targetIndex = tabs.indexOf(active)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val opacity by animateFloatAsState(if (targetIndex >= 0) 1f else 0f,
        animationSpec = VeritasMotion.effects(), label = "navigationSelectionFade")
    VernBar(shape, glass, modifier.veritasGlassBackdrop(shape, glass, surfaceOpacity = .36f)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val pillWidth = maxWidth / tabs.size - 8.dp
            val highlight = RoundedCornerShape((VeritasPackStyle.navigationCornerRadius() - 4.dp).coerceAtLeast(18.dp))
            Box(Modifier.align(Alignment.CenterStart).width(pillWidth).height(maxHeight - 8.dp)
                .graphicsLayer {
                    val position = (selectionPosition() + .5f - tabs.first().pagerIndex)
                        .coerceIn(.5f, tabs.size - .5f) / tabs.size
                    val distance = maxWidth.toPx() * position - pillWidth.toPx() / 2f
                    translationX = if (rtl) -distance else distance
                    alpha = opacity
                }
                // After the layer, so tests read where the marker is drawn.
                .testTag("navigation-selection-${tabs.first().name}")
                // In glass the marker is a drop: it draws out between two tabs, with the swipe or the tap.
                .then(if (VernMaterial.glass() && !VeritasMotion.scheme.reduceMotion) Modifier.glassTravel(selectionPosition) else Modifier)
                // Each pack marks the tab in its own material: a drop of glass, a pressed well, or the reader's solid highlight.
                .then(when {
                    VernMaterial.glass() -> Modifier.glassPane(highlight, lift = 2.dp)
                    VernMaterial.soft() -> Modifier.vernWell(highlight, androidx.compose.ui.graphics.lerp(
                        if (glass) scheme.surface else VernMaterial.page(), scheme.primary, if (scheme.surface.luminance() < .5f) .26f else .16f), depth = 2.dp)
                    else -> Modifier.clip(highlight).background(scheme.primary)
                }))
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}

@Composable
private fun RowScope.NavigationTab(tab: VeritasHomeTab, active: VeritasHomeTab, labels: Boolean, onNavigate: (VeritasHomeTab) -> Unit) {
    val selected = active == tab
    BottomNavItem(selected, { onNavigate(tab) }, icon = { color, size ->
        TabIcon(tab, selected, color, size)
    }, label = com.veritas.reader.ui.screens.menuString(tab.labelResource), showLabel = labels, showSelectionPill = false, selectedColor = if (VernMaterial.glass() || VernMaterial.soft()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimary, modifier = Modifier.onGloballyPositioned {
        OnboardingController.updateBounds("${tab.name.lowercase()}_tab", it)
    })
}

/**
 * Landscape: the navigation bar stands upright at the right edge of the screen, where it sits in portrait but turned
 * on its side (owner, 15 December 2026). Each pack draws it in its own material and marks the open tab its own way.
 */
@Composable
internal fun LibraryNavRail(
    activeNavTab: VeritasHomeTab,
    showNavLabels: Boolean,
    onNavigateToTab: (VeritasHomeTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val pack = if (VernMaterial.highContrast) "" else VeritasPackStyle.currentPackId()
    val radius = if (pack == "material_you") 28.dp else VeritasPackStyle.navigationCornerRadius()
    val shape = RoundedCornerShape(radius)
    val isGlass = VeritasPackStyle.glassChromeEnabled() && isDeviceGlassCapable() && LocalVeritasBackdrop.current != null
    Box(
        modifier.fillMaxHeight()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical))
            .padding(start = 4.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        VernBar(shape, isGlass, Modifier.width(NavRailWidth).veritasGlassBackdrop(shape, isGlass, surfaceOpacity = .36f).testTag("navigation-rail")) {
            Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                VeritasHomeTab.orderedDestinations.forEach { tab ->
                    RailTab(tab, tab == activeNavTab, showNavLabels, pack, isGlass) { onNavigateToTab(tab) }
                }
            }
        }
    }
}

/** The tablet's rail. ☰ widens the same bar into the whole menu, and the page beside it moves over: nothing is covered. */
@Composable
internal fun TabletRail(
    activeNavTab: VeritasHomeTab, showNavLabels: Boolean, open: Boolean, width: androidx.compose.ui.unit.Dp,
    onToggle: () -> Unit, onNavigateToTab: (VeritasHomeTab) -> Unit, modifier: Modifier = Modifier, menu: @Composable () -> Unit
) {
    val pack = if (VernMaterial.highContrast) "" else VeritasPackStyle.currentPackId()
    val shape = RoundedCornerShape(if (pack == "material_you") 28.dp else VeritasPackStyle.navigationCornerRadius())
    val isGlass = VeritasPackStyle.glassChromeEnabled() && isDeviceGlassCapable() && LocalVeritasBackdrop.current != null
    Box(modifier.fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
        VernBar(shape, isGlass, Modifier.width((width - 14.dp).coerceAtLeast(0.dp)).fillMaxHeight()
            .veritasGlassBackdrop(shape, isGlass, surfaceOpacity = .36f).testTag("navigation-rail")) {
            Column(Modifier.fillMaxHeight().padding(6.dp), Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onToggle, Modifier.width(NavRailWidth - 12.dp).testTag("tablet-menu-button")
                        .semantics { stateDescription = if (open) "open" else "closed" }
                        .onGloballyPositioned { OnboardingController.updateBounds("insights_trigger", it) }) {
                        Icon(Icons.Filled.Menu, menuString(com.veritas.reader.R.string.tablet_menu))
                    }
                    if (open) Text(menuString(com.veritas.reader.R.string.ui_vern), style = MaterialTheme.typography.titleLarge, maxLines = 1, softWrap = false)
                }
                VeritasHomeTab.orderedDestinations.forEach { tab ->
                    RailTab(tab, tab == activeNavTab, showNavLabels, pack, isGlass, wide = open) { onNavigateToTab(tab) }
                }
                // Laid out at its full width from the start, so nothing in it wraps while the bar widens.
                if (open) Box(Modifier.weight(1f).clipToBounds().wrapContentWidth(Alignment.Start, unbounded = true).width(TabletMenuWidth - 26.dp)
                    .verticalScroll(rememberScrollState()).padding(top = 8.dp)) { menu() }
            }
        }
    }
}

internal val TabletMenuWidth = 320.dp

/** Width of the rail's bar; the screen leaves this much room, plus the rail's margins, at its right edge. */
internal val NavRailWidth = 68.dp
internal val NavRailSpace = NavRailWidth + 14.dp

@Composable
private fun RailTab(tab: VeritasHomeTab, selected: Boolean, labels: Boolean, pack: String, onBar: Boolean, wide: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shown by animateFloatAsState(if (selected) 1f else 0f, VeritasMotion.spatialFast(), label = "railTab")
    val name = menuString(tab.labelResource)
    val dark = scheme.background.luminance() < .5f
    val highlight = RoundedCornerShape((VeritasPackStyle.navigationCornerRadius() - 6.dp).coerceAtLeast(16.dp))
    // The same marks as the bar: a drop of glass, a pressed well, a tonal pill or the accent.
    val (mark, ink) = when {
        VernMaterial.glass() -> Modifier.glassPane(highlight, lift = 2.dp) to scheme.primary
        VernMaterial.soft() -> Modifier.vernWell(highlight, androidx.compose.ui.graphics.lerp(
            VernMaterial.page(), scheme.primary, if (dark) .26f else .16f), depth = 2.dp) to VernMaterial.ink()
        pack == "material_you" -> Modifier.clip(highlight).background(scheme.secondaryContainer) to scheme.onSecondaryContainer
        pack == "one_ui" -> Modifier.clip(highlight).background(if (dark) Color(0xFF45454B) else Color(0xFFE6E8EC)) to scheme.onSurface
        else -> Modifier.clip(highlight).background(scheme.primary) to scheme.onPrimary
    }
    Box(
        Modifier.fillMaxWidth().heightIn(min = if (labels) 60.dp else 52.dp).clip(highlight)
            .selectable(selected, remember { MutableInteractionSource() }, null, role = Role.Tab, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = name }
            .testTag("navigation-tab-${tab.name}")
            .onGloballyPositioned { OnboardingController.updateBounds("${tab.name.lowercase()}_tab", it) },
        Alignment.Center
    ) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = shown; scaleX = .85f + .15f * shown; scaleY = .85f + .15f * shown }.then(mark))
        val color = if (selected) ink else scheme.onSurfaceVariant
        if (wide) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            TabIcon(tab, selected, color)
            Text(name, style = MaterialTheme.typography.titleSmall, color = color, maxLines = 1, softWrap = false)
        } else Column(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
            TabIcon(tab, selected, color)
            if (labels) Text(name, style = MaterialTheme.typography.labelSmall, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Preview(showBackground = true)
@Composable
internal fun LibraryBottomNavBarPreview() {
    MaterialTheme { LibraryBottomNavBar(VeritasHomeTab.HOME, true, {}) }
}

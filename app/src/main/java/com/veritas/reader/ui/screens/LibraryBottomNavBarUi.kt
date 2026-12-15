package com.veritas.reader.ui.screens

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
    Row(modifier.fillMaxWidth().background(scheme.surfaceContainer).navigationBarsPadding().padding(horizontal = 8.dp).heightIn(min = if (labels) 72.dp else 60.dp),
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
                Box(Modifier.size(60.dp, 32.dp), Alignment.Center) {
                    Box(Modifier.matchParentSize().graphicsLayer { scaleX = .5f + .5f * grow; alpha = grow }.background(scheme.secondaryContainer, RoundedCornerShape(50)))
                    TabIcon(tab, selected, if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant)
                }
                if (labels) Text(name, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) scheme.onSurface else scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Samsung's bar: a floating pill of plain words. */
@Composable
private fun OneUiNavBar(active: VeritasHomeTab, onNavigate: (VeritasHomeTab) -> Unit, modifier: Modifier, pagerPosition: (() -> Float)?) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < .5f
    val tabs = VeritasHomeTab.orderedDestinations
    val settled = animateFloatAsState(active.pagerIndex.toFloat(), VeritasMotion.spatial(), label = "oneUiTab")
    val position = pagerPosition ?: { settled.value }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp), Alignment.Center) {
        BoxWithConstraints(Modifier.widthIn(max = 400.dp).fillMaxWidth().shadow(8.dp, RoundedCornerShape(50))
            .background(if (dark) Color(0xFF26262A) else Color.White, RoundedCornerShape(50)).padding(6.dp)) {
            val slot = maxWidth / tabs.size
            Box(Modifier.matchParentSize()) {
                Box(Modifier.width(slot).fillMaxHeight().testTag("navigation-selection-HOME").graphicsLayer {
                    val at = (position() - tabs.first().pagerIndex).coerceIn(0f, tabs.size - 1f) * slot.toPx()
                    translationX = if (rtl) -at else at
                }.background(if (dark) Color(0xFF45454B) else Color(0xFFE6E8EC), RoundedCornerShape(50)))
            }
            Row(Modifier.fillMaxWidth()) {
                tabs.forEach { tab ->
                    val selected = tab == active
                    val name = menuString(tab.labelResource)
                    Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(50)).testTag("navigation-tab-${tab.name}")
                        .selectable(selected, remember { MutableInteractionSource() }, null, role = Role.Tab) { onNavigate(tab) }
                        .semantics(mergeDescendants = true) { contentDescription = name }
                        .onGloballyPositioned { OnboardingController.updateBounds("${tab.name.lowercase()}_tab", it) }, Alignment.Center) {
                        Text(name, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) scheme.onSurface else scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        VeritasHomeTab.NOTES -> if (selected) R.drawable.vern_nav_note_stack_filled else R.drawable.vern_nav_note_stack
        VeritasHomeTab.STUDY -> null
    }
    if (drawable != null) Icon(painterResource(drawable), null, Modifier.size(size), tint = color)
    else Icon(if (selected) Icons.Filled.Layers else Icons.Outlined.Layers, null, Modifier.size(size), tint = color)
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
                .testTag("navigation-selection-${tabs.first().name}")
                .graphicsLayer {
                    val position = (selectionPosition() + .5f - tabs.first().pagerIndex)
                        .coerceIn(.5f, tabs.size - .5f) / tabs.size
                    val distance = maxWidth.toPx() * position - pillWidth.toPx() / 2f
                    translationX = if (rtl) -distance else distance
                    alpha = opacity
                }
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

/** Width of the rail's bar; the screen leaves this much room, plus the rail's margins, at its right edge. */
internal val NavRailWidth = 68.dp
internal val NavRailSpace = NavRailWidth + 14.dp

@Composable
private fun RailTab(tab: VeritasHomeTab, selected: Boolean, labels: Boolean, pack: String, onBar: Boolean, onClick: () -> Unit) {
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
        Column(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
            val color = if (selected) ink else scheme.onSurfaceVariant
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

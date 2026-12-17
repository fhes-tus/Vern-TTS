package com.veritas.reader.ui.screens

import com.veritas.reader.VeritasPackStyle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.vernCard

/*
 * Pieces for Vern's sheets (design-refs/reader/06): filled, borderless, with related controls joined
 * and split only by a thin seam. In the Neumorphic pack the joined tiles come apart into separate
 * raised keys, because relief needs room around it. Colours and relief come from VernMaterial.
 */
internal object VernCard {
    /** Card fill for a card sitting [on] this background. Always opaque. */
    @Composable
    fun color(on: Color = VernMaterial.page()): Color = VernMaterial.card(on)

    /** Null except in the High Contrast themes. */
    @Composable
    fun border(): BorderStroke? = VernMaterial.border()
}

/** Status and navigation bar icons that stay readable on a full-screen dialog of this colour. */
@Composable
internal fun VernDialogBars(page: Color) {
    val view = LocalView.current
    val light = page.luminance() > .45f
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light
            }
            // Otherwise Android tints the three-button bar and it stops matching the page.
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        }
    }
}

internal val SheetSeam: Dp @Composable get() = if (VernMaterial.separate()) 12.dp else 2.dp
/** Gap between two rows sharing one line of a [SheetGroup]. */
internal val SheetGroupSeam: Dp @Composable get() = if (VernMaterial.separate() || oneUi()) 1.dp else if (materialYou()) 3.dp else 2.dp

@Composable private fun oneUi() = VeritasPackStyle.currentPackId() == "one_ui" && !VernMaterial.highContrast
@Composable private fun materialYou() = VeritasPackStyle.currentPackId() == "material_you" && !VernMaterial.highContrast
internal val SheetTileCorner = 14.dp
internal val SheetTileInnerCorner: Dp @Composable get() = if (VernMaterial.separate()) SheetTileCorner else 3.dp
private val SheetGroupShape: RoundedCornerShape @Composable get() = RoundedCornerShape(if (VernMaterial.glass()) 24.dp else if (oneUi()) 26.dp else if (materialYou()) 20.dp else 14.dp)

/** Fill of one row in a [SheetGroup]. Glass rows share the group's pane and are told apart by a hairline. */
@Composable
internal fun Modifier.sheetRow(): Modifier {
    if (oneUi()) {
        // One sheet of card; the line between rows stops short of both edges.
        val line = MaterialTheme.colorScheme.outlineVariant
        return background(VernCard.color()).drawBehind { drawLine(line, Offset(20.dp.toPx(), size.height + .5.dp.toPx()), Offset(size.width - 20.dp.toPx(), size.height + .5.dp.toPx()), 1.dp.toPx()) }
    }
    if (materialYou()) return clip(RoundedCornerShape(5.dp)).background(VernCard.color())
    if (!VernMaterial.glass()) return background(VernCard.color())
    val line = MaterialTheme.colorScheme.onSurface.copy(alpha = .10f)
    return drawBehind { drawLine(line, Offset(16.dp.toPx(), size.height), Offset(size.width, size.height), 1.dp.toPx()) }
}

/** One tappable card in a sheet. [selected] fills it with the theme's accent. */
@Composable
internal fun SheetTile(
    modifier: Modifier,
    label: String,
    onClick: () -> Unit,
    shape: Shape = RoundedCornerShape(SheetTileCorner),
    selected: Boolean = false,
    content: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .heightIn(min = 50.dp)
            .vernCard(shape, if (selected) scheme.primary else VernCard.color(), lift = 4.dp)
            .clip(shape)
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (selected) scheme.onPrimary else scheme.onSurface
        ) { content() }
    }
}

/** Stacks rows into one rounded card; the gaps between them show the sheet as a seam. */
@Composable
internal fun SheetGroup(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .then(if (VernMaterial.separate()) Modifier.vernCard(SheetGroupShape) else Modifier)
            .clip(SheetGroupShape)
            // The seam between rows shows this line in Neumorphic and the sheet itself elsewhere.
            .then(if (VernMaterial.soft()) Modifier.background(MaterialTheme.colorScheme.outlineVariant) else if (oneUi()) Modifier.background(VernCard.color()) else Modifier)
            .then(VernMaterial.border()?.let { Modifier.border(it, SheetGroupShape) } ?: Modifier),
        verticalArrangement = Arrangement.spacedBy(SheetGroupSeam)
    ) { content() }
}

/** A grid of [SheetTile]s: one joined block in flat packs, separate raised keys in Neumorphic. */
@Composable
internal fun SheetTiles(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().then(if (VernMaterial.separate()) Modifier else Modifier.clip(SheetGroupShape)),
        verticalArrangement = Arrangement.spacedBy(SheetSeam)
    ) { content() }
}

@Composable
internal fun SheetRow(
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onClick: () -> Unit,
    enabled: Boolean = true,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = modifier
            .sheetRow()
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .graphicsLayer { alpha = if (enabled) 1f else .45f },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        trailing()
    }
}

@Composable
internal fun SheetChevron() {
    Icon(
        Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp).size(22.dp)
    )
}

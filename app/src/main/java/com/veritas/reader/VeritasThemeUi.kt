package com.veritas.reader


import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.veritas.reader.ui.bookFace


internal val LocalVeritasPackId = staticCompositionLocalOf { VeritasThemePackCatalog.DEFAULT_ID }

object VeritasPackStyle {
    /** Shared layout identity used by real screens as well as the pack previews. */
    fun navigationHeight(packId: String, showLabels: Boolean): androidx.compose.ui.unit.Dp {
        return if (showLabels) 60.dp else 54.dp
    }

    @Composable
    fun navigationHeight(showLabels: Boolean = true): androidx.compose.ui.unit.Dp =
        navigationHeight(currentPackId(), showLabels)

    fun cardInset(packId: String): androidx.compose.ui.unit.Dp = when (VeritasThemePackCatalog.normalizePackId(packId)) {
        "one_ui" -> 18.dp
        "material_you" -> 16.dp
        "liquid_glass" -> 14.dp
        else -> 16.dp
    }

    internal val libraryPlayerHeight = 58.dp
    internal const val readerPlayerHeightDp = 52

    internal fun readerPlayerCornerRadius(packId: String): androidx.compose.ui.unit.Dp =
        when (VeritasThemePackCatalog.normalizePackId(packId)) {
            "one_ui" -> 20.dp
            "material_you", "liquid_glass" -> 32.dp
            else -> 28.dp
        }

    fun chromeElevation(packId: String): androidx.compose.ui.unit.Dp = when (VeritasThemePackCatalog.normalizePackId(packId)) {
        "liquid_glass" -> 6.dp
        "one_ui" -> 5.dp
        "material_you" -> 3.dp
        else -> 0.dp // Neumorphic draws its own relief.
    }

    fun playerSurfaceColorForPack(scheme: ColorScheme, packId: String, opaque: Boolean = false): Color {
        // Dark controls share the neutral card plane. Accents belong to their actions.
        if (opaque || scheme.background.luminance() < .3f) return scheme.surface
        return when (VeritasThemePackCatalog.normalizePackId(packId)) {
            "material_you" -> scheme.tertiaryContainer.copy(alpha = chromeOpacity(packId))
            "one_ui" -> scheme.surfaceContainerHigh.copy(alpha = chromeOpacity(packId))
            "liquid_glass" -> scheme.surface.copy(alpha = playerOpacity(packId))
            else -> scheme.surface.copy(alpha = chromeOpacity(packId))
        }
    }

    @Composable
    fun playerSurfaceColor(scheme: ColorScheme): Color = playerSurfaceColorForPack(
        scheme, currentPackId(), VeritasThemeState.reduceTransparency || VeritasThemeState.themeId.contains("high_contrast")
    )

    fun chromeOpacity(packId: String): Float = when (VeritasThemePackCatalog.normalizePackId(packId)) {
        "liquid_glass" -> 0.36f
        // Without a blur behind it, a see-through bar only mixes the page's words with its own.
        else -> 1f
    }

    fun playerOpacity(packId: String): Float =
        if (VeritasThemePackCatalog.normalizePackId(packId) == "liquid_glass") .32f else chromeOpacity(packId)

    /** AMOLED keeps the page black; only accessibility choices disable chrome blur. */
    @Composable
    fun glassChromeEnabled(): Boolean = (currentPackId() == "liquid_glass" || VeritasThemeState.glassFloatingControls) &&
        !VeritasThemeState.reduceTransparency && !VeritasThemeState.themeId.contains("high_contrast")

    @Composable
    fun currentPackId(): String = VeritasThemePackCatalog.normalizePackId(LocalVeritasPackId.current)

    @Composable
    fun cardShape(): RoundedCornerShape = when (currentPackId()) {
        "material_you" -> RoundedCornerShape(28.dp)
        "liquid_glass" -> RoundedCornerShape(34.dp)
        "one_ui" -> RoundedCornerShape(26.dp)
        else -> RoundedCornerShape(24.dp)
    }

    @Composable
    fun sheetShape(): RoundedCornerShape {
        val radius = navigationCornerRadius()
        return RoundedCornerShape(topStart = radius, topEnd = radius)
    }

    /** Every page's header is the page itself, so tabs, settings and the PDF viewer line up. */
    @Suppress("UNUSED_PARAMETER")
    fun headerColorForPack(scheme: ColorScheme, packId: String): Color = scheme.background

    @Composable
    fun headerColor(scheme: ColorScheme): Color =
        if (com.veritas.reader.ui.kit.VernMaterial.glass()) Color.Transparent else headerColorForPack(scheme, currentPackId())

    @Composable
    fun panelColor(scheme: ColorScheme): Color = when (currentPackId()) {
        "material_you" -> scheme.surfaceContainer
        "one_ui" -> scheme.surfaceContainer
        "liquid_glass" -> scheme.surfaceContainerLow.copy(alpha = surfaceAlpha())
        else -> scheme.surface
    }

    @Composable
    fun compactShape(): RoundedCornerShape = when (currentPackId()) {
        "material_you" -> RoundedCornerShape(28.dp)
        "liquid_glass" -> RoundedCornerShape(28.dp)
        "one_ui" -> RoundedCornerShape(18.dp)
        else -> RoundedCornerShape(18.dp)
    }

    @Composable
    fun chipShape(): RoundedCornerShape = when (currentPackId()) {
        "material_you" -> RoundedCornerShape(50)
        "liquid_glass" -> RoundedCornerShape(50)
        "one_ui" -> RoundedCornerShape(16.dp)
        else -> RoundedCornerShape(14.dp)
    }

    /** Fields share the button corner, except where that is a pill, which would cut into several lines. */
    @Composable
    fun fieldShape(): RoundedCornerShape = when (currentPackId()) {
        "material_you", "liquid_glass" -> RoundedCornerShape(20.dp)
        else -> chipShape()
    }

    @Composable
    fun surfaceAlpha(): Float {
        val scheme = MaterialTheme.colorScheme
        val isDark = scheme.background.luminance() < 0.3f
        val highContrast = VeritasThemeState.themeId.contains("high_contrast")
        if (VeritasThemeState.reduceTransparency || highContrast || (isDark && (VeritasThemeState.amoledMode || VeritasThemeCatalog.normalizeThemeId(VeritasThemeState.themeId) == "amoled"))) return 1.0f
        val pack = currentPackId()
        if (pack == "liquid_glass") return if (isDark) 0.85f else 0.92f
        if (!isDark) return 1.0f
        return when (pack) {
            "one_ui" -> 0.96f
            "material_you" -> 0.92f
            else -> 1.0f
        }
    }

    @Composable
    fun navigationCornerRadius(): androidx.compose.ui.unit.Dp = when (currentPackId()) {
        "material_you", "liquid_glass" -> 34.dp
        "one_ui" -> 28.dp
        else -> 26.dp
    }

    @Composable
    fun bottomNavShape(): RoundedCornerShape {
        val radius = navigationCornerRadius()
        return RoundedCornerShape(topStart = radius, topEnd = radius, bottomStart = 0.dp, bottomEnd = 0.dp)
    }

    @Composable
    fun bottomNavPadding(): androidx.compose.ui.unit.Dp = 0.dp

    @Composable
    fun backgroundBrush(colorScheme: ColorScheme): Brush {
        val dark = colorScheme.background.luminance() < 0.3f
        val highContrastBlack = VeritasThemeState.themeId.contains("high_contrast") || VeritasThemeCatalog.normalizeThemeId(VeritasThemeState.themeId) == "amoled"
        if (dark && (VeritasThemeState.amoledMode || highContrastBlack)) {
            return SolidColor(Color.Black)
        }
        // Relief only reads when the card and the page are the same material.
        if (currentPackId() == VeritasThemePackCatalog.NEUMORPHIC) return SolidColor(colorScheme.background)
        if (com.veritas.reader.ui.kit.VernMaterial.glass()) return remember(colorScheme) { com.veritas.reader.ui.kit.glassPageBrush(colorScheme) }
        if (currentPackId() == "material_you" || currentPackId() == "one_ui") return SolidColor(colorScheme.background)
        if (dark) {
            val base = colorScheme.background
            val shaded = blendColors(base, colorScheme.surface, 0.24f)
            val themeTint = blendColors(base, colorScheme.primary, 0.045f)
            return Brush.verticalGradient(listOf(base, shaded, themeTint, base))
        }
        return SolidColor(colorScheme.background)
    }

    @Composable
    fun label(): String = VeritasThemePackCatalog.displayName(currentPackId())
}


// Swatches are the theme's REAL scheme values — [background, primary, key accent] —
// so what the picker shows is exactly what the app paints once the theme is applied.
fun themePreviewColors(themeId: String): List<Color> {
    return when (VeritasThemeCatalog.normalizeThemeId(themeId)) {
        "light" -> listOf(Color(0xFFF8F9F8), Color(0xFF1F5C47), Color(0xFF9C3F57))
        "neon" -> listOf(Color(0xFF08090C), Color(0xFF6FD3E3), Color(0xFF7FD6A4))
        "dark_high_contrast" -> listOf(Color.Black, Color.White, Color(0xFFFFD400))
        "white_high_contrast" -> listOf(Color.White, Color.Black, Color(0xFF004B65))
        "amoled" -> listOf(Color.Black, Color(0xFF90CAF9), Color(0xFF80CBC4))
        "bw_gradient_light" -> listOf(Color(0xFFFAFAFA), Color(0xFF111111), Color(0xFF707070))
        "bw_gradient_dark" -> listOf(Color(0xFF050505), Color(0xFFF2F2F2), Color(0xFF9A9A9A))
        "bw_gradient_system" -> listOf(Color(0xFFFAFAFA), Color(0xFF050505), Color(0xFF707070))
        "github_light", "one_light" -> listOf(Color(0xFFFAFAFA), Color(0xFF4078F2), Color(0xFF50A14F))
        "github_dark", "one_dark_pro" -> listOf(Color(0xFF0D1117), Color(0xFF58A6FF), Color(0xFF3FB950))
        "github_system" -> listOf(Color(0xFFFAFAFA), Color(0xFF0D1117), Color(0xFF58A6FF))
        "dracula_light" -> listOf(Color(0xFFF8F7FA), Color(0xFF7D4EBA), Color(0xFFC72C76))
        "dracula" -> listOf(Color(0xFF282A36), Color(0xFFBD93F9), Color(0xFFFF79C6))
        "dracula_system" -> listOf(Color(0xFFF8F7FA), Color(0xFF282A36), Color(0xFFBD93F9))
        "material_you" -> listOf(Color(0xFFFFFBFE), Color(0xFF6750A4), Color(0xFF7D5260))
        "midnight_light" -> listOf(Color(0xFFF8FAFC), Color(0xFF4338CA), Color(0xFF0E7490))
        "midnight_dark" -> listOf(Color(0xFF0F172A), Color(0xFFA79BFF), Color(0xFF9BD8E0))
        "midnight_system" -> listOf(Color(0xFFF8FAFC), Color(0xFF0F172A), Color(0xFFA79BFF))
        "dark" -> listOf(Color(0xFF151515), Color(0xFF93CDB4), Color(0xFFE5A0B1))
        "system" -> listOf(Color(0xFFF8F9F8), Color(0xFF151515), Color(0xFF1F5C47))
        else -> listOf(Color(0xFF151515), Color(0xFF93CDB4), Color(0xFFE5A0B1))
    }
}


@Composable
fun AnnotationPill(label: String) {
    Box(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun AnnotationPill(icon: androidx.compose.ui.graphics.vector.ImageVector, contentDescription: String) {
    Box(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
    }
}


internal fun blendColors(color1: Color, color2: Color, ratio: Float): Color {
    val r = color1.red * (1f - ratio) + color2.red * ratio
    val g = color1.green * (1f - ratio) + color2.green * ratio
    val b = color1.blue * (1f - ratio) + color2.blue * ratio
    return Color(r, g, b, 1f)
}

internal fun adaptColorScheme(base: ColorScheme, palette: androidx.palette.graphics.Palette, isLight: Boolean): ColorScheme {
    val dominantColor = Color(palette.getDominantColor(base.primary.toArgb()))
    val vibrantColor = Color(palette.getVibrantColor(base.primary.toArgb()))
    Color(palette.getDarkVibrantColor(base.primary.toArgb()))
    val lightVibrant = Color(palette.getLightVibrantColor(base.primary.toArgb()))
    val muted = Color(palette.getMutedColor(base.secondary.toArgb()))

    return if (!isLight) {
        val bgTint = blendColors(dominantColor, base.background, 0.88f)
        val surfTint = blendColors(dominantColor, base.surface, 0.88f)
        val surfVarTint = blendColors(dominantColor, base.surfaceVariant, 0.88f)

        base.copy(
            primary = if (vibrantColor != base.primary) vibrantColor else lightVibrant,
            primaryContainer = blendColors(dominantColor, base.primaryContainer, 0.7f),
            secondary = if (muted != base.secondary) muted else dominantColor,
            secondaryContainer = blendColors(dominantColor, base.secondaryContainer, 0.8f),
            background = bgTint,
            surface = surfTint,
            surfaceVariant = surfVarTint
        )
    } else {
        val bgTint = blendColors(dominantColor, base.background, 0.93f)
        val surfTint = blendColors(dominantColor, base.surface, 0.95f)
        val surfVarTint = blendColors(dominantColor, base.surfaceVariant, 0.93f)

        base.copy(
            primary = if (vibrantColor != base.primary) vibrantColor else dominantColor,
            primaryContainer = blendColors(dominantColor, base.primaryContainer, 0.85f),
            secondary = if (muted != base.secondary) muted else dominantColor,
            secondaryContainer = blendColors(dominantColor, base.secondaryContainer, 0.9f),
            background = bgTint,
            surface = surfTint,
            surfaceVariant = surfVarTint
        )
    }
}

@Composable
internal fun VeritasTheme(systemBarColor: Color? = null, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val selectedTheme = VeritasThemeCatalog.normalizeThemeId(VeritasThemeState.themeId)
    val selectedPack = VeritasThemePackCatalog.normalizePackId(VeritasThemeState.themePackId)
    val reduceMotion = VeritasThemeState.reduceMotion

    val resolvedTheme = VeritasThemeCatalog.resolveConcreteThemeId(
        themeId = selectedTheme,
        systemInDarkTheme = isSystemInDarkTheme()
    )

    val isLight = !VeritasThemeCatalog.isDark(resolvedTheme)

    val activeDocId = VeritasThemeState.activeDocumentId
    val adaptiveCover = VeritasThemeState.adaptiveCover
    var coverPalette by remember(activeDocId) { mutableStateOf<androidx.palette.graphics.Palette?>(null) }

    LaunchedEffect(activeDocId, adaptiveCover) {
        if (adaptiveCover && activeDocId != null) {
            val palette = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val file = CoverExtractor.coverFile(context, activeDocId)
                if (file != null && file.exists()) {
                    runCatching {
                        // A small copy is enough to pick colours; the full cover can be several megapixels.
                        val bmp = BookCoverLoader.decodeLarge(maxSide = 200) { file.inputStream() }
                        if (bmp != null) androidx.palette.graphics.Palette.from(bmp).generate().also { bmp.recycle() } else null
                    }.getOrNull()
                } else null
            }
            coverPalette = palette
        } else {
            coverPalette = null
        }
    }

    val wallpaper = wallpaperScheme(context, selectedPack, resolvedTheme, !isLight, VeritasThemeState.wallpaperColors)
    val baseColorScheme = veritasColorScheme(resolvedTheme, context)
    val palette = coverPalette

    val blendedColorScheme = if (adaptiveCover && palette != null) {
        adaptColorScheme(baseColorScheme, palette, isLight)
    } else {
        baseColorScheme
    }

    val colorScheme = wallpaper ?: veritasAppearanceColorScheme(
        base = blendedColorScheme,
        packId = selectedPack,
        themeId = resolvedTheme,
        amoledMode = VeritasThemeState.amoledMode,
        customAccentColor = VeritasThemeState.customAccentColor
    )

    val isAmoled = !isLight && (VeritasThemeState.amoledMode || resolvedTheme == "amoled")

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val statusBarColor = systemBarColor ?: VeritasPackStyle.headerColorForPack(colorScheme, selectedPack)
                val navBarColor = systemBarColor ?: if (isAmoled) Color.Black else if (!isLight) colorScheme.background else colorScheme.surface
                updateVeritasSystemBarProtection(window, statusBarColor.toArgb(), navBarColor.toArgb())
                val isLightStatusBar = statusBarColor.luminance() > 0.45f
                val isLightNavBar = navBarColor.luminance() > 0.45f
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = isLightStatusBar
                insetsController.isAppearanceLightNavigationBars = isLightNavBar
            }
        }
    }

    val uiFont = com.veritas.reader.ui.VeritasUiFont.fromId(VeritasThemeState.uiFontId)
    androidx.compose.runtime.CompositionLocalProvider(LocalVeritasPackId provides selectedPack) {
        androidx.compose.runtime.CompositionLocalProvider(
            com.veritas.reader.ui.LocalVeritasMotion provides
                remember(reduceMotion) { com.veritas.reader.ui.VeritasMotionScheme(reduceMotion) }
        ) {
            MaterialTheme(
                colorScheme = colorScheme,
                typography = remember(uiFont, selectedPack) {
                    veritasPackTypography(com.veritas.reader.ui.veritasTypography(uiFont), selectedPack)
                },
                shapes = veritasPackShapes(selectedPack),
                content = {
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.material3.LocalContentColor provides colorScheme.onBackground,
                        com.veritas.reader.ui.screens.LocalVernBookFace provides uiFont.bookFace()
                    ) { com.veritas.reader.ui.kit.VernGlassWindow { content() } }
                }
            )
        }
    }
}

internal fun veritasPackTypography(base: androidx.compose.material3.Typography, packId: String): androidx.compose.material3.Typography {
    return platformTypography(base, packId, VeritasThemeState.uiFontId)
}

internal fun veritasPackShapes(packId: String): Shapes {
    return when (VeritasThemePackCatalog.normalizePackId(packId)) {
        "material_you" -> Shapes(
            extraSmall = RoundedCornerShape(14.dp),
            small = RoundedCornerShape(20.dp),
            medium = RoundedCornerShape(28.dp),
            large = RoundedCornerShape(34.dp),
            extraLarge = RoundedCornerShape(44.dp)
        )

        "liquid_glass" -> Shapes(
            extraSmall = RoundedCornerShape(14.dp),
            small = RoundedCornerShape(20.dp),
            medium = RoundedCornerShape(28.dp),
            large = RoundedCornerShape(34.dp),
            extraLarge = RoundedCornerShape(44.dp)
        )

        "one_ui" -> Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(14.dp),
            medium = RoundedCornerShape(22.dp),
            large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(38.dp)
        )

        else -> Shapes(
            extraSmall = RoundedCornerShape(10.dp),
            small = RoundedCornerShape(14.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(30.dp)
        )
    }
}

/**
 * Neumorphic clay. Page and cards share one mid-tone, because a highlight needs something darker
 * than white and a shadow something lighter than black. The theme keeps its hue and accents; only
 * the neutrals change, and the quieter ink is darkened until it is readable on them.
 */
internal fun veritasSoftScheme(base: ColorScheme, amoled: Boolean): ColorScheme {
    val dark = base.background.luminance() < .3f
    val clay = when {
        dark && amoled -> Color.Black
        dark -> blendColors(Color(0xFF26282D), base.primary, .035f)
        // One cool, neutral clay whatever the accent, as in design-refs/neumorphic (owner, 15 December 2026); the
        // theme shows in its accents only.
        else -> blendColors(Color(0xFFE6E9EF), base.primary, .02f)
    }
    // A black page cannot show a shadow, so cards there are lifted by tone as well.
    val card = if (dark && amoled) blendColors(Color(0xFF15161A), base.primary, .03f) else clay
    val lifted = blendColors(card, Color.White, if (dark) .035f else .30f)
    val sunk = blendColors(card, Color.Black, if (dark) .16f else .045f)
    // Soft slate ink rather than black, which looks cut out of clay.
    val ink = if (dark) Color(0xFFF1F1F3) else blendColors(Color(0xFF2F3440), base.onSurface, .2f)
    val quiet = com.veritas.reader.ui.kit.readableInk(
        if (dark) Color(0xFFB9BCC4) else Color(0xFF6B7180), sunk, 4.6f)
    fun tint(color: Color) = blendColors(card, color, if (dark) .20f else .16f)
    return veritasReadableInk(base.copy(
        background = clay, onBackground = ink, surface = card, onSurface = ink,
        surfaceDim = sunk, surfaceBright = lifted, surfaceVariant = sunk, onSurfaceVariant = quiet,
        surfaceContainerLowest = clay, surfaceContainerLow = card, surfaceContainer = card,
        surfaceContainerHigh = card, surfaceContainerHighest = lifted, surfaceTint = Color.Transparent,
        primaryContainer = tint(base.primary), onPrimaryContainer = ink,
        secondaryContainer = tint(base.secondary), onSecondaryContainer = ink,
        tertiaryContainer = tint(base.tertiary), onTertiaryContainer = ink,
        outline = blendColors(card, ink, .38f), outlineVariant = blendColors(card, ink, .12f)
    ))
}

internal fun veritasAmoledColorScheme(base: ColorScheme): ColorScheme = veritasDarkSurfaceScheme(base, true)

/** One quiet, theme-tinted neutral ladder. AMOLED moves the dark page tone onto cards. */
internal fun veritasDarkSurfaceScheme(base: ColorScheme, amoled: Boolean): ColorScheme {
    val page = blendColors(Color(0xFF141414), base.primary, .025f)
    val card = blendColors(Color(0xFF222222), base.primary, .035f)
    val raised = blendColors(Color(0xFF2B2B2B), base.primary, .04f)
    val ink = Color(0xFFF2F2F1)
    return veritasReadableInk(base.copy(
        background = if (amoled) Color.Black else page,
        onBackground = ink,
        surface = if (amoled) page else card,
        onSurface = ink,
        surfaceDim = if (amoled) Color.Black else page,
        surfaceBright = raised,
        surfaceContainerLowest = if (amoled) Color.Black else page,
        surfaceContainerLow = if (amoled) page else blendColors(page, card, .55f),
        surfaceContainer = if (amoled) page else card,
        surfaceContainerHigh = if (amoled) card else raised,
        surfaceContainerHighest = blendColors(raised, ink, .035f),
        surfaceVariant = if (amoled) card else raised,
        onSurfaceVariant = Color(0xFFBFC1C4),
        outline = blendColors(raised, ink, .24f),
        outlineVariant = blendColors(if (amoled) page else card, ink, .10f)
    ))
}

/** Keep each palette's preferred ink when readable, otherwise use a neutral contrast pair. */
internal fun veritasReadableInk(base: ColorScheme): ColorScheme {
    fun ink(background: Color, preferred: Color): Color {
        fun ratio(a: Color, b: Color): Float {
            val l1 = a.luminance(); val l2 = b.luminance()
            return (maxOf(l1, l2) + .05f) / (minOf(l1, l2) + .05f)
        }
        if (ratio(background, preferred) >= 4.5f) return preferred
        return if (ratio(background, Color.Black) >= ratio(background, Color.White)) Color.Black else Color.White
    }
    return base.copy(
        onPrimary = ink(base.primary, base.onPrimary),
        onSecondary = ink(base.secondary, base.onSecondary),
        onTertiary = ink(base.tertiary, base.onTertiary),
        onPrimaryContainer = ink(base.primaryContainer, base.onPrimaryContainer),
        onSecondaryContainer = ink(base.secondaryContainer, base.onSecondaryContainer),
        onTertiaryContainer = ink(base.tertiaryContainer, base.onTertiaryContainer),
        onError = ink(base.error, base.onError),
        onErrorContainer = ink(base.errorContainer, base.onErrorContainer)
    )
}

internal fun veritasPackColorScheme(base: ColorScheme, packId: String, themeId: String = "", amoledMode: Boolean = false): ColorScheme {
    val pack = VeritasThemePackCatalog.normalizePackId(packId)
    // Keep color identity and accessibility schemes separate from the component material.
    if (themeId.contains("high_contrast")) return base
    if (pack == VeritasThemePackCatalog.NEUMORPHIC) return veritasSoftScheme(base, amoledMode || themeId == "amoled")
    if (pack == "material_you") return materialYouScheme(base, amoledMode || themeId == "amoled")
    if (pack == "one_ui") return oneUiScheme(base)
    if (themeId == "amoled") return veritasDarkSurfaceScheme(base, true)
    val dark = base.background.luminance() < 0.3f
    // Glass transparency is controlled per surface, keeping text and dialogs opaque.
    return if (dark) veritasDarkSurfaceScheme(base, amoledMode) else veritasReadableInk(base)
}

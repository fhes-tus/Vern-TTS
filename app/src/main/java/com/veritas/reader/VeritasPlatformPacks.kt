package com.veritas.reader

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/*
 * The two packs named after a phone's own look follow that look.
 * Material You: one hue tints every surface, nothing casts a shadow, headlines are large and plain.
 * One UI: a grey (or black) page, white (or charcoal) groups, no tint, semibold headings.
 */

internal val supportsWallpaperColors: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** The wallpaper's own palette, when the reader asked for it and the pack and phone can show it. */
internal fun wallpaperScheme(context: Context, packId: String, themeId: String, dark: Boolean, wanted: Boolean): ColorScheme? {
    if (!wanted || !supportsWallpaperColors || VeritasThemePackCatalog.normalizePackId(packId) != "material_you" || themeId.contains("high_contrast")) return null
    return if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
}

internal fun materialYouScheme(base: ColorScheme, amoled: Boolean): ColorScheme {
    val hue = base.primary
    val second = base.secondary
    val third = base.tertiary
    val dark = base.background.luminance() < .3f
    fun tint(on: Color, amount: Float, with: Color = hue) = blendColors(on, with, amount)
    return veritasReadableInk(if (dark) {
        val page = if (amoled) Color.Black else tint(Color(0xFF131316), .045f)
        base.copy(
            background = page, onBackground = tint(Color(0xFFE6E1E6), .08f), surface = if (amoled) tint(Color(0xFF131316), .045f) else page,
            onSurface = tint(Color(0xFFE6E1E6), .08f), onSurfaceVariant = tint(Color(0xFFC9C5CC), .12f),
            surfaceDim = page, surfaceBright = tint(Color(0xFF313136), .06f), surfaceVariant = tint(Color(0xFF2E2E33), .08f),
            surfaceContainerLowest = if (amoled) Color.Black else tint(Color(0xFF0E0E11), .03f), surfaceContainerLow = tint(Color(0xFF1B1B1F), .06f),
            surfaceContainer = tint(Color(0xFF1F1F23), .07f), surfaceContainerHigh = tint(Color(0xFF29292E), .09f), surfaceContainerHighest = tint(Color(0xFF313136), .06f),
            primaryContainer = tint(Color(0xFF26262B), .34f), onPrimaryContainer = tint(Color.White, .22f),
            secondaryContainer = tint(Color(0xFF2A2A2F), .24f, second), onSecondaryContainer = tint(Color.White, .16f, second),
            tertiaryContainer = tint(Color(0xFF2A2A2F), .26f, third), onTertiaryContainer = tint(Color.White, .16f, third),
            outline = tint(Color(0xFF938F96), .12f), outlineVariant = tint(Color(0xFF47464C), .12f)
        )
    } else base.copy(
        background = tint(Color.White, .06f), onBackground = tint(Color(0xFF1B1B1F), .08f), surface = tint(Color.White, .06f),
        onSurface = tint(Color(0xFF1B1B1F), .08f), onSurfaceVariant = tint(Color(0xFF47464C), .12f),
        surfaceDim = tint(Color(0xFFDCDADF), .08f), surfaceBright = Color.White, surfaceVariant = tint(Color.White, .15f),
        surfaceContainerLowest = Color.White, surfaceContainerLow = tint(Color.White, .045f), surfaceContainer = tint(Color.White, .09f),
        surfaceContainerHigh = tint(Color.White, .12f), surfaceContainerHighest = tint(Color.White, .16f),
        primaryContainer = tint(Color.White, .26f), onPrimaryContainer = tint(hue, .62f, Color.Black),
        secondaryContainer = tint(Color.White, .22f, second), onSecondaryContainer = tint(second, .62f, Color.Black),
        tertiaryContainer = tint(Color.White, .24f, third), onTertiaryContainer = tint(third, .62f, Color.Black),
        outline = tint(Color(0xFF79767D), .12f), outlineVariant = tint(Color(0xFFCAC7CE), .12f)
    ))
}

internal fun oneUiScheme(base: ColorScheme): ColorScheme {
    val dark = base.background.luminance() < .3f
    fun tint(on: Color, amount: Float) = blendColors(on, base.primary, amount)
    return veritasReadableInk(if (dark) base.copy(
        background = Color.Black, onBackground = Color(0xFFFAFAFC), surface = Color(0xFF17171A), onSurface = Color(0xFFFAFAFC), onSurfaceVariant = Color(0xFFA6A8AE),
        surfaceDim = Color.Black, surfaceBright = Color(0xFF2B2B2F), surfaceVariant = Color(0xFF2B2B2F), surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF17171A), surfaceContainer = Color(0xFF1C1C1F), surfaceContainerHigh = Color(0xFF242428), surfaceContainerHighest = Color(0xFF2E2E33),
        primaryContainer = tint(Color(0xFF1C1C1F), .26f), onPrimaryContainer = Color(0xFFFAFAFC), secondaryContainer = Color(0xFF2B2B2F), onSecondaryContainer = Color(0xFFFAFAFC),
        outline = Color(0xFF5A5B61), outlineVariant = Color(0xFF303136)
    ) else base.copy(
        background = Color(0xFFF1F1F4), onBackground = Color(0xFF0B0B0D), surface = Color(0xFFF1F1F4), onSurface = Color(0xFF0B0B0D), onSurfaceVariant = Color(0xFF5E6067),
        surfaceDim = Color(0xFFE2E3E7), surfaceBright = Color.White, surfaceVariant = Color(0xFFE4E5E9), surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFAFAFC), surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFEDEEF1), surfaceContainerHighest = Color(0xFFE4E5E9),
        primaryContainer = tint(Color.White, .16f), onPrimaryContainer = Color(0xFF0B0B0D), secondaryContainer = Color(0xFFE4E5E9), onSecondaryContainer = Color(0xFF0B0B0D),
        outline = Color(0xFF9A9CA3), outlineVariant = Color(0xFFE2E3E7)
    ))
}

/** Headings in the phone's own typeface; the rest follows too unless the reader picked an app font. */
internal fun platformTypography(base: Typography, packId: String, fontId: String): Typography {
    val pack = VeritasThemePackCatalog.normalizePackId(packId)
    if (pack != "material_you" && pack != "one_ui") return base
    val one = pack == "one_ui"
    val chosen = fontId != ReaderSettings.DEFAULT_UI_FONT_ID
    fun TextStyle.head(size: Int, line: Int) = copy(
        fontFamily = if (chosen) base.bodyLarge.fontFamily else FontFamily.Default, fontSize = size.sp, lineHeight = line.sp,
        fontWeight = if (one) FontWeight.SemiBold else FontWeight.Normal, letterSpacing = 0.sp)
    fun TextStyle.text() = if (chosen) this else copy(fontFamily = FontFamily.Default)
    return Typography(
        displayLarge = base.displayLarge.head(40, 48), displayMedium = base.displayMedium.head(36, 44), displaySmall = base.displaySmall.head(32, 40),
        headlineLarge = base.headlineLarge.head(if (one) 27 else 30, 38), headlineMedium = base.headlineMedium.head(if (one) 22 else 24, 30), headlineSmall = base.headlineSmall.head(22, 28),
        titleLarge = base.titleLarge.head(if (one) 18 else 20, 26).copy(fontWeight = if (one) FontWeight.SemiBold else FontWeight.Medium),
        titleMedium = base.titleMedium.text(), titleSmall = base.titleSmall.text(),
        bodyLarge = base.bodyLarge.text(), bodyMedium = base.bodyMedium.text(), bodySmall = base.bodySmall.text(),
        labelLarge = base.labelLarge.text(), labelMedium = base.labelMedium.text(), labelSmall = base.labelSmall.text()
    )
}

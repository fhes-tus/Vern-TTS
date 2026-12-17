package com.veritas.reader

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** Packs keep their surfaces and shapes; custom colour supplies the shared accent roles. */
internal fun veritasAppearanceColorScheme(
    base: ColorScheme,
    packId: String,
    themeId: String,
    amoledMode: Boolean = false,
    customAccentColor: String = ""
): ColorScheme {
    val hex = normalizeCustomAccent(customAccentColor)
    // These two packs derive their surfaces from the accent, so it has to be in place first.
    if (hex.isNotEmpty() && !themeId.contains("high_contrast") && VeritasThemePackCatalog.normalizePackId(packId) in setOf("material_you", "one_ui")) {
        val accent = Color(0xFF000000L or hex.drop(1).toLong(16))
        return veritasPackColorScheme(base.copy(primary = accent, secondary = accent, tertiary = accent, surfaceTint = accent, inversePrimary = accent), packId, themeId, amoledMode)
    }
    val packed = veritasPackColorScheme(base, packId, themeId, amoledMode)
    if (hex.isEmpty() || themeId.contains("high_contrast")) return packed
    val seed = Color(0xFF000000L or hex.drop(1).toLong(16))
    val dark = packed.background.luminance() < .3f
    // Preserve the picker colour. Contrast correction belongs to the text drawn
    // on the accent, rather than silently replacing the user's chosen fill.
    val tinted = veritasReadableInk(packed.copy(
        primary = seed,
        secondary = seed,
        tertiary = seed,
        primaryContainer = blendColors(packed.surface, seed, if (dark) .24f else .18f),
        secondaryContainer = blendColors(packed.surface, seed, if (dark) .18f else .12f),
        tertiaryContainer = blendColors(packed.surface, seed, if (dark) .14f else .09f),
        surfaceTint = seed,
        inversePrimary = seed
    ))
    return if (dark && VeritasThemePackCatalog.normalizePackId(packId) != VeritasThemePackCatalog.NEUMORPHIC) veritasDarkSurfaceScheme(tinted, amoledMode || themeId == "amoled") else tinted
}

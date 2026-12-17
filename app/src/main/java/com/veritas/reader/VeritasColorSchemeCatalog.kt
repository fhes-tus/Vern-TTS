package com.veritas.reader

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

internal fun veritasColorScheme(themeId: String, context: Context): ColorScheme {
    val isSystemDark = try {
        (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    } catch (_: Exception) {
        false
    }
    val concreteId = VeritasThemeCatalog.resolveConcreteThemeId(themeId, isSystemDark)

    return when (concreteId) {
        // Paper: white pages, green-black ink and the green of a cloth binding. Covers bring the rest of
        // the colour, so the app itself spends its one accent only on actions, progress and the current choice.
        "light" -> lightColorScheme(
            primary = Color(0xFF1F5C47),          // Binding green
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFDCEAE3),
            onPrimaryContainer = Color(0xFF0B2E22),
            secondary = Color(0xFF4D5B55),        // Pencil grey
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE6EBE8),
            onSecondaryContainer = Color(0xFF18211D),
            tertiary = Color(0xFF9C3F57),         // Ribbon: bookmarks, streaks
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFF5E1E6),
            onTertiaryContainer = Color(0xFF42101F),
            background = Color(0xFFF8F9F8),
            onBackground = Color(0xFF17201C),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF17201C),
            surfaceVariant = Color(0xFFECEFED),
            onSurfaceVariant = Color(0xFF59635E),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF4F6F5),
            surfaceContainer = Color(0xFFEFF2F0),
            surfaceContainerHigh = Color(0xFFE9EDEA),
            surfaceContainerHighest = Color(0xFFE2E7E4),
            outline = Color(0xFFB4BDB8),
            outlineVariant = Color(0xFFDFE4E1),
            error = Color(0xFFB3261E),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFF9DEDC),
            onErrorContainer = Color(0xFF410E0B)
        )

        "neon" -> darkColorScheme(
            primary = Color(0xFF6FD3E3),          // Soft cyan
            onPrimary = Color(0xFF001B20),
            primaryContainer = Color(0xFF003844),
            onPrimaryContainer = Color(0xFFB8F5FF),
            secondary = Color(0xFF7FD6A4),        // Mint
            onSecondary = Color(0xFF00220E),
            secondaryContainer = Color(0xFF003D1A),
            onSecondaryContainer = Color(0xFF82FFBC),
            tertiary = Color(0xFFF08DB0),         // Pink
            onTertiary = Color(0xFF3B0018),
            tertiaryContainer = Color(0xFF5C0028),
            onTertiaryContainer = Color(0xFFFFB2D1),
            background = Color(0xFF08090C),       // Deep OLED Obsidian
            onBackground = Color(0xFFF0F6FC),
            surface = Color(0xFF10141B),          // Elevated Cyber Slate
            onSurface = Color(0xFFF0F6FC),
            surfaceVariant = Color(0xFF181F29),   // Smooth Cyber Container / Chip
            surfaceContainerLowest = Color(0xFF040507),
            surfaceContainerLow = Color(0xFF0C0F14),
            surfaceContainer = Color(0xFF10141B),
            surfaceContainerHigh = Color(0xFF161C24),
            surfaceContainerHighest = Color(0xFF1D242F),
            onSurfaceVariant = Color(0xFF8BA2B8), // Readable Neutral Cyber Gray
            outline = Color(0xFF263242),
            outlineVariant = Color(0xFF181F29)
        )

        "dark_high_contrast" -> darkColorScheme(
            primary = Color(0xFFFFFFFF),
            onPrimary = Color.Black,
            primaryContainer = Color(0xFFE2E2E2),
            onPrimaryContainer = Color.Black,
            secondary = Color(0xFFFFD400),
            secondaryContainer = Color(0xFF3A3000),
            onSecondaryContainer = Color(0xFFFFFFD1),
            tertiary = Color(0xFF00E5FF),
            tertiaryContainer = Color(0xFF003D44),
            onTertiaryContainer = Color(0xFFB8F5FF),
            background = Color(0xFF000000),
            onBackground = Color(0xFFFFFFFF),
            surface = Color(0xFF0A0A0A),
            onSurface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFF1D1D1D),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF050505),
            surfaceContainer = Color(0xFF0A0A0A),
            surfaceContainerHigh = Color(0xFF141414),
            surfaceContainerHighest = Color(0xFF1D1D1D),
            onSurfaceVariant = Color(0xFFE0E0E0),
            outline = Color(0xFFFFFFFF),
            outlineVariant = Color(0xFF666666)
        )

        "amoled" -> darkColorScheme(
            primary = Color(0xFF90CAF9),
            onPrimary = Color(0xFF003258),
            primaryContainer = Color(0xFF004881),
            onPrimaryContainer = Color(0xFFD1E4FF),
            secondary = Color(0xFF80CBC4),
            secondaryContainer = Color(0xFF004D40),
            onSecondaryContainer = Color(0xFFB2DFDB),
            tertiary = Color(0xFFCE93D8),
            tertiaryContainer = Color(0xFF4A148C),
            onTertiaryContainer = Color(0xFFE1BEE7),
            background = Color(0xFF000000),
            onBackground = Color(0xFFE2E2E2),
            surface = Color(0xFF000000),
            onSurface = Color(0xFFE2E2E2),
            surfaceVariant = Color(0xFF1C1F26),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF000000),
            surfaceContainer = Color(0xFF101216),
            surfaceContainerHigh = Color(0xFF181B20),
            surfaceContainerHighest = Color(0xFF22262D),
            onSurfaceVariant = Color(0xFFB0B0B0),
            outline = Color(0xFF444444),
            outlineVariant = Color(0xFF2B2E35)
        )

        "white_high_contrast" -> lightColorScheme(
            primary = Color(0xFF000000),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFDADADA),
            onPrimaryContainer = Color.Black,
            secondary = Color(0xFF004B65),
            secondaryContainer = Color(0xFFC8EFFF),
            onSecondaryContainer = Color(0xFF001E2B),
            tertiary = Color(0xFF6B3A00),
            tertiaryContainer = Color(0xFFFFDDB5),
            onTertiaryContainer = Color(0xFF2C1500),
            background = Color(0xFFFFFFFF),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFEFEFEF),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF7F7F7),
            surfaceContainer = Color(0xFFEFEFEF),
            surfaceContainerHigh = Color(0xFFE5E5E5),
            surfaceContainerHighest = Color(0xFFDADADA),
            onSurface = Color(0xFF000000),
            onSurfaceVariant = Color(0xFF202020),
            outline = Color(0xFF000000),
            outlineVariant = Color(0xFF333333)
        )

        "bw_gradient_light" -> lightColorScheme(
            primary = Color(0xFF111111),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE7E7E7),
            onPrimaryContainer = Color(0xFF111111),
            secondary = Color(0xFF4A4A4A),
            secondaryContainer = Color(0xFFF0F0F0),
            onSecondaryContainer = Color(0xFF161616),
            tertiary = Color(0xFF707070),
            tertiaryContainer = Color(0xFFE0E0E0),
            onTertiaryContainer = Color(0xFF111111),
            background = Color(0xFFFAFAFA),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFEDEDED),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF7F7F7),
            surfaceContainer = Color(0xFFF0F0F0),
            surfaceContainerHigh = Color(0xFFE8E8E8),
            surfaceContainerHighest = Color(0xFFDFDFDF),
            onSurface = Color(0xFF101010),
            onSurfaceVariant = Color(0xFF3F3F3F),
            outline = Color(0xFFB0B0B0),
            outlineVariant = Color(0xFFEDEDED)
        )

        "bw_gradient_dark" -> darkColorScheme(
            primary = Color(0xFFF2F2F2),
            onPrimary = Color(0xFF090909),
            primaryContainer = Color(0xFF2D2D2D),
            onPrimaryContainer = Color(0xFFF6F6F6),
            secondary = Color(0xFFC7C7C7),
            secondaryContainer = Color(0xFF1E1E1E),
            onSecondaryContainer = Color(0xFFEDEDED),
            tertiary = Color(0xFF9A9A9A),
            tertiaryContainer = Color(0xFF252525),
            onTertiaryContainer = Color(0xFFE0E0E0),
            background = Color(0xFF050505),
            onBackground = Color(0xFFF5F5F5),
            surface = Color(0xFF111111),
            onSurface = Color(0xFFF5F5F5),
            surfaceVariant = Color(0xFF242424),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF0B0B0B),
            surfaceContainer = Color(0xFF111111),
            surfaceContainerHigh = Color(0xFF1A1A1A),
            surfaceContainerHighest = Color(0xFF242424),
            onSurfaceVariant = Color(0xFFC9C9C9),
            outline = Color(0xFF404040),
            outlineVariant = Color(0xFF242424)
        )

        "github_light", "one_light" -> lightColorScheme(
            primary = Color(0xFF4078F2),          // Atom / One Light Blue
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE5EDFF),
            onPrimaryContainer = Color(0xFF0D328C),
            secondary = Color(0xFF50A14F),        // One Light Meadow Green
            secondaryContainer = Color(0xFFE6F4E6),
            onSecondaryContainer = Color(0xFF194D18),
            tertiary = Color(0xFFA626A4),         // One Light Mulberry
            tertiaryContainer = Color(0xFFFCEBFC),
            onTertiaryContainer = Color(0xFF4E074D),
            background = Color(0xFFFAFAFA),       // One Light Warm Platinum
            onBackground = Color(0xFF383A42),     // One Light Dark Charcoal
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF383A42),
            surfaceVariant = Color(0xFFEAEAEB),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF7F7F8),
            surfaceContainer = Color(0xFFF0F0F1),
            surfaceContainerHigh = Color(0xFFE5E5E6),
            surfaceContainerHighest = Color(0xFFDCDDDE),
            onSurfaceVariant = Color(0xFF696C77), // One Light Secondary Muted
            outline = Color(0xFFBDC0C4),
            outlineVariant = Color(0xFFE5E5E6)
        )

        "github_dark", "one_dark_pro" -> darkColorScheme(
            primary = Color(0xFF58A6FF),
            onPrimary = Color(0xFF0D1117),
            primaryContainer = Color(0xFF124391),
            onPrimaryContainer = Color(0xFFF0F6FC),
            secondary = Color(0xFF3FB950),
            secondaryContainer = Color(0xFF0D1117),
            onSecondaryContainer = Color(0xFF3FB950),
            tertiary = Color(0xFFFFA657),
            tertiaryContainer = Color(0xFF161B22),
            onTertiaryContainer = Color(0xFFFFD1A9),
            background = Color(0xFF0D1117),
            onBackground = Color(0xFFF0F6FC),
            surface = Color(0xFF161B22),
            onSurface = Color(0xFFF0F6FC),        // GitHub fg.default
            surfaceVariant = Color(0xFF21262D),
            surfaceContainerLowest = Color(0xFF090D12),
            surfaceContainerLow = Color(0xFF11161D),
            surfaceContainer = Color(0xFF161B22),
            surfaceContainerHigh = Color(0xFF1C2129),
            surfaceContainerHighest = Color(0xFF21262D),
            onSurfaceVariant = Color(0xFFC9D1D9), // GitHub fg.muted
            outline = Color(0xFF30363D),
            outlineVariant = Color(0xFF21262D)
        )

        "dracula_light" -> lightColorScheme(
            primary = Color(0xFF7D4EBA),          // Deep Dracula Purple (High contrast daylight)
            onPrimary = Color.White,
            primaryContainer = Color(0xFFEFE7FB), // Soft lilac purple
            onPrimaryContainer = Color(0xFF351B5A),
            secondary = Color(0xFF1E7E34),        // Dracula Forest Green
            secondaryContainer = Color(0xFFE1F5E8),
            onSecondaryContainer = Color(0xFF0D3E18),
            tertiary = Color(0xFFC72C76),         // Vibrant Dracula Pink / Magenta
            tertiaryContainer = Color(0xFFFDE8F1),
            onTertiaryContainer = Color(0xFF500827),
            background = Color(0xFFF8F7FA),       // Alabaster Lilac
            onBackground = Color(0xFF282A36),     // Classic Dracula Dark Slate text
            surface = Color(0xFFFFFFFF),          // Pure White Card
            onSurface = Color(0xFF282A36),        // High Contrast Dracula text
            surfaceVariant = Color(0xFFEDEAF2),   // Soft Lavender container
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF6F4F9),
            surfaceContainer = Color(0xFFF0EDF5),
            surfaceContainerHigh = Color(0xFFEAE5F0),
            surfaceContainerHighest = Color(0xFFE2DEEB),
            onSurfaceVariant = Color(0xFF6272A4), // Dracula Comment Blue-Slate
            outline = Color(0xFFCBD0E0),
            outlineVariant = Color(0xFFE4E7F0)
        )

        "dracula" -> darkColorScheme(
            primary = Color(0xFFBD93F9),          // Purple
            onPrimary = Color(0xFF282A36),
            primaryContainer = Color(0xFF2F3142),
            onPrimaryContainer = Color(0xFFF8F8F2),
            secondary = Color(0xFF50FA7B),        // Green
            secondaryContainer = Color(0xFF282A36),
            onSecondaryContainer = Color(0xFF50FA7B),
            tertiary = Color(0xFFFF79C6),         // Pink
            tertiaryContainer = Color(0xFF44475A),
            onTertiaryContainer = Color(0xFFFFB2D1),
            background = Color(0xFF282A36),
            onBackground = Color(0xFFF8F8F2),
            surface = Color(0xFF1E1F29),
            onSurface = Color(0xFFF8F8F2),
            surfaceVariant = Color(0xFF44475A),
            surfaceContainerLowest = Color(0xFF191A23),
            surfaceContainerLow = Color(0xFF21222C),
            surfaceContainer = Color(0xFF282A36),
            surfaceContainerHigh = Color(0xFF343746),
            surfaceContainerHighest = Color(0xFF44475A),
            onSurfaceVariant = Color(0xFF8E9AC9),
            outline = Color(0xFF6272A4),
            outlineVariant = Color(0xFF343746)
        )

        "material_you" -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val isSystemDark = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
                if (isSystemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                lightColorScheme(
                    primary = Color(0xFF6750A4),
                    onPrimary = Color.White,
                    primaryContainer = Color(0xFFEADDFF),
                    onPrimaryContainer = Color(0xFF21005D),
                    secondary = Color(0xFF625B71),
                    secondaryContainer = Color(0xFFE8DEF8),
                    onSecondaryContainer = Color(0xFF1D192B),
                    tertiary = Color(0xFF7D5260),
                    tertiaryContainer = Color(0xFFFFD8E4),
                    background = Color(0xFFFFFBFE),
                    surface = Color(0xFFFFFBFE),
                    surfaceVariant = Color(0xFFE7E0EC),
                    onSurface = Color(0xFF1C1B1F),
                    onSurfaceVariant = Color(0xFF49454F)
                )
            }
        }

        "midnight_light" -> lightColorScheme(
            primary = Color(0xFF4338CA),          // Stellar Indigo
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE0E7FF), // Soft Periwinkle
            onPrimaryContainer = Color(0xFF1E1B4B),
            secondary = Color(0xFF0E7490),        // Oceanic Cyan
            secondaryContainer = Color(0xFFCFFAFE),
            onSecondaryContainer = Color(0xFF155E75),
            tertiary = Color(0xFF6D28D9),         // Twilight Violet
            tertiaryContainer = Color(0xFFEDE9FE),
            onTertiaryContainer = Color(0xFF2E1065),
            background = Color(0xFFF8FAFC),       // Frosted Ice Slate
            onBackground = Color(0xFF0F172A),     // Midnight Navy text
            surface = Color(0xFFFFFFFF),          // Pure White
            onSurface = Color(0xFF0F172A),
            surfaceVariant = Color(0xFFE2E8F0),   // Soft Slate Container
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF8FAFC),
            surfaceContainer = Color(0xFFF1F5F9),
            surfaceContainerHigh = Color(0xFFE2E8F0),
            surfaceContainerHighest = Color(0xFFCBD5E1),
            onSurfaceVariant = Color(0xFF475569), // Slate 600
            outline = Color(0xFF94A3B8),
            outlineVariant = Color(0xFFE2E8F0)
        )

        "midnight_dark" -> darkColorScheme(
            primary = Color(0xFFA79BFF),
            onPrimary = Color(0xFF221656),
            primaryContainer = Color(0xFF261D50),
            onPrimaryContainer = Color(0xFFE6DFFF),
            secondary = Color(0xFFC9D6DF),
            secondaryContainer = Color(0xFF29333B),
            onSecondaryContainer = Color(0xFFE6EEF3),
            tertiary = Color(0xFF9BD8E0),
            tertiaryContainer = Color(0xFF164B54),
            onTertiaryContainer = Color(0xFFB8F5FF),
            background = Color(0xFF0F172A),
            onBackground = Color(0xFFF8FAFC),
            surface = Color(0xFF1E293B),
            onSurface = Color(0xFFF8FAFC),
            surfaceVariant = Color(0xFF334155),
            surfaceContainerLowest = Color(0xFF0A0F1D),
            surfaceContainerLow = Color(0xFF141E33),
            surfaceContainer = Color(0xFF1E293B),
            surfaceContainerHigh = Color(0xFF28354A),
            surfaceContainerHighest = Color(0xFF334155),
            onSurfaceVariant = Color(0xFF94A3B8),
            outline = Color(0xFF475569),
            outlineVariant = Color(0xFF1E293B)
        )

        // Lamplight: the same binding and ribbon, lightened until they read on #151515.
        else -> darkColorScheme(
            primary = Color(0xFF93CDB4),
            onPrimary = Color(0xFF0A2319),
            primaryContainer = Color(0xFF21382F),
            onPrimaryContainer = Color(0xFFD6EDE2),
            secondary = Color(0xFFB9C4BE),
            onSecondary = Color(0xFF1C2420),
            secondaryContainer = Color(0xFF2A312D),
            onSecondaryContainer = Color(0xFFE3E9E5),
            tertiary = Color(0xFFE5A0B1),
            onTertiary = Color(0xFF3B0F1C),
            tertiaryContainer = Color(0xFF42262E),
            onTertiaryContainer = Color(0xFFF8DDE4),
            background = Color(0xFF151515),
            onBackground = Color(0xFFEFF2F0),
            surface = Color(0xFF1E1F1E),
            onSurface = Color(0xFFEFF2F0),
            surfaceVariant = Color(0xFF282A29),
            onSurfaceVariant = Color(0xFFAEB7B2),
            surfaceContainerLowest = Color(0xFF111111),
            surfaceContainerLow = Color(0xFF191A19),
            surfaceContainer = Color(0xFF1E1F1E),
            surfaceContainerHigh = Color(0xFF242625),
            surfaceContainerHighest = Color(0xFF2C2E2D),
            outline = Color(0xFF454A47),
            outlineVariant = Color(0xFF2C2E2D),
            error = Color(0xFFF2B8B5),
            onError = Color(0xFF601410),
            errorContainer = Color(0xFF5C1D18),
            onErrorContainer = Color(0xFFF9DEDC)
        )
    }
}

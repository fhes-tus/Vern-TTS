package com.veritas.reader

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.ColorScheme

/** Resolve persisted appearance once for native reader chrome, dialogs and paper. */
internal fun veritasReaderColorScheme(settings: ReaderSettings, context: Context): ColorScheme {
    val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val themeId = VeritasThemeCatalog.resolveConcreteThemeId(settings.themeId, systemDark)
    wallpaperScheme(context, settings.themePackId, themeId, VeritasThemeCatalog.isDark(themeId), settings.wallpaperColors)?.let { return it }
    return veritasAppearanceColorScheme(
        base = veritasColorScheme(themeId, context),
        packId = settings.themePackId,
        themeId = themeId,
        amoledMode = settings.amoledMode,
        customAccentColor = settings.customAccentColor
    )
}

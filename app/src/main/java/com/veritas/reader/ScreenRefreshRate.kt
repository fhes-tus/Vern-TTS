package com.veritas.reader

import android.app.Activity
import android.os.PowerManager
import android.view.Display
import androidx.core.content.getSystemService

/** The fastest mode at the resolution in use, or 0 (no preference) when the screen has only one speed. */
internal fun fastestModeId(current: ScreenMode, supported: List<ScreenMode>): Int {
    val modes = supported.filter { it.width == current.width && it.height == current.height }
    val fastest = modes.maxByOrNull { it.refreshRate } ?: return 0
    return if (modes.any { it.refreshRate < fastest.refreshRate - 1f }) fastest.id else 0
}

internal data class ScreenMode(val id: Int, val width: Int, val height: Int, val refreshRate: Float)

private fun Display.Mode.asScreenMode() = ScreenMode(modeId, physicalWidth, physicalHeight, refreshRate)

/**
 * Asks Android for the screen's fastest refresh rate. It is a preference: Android can still lower the rate for heat or
 * the person's own display setting. Battery saver is left alone.
 */
@Suppress("DEPRECATION")
internal fun Activity.preferFastestRefreshRate() {
    runCatching {
        val screen = windowManager.defaultDisplay ?: return
        val saving = getSystemService<PowerManager>()?.isPowerSaveMode == true
        val wanted = if (saving) 0 else fastestModeId(screen.mode.asScreenMode(), screen.supportedModes.map { it.asScreenMode() })
        if (window.attributes.preferredDisplayModeId != wanted)
            window.attributes = window.attributes.apply { preferredDisplayModeId = wanted }
    }
}

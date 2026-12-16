package com.veritas.reader

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import com.veritas.reader.ui.screens.AudioCoverCache

/**
 * Gives memory back when Android asks. When Vern's screens are hidden and nothing is playing,
 * the voice preview model, decoded pages and covers are released; they are rebuilt when shown
 * again. While a book plays, only the caches playback does not use are dropped.
 */
internal object AppMemory {
    @Volatile private var installed = false
    @Volatile var lowRam = false
        private set

    fun install(context: Context) {
        if (installed) return
        installed = true
        val app = context.applicationContext
        FreeSpace.remember(app)
        lowRam = (app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
        BookCoverLoader.fitToDevice(lowRam)
        app.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            override fun onLowMemory() = release()
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) release()
            }
        })
    }

    private fun release() {
        BookCoverLoader.clearMemory()
        AudioCoverCache.clear()
        DocumentPageImageLoader.clear()
        if (PlaybackStateStore.isPlaying || PlaybackStateStore.isPreparing) return
        VoiceManager.releasePreviewEngine()
        ReaderTextModelCache.trimTo(1)
    }
}

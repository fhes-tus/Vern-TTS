package com.veritas.reader

import android.app.Activity
import android.graphics.drawable.Animatable
import android.os.Build
import android.provider.Settings
import android.widget.ImageView
import android.animation.ValueAnimator
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator

/** Keeps the start picture until the library is [ready], so that the first page seen is the reader's own. Never for long: a slow start goes on without it. */
internal fun Activity.holdFirstFrame(ready: () -> Boolean) {
    val page = findViewById<View>(android.R.id.content)
    val until = SystemClock.uptimeMillis() + 2_000
    page.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            if (!ready() && SystemClock.uptimeMillis() < until) return false
            page.viewTreeObserver.removeOnPreDrawListener(this)
            return true
        }
    })
}

/** The page settles into place while the start picture leaves it. */
private fun Activity.settlePage(duration: Long) {
    val page = findViewById<View>(android.R.id.content) ?: return
    page.scaleX = 1.05f; page.scaleY = 1.05f
    page.animate().scaleX(1f).scaleY(1f).setDuration(duration).setInterpolator(DecelerateInterpolator(1.6f)).start()
}

/** Animate the very first Android splash icon instead of replaying a second logo screen. */
internal fun Activity.configureVernSystemSplash(settings: ReaderSettings) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    splashScreen.setOnExitAnimationListener { view ->
        val reduce = settings.reduceMotion || settings.splashAnimation == "none" ||
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        if (reduce || isFinishing || isDestroyed) {
            ((view.iconView as? ImageView)?.drawable as? Animatable)?.stop()
            view.remove()
        } else {
            val icon = view.iconView
            if (settings.splashAnimation == "fade" || settings.splashAnimation == "rise") {
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = VernStartupMotion.duration(settings.splashAnimation).toLong()
                    interpolator = AccelerateDecelerateInterpolator()
                    addUpdateListener {
                        val p = it.animatedValue as Float
                        val pose = VernStartupMotion.exitPose(settings.splashAnimation, p)
                        if (settings.splashAnimation == "fade") view.alpha = pose.alpha
                        else {
                            icon?.alpha = pose.alpha
                            icon?.translationY = pose.liftDp * resources.displayMetrics.density
                            icon?.scaleX = pose.scale
                            icon?.scaleY = pose.scale
                            view.alpha = (1f - (p - .35f).coerceAtLeast(0f) / .65f).coerceIn(0f, 1f)
                        }
                        if (p >= 1f) view.remove()
                    }
                    start()
                }
                settlePage(VernStartupMotion.duration(settings.splashAnimation).toLong())
                return@setOnExitAnimationListener
            }
            val started = view.iconAnimationStart?.toEpochMilli() ?: System.currentTimeMillis()
            val duration = view.iconAnimationDuration?.toMillis()?.takeIf { it > 0L } ?: 950L
            val remaining = (duration - (System.currentTimeMillis() - started)).coerceIn(0L, 950L)
            view.postDelayed({
                if (isFinishing || isDestroyed) view.remove()
                else {
                    settlePage(420)
                    view.animate().alpha(0f).setDuration(260).withEndAction { view.remove() }.start()
                }
            }, remaining)
        }
    }
}

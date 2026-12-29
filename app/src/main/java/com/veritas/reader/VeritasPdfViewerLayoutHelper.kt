package com.veritas.reader

import android.annotation.SuppressLint
import android.animation.ValueAnimator
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.animation.doOnEnd
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

private class PdfControlButton(context: android.content.Context) : androidx.appcompat.widget.AppCompatTextView(context) {
    override fun getAccessibilityClassName(): CharSequence = android.widget.Button::class.java.name
}

internal fun VeritasPdfViewerActivity.buildLayout(title: String) {
        // FrameLayout so the PDF stays full-screen underneath and the bars float OVER it — sliding them away never
        // resizes or jumps the document. The bars are the Compose bars shared with the original view (owner approved,
        // 15 December 2026, PdfViewerChrome.kt); they sit in plain containers so showChrome/hideChrome keep working.
        val root = VernFoldFrameLayout(this).apply {
            setBackgroundColor(colorBackground)
        }
        pdfChrome.landscape.value = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        pdfChrome.tone.value = paperToneMode
        pdfChrome.swipe.value = pdfChromeSettings.pdfNavigationMode == "swipe"
        pdfChrome.sync.value = isSyncEnabled

        val toolbar = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP)
            addView(pdfTopBar(title), FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        toolbarChrome = toolbar

        fragmentContainer = PdfPaperLayout(this).apply {
            id = R.id.pdf_fragment_container
            // Paper starts white; applyPaperToneMode owns its single color filter.
            setBackgroundColor(Color.WHITE)
            setOnTouchListener { _, event ->
                handleDocumentChromeTouch(this, event)
                false
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val controlsOuter = FrameLayout(this).apply {
            addView(pdfDock())
        }
        bottomChrome = controlsOuter
        placePdfDock()

        root.addView(fragmentContainer)
        root.addView(toolbar)
        root.addView(controlsOuter)
        setContentView(root)
        configureSystemBars()
        ViewCompat.requestApplyInsets(root)
        // Minimized chrome is the default. INVISIBLE (not GONE) so the bars are
        // measured on the first layout pass and can slide in from their real heights.
        listOfNotNull(toolbarChrome, bottomChrome).forEach { it.visibility = View.INVISIBLE }
    }

    /**
     * The dock's place: along the bottom in portrait, standing upright at the right edge in landscape
     * (owner, 16 December 2026). Called when the viewer is built and whenever the phone turns.
     */
    internal fun VeritasPdfViewerActivity.placePdfDock() {
        val dock = bottomChrome as? FrameLayout ?: return
        val landscape = pdfChrome.landscape.value
        val wrap = FrameLayout.LayoutParams.WRAP_CONTENT
        val match = FrameLayout.LayoutParams.MATCH_PARENT
        dock.layoutParams = if (landscape) FrameLayout.LayoutParams(wrap, match, Gravity.END or Gravity.CENTER_VERTICAL)
            else FrameLayout.LayoutParams(match, wrap, Gravity.BOTTOM)
        dock.getChildAt(0)?.layoutParams = if (landscape) FrameLayout.LayoutParams(wrap, match) else FrameLayout.LayoutParams(match, wrap)
        dock.translationX = 0f
        dock.translationY = 0f
        updatePdfSwipeViewport()
    }

    internal fun VeritasPdfViewerActivity.configureSystemBars() {
        updateVeritasSystemBarProtection(window, colorToolbar, colorBackground)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = isLightTheme
        controller.isAppearanceLightNavigationBars = isLightTheme
    }

    internal fun VeritasPdfViewerActivity.showFallback(message: String) {
        val root = VernFoldFrameLayout(this).apply {
            setBackgroundColor(colorBackground)
            setContentPadding(24.dp, 24.dp, 24.dp, 24.dp)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(colorBackground)
        }
        content.addView(TextView(this).apply {
            text = getString(R.string.ui_original_view)
            setTextColor(colorTextPrimary)
            textSize = 22f
        })
        content.addView(TextView(this).apply {
            text = message
            setTextColor(colorTextSecondary)
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 12.dp, 0, 18.dp)
        })
        content.addView(prominentButton(getString(R.string.pdf_back_to_vern)) { finish() })
        root.addView(android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            root.setContentPadding(24.dp + safe.left, 24.dp + safe.top, 24.dp + safe.right, 24.dp + safe.bottom)
            insets
        }
        setContentView(root)
        configureSystemBars()
        ViewCompat.requestApplyInsets(root)
    }

    internal fun VeritasPdfViewerActivity.prominentButton(label: String, action: () -> Unit): TextView {
        return PdfControlButton(this).apply {
            text = label
            setTextColor(if (isLightTheme) Color.WHITE else Color.rgb(8, 34, 40))
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = rounded(colorAccentButton, 19.dp)
            minimumWidth = if (label.isBlank()) 48.dp else 130.dp
            minimumHeight = 48.dp
            isFocusable = true
            setPadding(10.dp, 4.dp, 10.dp, 4.dp)
            val targetWidth = if (label.isBlank()) 48.dp else LinearLayout.LayoutParams.WRAP_CONTENT
            layoutParams = LinearLayout.LayoutParams(targetWidth, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = 3.dp
                marginEnd = 3.dp
            }
            setOnClickListener {
                action()
                if (chromeVisible && !chromeMenuOpen) scheduleChromeAutoHide()
            }
        }
    }

    internal fun rounded(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }
    }

    internal fun VeritasPdfViewerActivity.statusBarHeight(): Int =
        systemBarHeight(WindowInsetsCompat.Type.statusBars(), "status_bar_height", top = true)

    internal fun VeritasPdfViewerActivity.navigationBarHeight(): Int =
        systemBarHeight(WindowInsetsCompat.Type.navigationBars(), "navigation_bar_height", top = false)

    @SuppressLint("DiscouragedApi")
    internal fun VeritasPdfViewerActivity.systemBarHeight(type: Int, fallbackName: String, top: Boolean): Int {
        ViewCompat.getRootWindowInsets(window.decorView)?.getInsets(type)?.let { insets ->
            return if (top) insets.top else insets.bottom
        }
        // Layout may run before window insets arrive; use the framework dimension until then.
        val id = resources.getIdentifier(fallbackName, "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    internal val Int.dp: Int
    get() = (this * android.content.res.Resources.getSystem().displayMetrics.density).toInt()

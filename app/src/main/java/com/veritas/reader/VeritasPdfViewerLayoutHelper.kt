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

private class PdfControlButton(context: android.content.Context) : TextView(context) {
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

        fragmentContainer = FrameLayout(this).apply {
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



    private fun VeritasPdfViewerActivity.applyToolbarInsets(toolbar: View) {
        ViewCompat.setOnApplyWindowInsetsListener(toolbar) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(8.dp + safe.left, safe.top + 14.dp, 6.dp + safe.right, 8.dp)
            insets
        }
    }

    private fun VeritasPdfViewerActivity.applyDeckInsets(deck: View) {
        ViewCompat.setOnApplyWindowInsetsListener(deck) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(20.dp + safe.left, 6.dp, 20.dp + safe.right, safe.bottom + 10.dp)
            insets
        }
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

    // Material play/pause glyphs rendered as a centered foreground drawable; the
    // control stays a TextView so the prominentButton styling is unchanged.
    internal fun VeritasPdfViewerActivity.applyPlayPauseIcon(playing: Boolean) {
        val control = playPauseControl ?: return
        control.text = ""
        val preparing = PlaybackStateStore.isPreparingFor(document?.id)
        if (preparing) {
            val loading = (control.foreground as? PlaybackLoadingDrawable) ?: PlaybackLoadingDrawable(
                if (isLightTheme) Color.WHITE else Color.rgb(8, 34, 40), resources.displayMetrics.density)
                .also { control.foreground = it }
            control.foregroundGravity = Gravity.CENTER
            control.contentDescription = getString(R.string.pdf_cancel_preparing)
            syncPlaybackLoadingMotion(loading)
            return
        }
        (control.foreground as? PlaybackLoadingDrawable)?.stop()
        control.contentDescription = getString(if (playing) R.string.ui_pause else R.string.ui_play)
        val icon = androidx.core.content.ContextCompat.getDrawable(
            this,
            if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        )?.mutate()
        icon?.setTint(if (isLightTheme) Color.WHITE else Color.rgb(8, 34, 40))
        control.foreground = icon
        control.foregroundGravity = Gravity.CENTER
    }

    internal fun VeritasPdfViewerActivity.updatePlaybackControls() {
        val playing = PlaybackStateStore.isPlaying
        applyPlayPauseIcon(playing)
        panelStatusLabel?.text = getString(when {
            PlaybackStateStore.isPreparingFor(document?.id) -> R.string.pdf_preparing_reading
            playing -> R.string.ui_now_reading
            else -> R.string.pdf_ready_to_read
        })
        panelSpeedLabel?.text = getString(R.string.pdf_speed_value, PlaybackStateStore.rate)
        panelPitchLabel?.text = getString(R.string.pdf_pitch_value, PlaybackStateStore.pitch)
        panelSpeedSlider?.let { if (!it.isTrackingTouch) it.currentVal = PlaybackStateStore.rate }
        panelPitchSlider?.let { if (!it.isTrackingTouch) it.currentVal = PlaybackStateStore.pitch }
    }

    internal fun VeritasPdfViewerActivity.togglePanelExpand() {
        val section = expandedPanelContent ?: return
        val previousAnimation = panelExpansionAnimator
        val start = when {
            section.visibility != View.VISIBLE -> 0
            previousAnimation != null -> section.layoutParams.height.coerceAtLeast(0)
            else -> section.height
        }
        panelExpansionAnimator = null
        previousAnimation?.cancel()
        panelExpanded = !panelExpanded
        panelControlsHeader?.expanded = panelExpanded
        panelAccentStrip?.visibility = if (panelExpanded) View.VISIBLE else View.GONE
        panelExpandArrow?.let { arrow ->
            applyIconGlyph(arrow, if (panelExpanded) R.drawable.ic_m3_expand_more else R.drawable.ic_m3_expand_less)
            arrow.foreground?.setTint(colorTextSecondary)
            arrow.contentDescription = getString(if (panelExpanded) R.string.ui_collapse_player else R.string.ui_expand_player_panel)
        }
        showChrome(keepVisible = true)
        fun settle() {
            section.layoutParams.height = WRAP_CONTENT
            section.visibility = if (panelExpanded) View.VISIBLE else View.GONE
            section.requestLayout()
        }
        val animate = !pdfChromeSettings.reduceMotion && ValueAnimator.areAnimatorsEnabled()
        if (!animate) {
            settle()
        } else {
            section.visibility = View.VISIBLE
            val target = if (panelExpanded) {
                section.measure(
                    View.MeasureSpec.makeMeasureSpec(
                        (section.parent as? View)?.width?.takeIf { it > 0 } ?: section.width,
                        View.MeasureSpec.AT_MOST
                    ),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                )
                section.measuredHeight
            } else 0
            section.layoutParams.height = start
            section.requestLayout()
            val animation = ValueAnimator.ofInt(start, target).apply {
                duration = if (panelExpanded) 225 else 155
                interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
                addUpdateListener {
                    section.layoutParams.height = it.animatedValue as Int
                    section.requestLayout()
                }
                doOnEnd {
                    if (panelExpansionAnimator === it) {
                        panelExpansionAnimator = null
                        settle()
                    }
                }
            }
            panelExpansionAnimator = animation
            animation.start()
        }
        if (chromeVisible && !chromeMenuOpen) scheduleChromeAutoHide()
    }

    private fun VeritasPdfViewerActivity.iconButton(iconRes: Int, glyphSizeDp: Int = 24, targetWidthDp: Int = 48, action: () -> Unit): TextView {
        return PdfControlButton(this).apply {
            setTextColor(colorTextPrimary)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(targetWidthDp.dp, 48.dp)
            isFocusable = true
            // The glyph stays centered independently of the touch target.
            applyIconGlyph(this, iconRes, glyphSizeDp)
            setOnClickListener {
                action()
                if (chromeVisible && !chromeMenuOpen) scheduleChromeAutoHide()
            }
        }
    }

    private fun VeritasPdfViewerActivity.applyIconGlyph(view: TextView, iconRes: Int, glyphSizeDp: Int = 24) {
        val icon = androidx.core.content.ContextCompat.getDrawable(this, iconRes)?.mutate()
        icon?.setTint(colorTextPrimary)
        view.text = ""
        view.foreground = icon?.let { drawable ->
            object : android.graphics.drawable.InsetDrawable(drawable, 0) {
                override fun getIntrinsicWidth() = glyphSizeDp.dp
                override fun getIntrinsicHeight() = glyphSizeDp.dp
            }
        }
        view.foregroundGravity = Gravity.CENTER
    }

    internal fun VeritasPdfViewerActivity.updateRotateIcon() {
        val rotBtn = rotateControl ?: return
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val rotateIcon = if (isLandscape) R.drawable.ic_m3_stay_primary_portrait else R.drawable.ic_m3_stay_primary_landscape
        applyIconGlyph(rotBtn, rotateIcon)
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

    internal fun VeritasPdfViewerActivity.brandTile(): View {
        return FrameLayout(this).apply {
            background = rounded(colorSyncBackground, 10.dp)
            layoutParams = LinearLayout.LayoutParams(38.dp, 38.dp)
            addView(ImageView(context).apply {
                setImageResource(R.drawable.veritas_reader_icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(4.dp, 4.dp, 4.dp, 4.dp)
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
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

package com.veritas.reader

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.veritas.reader.ui.VeritasSleekSliderView
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import kotlin.math.roundToInt

internal fun VeritasPdfViewerActivity.showJumpToPageDialog() {
        val total = runCatching { pdfView?.pdfDocument?.pageCount }.getOrNull() ?: 1
        val input = EditText(this).apply {
            stylePdfInput(this)
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "1–$total"
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            setPadding(16.dp, 12.dp, 16.dp, 12.dp)
        }
        val layout = FrameLayout(this).apply {
            setPadding(20.dp, 8.dp, 20.dp, 8.dp)
            addView(input)
        }
        val titleView = TextView(this).apply {
            text = getString(R.string.ui_jump_to_page)
            setTextColor(colorTextPrimary)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(20.dp, 16.dp, 20.dp, 4.dp)
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setCustomTitle(titleView)
            .setView(layout)
            .setPositiveButton(R.string.ui_go) { _, _ ->
                val num = input.text.toString().trim().toIntOrNull()
                if (num != null && num in 1..total) {
                    navigateToPdfPage(num - 1)
                }
            }
            .setNegativeButton(R.string.ui_cancel, null)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(colorSurface))
        dialog.show()
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(colorPrimary)
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE)?.setTextColor(colorTextSecondary)
    }

    internal fun VeritasPdfViewerActivity.sharePdf() {
        val metadata = document ?: return
        val uri = repository.getShareableUri(metadata) ?: repository.originalUri(metadata) ?: run {
            Toast.makeText(this, R.string.pdf_share_missing, Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = repository.getShareMimeType(metadata)
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, metadata.title)
            clipData = android.content.ClipData.newUri(contentResolver, metadata.title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(Intent.createChooser(intent, getString(R.string.pdf_share_document))) }
    }

    internal fun VeritasPdfViewerActivity.showDocInfoDialog() {
        val metadata = document ?: return
        val locale = resources.configuration.locales[0]
        val numbers = NumberFormat.getIntegerInstance(locale)
        val minutes = (metadata.sentenceCount * 2.5 / 60).toInt().coerceAtLeast(1)
        val items = listOf(
            getString(R.string.ui_title) to metadata.title,
            getString(R.string.pdf_document_format) to getString(R.string.pdf_original_format),
            getString(R.string.pdf_total_sentences) to numbers.format(metadata.sentenceCount),
            getString(R.string.pdf_estimated_reading_time) to resources.getQuantityString(R.plurals.reading_minutes, minutes, minutes),
            getString(R.string.pdf_added_date) to DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(metadata.createdAt))
        )
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dp, 16.dp, 20.dp, 16.dp)
            items.forEach { (label, value) ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 6.dp, 0, 6.dp)
                    addView(TextView(activity).apply {
                        text = label
                        setTextColor(colorTextSecondary)
                        textSize = 13f
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    addView(TextView(activity).apply {
                        text = value
                        setTextColor(colorTextPrimary)
                        textSize = 13f
                        typeface = Typeface.DEFAULT_BOLD
                    })
                }
                addView(row)
            }
        }
        val titleView = TextView(this).apply {
            text = getString(R.string.ui_document_details)
            setTextColor(colorTextPrimary)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(20.dp, 16.dp, 20.dp, 4.dp)
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setCustomTitle(titleView)
            .setView(view)
            .setPositiveButton(R.string.ui_close, null)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(colorSurface))
        dialog.show()
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(colorPrimary)
    }

    /** Shows live sync's state in the viewer's ⋯ sheet (it was a pill in the old bar, whose view no longer exists). */
    internal fun VeritasPdfViewerActivity.updateSyncPillUi() {
        pdfChrome.sync.value = isSyncEnabled
    }

    internal fun VeritasPdfViewerActivity.adjustPlayback(rate: Float = PlaybackStateStore.rate, pitch: Float = PlaybackStateStore.pitch) {
        val voiceSettings = repository.loadVoiceSettings()
        val newRate = rate.coerceIn(0.5f, 2.0f)
        val newPitch = pitch.coerceIn(0.7f, 1.4f)
        PlaybackStateStore.rate = newRate
        PlaybackStateStore.pitch = newPitch
        repository.saveVoiceSettings(
            voiceSettings.copy(preferredRate = newRate, preferredPitch = newPitch)
        )
        if (PlaybackStateStore.isForegroundActive || PlaybackStateStore.activeDocumentId != null) {
            sendPlaybackIntent(
                this,
                PlaybackActions.ACTION_UPDATE_PLAYBACK_SETTINGS,
                rate = newRate,
                pitch = newPitch
            )
        }
    }

    internal fun VeritasPdfViewerActivity.openVoiceAndLanguage() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_VOICE_STUDIO, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    internal fun VeritasPdfViewerActivity.showMenu(
        anchor: View,
        actions: List<Pair<String, () -> Unit>>,
        alignTopEnd: Boolean = false,
        alignBottom: Boolean = false
    ) {
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 8.dp, 0, 8.dp)
            background = rounded(colorSurface, 18.dp)
        }
        val popup = PopupWindow(menu, 260.dp, LinearLayout.LayoutParams.WRAP_CONTENT, true).apply {
            animationStyle = R.style.VernOverlayMotion
            elevation = 10f
            isOutsideTouchable = true
            isClippingEnabled = false
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        showChrome(keepVisible = true)
        chromeMenuOpen = true
        actions.forEach { (label, action) ->
            menu.addView(TextView(this).apply {
                text = label
                setTextColor(colorTextPrimary)
                textSize = 16f
                gravity = Gravity.CENTER_VERTICAL
                setPadding(18.dp, 12.dp, 18.dp, 12.dp)
                setOnClickListener {
                    popup.dismiss()
                    action()
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        popup.setOnDismissListener {
            chromeMenuOpen = false
            scheduleChromeAutoHide()
        }
        if (alignBottom) {
            popup.showAtLocation(window.decorView, Gravity.BOTTOM or Gravity.END, 12.dp, navigationBarHeight() + 92.dp)
        } else if (alignTopEnd) {
            popup.showAtLocation(window.decorView, Gravity.TOP or Gravity.END, 8.dp, statusBarHeight() + 56.dp)
        } else {
            popup.showAsDropDown(anchor, -230.dp, 0)
        }
    }



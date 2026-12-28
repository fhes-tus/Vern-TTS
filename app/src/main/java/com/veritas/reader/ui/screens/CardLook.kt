package com.veritas.reader.ui.screens

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.veritas.reader.R
import com.veritas.reader.ui.kit.VernSegments

/** What flash cards are drawn on. [THEME] is the card of the theme pack in use, with nothing added to it. */
internal enum class CardFaceStyle(@StringRes val label: Int) {
    THEME(R.string.practice_card_theme), LINED(R.string.practice_card_lined), PAPER(R.string.reader_paper_aged)
}
internal enum class CardTextSize(@StringRes val label: Int, val scale: Float) {
    SMALL(R.string.settings_small, .82f), MEDIUM(R.string.practice_size_medium, 1f), LARGE(R.string.settings_large, 1.25f)
}

/** How this reader likes flash cards to look. */
internal data class CardLook(val face: CardFaceStyle = CardFaceStyle.THEME, val size: CardTextSize = CardTextSize.MEDIUM, val centred: Boolean = false) {
    fun save(context: Context) = prefs(context).edit { putString("face", face.name); putString("size", size.name); putBoolean("centred", centred) }

    companion object {
        private fun prefs(context: Context) = context.getSharedPreferences("flashcard_look", Context.MODE_PRIVATE)
        fun load(context: Context): CardLook = prefs(context).let { saved ->
            CardLook(
                CardFaceStyle.entries.firstOrNull { it.name == saved.getString("face", null) } ?: CardFaceStyle.THEME,
                CardTextSize.entries.firstOrNull { it.name == saved.getString("size", null) } ?: CardTextSize.MEDIUM,
                saved.getBoolean("centred", false))
        }
    }
}

@Composable
internal fun CardLookSheet(look: CardLook, onChange: (CardLook) -> Unit, onDismiss: () -> Unit) =
    PagedSheet("card-look-sheet", Unit, onBack = null, onDismiss = onDismiss) {
        SheetHeader(menuString(R.string.practice_look))
        LookChoice(R.string.practice_look_card, CardFaceStyle.entries, look.face, { onChange(look.copy(face = it)) }) { it.label }
        LookChoice(R.string.ui_text_size, CardTextSize.entries, look.size, { onChange(look.copy(size = it)) }) { it.label }
        LookChoice(R.string.practice_look_side, listOf(false, true), look.centred, { onChange(look.copy(centred = it)) }) {
            if (it) R.string.practice_side_centre else R.string.practice_side_start
        }
    }

@Composable
private fun <T> LookChoice(@StringRes title: Int, options: List<T>, chosen: T, onChoose: (T) -> Unit, label: (T) -> Int) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetHeading(menuString(title))
        VernSegments(options, chosen, onChoose) { Text(menuString(label(it)), maxLines = 1) }
    }

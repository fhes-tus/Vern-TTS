package com.veritas.reader.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.R
import com.veritas.reader.SavedDocument
import com.veritas.reader.ui.kit.ContentWidth
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.VernMaterial

/** How one card or question went, for the line along the top. */
internal enum class PracticeMark { TO_COME, CURRENT, RIGHT, WRONG }

/** The full page a deck or a quiz is practised on. */
@Composable
internal fun PracticePage(
    title: String, closeLabel: String, marks: List<PracticeMark>, position: String, onClose: () -> Unit,
    onTitle: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit
) = Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = ContentWidth).fillMaxSize().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = PageMargin), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose, modifier = Modifier.offset(x = (-12).dp)) { Icon(Icons.Filled.Close, closeLabel) }
                    Row(Modifier.weight(1f).then(if (onTitle != null) Modifier.clickable(role = Role.Button, onClick = onTitle) else Modifier).heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(title, style = MaterialTheme.typography.titleMedium.asBookTitle(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).semantics { heading() })
                        if (onTitle != null) Icon(Icons.Filled.ArrowDropDown, null)
                    }
                    actions()
                }
                PracticeLine(marks, position, Modifier.padding(horizontal = PageMargin))
                content()
            }
        }
    }
}

/** One mark for each card: filled once it is known, a short low mark when it has to come back. */
@Composable
private fun PracticeLine(marks: List<PracticeMark>, position: String, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    if (marks.size > 40) {
        // More marks than there is room for become one bar.
        LinearProgressIndicator({ marks.count { it == PracticeMark.RIGHT || it == PracticeMark.WRONG } / marks.size.toFloat() },
            modifier.fillMaxWidth().height(4.dp).semantics { contentDescription = position })
        return
    }
    Row(modifier.fillMaxWidth().height(6.dp).clearAndSetSemantics { contentDescription = position },
        horizontalArrangement = Arrangement.spacedBy(if (marks.size > 24) 2.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
        marks.forEach { mark ->
            Box(Modifier.weight(1f).height(if (mark == PracticeMark.CURRENT) 6.dp else 3.dp).background(when (mark) {
                PracticeMark.RIGHT -> scheme.primary
                PracticeMark.WRONG -> scheme.error
                PracticeMark.CURRENT -> scheme.onSurface
                PracticeMark.TO_COME -> scheme.onSurface.copy(alpha = .16f)
            }, CircleShape))
        }
    }
}

/** The book a card or question came from. With a page it opens the book there. */
@Composable
internal fun PracticeSource(book: SavedDocument?, page: Int, onOpenPage: ((String, Int) -> Unit)?, modifier: Modifier = Modifier) {
    if (book == null) return
    val opens = page > 0 && onOpenPage != null
    Row(modifier.then(if (opens) Modifier.clickable(role = Role.Button) { onOpenPage.invoke(book.id, page) } else Modifier)
        .heightIn(min = 48.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BookCover(book, Modifier.width(28.dp), elevation = 2.dp)
        Column {
            Text(book.title, style = MaterialTheme.typography.bodyMedium.asBookTitle(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface)
            if (page > 0) Text(menuString(if (opens) R.string.practice_open_page else R.string.study_with_page, localizedUiValue(page)),
                style = MaterialTheme.typography.bodySmall, color = if (opens) VernMaterial.ink() else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** How a deck or a quiz went, beside the book it is about. */
@Composable
internal fun PracticeResult(headline: String, detail: String?, book: SavedDocument?, award: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        if (book != null) BookCover(book, Modifier.width(84.dp), elevation = 8.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (award) AwardMark()
            Text(headline, style = MaterialTheme.typography.headlineMedium.asBookTitle(), color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() })
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun rememberPracticeSpeaker(): TranslationSpeaker {
    val context = LocalContext.current
    val speaker = remember { TranslationSpeaker(context) }
    DisposableEffect(Unit) { onDispose { speaker.release() } }
    return speaker
}

@Composable
internal fun HearButton(speaker: TranslationSpeaker, text: String, book: SavedDocument?, modifier: Modifier = Modifier) {
    val language = book?.language?.ifBlank { null } ?: java.util.Locale.getDefault().toLanguageTag()
    IconButton(onClick = { if (speaker.speaking) speaker.stop() else speaker.speak(listOf(text), language) }, modifier = modifier) {
        Icon(if (speaker.speaking) Icons.Filled.Stop else Icons.AutoMirrored.Outlined.VolumeUp,
            menuString(if (speaker.speaking) R.string.ui_stop else R.string.practice_hear), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

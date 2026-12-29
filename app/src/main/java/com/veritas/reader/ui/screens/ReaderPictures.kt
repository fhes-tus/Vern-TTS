package com.veritas.reader.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.PagePicture
import com.veritas.reader.PictureProblem
import com.veritas.reader.PictureWords
import com.veritas.reader.R
import com.veritas.reader.VernDialog as Dialog
import com.veritas.reader.ui.kit.TextButton

/** The room a picture gets on the page: its own shape, never enlarged, at most the page's width and two thirds of the screen high. */
internal object PictureFrame {
    fun size(width: Int, height: Int, pageWidthDp: Float, screenHeightDp: Float): Pair<Float, Float> {
        if (width <= 0 || height <= 0) return pageWidthDp to 120f
        val scale = minOf(1f, pageWidthDp / width, screenHeightDp * 2f / 3f / height)
        return width * scale to height * scale
    }
}

internal object PictureZoom {
    /** How far the full picture may be enlarged: two pixels of the screen for each of its own, and three times at least. */
    fun most(screenWidth: Float, screenHeight: Float, width: Int, height: Int): Float =
        maxOf(3f, 2f / minOf(screenWidth / width.coerceAtLeast(1), screenHeight / height.coerceAtLeast(1)))

    /** [offset] from the middle, limited so that a side [shown] long leaves no gap on a screen side [screen] long. */
    fun keepInside(offset: Float, shown: Float, screen: Float): Float = ((shown - screen) / 2f).coerceAtLeast(0f).let { offset.coerceIn(-it, it) }
}

private val madeByOffice = Regex("description automatically generated|^a (picture|screenshot|close[- ]up|diagram|group) (containing|of)\\b|ai-generated content", RegexOption.IGNORE_CASE)
private val fileName = Regex("^\\S+\\.(png|jpe?g|gif|bmp|webp|tiff?|emf|wmf|svg)$|^(picture|image|img|grafik|bild|imagen|рисунок)[ _-]?\\d*$", RegexOption.IGNORE_CASE)
private val captionStart = Regex("^\\W{0,3}(fig|figure|figura|picture|image|photo|chart|diagram|plate|map|graph|illustration|scheme|abb|abbildung|bild|рис|рисунок|图|그림|चित्र|شكل|الشكل)\\.?\\s*[\\d(:]", RegexOption.IGNORE_CASE)

/** What the writer said the picture shows, else the caption under it. Descriptions a program made up are passed over. */
internal fun pictureDescription(own: String, following: String?): String? {
    val words = own.trim()
    if (words.isNotEmpty() && !madeByOffice.containsMatchIn(words) && !fileName.matches(words)) return words
    return following?.lineSequence()?.map { it.trim(' ', '*', '_') }?.firstOrNull { it.isNotEmpty() }?.takeIf { it.length <= 200 && captionStart.containsMatchIn(it) }
}

/**
 * A picture on the page. [picture] is null while it is still being read. [caption] is the text that follows it.
 * [onTap] is set while the page waits for another answer than "open the picture".
 */
@Composable
internal fun ReaderPicture(picture: PagePicture?, number: Int, total: Int, caption: String?, darkPaper: Boolean,
    loadFull: suspend () -> Bitmap?, onOpenOriginal: () -> Unit, onTap: (() -> Unit)? = null,
    ink: Color = MaterialTheme.colorScheme.onSurfaceVariant, accent: Color = MaterialTheme.colorScheme.primary) {
    val description = pictureDescription(picture?.description.orEmpty(), caption) ?: menuString(R.string.picture_number, number, maxOf(number, total))
    var expanded by remember { mutableStateOf(false) }
    val bitmap = picture?.bitmap
    if (expanded && bitmap != null) ReaderImageViewerDialog(bitmap, { expanded = false }, description, loadFull)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        val (width, height) = PictureFrame.size(if (bitmap == null) 0 else picture.width, picture?.height ?: 0, maxWidth.value, LocalConfiguration.current.screenHeightDp.toFloat())
        val frame = Modifier.clip(RoundedCornerShape(12.dp))
            .then(if (onTap != null) Modifier.clickable { onTap() } else if (bitmap != null) Modifier.clickable { expanded = true } else Modifier)
        if (bitmap != null) Image(bitmap.asImageBitmap(), description,
            // Black lines on clear ground would vanish on dark paper.
            Modifier.size(width.dp, height.dp).then(frame).then(if (darkPaper && bitmap.hasAlpha()) Modifier.background(Color(0xFFF4F1EA)) else Modifier).testTag("reader-picture-$number"),
            contentScale = ContentScale.Fit)
        else Column(Modifier.fillMaxWidth().heightIn(min = height.dp).then(frame).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)).padding(12.dp),
            Arrangement.Center, Alignment.CenterHorizontally) {
            Text(when (picture?.problem) {
                null -> description
                PictureProblem.NOT_DRAWABLE -> menuString(R.string.picture_not_here)
                PictureProblem.DAMAGED -> menuString(R.string.picture_damaged)
            }, color = ink, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            if (picture?.problem == PictureProblem.NOT_DRAWABLE) TextButton(onClick = onOpenOriginal) { Text(menuString(R.string.picture_open_original), color = accent) }
        }
    }
}

/**
 * The words found in a picture, folded under it until the reader opens them. [wanted]: the voice reads them or a search
 * stopped at them, so they open by themselves.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PictureWordsStrip(words: PictureWords, ink: Color, accent: Color, canUndo: Boolean, wanted: Boolean,
    onCopy: (String) -> Unit, onTranslate: (String) -> Unit, onListen: (String) -> Unit, onAdd: () -> Unit, onUndo: () -> Unit) {
    if (words.added && canUndo) Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
        Text(menuString(R.string.picture_text_added), color = ink, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onUndo) { Text(menuString(R.string.ui_undo), color = accent) }
    }
    if (!words.shown) return
    var open by rememberSaveable(words.picture) { mutableStateOf(false) }
    LaunchedEffect(wanted) { if (wanted) open = true }
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("picture-words")) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { open = !open }
            .semantics { if (open) collapse { open = false; true } else expand { open = true; true } }.heightIn(min = 48.dp).padding(horizontal = 4.dp),
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Icon(if (open) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = accent)
            Text(if (words.lines.size == 1) menuString(R.string.picture_text) else menuString(R.string.picture_text_lines, words.lines.size),
                color = accent, style = MaterialTheme.typography.labelLarge)
        }
        if (open) {
            words.lines.forEach { Text(it, Modifier.padding(horizontal = 12.dp, vertical = 2.dp), color = ink, style = MaterialTheme.typography.bodyMedium) }
            val text = com.veritas.reader.PictureWordsRules.paragraphs(words).joinToString("\n")
            FlowRow {
                TextButton(onClick = { onCopy(text) }) { Text(menuString(R.string.ui_copy), color = accent) }
                TextButton(onClick = { onTranslate(text) }) { Text(menuString(R.string.translate_title), color = accent) }
                TextButton(onClick = { onListen(text) }) { Text(menuString(R.string.ui_listen), color = accent) }
                TextButton(onClick = onAdd) { Text(menuString(R.string.picture_text_add), color = accent) }
            }
        }
    }
}

/** The picture alone on the screen: [bitmap] at once, the one [loadFull] gives as soon as it is read. */
@Composable
internal fun ReaderImageViewerDialog(bitmap: Bitmap, onDismiss: () -> Unit, description: String? = null, loadFull: (suspend () -> Bitmap?)? = null) {
    val shown by produceState(bitmap) { loadFull?.invoke()?.let { value = it } }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        VernDialogBars(Color.Black)
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.95f))) {
            val screenWidth = constraints.maxWidth.toFloat(); val screenHeight = constraints.maxHeight.toFloat()
            val fit = minOf(screenWidth / shown.width, screenHeight / shown.height)
            val most = PictureZoom.most(screenWidth, screenHeight, shown.width, shown.height)
            /** The place under [centre] stays under it. */
            fun zoomTo(wanted: Float, centre: Offset, pan: Offset) {
                val next = wanted.coerceIn(1f, most)
                val fromMiddle = centre - Offset(screenWidth / 2f, screenHeight / 2f)
                val moved = (offset - fromMiddle) * (next / scale) + fromMiddle + pan
                scale = next
                offset = Offset(PictureZoom.keepInside(moved.x, shown.width * fit * next, screenWidth), PictureZoom.keepInside(moved.y, shown.height * fit * next, screenHeight))
            }
            Image(shown.asImageBitmap(), description ?: menuString(R.string.l10n_full_view_image), contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(shown, screenWidth, screenHeight) { detectTransformGestures { centroid, pan, zoom, _ -> zoomTo(scale * zoom, centroid, pan) } }
                    .pointerInput(shown, screenWidth, screenHeight) { detectTapGestures(onDoubleTap = { zoomTo(if (scale > 1.05f) 1f else 3f, it, Offset.Zero) }) }
                    .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y)
                    .testTag("reader-picture-full"))
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)
                .background(Color.Black.copy(alpha = 0.6f), CircleShape).size(40.dp)) {
                Icon(Icons.Filled.Close, menuString(R.string.ui_close), tint = Color.White)
            }
        }
    }
}

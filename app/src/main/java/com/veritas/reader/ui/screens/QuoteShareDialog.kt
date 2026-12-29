package com.veritas.reader.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.veritas.reader.VernDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.R
import com.veritas.reader.*
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.ContentWidth
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.VernSegments

private class QuotePreview(val spec: QuoteCardSpec, val image: Bitmap?)

/** The Listen background as a choice beside the plain colours; its words are white. */
private val coverPalette = QuotePalette("cover", "Cover", 0xFF15151A.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt())

/** Lines of a book as a picture: its shape, what lies behind the words, and the picture itself, large. */
@Composable
internal fun QuoteShareDialog(visible: Boolean, quote: String, title: String, documentId: String?, coverFile: File?,
    backdrop: ListenBackdropStyle, onDismiss: () -> Unit, onShareReady: ((File) -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shape by rememberSaveable { mutableStateOf(QuoteShape.STORY) }
    // It starts with what the reader is listening to; a page in the theme's own look starts with plain paper.
    var paletteId by rememberSaveable(documentId, title) { mutableStateOf(if (backdrop.onArtwork) "cover" else "cream") }
    var credit by rememberSaveable(documentId, title) { mutableStateOf<String?>(null) }
    var words by rememberSaveable(quote) { mutableStateOf(quote) }
    var editing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val book by produceState<QuoteBookDetails?>(null, documentId, title, coverFile) {
        value = withContext(Dispatchers.IO) {
            runCatching { loadQuoteBookDetails(context, documentId, title, coverFile) }
                .getOrElse { QuoteBookDetails(getBookAndAuthor(title).first, "", null) }
        }
    }
    val cover = book?.cover
    val art by produceState<Bitmap?>(null, cover, shape, backdrop) {
        value = cover?.let { withContext(Dispatchers.Default) { runCatching { listenPicture(it, backdrop, title.hashCode(), shape.width / shape.height.toFloat()) }.getOrNull() } }
    }
    if (!visible) return
    val palettes = remember(cover) { if (cover == null) quotePalettes else listOf(coverPalette) + quotePalettes }
    val palette = palettes.firstOrNull { it.id == paletteId } ?: palettes.first()
    val name = credit ?: book?.author.orEmpty()
    val spec = QuoteCardSpec(words, book?.title ?: getBookAndAuthor(title).first, name, palette, cover, shape, art.takeIf { palette === coverPalette })
    val ready = book != null && (palette !== coverPalette || art != null)
    val preview by produceState<QuotePreview?>(null, spec, ready) {
        if (!ready) return@produceState
        value = try {
            // The same picture, smaller, so that each choice shows at once.
            QuotePreview(spec, withContext(Dispatchers.IO) { QuoteCardRenderer.render(context, spec, .5f) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("QuoteShare", "Could not draw the lines", error)
            QuotePreview(spec, null)
        }
    }
    val usable = ready && preview?.image != null && !busy

    fun finish(failure: Int, use: suspend (Bitmap) -> Unit) {
        busy = true
        scope.launch {
            try {
                val image = withContext(Dispatchers.IO) { QuoteCardRenderer.render(context, spec) }
                try { use(image) } finally { image.recycle() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("QuoteShare", "Could not send or save the lines", error)
                Toast.makeText(context, AppText.get(context, failure), Toast.LENGTH_LONG).show()
            } finally { busy = false }
        }
    }

    Dialog(onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = ContentWidth).fillMaxSize().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = PageMargin), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onDismiss, Modifier.offset(x = (-12).dp), enabled = !busy) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, menuString(R.string.ui_back_to_sentence_selection))
                        }
                        Text(menuString(R.string.lines_share), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        IconButton({ editing = true }, Modifier.offset(x = 12.dp).testTag("quote-edit"), enabled = !busy) {
                            Icon(Icons.Filled.Edit, menuString(R.string.lines_edit))
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = PageMargin), contentAlignment = Alignment.Center) {
                        val shown = preview
                        when {
                            shown?.image != null -> Image(shown.image.asImageBitmap(),
                                menuString(R.string.quote_preview_description, remember(words) { RichTextFormatter.transform(words).text.text }, name.ifBlank { spec.title }),
                                Modifier.aspectRatio(shown.image.width / shown.image.height.toFloat(), matchHeightConstraintsFirst = shown.spec.shape == QuoteShape.STORY)
                                    .clip(RoundedCornerShape(16.dp)).border(.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .15f), RoundedCornerShape(16.dp))
                                    .testTag("quote-image-preview"), contentScale = ContentScale.Fit)
                            shown != null -> SheetNote(menuString(R.string.quote_problem_image), error = true)
                            else -> CircularProgressIndicator()
                        }
                    }
                    Column(Modifier.padding(horizontal = PageMargin)) {
                        VernSegments(QuoteShape.entries, shape, { shape = it }) { Text(menuString(it.label), maxLines = 1) }
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = PageMargin - 6.dp)) {
                        palettes.forEach { option ->
                            val label = menuString(if (option === coverPalette) R.string.lines_cover_colours else option.label)
                            LinesBackground(option, art.takeIf { option === coverPalette }, option.id == palette.id,
                                Modifier.selectable(option.id == palette.id, enabled = !busy, role = Role.RadioButton) { paletteId = option.id }
                                    .semantics { contentDescription = label }.testTag("quote-color-${option.id}"))
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = PageMargin), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Before Android 10 this needs a permission Vern does not ask for; the share menu can save there.
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) FilledTonalButton({
                            finish(R.string.lines_save_failed) { image ->
                                withContext(Dispatchers.IO) { QuoteCardRenderer.keep(context, image) }
                                Toast.makeText(context, AppText.get(context, R.string.lines_saved), Toast.LENGTH_SHORT).show()
                            }
                        }, Modifier.weight(1f).heightIn(min = 52.dp), enabled = usable) { Text(menuString(R.string.ui_save)) }
                        Button({
                            finish(R.string.toast_share_failed) { image ->
                                val file = withContext(Dispatchers.IO) { QuoteCardRenderer.save(context, image) }
                                if (onShareReady != null) onShareReady(file)
                                else context.startActivity(Intent.createChooser(quoteShareIntent(context, file), AppText.get(context, R.string.lines_share)))
                            }
                        }, Modifier.weight(2f).heightIn(min = 52.dp), enabled = usable) { Text(menuString(R.string.lines_share_picture)) }
                    }
                }
            }
        }
        if (editing) LinesEditSheet(quote, words, name, onDone = { newWords, newName -> words = newWords; credit = newName; editing = false }, onDismiss = { editing = false })
    }
}

/** The words may be made shorter, never changed, and "…" shows where some were left out. */
@Composable
private fun LinesEditSheet(quote: String, words: String, credit: String, onDone: (String, String) -> Unit, onDismiss: () -> Unit) =
    PagedSheet("lines-edit-sheet", Unit, onBack = null, onDismiss = onDismiss) {
        var text by rememberSaveable { mutableStateOf(words) }
        var name by rememberSaveable { mutableStateOf(credit) }
        val kept = remember(text) { QuoteSelection.shortened(quote, text) }
        val formatting = remember { RichTextVisualTransformation(Color.Unspecified) }
        SheetHeader(menuString(R.string.lines_edit))
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().testTag("quote-text-edit"), label = { Text(menuString(R.string.lines_words)) },
            supportingText = { Text(menuString(if (kept == null) R.string.lines_words_changed else R.string.lines_words_hint)) },
            isError = kept == null, visualTransformation = formatting, maxLines = 8)
        OutlinedTextField(name, { name = it.replace('\n', ' ').take(140) }, Modifier.fillMaxWidth().testTag("quote-source"),
            label = { Text(menuString(R.string.lines_by)) }, singleLine = true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton({ text = quote }, Modifier.weight(1f).heightIn(min = 52.dp), enabled = text != quote) { Text(menuString(R.string.ui_reset)) }
            Button({ kept?.let { onDone(it, name.trim()) } }, Modifier.weight(2f).heightIn(min = 52.dp), enabled = kept != null) { Text(menuString(R.string.ui_done)) }
        }
    }

/** A round sample of what lies behind the words; the one in use stands inside a ring. */
@Composable
private fun LinesBackground(palette: QuotePalette, art: Bitmap?, chosen: Boolean, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier.size(56.dp).padding(4.dp).border(2.dp, if (chosen) scheme.onSurface else Color.Transparent, CircleShape).padding(5.dp)
        .clip(CircleShape).background(Color(palette.background)).border(1.dp, scheme.onSurface.copy(alpha = .2f), CircleShape)) {
        if (art != null) Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** A small round sample of a card colour, its accent as a ring, and a tick when chosen. */
@Composable
internal fun PaletteSwatch(palette: QuotePalette, chosen: Boolean) {
    androidx.compose.foundation.layout.Box(
        Modifier.size(20.dp).background(Color(palette.background), androidx.compose.foundation.shape.CircleShape)
            .border(2.dp, Color(palette.accent), androidx.compose.foundation.shape.CircleShape),
        contentAlignment = Alignment.Center
    ) { if (chosen) Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = Color(palette.ink)) }
}

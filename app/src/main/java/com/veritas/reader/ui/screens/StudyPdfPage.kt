package com.veritas.reader.ui.screens

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.AppText
import com.veritas.reader.R
import com.veritas.reader.SafeFileSharing
import com.veritas.reader.StudyPdfContent
import com.veritas.reader.StudyPdfLayout
import com.veritas.reader.StudyPdfMaker
import com.veritas.reader.StudyPdfPart
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.ContentWidth
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.VernSegments
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Which book's study PDF is being made. Any screen can ask for it; [StudyPdfHost] shows it. */
internal object StudyPdf {
    class Request(val documentId: String, val title: String, val parts: Set<StudyPdfPart>?)
    var request by mutableStateOf<Request?>(null)
        private set
    /** [parts] are ticked at the start; without them, everything the book has. */
    fun open(documentId: String, title: String, vararg parts: StudyPdfPart) { request = Request(documentId, title, parts.toSet().ifEmpty { null }) }
    fun close() { request = null }
}

@Composable
internal fun StudyPdfHost() = StudyPdf.request?.let { StudyPdfPage(it, StudyPdf::close) } ?: Unit

private class MadePdf(val file: File, val pages: List<Bitmap>, val count: Int)

/** What goes into the PDF, how its pages look, and the pages themselves before they are sent. */
@Composable
internal fun StudyPdfPage(request: StudyPdf.Request, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf<Set<StudyPdfPart>?>(null) }
    var layout by remember { mutableStateOf(StudyPdfLayout.BOOK) }
    val content by produceState<StudyPdfContent?>(null, request) {
        value = withContext(Dispatchers.IO) { StudyPdfContent.load(context, request.documentId, request.title) }.also { loaded ->
            chosen = StudyPdfPart.entries.filter { loaded.count(it) > 0 && (request.parts == null || it in request.parts) }.toSet()
        }
    }
    val parts = chosen.orEmpty()
    val empty = content?.let { loaded -> if (layout == StudyPdfLayout.CUT) loaded.cards.isEmpty() else parts.isEmpty() } == true
    var failed by remember { mutableStateOf(false) }
    val made by produceState<MadePdf?>(null, content, parts, layout) {
        value = null
        val from = content
        if (from == null || empty) return@produceState
        failed = false
        value = try {
            withContext(Dispatchers.IO) { preview(StudyPdfMaker(context, from, parts, layout).make(StudyPdfMaker.file(context, from.title))) }
        } catch (cancelled: CancellationException) { throw cancelled } catch (error: Exception) {
            android.util.Log.w("StudyPdf", "Could not make the study PDF", error); failed = true; null
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val file = made?.file
        if (uri != null && file != null) scope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { out -> file.inputStream().use { it.copyTo(out) } } }.isSuccess }
            Toast.makeText(context, AppText.get(context, if (saved) R.string.study_pdf_saved else R.string.study_pdf_save_failed), Toast.LENGTH_SHORT).show()
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = ContentWidth).fillMaxSize().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(Modifier.padding(horizontal = PageMargin), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onDismiss, Modifier.offset(x = (-12).dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, menuString(R.string.ui_back)) }
                        Text(menuString(R.string.study_pdf_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    }
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val shown = made
                        when {
                            empty -> SheetNote(menuString(if (layout == StudyPdfLayout.CUT) R.string.study_pdf_no_cards else R.string.study_pdf_nothing))
                            failed -> SheetNote(menuString(R.string.study_pdf_failed), error = true)
                            shown == null -> CircularProgressIndicator()
                            else -> LazyRow(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = PageMargin, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                items(shown.pages.size) { i ->
                                    Image(shown.pages[i].asImageBitmap(), menuString(R.string.study_with_page, localizedUiValue(i + 1)),
                                        Modifier.fillMaxHeight().aspectRatio(595f / 842f).shadow(3.dp, RectangleShape).background(Color.White)
                                            .border(.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .15f)))
                                }
                            }
                        }
                    }
                    Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(horizontal = PageMargin), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        VernSegments(StudyPdfLayout.entries, layout, { layout = it }) { Text(menuString(it.label), maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                        val loaded = content
                        if (loaded != null && layout != StudyPdfLayout.CUT) SheetGroup {
                            StudyPdfPart.entries.filter { loaded.count(it) > 0 }.forEach { part ->
                                Row(Modifier.fillMaxWidth().sheetRow().toggleable(part in parts, role = Role.Checkbox) { on -> chosen = if (on) parts + part else parts - part }
                                    .heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(menuString(part.label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                    Text(localizedUiValue(loaded.count(part)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Icon(Icons.Filled.Check, null, tint = if (part in parts) MaterialTheme.colorScheme.primary else Color.Transparent)
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = PageMargin), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val file = made?.file
                        FilledTonalButton({ file?.let { save.launch(it.name) } }, Modifier.weight(1f).heightIn(min = 52.dp), enabled = file != null) { Text(menuString(R.string.ui_save)) }
                        Button({ file?.let { sharePdf(context, it) } }, Modifier.weight(2f).heightIn(min = 52.dp), enabled = file != null) { Text(menuString(R.string.pdf_share_title)) }
                    }
                }
            }
        }
    }
}

/** The first pages as they will be printed. */
private fun preview(file: File): MadePdf = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { from ->
    PdfRenderer(from).use { pdf ->
        MadePdf(file, List(minOf(pdf.pageCount, 12)) { i ->
            pdf.openPage(i).use { page ->
                Bitmap.createBitmap(page.width * 3 / 2, page.height * 3 / 2, Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(android.graphics.Color.WHITE)
                    page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }, pdf.pageCount)
    }
}

private fun sharePdf(context: Context, file: File) {
    runCatching {
        val uri = SafeFileSharing.uri(context, "${context.packageName}.fileprovider", file)
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri(file.name, uri)
        }, AppText.get(context, R.string.pdf_share_title)))
    }.onFailure { Toast.makeText(context, AppText.get(context, R.string.toast_pdf_share_failed), Toast.LENGTH_SHORT).show() }
}

package com.veritas.reader.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.veritas.reader.GeneralNote
import com.veritas.reader.VeritasPackStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Bounded local previews; no network requests or full-size image decoding on the UI thread. */
@Composable
internal fun NoteCardThumbnail(note: GeneralNote) {
    val context = LocalContext.current
    val media = remember(note.content, note.imageUrl) {
        val block = VeritasNoteEditing.parseNoteBlocks(note.content).firstOrNull { it is NoteBlock.Image || it is NoteBlock.Video }
        when (block) {
            is NoteBlock.Image -> block.path to false
            is NoteBlock.Video -> block.path to true
            else -> note.imageUrl?.takeIf { it.isNotBlank() }?.let { it to false }
        }
    } ?: return
    val bitmap by produceState<Bitmap?>(null, media) {
        value = withContext(Dispatchers.IO) { loadNoteThumbnail(context, media.first, media.second) }
    }
    // Reserve a bounded slot immediately, including missing/unreadable files. Loading a
    // thumbnail must not move the note text or make a card disappear from the viewport.
    Box(Modifier.fillMaxWidth().height(112.dp).clip(VeritasPackStyle.cardShape())
        .background(MaterialTheme.colorScheme.surfaceContainerHigh).testTag("note_thumbnail_${note.id}"),
        contentAlignment = Alignment.Center) {
        val loaded = bitmap
        if (loaded != null) {
            Image(loaded.asImageBitmap(), if (media.second) com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_video_preview) else com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_image_preview),
                Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(if (media.second) Icons.Outlined.Videocam else Icons.Outlined.Image, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (media.second) com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_video_attachment) else com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_image_attachment), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

internal fun loadNoteThumbnail(context: Context, path: String, video: Boolean): Bitmap? = runCatching {
    val uri = Uri.parse(path)
    // Remote URLs and unsupported providers are represented by the existing attachment badges.
    if (uri.scheme !in listOf(null, "file", "content")) return@runCatching null
    if (video) {
        val retriever = MediaMetadataRetriever()
        try {
            if (uri.scheme == "content" || uri.scheme == "file") retriever.setDataSource(context, uri)
            else retriever.setDataSource(path)
            retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 512, 384)
        } finally { retriever.release() }
    } else loadNoteBitmap(context, path, 512)
}.getOrNull()

/** The picture at [path], never wider or higher than [maxSide]: Android closes the app when it draws one above about 100 MB. */
internal fun loadNoteBitmap(context: Context, path: String, maxSide: Int): Bitmap? = runCatching {
    val file = File(path)
    // ImageDecoder also turns a photo the way the camera was held; BitmapFactory leaves it on its side.
    ImageDecoder.decodeBitmap(if (file.isFile) ImageDecoder.createSource(file) else ImageDecoder.createSource(context.contentResolver, Uri.parse(path))) { decoder, info, _ ->
        val scale = minOf(1f, maxSide.toFloat() / maxOf(info.size.width, info.size.height))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
    }
}.getOrNull()

/** Null while the picture loads; a failed result when it cannot be read. */
@Composable
internal fun rememberNoteImage(path: String, maxSide: Int): Result<Bitmap>? {
    val context = LocalContext.current
    return produceState<Result<Bitmap>?>(null, path) {
        value = withContext(Dispatchers.IO) { runCatching { requireNotNull(loadNoteBitmap(context, path, maxSide)) } }
    }.value
}

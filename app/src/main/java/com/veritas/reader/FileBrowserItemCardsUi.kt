package com.veritas.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.OptIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.Checkbox
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.VernSegments
import com.veritas.reader.ui.kit.dangerButtonColors
import com.veritas.reader.ui.rememberVeritasHaptics
import com.veritas.reader.ui.screens.ChoiceItem
import com.veritas.reader.ui.screens.PageMargin
import com.veritas.reader.ui.screens.SheetChevron
import com.veritas.reader.ui.screens.SheetGroup
import com.veritas.reader.ui.screens.localizedCatalogLabel
import com.veritas.reader.ui.screens.localizedUiValue
import com.veritas.reader.ui.screens.menuString
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val GO_UP_FILE_NAME = ".. (Go up)"

internal fun fileIcon(file: VeritasBrowserFile): ImageVector = when {
    file.name == GO_UP_FILE_NAME -> Icons.AutoMirrored.Filled.ArrowBack
    file.isDirectory -> Icons.Outlined.Folder
    else -> when (file.type) {
        VeritasBrowserTab.PDF -> Icons.Outlined.PictureAsPdf
        VeritasBrowserTab.DOC -> Icons.Outlined.Description
        VeritasBrowserTab.BOOKS -> Icons.Outlined.Book
        VeritasBrowserTab.SLIDES -> Icons.Outlined.Slideshow
        VeritasBrowserTab.HTML -> Icons.Outlined.Language
        VeritasBrowserTab.OCR -> Icons.Outlined.PhotoCamera
        else -> Icons.AutoMirrored.Outlined.Article
    }
}

/** Each kind of file keeps its own colour, so a PDF, a Word file and a slide deck are told apart at a glance. */
@Composable
internal fun fileTint(file: VeritasBrowserFile): Color {
    val raw = when {
        file.name == GO_UP_FILE_NAME -> return VernMaterial.ink()
        file.isDirectory -> Color(0xFFF2994A)
        else -> when (file.type) {
            VeritasBrowserTab.PDF -> Color(0xFFE24B4A)
            VeritasBrowserTab.DOC -> Color(0xFF7C6FFF)
            VeritasBrowserTab.BOOKS -> Color(0xFF0288D1)
            VeritasBrowserTab.SLIDES -> Color(0xFFE65100)
            VeritasBrowserTab.HTML -> Color(0xFF2F80ED)
            VeritasBrowserTab.OCR -> Color(0xFF00897B)
            else -> MaterialTheme.colorScheme.secondary
        }
    }
    // The same hue, made readable on the card in dark mode and the High Contrast themes.
    return VernMaterial.ink(raw, on = VernMaterial.card())
}

@Composable
internal fun FileBadge(file: VeritasBrowserFile, size: Dp) {
    val tint = fileTint(file)
    Box(Modifier.size(size).background(tint.copy(alpha = .18f), MaterialTheme.shapes.small), Alignment.Center) {
        Icon(fileIcon(file), null, Modifier.size(if (size < 40.dp) 20.dp else 24.dp), tint = tint)
    }
}

@Composable
private fun fileDetail(file: VeritasBrowserFile): String = when {
    file.name == GO_UP_FILE_NAME -> menuString(R.string.ui_go_up_one_folder_level)
    file.isDirectory && file.targetLocation != null -> formatBrowserModified(file.modifiedAt)
    file.isDirectory -> menuString(R.string.ui_protected_folder_android_may_block_this_path)
    file.isSupported -> "${formatBrowserFileSize(file.sizeBytes)} · ${formatBrowserModified(file.modifiedAt)}"
    else -> menuString(R.string.l10n_dynamic_016, localizedUiValue(formatBrowserFileSize(file.sizeBytes)))
}

private fun canUse(file: VeritasBrowserFile, importing: Boolean) =
    if (file.isDirectory) file.targetLocation != null else file.isSupported && !importing

/** Tap opens or imports, or ticks while choosing several; holding a file starts choosing. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.fileTouch(
    file: VeritasBrowserFile, importing: Boolean, onOpenDirectory: () -> Unit, onImport: () -> Unit,
    isSelected: Boolean?, onSelectedChange: ((Boolean) -> Unit)?, selectionMode: Boolean
): Modifier {
    val haptic = rememberVeritasHaptics()
    return combinedClickable(
        enabled = canUse(file, importing),
        onClickLabel = menuString(if (file.isDirectory) R.string.ui_open else R.string.ui_import),
        onClick = {
            if (selectionMode && !file.isDirectory) {
                haptic.toggle(isSelected != true)
                onSelectedChange?.invoke(isSelected != true)
            } else if (file.isDirectory) onOpenDirectory() else onImport()
        },
        onLongClick = {
            if (!file.isDirectory && onSelectedChange != null) {
                haptic.longPress()
                onSelectedChange(true)
            }
        }
    )
}

/** What a tap will do: tick, import, or go into the folder. */
@Composable
private fun FileMark(file: VeritasBrowserFile, importing: Boolean, isSelected: Boolean?, selectionMode: Boolean) {
    if (selectionMode && isSelected != null && !file.isDirectory) Checkbox(isSelected, null)
    else if (file.isDirectory) { if (file.name != GO_UP_FILE_NAME && file.targetLocation != null) SheetChevron() }
    else if (canUse(file, importing)) Icon(Icons.Filled.Add, null, Modifier.size(22.dp), tint = VernMaterial.ink())
}

@Composable
internal fun FileBrowserFileRow(
    file: VeritasBrowserFile,
    viewMode: LibraryViewMode,
    importing: Boolean,
    onOpenDirectory: () -> Unit,
    onImport: () -> Unit,
    isSelected: Boolean? = null,
    onSelectedChange: ((Boolean) -> Unit)? = null,
    selectionMode: Boolean = false
) {
    val large = viewMode == LibraryViewMode.DETAILS || viewMode == LibraryViewMode.MEDIUM
    val showFolder = viewMode == LibraryViewMode.DETAILS || viewMode == LibraryViewMode.LIST
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
            .fileTouch(file, importing, onOpenDirectory, onImport, isSelected, onSelectedChange, selectionMode)
            .heightIn(min = 48.dp).padding(vertical = if (viewMode == LibraryViewMode.SMALL) 6.dp else 10.dp)
            .graphicsLayer { alpha = if (canUse(file, importing)) 1f else .5f },
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically
    ) {
        FileBadge(file, if (viewMode == LibraryViewMode.SMALL) 36.dp else if (large) 52.dp else 46.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                if (file.name == GO_UP_FILE_NAME) menuString(R.string.ui_go_up) else file.name,
                style = if (viewMode == LibraryViewMode.SMALL) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground, maxLines = if (showFolder) 2 else 1, overflow = TextOverflow.Ellipsis
            )
            Text(fileDetail(file), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showFolder && file.name != GO_UP_FILE_NAME) Text(fileBrowserFolderLine(file), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        FileMark(file, importing, isSelected, selectionMode)
    }
}

@Composable
internal fun FileBrowserFileTileCard(
    file: VeritasBrowserFile,
    importing: Boolean,
    onOpenDirectory: () -> Unit,
    onImport: () -> Unit,
    isSelected: Boolean? = null,
    onSelectedChange: ((Boolean) -> Unit)? = null,
    selectionMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    Card(modifier.fillMaxWidth(), shape = VeritasPackStyle.compactShape()) {
        Column(
            Modifier.fillMaxWidth()
                .fileTouch(file, importing, onOpenDirectory, onImport, isSelected, onSelectedChange, selectionMode)
                .padding(14.dp).graphicsLayer { alpha = if (canUse(file, importing)) 1f else .5f },
            Arrangement.spacedBy(4.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                FileBadge(file, 46.dp)
                FileMark(file, importing, isSelected, selectionMode)
            }
            Text(if (file.name == GO_UP_FILE_NAME) menuString(R.string.ui_go_up) else file.name, style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(fileDetail(file), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun FileBrowserSortDialog(
    sortMode: VeritasBrowserSort,
    sortAscending: Boolean,
    onSortModeChange: (VeritasBrowserSort) -> Unit,
    onSortAscendingChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(menuString(R.string.ui_ok)) } },
        title = { Text(menuString(R.string.ui_sort_files_by)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SheetGroup {
                    VeritasBrowserSort.entries.forEach { option ->
                        ChoiceItem(localizedCatalogLabel(option.label), selected = sortMode == option) { onSortModeChange(option) }
                    }
                }
                VernSegments(listOf(true, false), sortAscending, onSortAscendingChange) {
                    Text(menuString(if (it) R.string.ui_ascending else R.string.ui_descending))
                }
            }
        }
    )
}

internal fun fileBrowserFolderLine(file: VeritasBrowserFile): String {
    if (file.name == GO_UP_FILE_NAME) return "Parent directory"
    val folderPath = file.relativePath.substringBeforeLast('/', missingDelimiterValue = "")
    return if (folderPath.isBlank()) file.rootLabel else "${file.rootLabel}/$folderPath"
}

internal fun formatBrowserFileSize(bytes: Long): String {
    if (bytes <= 0L) return "Unknown size"
    val units = listOf("B", "kB", "MB", "GB")
    var value = bytes.toDouble()
    var unitIndex = 0
    while (value >= 1024.0 && unitIndex < units.lastIndex) {
        value /= 1024.0
        unitIndex++
    }
    return if (unitIndex == 0) {
        "${bytes} ${units[unitIndex]}"
    } else {
        String.format(Locale.getDefault(), "%.1f %s", value, units[unitIndex])
    }
}

internal fun formatBrowserModified(timestamp: Long): String =
    if (timestamp > 0L) formatUpdated(timestamp) else "Unknown date"

/**
 * Small thumbnail for an image entry, decoded off the main thread and downsampled hard —
 * these are only ever drawn at 56dp, and a delete confirmation may show several at once.
 * Returns null for anything that is not a decodable image, so callers fall back to the name.
 */
@Composable
internal fun rememberFileThumbnail(file: VeritasBrowserFile): Bitmap? {
    val context = LocalContext.current
    var thumb by remember(file.uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file.uri) {
        if (file.type != VeritasBrowserTab.OCR) return@LaunchedEffect
        thumb = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(file.uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                var sample = 1
                while (bounds.outWidth / sample > 256 || bounds.outHeight / sample > 256) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(file.uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
            }.getOrNull()
        }
    }
    return thumb
}

/** One doomed file: its picture when we have one, otherwise its name and folder. */
@Composable
internal fun DeletePreviewRow(file: VeritasBrowserFile) {
    val thumb = rememberFileThumbnail(file)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            val bmp = thumb
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Icon(fileIcon(file), contentDescription = null, tint = fileTint(file), modifier = Modifier.size(24.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                file.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                file.relativePath.ifBlank { file.rootLabel },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun FileBrowserDeleteConfirmationDialog(
    doomedFiles: List<VeritasBrowserFile>,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    if (doomedFiles.isEmpty()) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (doomedFiles.size == 1) menuString(R.string.ui_delete_this_file) else menuString(R.string.l10n_dynamic_018, localizedUiValue(doomedFiles.size)),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    menuString(R.string.ui_this_removes_the_file_from_your_phone_s_storage_not_just_from_ver),
                    style = MaterialTheme.typography.bodyMedium
                )
                Column(
                    modifier = Modifier
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    doomedFiles.take(5).forEach { file -> DeletePreviewRow(file) }
                }
                if (doomedFiles.size > 5) {
                    Text(
                        menuString(R.string.l10n_dynamic_019, localizedUiValue(doomedFiles.size - 5)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                colors = dangerButtonColors()
            ) { Text(menuString(R.string.ui_delete)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(menuString(R.string.ui_cancel)) }
        }
    )
}

@Composable
internal fun FileBrowserEmptyState(
    onPickFolder: () -> Unit,
    onRequestAllFilesAccess: () -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(PageMargin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(menuString(R.string.ui_no_file_access_yet), style = MaterialTheme.typography.titleLarge)
        Text(menuString(R.string.ui_grant_all_files_access_for_broad_phone_storage_browsing_or_choose), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onRequestAllFilesAccess, modifier = Modifier.padding(top = 8.dp)) { Text(menuString(R.string.ui_grant_all_files_access)) }
        FilledTonalButton(onClick = onPickFolder) { Text(menuString(R.string.ui_folders_to_scan)) }
    }
}

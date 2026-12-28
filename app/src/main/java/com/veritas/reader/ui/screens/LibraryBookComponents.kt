package com.veritas.reader.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import com.veritas.reader.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.vernWell

@Composable
internal fun LibrarySearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, onDone: (() -> Unit)? = null, takeFocus: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    // A search that was just opened is ready for typing.
    LaunchedEffect(Unit) { if (takeFocus && value.isEmpty()) focus.requestFocus() }
    BasicTextField(value, onChange, modifier.focusRequester(focus).heightIn(min = 48.dp)
        .vernWell(VeritasPackStyle.chipShape()), singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onDone?.invoke() }),
        cursorBrush = SolidColor(scheme.primary), textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
        decorationBox = { innerField ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Search, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    innerField()
                }
                if (value.isNotEmpty()) IconButton({ onChange("") }, Modifier.size(40.dp)) { Icon(Icons.Default.Close, com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_clear_search), tint = scheme.onSurfaceVariant) }
            }
        })
}


@Composable
internal fun LibraryBookSurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier, shape = VeritasPackStyle.cardShape(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = VeritasPackStyle.surfaceAlpha())), content = content)
}

@Composable
internal fun DocumentArtwork(document: SavedDocument, modifier: Modifier = Modifier, compact: Boolean = false) {
    val context = LocalContext.current
    val cover by produceState<android.graphics.Bitmap?>(null, document.id, document.catalogId) {
        value = withContext(Dispatchers.IO) { BookCoverLoader.document(context, document.id, document.catalogId) }
    }
    Box(modifier.clip(RoundedCornerShape(6.dp))) {
        if (cover != null) Image(cover!!.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else VeritasCoverPlaceholder(document.id, document.title, document.sourceLabel, Modifier.fillMaxSize(), compact = compact)
    }
}


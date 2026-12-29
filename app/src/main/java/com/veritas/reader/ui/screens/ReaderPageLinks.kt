package com.veritas.reader.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.veritas.reader.LocalVeritasBackdrop
import com.veritas.reader.PageLink
import com.veritas.reader.R
import com.veritas.reader.VernAlertDialog
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.TextButton

/** Asks before leaving the book for an address printed in it. Only web and mail addresses are ever offered. */
@Composable
internal fun OpenLinkDialog(link: PageLink, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val mail = link.address.startsWith("mailto:")
    VernAlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(onClick = {
                onDismiss()
                val address = link.address.toUri().normalizeScheme()
                if (address.scheme in setOf("https", "http", "mailto")) runCatching {
                    context.startActivity(Intent(if (mail) Intent.ACTION_SENDTO else Intent.ACTION_VIEW, address))
                }.onFailure { Toast.makeText(context, link.address.removePrefix("mailto:"), Toast.LENGTH_LONG).show() }
            }) { Text(menuString(R.string.ui_open)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(menuString(R.string.ui_cancel)) } },
        title = { Text(menuString(if (mail) R.string.reader_open_mail else R.string.reader_open_link), style = MaterialTheme.typography.titleMedium) },
        text = {
            Text(link.address.removePrefix("mailto:").removePrefix("https://"), Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState()))
        }
    )
}

/** A note from the foot of the page, shown where the dock is while the reader stays at the line they were on. */
@Composable
internal fun ReaderNoteCard(words: String, onClose: () -> Unit, onGoTo: () -> Unit, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalVeritasBackdrop provides null) {
        Column(
            modifier.widthIn(max = 560.dp).fillMaxWidth().dockSurface(RoundedCornerShape(22.dp), rememberDockChrome())
                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp).testTag("reader-note-card")
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Text(words, Modifier.weight(1f).heightIn(max = 200.dp).verticalScroll(rememberScrollState()).padding(top = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, menuString(R.string.ui_close), tint = MaterialTheme.colorScheme.onSurface)
                }
            }
            TextButton(onClick = onGoTo) { Text(menuString(R.string.reader_go_to_note)) }
        }
    }
}

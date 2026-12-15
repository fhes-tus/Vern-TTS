package com.veritas.reader.ui.screens

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.veritas.reader.R
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.VernMaterial

/** One of the stacked actions on the right of the title (download, read, favourite). */
internal class BookDetailAction(
    val painter: @Composable () -> Painter,
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val active: Boolean = false,
    val busy: Boolean = false,
    val tag: String = ""
)

/*
 * The book detail page, shared by library books and the classics catalog so both
 * look the same. It reproduces design-refs/book-detail/01:
 *   ( ● )                                   [share]
 *   ┌──────────────── large rounded cover ────────────────┐
 *   └─────────────────────────────────────────────────────┘
 *   PDF · 223 pages · 5 h 20 min                    ⤓
 *   A Guide to                                       📖
 *   the Good Life                                    ♡
 *   By: William B. Irvine
 *   One of the great fears many of us face is …
 * Vern has no ratings, so the stars become type · pages · time; share takes the
 * reference's two-line menu spot; the round button top-left closes the page.
 */
@Composable
internal fun BookDetailPage(
    onClose: () -> Unit,
    onShare: () -> Unit,
    coverBitmap: Bitmap?,
    coverFallback: @Composable () -> Unit,
    meta: String,
    title: String,
    author: String?,
    overview: String,
    actions: List<BookDetailAction>,
    extra: @Composable ColumnScope.() -> Unit = {}
) {
    // Vern's own full-page window (owner, 15 December 2026: the active look must reach this page): it slides in like
    // other pages, sets the bars, lends Liquid Glass its window, and the page wears the look's background.
    com.veritas.reader.VernDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val scheme = MaterialTheme.colorScheme
        Box(Modifier.fillMaxSize().background(scheme.background).background(com.veritas.reader.VeritasPackStyle.backgroundBrush(scheme))) {
            Column(
                Modifier
                    .fillMaxSize()
                    // Outside the scroll, so text never slides under the clock or the navigation buttons.
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp)
                    .padding(top = 12.dp, bottom = 28.dp)
                    .testTag("book-detail-page")
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    // The look's own round button: raised in Neumorphic, glass in Liquid Glass, tonal elsewhere.
                    com.veritas.reader.ui.kit.FilledTonalIconButton(onClick = onClose, modifier = Modifier.size(44.dp).testTag("book-detail-close")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, menuString(R.string.ui_back), modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onShare, modifier = Modifier.testTag("book-detail-share")) {
                        Icon(painterResource(R.drawable.ic_m3_share), menuString(R.string.ui_share))
                    }
                }

                Spacer(Modifier.height(20.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.96f)
                        .clip(RoundedCornerShape(30.dp))
                        .background(scheme.surfaceVariant)
                        .testTag("book-detail-cover"),
                    contentAlignment = Alignment.Center
                ) {
                    if (coverBitmap != null) {
                        Image(coverBitmap.asImageBitmap(), title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        coverFallback()
                    }
                }

                Spacer(Modifier.height(24.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            meta,
                            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 0.6.sp),
                            color = VernMaterial.ink(),
                            modifier = Modifier.testTag("book-detail-meta")
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(title, style = MaterialTheme.typography.headlineLarge.asBookTitle(), color = scheme.onBackground)
                        if (!author.isNullOrBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(menuString(R.string.book_detail_by, author), style = MaterialTheme.typography.titleSmall.asBookTitle(),
                                color = scheme.onBackground)
                        }
                        Spacer(Modifier.height(14.dp))
                        var expanded by rememberSaveable(title) { mutableStateOf(false) }
                        Text(
                            overview,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = LocalVernBookFace.current ?: MaterialTheme.typography.bodyMedium.fontFamily),
                            color = scheme.onBackground.copy(alpha = .85f),
                            maxLines = if (expanded) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clickable { expanded = !expanded }
                                .animateContentSize()
                                .testTag("book-detail-overview")
                        )
                    }
                    Column(
                        Modifier.padding(start = 12.dp, top = 28.dp).widthIn(min = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        actions.forEach { action ->
                            IconButton(
                                onClick = action.onClick,
                                enabled = action.enabled && !action.busy,
                                modifier = Modifier.testTag(action.tag)
                            ) {
                                if (action.busy) {
                                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        action.painter(),
                                        action.label,
                                        tint = when {
                                            action.active -> scheme.primary
                                            action.enabled -> LocalContentColor.current
                                            else -> LocalContentColor.current.copy(alpha = .38f)
                                        },
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { extra() }
            }
        }
    }
}

internal fun bookDetailMeta(type: String, pages: String?, time: String?): String =
    listOfNotNull(type.takeIf { it.isNotBlank() }, pages, time).joinToString("  ·  ")


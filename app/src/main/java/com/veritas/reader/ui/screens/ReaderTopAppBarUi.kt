package com.veritas.reader.ui.screens

import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.filled.StayCurrentLandscape
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding


import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Pending
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.AiAssistantOption
import com.veritas.reader.AskAiSettings
import com.veritas.reader.NarrationSettings
import com.veritas.reader.PaperToneMode
import com.veritas.reader.R
import com.veritas.reader.ReaderDocument
import com.veritas.reader.ReaderMode
import com.veritas.reader.VeritasSleepTimerSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.veritas.reader.ui.kit.Surface

@Composable
internal fun ReaderTopAppBar(
    modifier: Modifier = Modifier,
    document: ReaderDocument,
    progressLabel: String,
    topBarOffset: Float,
    topBarVisible: Boolean,
    /** The page's colour; in Liquid Glass the bar is glass tinted from it, so the title stays readable on any tone. */
    pageColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    onBackToLibrary: () -> Unit,
    showSearch: Boolean,
    onToggleSearch: (Boolean) -> Unit,
    onOpenDocumentNotes: () -> Unit,
    onOpenOutline: () -> Unit,
    onOutlinePositioned: (androidx.compose.ui.geometry.Offset) -> Unit = {},
    showTools: Boolean,
    onShowToolsChange: (Boolean) -> Unit,
    showBookmarks: Boolean,
    onToggleBookmarks: (Boolean) -> Unit,
    hasCanvas: Boolean,
    noteCount: Int,
    narrationSettings: NarrationSettings,
    isQueued: Boolean,
    queueCount: Int,
    askAiSettings: AskAiSettings,
    onOpenCanvas: () -> Unit,
    onOpenStudyTools: () -> Unit,
    onOpenTranslationTools: () -> Unit,
    sleepTimerSnapshot: VeritasSleepTimerSnapshot?,
    onOpenSleepTimer: () -> Unit,
    state: ReaderScreenState,
    onOpenReadingLists: () -> Unit,
    onOpenReadingHistory: () -> Unit,
    onAskCurrentSection: () -> Unit,
    onOpenAskAi: (Boolean) -> Unit,
    onSelectAskAiAssistant: (AiAssistantOption, String) -> Unit,
    onOpenTextEditor: () -> Unit,
    onOpenTextSettings: () -> Unit = {},
    onStartRecord: () -> Unit,
    onOpenReaderSettings: () -> Unit,
    onOpenVoiceStudio: () -> Unit,
    onOpenNarrationStudio: () -> Unit,
    onOpenPronunciationRules: () -> Unit,
    onExportAudio: () -> Unit,
    onExportStudyGuidePdf: () -> Unit,
    onToggleQueue: () -> Unit,
    onPlayQueue: () -> Unit,
    onOpenRsvpSpeedReader: () -> Unit,
    onOpenDocumentDetails: () -> Unit,
    onOpenJumpToPage: () -> Unit = {},
    onAddGeneralNote: () -> Unit = {},
    onAddSentenceNote: () -> Unit = {},
    onOpenBookmarks: () -> Unit = {},
    onReaderModeChange: (ReaderMode) -> Unit,
    pageItems: List<ReaderPageItem>,
    pagerState: androidx.compose.foundation.pager.PagerState,
    coroutineScope: CoroutineScope,
    progress: Float,
    onSearchQueryChange: (String) -> Unit,
    onPaperToneModeChange: (PaperToneMode) -> Unit = {},
    onSentenceClick: (Int) -> Unit = {},
    verticalPageIndex: Int? = null,
    onVerticalPageSelected: ((Int) -> Unit)? = null,
    onReadingSettingsChange: (com.veritas.reader.ReaderSettings) -> Unit = {}
) {
    var internalShowTools by remember(showTools) { mutableStateOf(showTools) }

        val glassBar = tintedGlassBar(pageColor)
        // 2. Docked Top app bar (Collapsible)
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer { translationY = topBarOffset }
                .testTag("reader-top-controls"),
            color = glassBar?.first ?: com.veritas.reader.VeritasPackStyle.headerColor(MaterialTheme.colorScheme),
            shadowElevation = if (topBarVisible && glassBar == null) 3.dp else 0.dp
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            // The header's buttons are the round buttons of the active look, as in the PDF and original viewers
            // (owner, 16 December 2026): glass in Liquid Glass, raised in Neumorphic, tonal in the other packs.
            val chrome = rememberDockChrome()
            val ink = glassBar?.second ?: MaterialTheme.colorScheme.onSurface
            Box(Modifier.widthIn(max = 760.dp).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 12.dp, vertical = 8.dp)) {
                val actions: @Composable () -> Unit = {
                    // Orientation sits here and Tt in the bottom dock (owner, 21 December 2026; Tt was here from 15 December).
                    val orientation = rememberOrientationToggle()
                    TeachButton(VernTip.ROTATE, here = topBarVisible) {
                        BarCircle(chrome, menuString(if (orientation.first) com.veritas.reader.R.string.ui_switch_to_portrait
                            else com.veritas.reader.R.string.ui_switch_to_landscape), "reader-dock-orientation", orientation.second) {
                            Icon(if (orientation.first) Icons.Filled.StayCurrentPortrait else Icons.Filled.StayCurrentLandscape, null,
                                Modifier.size(20.dp), tint = ink)
                        }
                    }
                    TeachButton(VernTip.SEARCH, here = topBarVisible) {
                        BarCircle(chrome, menuString(com.veritas.reader.R.string.ui_search), "reader-header-search", { onToggleSearch(!showSearch) }) {
                            Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = ink)
                        }
                    }
                    Box {
                        TeachButton(VernTip.SLEEP_TIMER, VernTip.TRANSLATE, VernTip.JUMP, VernTip.FIX_TEXT, VernTip.EXPORT_AUDIO, here = topBarVisible, menu = true) {
                            BarCircle(chrome, menuString(com.veritas.reader.R.string.ui_more), "reader-header-more", { internalShowTools = true; onShowToolsChange(true) }) {
                                Icon(Icons.Outlined.Pending, null, Modifier.size(20.dp), tint = ink)
                            }
                        }
                        ReaderToolsMenu(
                            readerSettings = state.readerSettings,
                            onReadingSettingsChange = onReadingSettingsChange,
                            expanded = internalShowTools,
                            onDismiss = { internalShowTools = false; onShowToolsChange(false) },
                            summary = "${document.sourceLabel} • $progressLabel",
                            showSearch = showSearch,
                            showBookmarks = showBookmarks,
                            hasCanvas = hasCanvas,
                            noteCount = noteCount,
                            narrationEnabled = narrationSettings.enabled,
                            isQueued = isQueued,
                            queueCount = queueCount,
                            askAiSettings = askAiSettings,
onToggleSearch = { onToggleSearch(!showSearch) },
                            onToggleBookmarks = { onToggleBookmarks(!showBookmarks) },
                            onOpenDocumentNotes = onOpenDocumentNotes,
                            onOpenCanvas = onOpenCanvas,
                            onOpenStudyTools = onOpenStudyTools,
                            onOpenTranslationTools = onOpenTranslationTools,
                            sleepTimerLabel = sleepTimerSnapshot?.menuLabel(androidx.compose.ui.platform.LocalContext.current) ?: "",
                            onOpenSleepTimer = onOpenSleepTimer,
                            readingListCount = state.readingListCount,
                            activeDocumentReadingListCount = state.activeDocumentReadingListCount,
                            onOpenReadingLists = onOpenReadingLists,
                            onOpenReadingHistory = onOpenReadingHistory,
                            onAskCurrentSection = onAskCurrentSection,
onOpenAskAi = onOpenAskAi,
                            onSelectAskAiAssistant = onSelectAskAiAssistant,
                            onOpenTextEditor = onOpenTextEditor,
                            onStartRecord = onStartRecord,
                            onOpenReaderSettings = onOpenReaderSettings,
                            onOpenVoiceStudio = onOpenVoiceStudio,
                            onOpenNarrationStudio = onOpenNarrationStudio,
                            onOpenPronunciationRules = onOpenPronunciationRules,
                            onExportAudio = onExportAudio,
                            onExportStudyGuidePdf = onExportStudyGuidePdf,
                            onToggleQueue = onToggleQueue,
                            onPlayQueue = onPlayQueue,
                            onOpenRsvpSpeedReader = onOpenRsvpSpeedReader,
                            onOpenDocumentDetails = onOpenDocumentDetails,
                            onOpenJumpToPage = onOpenJumpToPage,
                            onAddGeneralNote = onAddGeneralNote,
                            onAddSentenceNote = onAddSentenceNote,
                            onOpenBookmarks = onOpenBookmarks
                        )
                    }
                    // Landscape only, set a little apart: the upright dock keeps Read | Listen and Play (owner, 22 December 2026).
                    if (dockAsRail()) {
                        Spacer(Modifier.width(12.dp))
                        TeachButton(VernTip.ORIGINAL_BUTTON, here = topBarVisible) {
                            BarCircle(chrome, menuString(com.veritas.reader.R.string.ui_original), "reader-dock-original", { onReaderModeChange(ReaderMode.ORIGINAL) }) {
                                Icon(Icons.Outlined.Description, null, Modifier.size(20.dp), tint = ink)
                            }
                        }
                        TeachButton(VernTip.TOOLS, VernTip.FONTS, VernTip.PAGE_EFFECTS, VernTip.SPEED_READER, here = topBarVisible) {
                            BarCircle(chrome, menuString(com.veritas.reader.R.string.reader_dock_tools), "reader-dock-tools", onOpenTextSettings) {
                                Icon(Icons.Outlined.TextFields, null, Modifier.size(20.dp), tint = ink)
                            }
                        }
                    }
                }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BarCircle(chrome, menuString(com.veritas.reader.R.string.ui_back), "reader-header-back", onBackToLibrary) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(20.dp), tint = ink)
                }
                TeachButton(VernTip.CONTENTS, here = topBarVisible) {
                    BarCircle(chrome, menuString(com.veritas.reader.R.string.ui_outline), "reader-header-outline", onOpenOutline,
                        Modifier.outlineRevealAnchor(onOutlinePositioned)) {
                        Icon(painterResource(id = R.drawable.ic_m3_toc), null, Modifier.size(20.dp), tint = ink)
                    }
                }
                Text(
                    document.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleLarge,
                    color = ink,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp).testTag("reader-header-document")
                )
                actions()
            }
            }
            }
        }


}

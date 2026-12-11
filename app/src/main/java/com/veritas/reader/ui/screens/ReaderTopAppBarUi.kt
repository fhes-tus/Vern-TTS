package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.platform.LocalDensity


import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Pending
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.AiAssistantOption
import com.veritas.reader.AskAiSettings
import com.veritas.reader.NarrationSettings
import com.veritas.reader.PaperToneMode
import com.veritas.reader.R
import com.veritas.reader.ReaderDocument
import com.veritas.reader.ReaderMode
import com.veritas.reader.ReaderModeToggle
import com.veritas.reader.VeritasSleepTimerSnapshot
import com.veritas.reader.ui.OnboardingController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun ReaderTopAppBar(
    modifier: Modifier = Modifier,
    document: ReaderDocument,
    progressLabel: String,
    topBarOffset: Float,
    topBarVisible: Boolean,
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

        // 2. Docked Top app bar (Collapsible)
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer { translationY = topBarOffset }
                .testTag("reader-top-controls"),
            color = com.veritas.reader.VeritasPackStyle.headerColor(MaterialTheme.colorScheme),
            tonalElevation = 0.dp,
            shadowElevation = if (topBarVisible) 3.dp else 0.dp
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            BoxWithConstraints(Modifier.widthIn(max = 760.dp).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 12.dp, vertical = 6.dp)) {
                val actions: @Composable () -> Unit = {
                    IconButton(
                        onClick = { onReaderModeChange(ReaderMode.ORIGINAL) },
                        modifier = Modifier.testTag("reader-header-original")
                    ) {
                        Icon(
                            Icons.Outlined.Description,
                            contentDescription = com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_original),
                            modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = { onToggleSearch(!showSearch) },
                        modifier = Modifier.testTag("reader-header-search")
                    ) { Icon(Icons.Outlined.Search, contentDescription = com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_search), modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface) }
                    Box {
                        IconButton(
                            onClick = { internalShowTools = true; onShowToolsChange(true) }
                        ) { Icon(Icons.Outlined.Pending, contentDescription = com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_more), modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface) }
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
                            sleepTimerLabel = sleepTimerSnapshot?.menuLabel() ?: "",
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
                }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBackToLibrary) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_back),
                        modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = onOpenOutline,
                    modifier = Modifier.outlineRevealAnchor(onOutlinePositioned)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_m3_toc),
                        contentDescription = com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_outline),
                        modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    document.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp).testTag("reader-header-document")
                )
                actions()
            }
            }
            }
        }


}

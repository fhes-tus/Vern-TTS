package com.veritas.reader.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.google.android.play.core.splitinstall.SplitInstallManagerFactory
import com.veritas.reader.AiAssistantOption
import com.veritas.reader.AiPromptLauncher
import com.veritas.reader.AiPromptScope
import com.veritas.reader.DeviceMenuTranslation
import com.veritas.reader.DocumentRepository
import com.veritas.reader.GeminiStudyService
import com.veritas.reader.LanguageDetector
import com.veritas.reader.PlaybackActions
import com.veritas.reader.PlaybackStateStore
import com.veritas.reader.R
import com.veritas.reader.ReaderDocument
import com.veritas.reader.ReaderTextModelCache
import com.veritas.reader.TranslatedBy
import com.veritas.reader.TranslationLauncher
import com.veritas.reader.TranslationRequest
import com.veritas.reader.TranslationRun
import com.veritas.reader.TranslationStage
import com.veritas.reader.aiAssistantIcon
import com.veritas.reader.aiAssistantOptions
import com.veritas.reader.bookAttachment
import com.veritas.reader.explicitStudyPageRange
import com.veritas.reader.sendPlaybackIntent
import com.veritas.reader.translationParts
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.ModalBottomSheet
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.RadioButton
import com.veritas.reader.ui.kit.Switch
import com.veritas.reader.ui.kit.vernTextFieldColors

private const val ON_PHONE = "phone"
private const val IN_VERN = "vern"
private const val GOOGLE = "google"
private const val CHOOSE = "chooser"

private enum class TranslatePage { SETUP, TARGET, SOURCE, USING, RESULT }

/** What to translate. SELECTION exists only when the sheet was opened from selected text. */
private enum class TranslatePart(val scope: AiPromptScope?) {
    SELECTION(null),
    SENTENCE(AiPromptScope.CURRENT_SENTENCE),
    PAGE(AiPromptScope.CURRENT_PAGE),
    SECTION(AiPromptScope.CURRENT_SECTION),
    PAGES(AiPromptScope.CUSTOM_PAGE_RANGE),
    BOOK(AiPromptScope.WHOLE_DOCUMENT)
}

/*
 * Translate, as one sheet that changes page instead of stacking sheets:
 *   [ Sentence | Page 42 | Section | More v ]
 *   [ From French > / Translate to Spanish > / Using On this phone > ]
 *   [ Translate ]
 * The result shows the translation, with the original above each paragraph on request, and
 * Listen, Save to notes and Copy.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TranslateSheet(
    document: ReaderDocument,
    currentIndex: Int,
    selection: String?,
    run: TranslationRun,
    runScope: CoroutineScope,
    onSaveNote: (String, String, (Boolean) -> Unit) -> Unit,
    onCopyText: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val prefs = remember(context) { context.getSharedPreferences("translate", Context.MODE_PRIVATE) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hasResult = run.request?.documentId == document.id && run.stage != TranslationStage.IDLE
    var savedPage by rememberSaveable {
        // Reopening shows the last translation, unless the reader has just selected something new.
        mutableStateOf(if (hasResult && selection == null) TranslatePage.RESULT else TranslatePage.SETUP)
    }
    // The result itself does not survive Android closing the app in the background.
    val page = if (savedPage == TranslatePage.RESULT && run.request == null) TranslatePage.SETUP else savedPage

    // ---- What to translate ----
    val pageCount = document.pageCount.coerceAtLeast(1)
    var part by rememberSaveable { mutableStateOf(if (selection != null) TranslatePart.SELECTION else TranslatePart.PAGE) }
    var firstPage by rememberSaveable { mutableStateOf("") }
    var lastPage by rememberSaveable { mutableStateOf("") }
    val pageRange = if (part == TranslatePart.PAGES) explicitStudyPageRange(firstPage, lastPage, pageCount) else null
    val currentPage by produceState<Int?>(null, document, currentIndex) {
        value = withContext(Dispatchers.Default) {
            ReaderTextModelCache.get(document.id, document.rawText, document.pageCount)
                .sentences.getOrNull(currentIndex)?.pageNumber?.coerceAtLeast(1) ?: 1
        }
    }
    val text by produceState<String?>(null, document, currentIndex, part, pageRange, selection) {
        value = null
        val scope = part.scope
        value = if (scope == null) selection.orEmpty().trim() else withContext(Dispatchers.Default) {
            AiPromptLauncher.extractTextForScope(document, currentIndex, scope, pageRange)
        }
    }
    val book by produceState<com.veritas.reader.BookAttachment?>(null, document.id) {
        value = withContext(Dispatchers.IO) { bookAttachment(context, document.id) }
    }

    // ---- Languages ----
    var chosenSource by rememberSaveable { mutableStateOf<String?>(null) }
    val detectedSource by produceState<String?>(null, text) {
        val sample = text
        value = if (sample.isNullOrBlank()) null else withContext(Dispatchers.IO) {
            (LanguageDetector.identify(sample)
                ?: document.id?.let { DocumentRepository(context.applicationContext).findDocument(it)?.language })
                ?.substringBefore('-')?.takeIf { it.isNotBlank() }
        }
    }
    val source = chosenSource ?: detectedSource
    var target by rememberSaveable {
        mutableStateOf(prefs.getString("target", null) ?: locale.language.takeIf { it in DeviceMenuTranslation.languages } ?: "en")
    }
    fun languageName(code: String) = Locale.forLanguageTag(code).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }

    // ---- Translator ----
    var showKeySetup by remember { mutableStateOf(false) }
    val hasKey = remember(showKeySetup) { GeminiStudyService.hasApiKey(context) }
    val providerLabel = remember(showKeySetup) { GeminiStudyService.getProvider(context).label }
    var savedTranslator by rememberSaveable { mutableStateOf(prefs.getString("using", ON_PHONE) ?: ON_PHONE) }
    val wholeBook = part == TranslatePart.BOOK
    val translator = when {
        // A whole book is slow and could be costly inside Vern, so it goes to another app.
        wholeBook && savedTranslator in setOf(ON_PHONE, IN_VERN, GOOGLE) -> CHOOSE
        savedTranslator == IN_VERN && !hasKey -> ON_PHONE
        else -> savedTranslator
    }
    val assistant = aiAssistantOptions.firstOrNull { it.id == translator }
    // Google Translate is shown in Vern too, since 16 December 2026.
    val staysInVern = translator == ON_PHONE || translator == IN_VERN || translator == GOOGLE
    val translatorLabel = when (translator) {
        ON_PHONE -> menuString(R.string.translate_phone)
        IN_VERN -> menuString(R.string.study_with_in_vern, providerLabel)
        GOOGLE -> menuString(R.string.definition_google_translate)
        else -> localizedCatalogLabel(assistant?.label.orEmpty())
    }
    var waitingForPaste by rememberSaveable { mutableStateOf(false) }
    var pasteFailed by remember { mutableStateOf(false) }

    val body = text.orEmpty()
    val problem = when {
        part == TranslatePart.PAGES && pageRange == null -> menuString(R.string.study_with_pages_error, localizedUiValue(pageCount))
        text != null && body.isBlank() -> menuString(R.string.study_ai_empty_scope)
        source != null && source == target && staysInVern -> menuString(R.string.translate_same_language, languageName(target))
        translator == ON_PHONE && source != null && source !in DeviceMenuTranslation.languages ->
            menuString(R.string.translate_not_on_phone, languageName(source))
        else -> null
    }
    val ready = problem == null && body.isNotBlank() && (translator != ON_PHONE || source != null)

    fun request() = TranslationRequest(
        document.id, document.title, translationParts(body), source, target, when (translator) {
            ON_PHONE -> TranslatedBy.PHONE
            IN_VERN -> TranslatedBy.VERN
            GOOGLE -> TranslatedBy.GOOGLE
            else -> TranslatedBy.ANOTHER_APP
        }
    )

    fun translate() {
        if (!ready) return
        prefs.edit().putString("target", target).apply()
        if (staysInVern) {
            run.start(runScope, context, request())
            savedPage = TranslatePage.RESULT
        } else {
            val opened = if (translator == GOOGLE) TranslationLauncher.openGoogle(context, body, target)
                else TranslationLauncher.openAssistant(context, assistant ?: aiAssistantOptions.first(), document.title, body, target,
                    book.takeIf { wholeBook })
            if (opened) waitingForPaste = true
        }
    }

    fun paste() {
        val pasted = runCatching {
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        }.getOrNull().orEmpty()
        // The clipboard may still hold what Vern sent out.
        pasteFailed = pasted.isEmpty() || pasted == body || (body.isNotBlank() && body in pasted)
        if (!pasteFailed) {
            run.showPasted(request(), pasted)
            waitingForPaste = false
            savedPage = TranslatePage.RESULT
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = page == TranslatePage.SETUP)
    ) {
        BackHandler(page != TranslatePage.SETUP) { savedPage = TranslatePage.SETUP }
        Column(
            Modifier.fillMaxWidth().imePadding().padding(horizontal = 24.dp).padding(bottom = 20.dp).testTag("translate-sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (page) {
                TranslatePage.SETUP -> Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    TranslateHeader(menuString(R.string.translate_title))
                    val pageLabel = menuString(R.string.study_with_page, currentPage?.let { localizedUiValue(it) } ?: "…")
                    val sentenceLabel = menuString(R.string.translate_sentence)
                    val partLabel = when (part) {
                        TranslatePart.PAGES -> pageRange?.let {
                            menuString(R.string.study_with_pages, localizedUiValue(it.first), localizedUiValue(it.last))
                        } ?: menuString(R.string.study_with_choose_pages)
                        TranslatePart.BOOK -> menuString(R.string.study_with_book)
                        else -> sentenceLabel
                    }
                    ScopePicker(
                        main = listOf(
                            if (selection != null) TranslatePart.SELECTION to menuString(R.string.translate_selection)
                                else TranslatePart.SENTENCE to sentenceLabel,
                            TranslatePart.PAGE to pageLabel,
                            TranslatePart.SECTION to menuString(R.string.study_with_section)
                        ),
                        more = listOfNotNull(
                            (TranslatePart.SENTENCE to sentenceLabel).takeIf { selection != null },
                            TranslatePart.PAGES to menuString(R.string.study_with_choose_pages),
                            TranslatePart.BOOK to menuString(R.string.study_with_book)
                        ),
                        selected = part,
                        selectedLabel = partLabel,
                        onSelect = { choice ->
                            if (choice == TranslatePart.PAGES && firstPage.isBlank() && lastPage.isBlank()) {
                                val current = (currentPage ?: 1).coerceIn(1, pageCount)
                                firstPage = current.toString()
                                lastPage = (current + 2).coerceAtMost(pageCount).toString()
                            }
                            part = choice
                        }
                    )
                    if (part == TranslatePart.PAGES) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PageField(firstPage, menuString(R.string.ui_from_page), pageRange == null, ImeAction.Next,
                                Modifier.weight(1f)) { firstPage = it }
                            PageField(lastPage, menuString(R.string.ui_to_page), pageRange == null, ImeAction.Done,
                                Modifier.weight(1f)) { lastPage = it }
                        }
                    }
                    SheetGroup {
                        TranslateChoice(
                            menuString(R.string.translate_from),
                            source?.let(::languageName) ?: menuString(if (text == null) R.string.translate_detecting else R.string.translate_choose)
                        ) { savedPage = TranslatePage.SOURCE }
                        TranslateChoice(menuString(R.string.translate_to), languageName(target)) { savedPage = TranslatePage.TARGET }
                        TranslateChoice(menuString(R.string.translate_using), translatorLabel) { savedPage = TranslatePage.USING }
                    }
                    val note = problem ?: when {
                        wholeBook -> menuString(if (book != null) R.string.study_with_book_file else R.string.translate_whole_book)
                        else -> null
                    }
                    if (note != null) {
                        Text(note, style = MaterialTheme.typography.bodyMedium,
                            color = if (problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    TranslateButton(
                        when {
                            staysInVern -> menuString(R.string.translate_title)
                            translator == CHOOSE -> menuString(R.string.translate_send)
                            else -> menuString(R.string.study_handoff_open_provider, translatorLabel)
                        },
                        enabled = ready, tag = "translate-start", onClick = ::translate
                    )
                    if (waitingForPaste) {
                        FilledTonalButton(
                            onClick = ::paste,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("translate-paste")
                        ) { Text(menuString(R.string.translate_paste)) }
                        if (pasteFailed) Text(menuString(R.string.translate_paste_empty), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                TranslatePage.TARGET, TranslatePage.SOURCE -> {
                    val choosingTarget = page == TranslatePage.TARGET
                    LanguagePage(
                        title = menuString(if (choosingTarget) R.string.translate_to else R.string.translate_from),
                        selected = if (choosingTarget) target else source,
                        nameOf = ::languageName,
                        onBack = { savedPage = TranslatePage.SETUP },
                        onSelect = { code ->
                            if (choosingTarget) target = code else chosenSource = code
                            savedPage = TranslatePage.SETUP
                        }
                    )
                }

                TranslatePage.USING -> UsingPage(
                    selected = translator,
                    wholeBook = wholeBook,
                    hasKey = hasKey,
                    providerLabel = providerLabel,
                    onBack = { savedPage = TranslatePage.SETUP },
                    onOpenKeySetup = { showKeySetup = true },
                    onSelect = { id ->
                        savedTranslator = id
                        prefs.edit().putString("using", id).apply()
                        waitingForPaste = false
                        savedPage = TranslatePage.SETUP
                    }
                )

                TranslatePage.RESULT -> TranslationResult(
                    run = run,
                    nameOf = ::languageName,
                    onBack = { savedPage = TranslatePage.SETUP },
                    onResume = { download -> run.resume(runScope, context, download) },
                    onSaveNote = onSaveNote,
                    onCopyText = onCopyText
                )
            }
        }
    }

    if (showKeySetup) {
        GeminiApiKeyDialog(onDismiss = {
            showKeySetup = false
            if (!hasKey && GeminiStudyService.hasApiKey(context)) {
                savedTranslator = IN_VERN
                prefs.edit().putString("using", IN_VERN).apply()
                savedPage = TranslatePage.SETUP
            }
        })
    }
}

@Composable
private fun TranslateHeader(title: String, onBack: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("translate-back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, menuString(R.string.ui_back))
            }
        }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun TranslateChoice(label: String, value: String, onClick: () -> Unit) {
    SheetRow(label, onClick = onClick) {
        Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 200.dp))
        SheetChevron()
    }
}

@Composable
private fun TranslateButton(label: String, enabled: Boolean, tag: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag(tag)
    ) { Text(label) }
}

@Composable
private fun ColumnScope.LanguagePage(
    title: String,
    selected: String?,
    nameOf: (String) -> String,
    onBack: () -> Unit,
    onSelect: (String) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val languages = remember(nameOf(DeviceMenuTranslation.languages.first())) {
        DeviceMenuTranslation.languages.map { it to nameOf(it) }.sortedBy { it.second.lowercase() }
    }
    // Also match the language's own name, so "Deutsch" finds German.
    val shown = languages.filter { (code, name) ->
        query.isBlank() || name.contains(query.trim(), ignoreCase = true) ||
            Locale.forLanguageTag(code).let { it.getDisplayLanguage(it) }.contains(query.trim(), ignoreCase = true)
    }
    TranslateHeader(title, onBack)
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        placeholder = { Text(menuString(R.string.translate_search)) },
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        singleLine = true,
        colors = vernTextFieldColors(),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = Modifier.fillMaxWidth().testTag("translate-language-search")
    )
    LazyColumn(
        Modifier.weight(1f, fill = false).fillMaxWidth().clip(RoundedCornerShape(10.dp)),
        verticalArrangement = Arrangement.spacedBy(SheetSeam)
    ) {
        items(shown, key = { it.first }) { (code, name) ->
            SheetRow(name, Modifier.fillMaxWidth().semantics { this.selected = code == selected }, onClick = { onSelect(code) }) {
                RadioButton(selected = code == selected, onClick = null)
            }
        }
    }
}

@Composable
private fun UsingPage(
    selected: String,
    wholeBook: Boolean,
    hasKey: Boolean,
    providerLabel: String,
    onBack: () -> Unit,
    onOpenKeySetup: () -> Unit,
    onSelect: (String) -> Unit
) {
    @Composable
    fun option(id: String, title: String, hint: String?, icon: androidx.compose.ui.graphics.vector.ImageVector) {
        SheetOption(
            title = title, subtitle = hint, icon = icon,
            modifier = Modifier.semantics { this.selected = id == selected },
            onClick = { onSelect(id) }
        ) { RadioButton(selected = id == selected, onClick = null) }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TranslateHeader(menuString(R.string.translate_using), onBack)
        if (wholeBook) {
            Text(menuString(R.string.translate_whole_book), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            SheetGroup {
                option(ON_PHONE, menuString(R.string.translate_phone), menuString(R.string.translate_phone_hint), Icons.Filled.StayCurrentPortrait)
                if (hasKey) {
                    option(IN_VERN, menuString(R.string.study_with_in_vern, providerLabel), menuString(R.string.translate_vern_hint),
                        Icons.Outlined.AutoAwesome)
                } else {
                    SheetOption(
                        title = menuString(R.string.study_with_setup), subtitle = menuString(R.string.study_with_setup_hint),
                        icon = Icons.Outlined.AutoAwesome, onClick = onOpenKeySetup
                    ) { SheetChevron() }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SheetLabel(menuString(R.string.study_with_other_apps))
            SheetGroup {
                if (!wholeBook) option(GOOGLE, menuString(R.string.definition_google_translate), null, Icons.Outlined.Translate)
                val apps: List<AiAssistantOption> = aiAssistantOptions.filter { it.id != CHOOSE } + aiAssistantOptions.filter { it.id == CHOOSE }
                apps.forEach { option(it.id, localizedCatalogLabel(it.label), null, aiAssistantIcon(it.id)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.TranslationResult(
    run: TranslationRun,
    nameOf: (String) -> String,
    onBack: () -> Unit,
    onResume: (Boolean) -> Unit,
    onSaveNote: (String, String, (Boolean) -> Unit) -> Unit,
    onCopyText: (String, String) -> Unit
) {
    val request = run.request ?: return
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val speaker = remember { TranslationSpeaker(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { speaker.release() } }
    var showOriginal by rememberSaveable { mutableStateOf(false) }
    val translated = run.parts.mapNotNull { it.translation }
    val confirmDownload = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }
    val busy = run.stage == TranslationStage.PREPARING || run.stage == TranslationStage.TRANSLATING

    TranslateHeader(nameOf(request.target), onBack)

    if (run.stage == TranslationStage.NEEDS_DOWNLOAD) {
        Text(menuString(R.string.translate_download_needed), style = MaterialTheme.typography.bodyLarge)
        TranslateButton(menuString(R.string.reader_fonts_download), enabled = true, tag = "translate-download") { onResume(true) }
        return
    }
    if (busy) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            val label = menuString(if (run.stage == TranslationStage.PREPARING) R.string.translate_preparing else R.string.translate_working)
            Text(run.percent?.let { "$label ${localizedUiValue(it)}%" } ?: label, style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        run.confirmation?.let { state ->
            TranslateButton(stringResource(R.string.menu_translation_confirm_download), enabled = true, tag = "translate-confirm") {
                SplitInstallManagerFactory.create(context).startConfirmationDialogForResult(state, confirmDownload)
            }
        }
    }
    run.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }

    if (translated.isNotEmpty()) {
        SheetGroup {
            SheetRow(menuString(R.string.translate_show_original), onClick = { showOriginal = !showOriginal }) {
                Switch(checked = showOriginal, onCheckedChange = { showOriginal = it })
            }
        }
        SelectionContainer(Modifier.weight(1f, fill = false)) {
            LazyColumn(Modifier.fillMaxWidth().testTag("translate-result"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(run.parts.filter { it.translation != null }) { _, part ->
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        // Each paragraph follows its own script's direction, whatever the app language is.
                        if (showOriginal) Text(part.original, color = scheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
                        Text(part.translation.orEmpty(), modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
                    }
                }
                item {
                    // Google requires its mark beside translations made by its phone model.
                    if (request.by == TranslatedBy.PHONE || request.by == TranslatedBy.GOOGLE) {
                        Image(painterResource(R.drawable.menu_translation_google), stringResource(R.string.menu_translation_attribution),
                            Modifier.height(24.dp))
                    } else Spacer(Modifier.height(1.dp))
                }
            }
        }
    }
    if (speaker.noVoice) {
        Text(menuString(R.string.translate_no_voice, nameOf(request.target)), style = MaterialTheme.typography.bodyMedium, color = scheme.error)
    }

    if (busy) {
        FilledTonalButton(
            onClick = { run.stop() },
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("translate-stop")
        ) { Text(menuString(R.string.ui_stop)) }
        return
    }
    if (run.stage == TranslationStage.STOPPED) {
        TranslateButton(menuString(if (translated.isEmpty()) R.string.ui_retry else R.string.translate_rest), enabled = true, tag = "translate-retry") {
            // Trying again after a failed download is itself agreement to download.
            onResume(true)
        }
    }
    if (translated.isNotEmpty()) {
        val full = if (showOriginal) run.parts.filter { it.translation != null }.joinToString("\n\n") { "${it.original}\n${it.translation}" }
            else translated.joinToString("\n\n")
        var saved by remember(full) { mutableStateOf<Boolean?>(null) }
        var saving by remember(full) { mutableStateOf(false) }
        val noteTitle = menuString(R.string.translate_note_title, request.bookTitle)
        if (saved == false) Text(menuString(R.string.study_ai_note_save_failed), color = scheme.error, style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { if (speaker.speaking) speaker.stop() else speaker.speak(translated, request.target) }, modifier = Modifier.heightIn(min = 50.dp).testTag("translate-listen")
            ) { Text(menuString(if (speaker.speaking) R.string.ui_stop else R.string.ui_listen)) }
            FilledTonalButton(
                onClick = { saving = true; onSaveNote(noteTitle, full) { saving = false; saved = it } },
                enabled = !saving && saved != true, modifier = Modifier.heightIn(min = 50.dp)
            ) { Text(menuString(if (saved == true) R.string.study_with_saved_notes else R.string.study_with_save_notes)) }
            FilledTonalButton(
                onClick = { onCopyText("Vern translation", full) }, modifier = Modifier.heightIn(min = 50.dp)
            ) { Text(menuString(R.string.ui_copy)) }
        }
    }
}

/** Reads a translation aloud in its own language with one of the phone's voices. */
internal class TranslationSpeaker(private val context: Context) {
    var speaking by mutableStateOf(false)
        private set
    var noVoice by mutableStateOf(false)
        private set
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var turn = 0

    fun speak(texts: List<String>, language: String) {
        release()
        noVoice = false
        speaking = true
        val current = turn
        // Two voices at once is unusable, so the book gives way.
        if (PlaybackStateStore.isPlaying) sendPlaybackIntent(context, PlaybackActions.ACTION_PAUSE)
        engine = TextToSpeech(context) { status -> main.post { if (current == turn) begin(status, texts, language, current) } }
    }

    private fun begin(status: Int, texts: List<String>, language: String, current: Int) {
        val tts = engine ?: return
        val locale = Locale.forLanguageTag(language)
        if (status != TextToSpeech.SUCCESS || tts.isLanguageAvailable(locale) < TextToSpeech.LANG_AVAILABLE) {
            release()
            noVoice = true
            return
        }
        tts.language = locale
        tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        val pieces = texts.flatMap { it.chunked(TextToSpeech.getMaxSpeechInputLength() - 1) }
        val last = pieces.lastIndex.toString()
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) { if (utteranceId == last) end() }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = end()
            private fun end() { main.post { if (current == turn) release() } }
        })
        pieces.forEachIndexed { index, piece -> tts.speak(piece, TextToSpeech.QUEUE_ADD, null, index.toString()) }
    }

    fun stop() = release()

    fun release() {
        turn++
        speaking = false
        engine?.let { runCatching { it.stop(); it.shutdown() } }
        engine = null
    }
}

package com.veritas.reader.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import com.veritas.reader.ui.kit.vernCard
import com.veritas.reader.VeritasPackStyle
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.*
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.veritas.reader.R
import com.veritas.reader.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.ModalBottomSheet
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.SuggestionChip
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernSegments
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.FilledTonalButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OfflineDictionarySheet(query: String, anchor: DictionaryLookupAnchor,
    onSaved: (List<GeneralNote>) -> Unit, onDismiss: () -> Unit) {
    // A fixed viewport keeps scrolling from repeatedly moving the sheet's height anchors.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetGesturesEnabled = false, dragHandle = null,
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp * .86f).dp)
            .verticalScroll(rememberScrollState()).imePadding()) {
            OfflineDictionaryPanel(query, anchor, onSaved, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), onDismiss,
                saveLookupsAutomatically = true)
        }
    }
}

/** The same real dictionary content is used in Study Hub and the contextual reader sheet. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun OfflineDictionaryPanel(initialQuery: String = "", anchor: DictionaryLookupAnchor = DictionaryLookupAnchor(),
    onSaved: (List<GeneralNote>) -> Unit = {}, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null,
    saveLookupsAutomatically: Boolean = false) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf(initialQuery.take(80)) }
    var submitted by rememberSaveable { mutableStateOf(initialQuery.take(80)) }
    var request by rememberSaveable { mutableStateOf(if (WordNetDictionary.query(initialQuery) == null) "" else UUID.randomUUID().toString()) }
    var result by remember { mutableStateOf<SavedDictionaryLookup?>(null) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pack by remember { mutableStateOf<DictionaryPackInfo?>(null) }
    var packChecked by remember { mutableStateOf(false) }
    var work by remember { mutableStateOf<WorkInfo?>(null) }
    var showRemove by remember { mutableStateOf(false) }
    var showSource by remember { mutableStateOf(false) }
    var translationText by remember { mutableStateOf<String?>(null) }
    var showPackDetails by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    var lookupSource by rememberSaveable { mutableStateOf<DictionaryLookupSource?>(null) }
    var browsing by rememberSaveable { mutableStateOf(false) }
    var browsePrefix by rememberSaveable { mutableStateOf("") }
    var browsePages by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val savedCallback by rememberUpdatedState(onSaved)
    LaunchedEffect(context) {
        val (hasInstalledFile, installedPack, manager) = withContext(Dispatchers.IO) {
            val installed = OfflineDictionaryStore.isInstalled(context)
            Triple(installed, if (installed) OfflineDictionaryStore.info(context) else null, WorkManager.getInstance(context))
        }
        pack = installedPack
        if (lookupSource == null) {
            lookupSource = if (hasInstalledFile) DictionaryLookupSource.OFFLINE else DictionaryLookupSource.ONLINE
            browsing = onClose == null && initialQuery.isBlank() && hasInstalledFile
        }
        packChecked = true
        manager.getWorkInfosForUniqueWorkFlow(DictionaryDownloadWorker.NAME).collect { infos ->
            work = infos.firstOrNull { !it.state.isFinished } ?: infos.firstOrNull()
            if (work?.state?.isFinished == true) pack = withContext(Dispatchers.IO) { OfflineDictionaryStore.info(context) }
        }
    }
    // Which part of the entry is being read: the word, then each meaning. Null when silent.
    var speaking by remember { mutableStateOf<Int?>(null) }
    var speakTurn by remember { mutableIntStateOf(0) }
    fun stopSpeaking() {
        speakTurn++
        if (speaking != null) VoiceManager.releasePreviewEngine()
        speaking = null
    }
    fun speak(parts: List<IndexedValue<String>>) {
        // Two voices at once is unusable, so the book gives way.
        if (PlaybackStateStore.isPlaying) sendPlaybackIntent(context, PlaybackActions.ACTION_PAUSE)
        val turn = ++speakTurn
        val voice = DocumentRepository(context).loadVoiceSettings()
        fun next(at: Int) {
            if (turn != speakTurn) return
            speaking = parts.getOrNull(at)?.index
            if (speaking == null) return
            VoiceManager.previewVoice(context, voice.enginePackage, voice.voiceName, parts[at].value) { failed ->
                if (turn == speakTurn) { if (failed == null) next(at + 1) else speaking = null }
            }
        }
        next(0)
    }
    DisposableEffect(request) { onDispose { stopSpeaking() } }
    fun canLookUp(word: String) = lookupSource != DictionaryLookupSource.OFFLINE || pack != null || GrammarWords.of(context).lookup(word) != null
    val lookupAvailable = canLookUp(submitted)
    LaunchedEffect(request, lookupSource, packChecked, lookupAvailable) {
        val source = lookupSource ?: return@LaunchedEffect
        if (!packChecked || request.isBlank()) return@LaunchedEffect
        if (!lookupAvailable) {
            loading = false
            return@LaunchedEffect
        }
        val lookupRequest = request
        val lookupWord = submitted
        loading = true; result = null; error = null
        try {
            val found = if (!saveLookupsAutomatically) lookupDictionaryWord(context, lookupWord, source, anchor)
                else lookupAndSaveDictionaryWord(context, lookupWord, anchor, lookupRequest, source)
            if (request != lookupRequest) return@LaunchedEffect
            result = found
            if (found.saved) savedCallback(found.notes)
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { if (request == lookupRequest) error = "Could not finish this lookup. Please try again." }
        finally { if (request == lookupRequest) loading = false }
    }
    fun search(word: String = query, updateField: Boolean = true) {
        if (!packChecked || WordNetDictionary.query(word) == null || (updateField && !canLookUp(word))) return
        browsing = false
        submitted = word.take(80)
        if (updateField) query = submitted
        result = null; error = null; request = UUID.randomUUID().toString()
        loading = canLookUp(submitted)
        focus.clearFocus(); keyboard?.hide()
    }
    fun selectSource(source: DictionaryLookupSource) {
        if (source == lookupSource) return
        val reopenWord = !browsing && request.isNotBlank() && WordNetDictionary.query(submitted) != null
        lookupSource = source; result = null; error = null; request = ""; loading = false
        browsing = source == DictionaryLookupSource.OFFLINE && onClose == null && !reopenWord
        if (reopenWord) search(submitted, updateField = false)
    }
    fun cancelDownload() { scope.launch { withContext(Dispatchers.IO) {
        WorkManager.getInstance(context).cancelUniqueWork(DictionaryDownloadWorker.NAME).result.get()
        OfflineDictionaryStore.clearInterrupted(context)
    } } }
    LaunchedEffect(pack != null, lookupSource) {
        if (pack != null && lookupSource == DictionaryLookupSource.OFFLINE && !browsing && request.isBlank() && WordNetDictionary.query(query) != null) search()
    }
    if (showPackDetails) OfflineDictionaryPackDialog(pack, work,
        onDownload = { DictionaryDownloadWorker.enqueue(context) }, onCancel = ::cancelDownload,
        onRemove = { showPackDetails = false; showRemove = true }, onSource = { showSource = true },
        onDismiss = { showPackDetails = false })
    if (showRemove) VernAlertDialog(onDismissRequest = { showRemove = false },
        title = { Text(menuString(R.string.dict_remove_title)) },
        text = { Text(menuString(R.string.dict_remove_message)) },
        confirmButton = { TextButton(onClick = {
            showRemove = false
            scope.launch { try {
                withContext(Dispatchers.IO) {
                    WorkManager.getInstance(context).cancelUniqueWork(DictionaryDownloadWorker.NAME).result.get()
                    OfflineDictionaryStore.remove(context)
                }
                pack = null
            } catch (_: Exception) { error = "Could not remove the dictionary. Try again." } }
        }) { Text(menuString(R.string.dict_remove_action)) } }, dismissButton = { TextButton({ showRemove = false }) { Text(menuString(R.string.dict_cancel)) } })
    translationText?.let { DefinitionTranslationDialog(it, onClose = { translationText = null }) }
    if (showSource) VernAlertDialog(onDismissRequest = { showSource = false }, title = { Text(menuString(R.string.dict_source_title)) },
        text = { Text(EnglishDictionaryPack.CREDIT + "\n\nThe offline pack contains English nouns, verbs, adjectives and adverbs. Switch to Online to search the online dictionary services.") },
        confirmButton = { TextButton({ context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(EnglishDictionaryPack.LICENSE))) }) { Text(menuString(R.string.dict_license)) } },
        dismissButton = { TextButton({ showSource = false }) { Text(menuString(R.string.dict_done)) } })

    Column(modifier.widthIn(max = com.veritas.reader.ui.kit.ContentWidth).fillMaxWidth().testTag("offline-dictionary"), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (!packChecked) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(menuString(R.string.ui_loading), Modifier.weight(1f))
                if (onClose != null) IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, menuString(R.string.dict_close)) }
            }
            return@Column
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            VernSegments(listOf<DictionaryLookupSource?>(DictionaryLookupSource.OFFLINE, DictionaryLookupSource.ONLINE), lookupSource, { it?.let(::selectSource) },
                Modifier.weight(1f), itemModifier = { Modifier.testTag("dictionary-source-${it?.name?.lowercase()}") }) { source ->
                Text(if (source == DictionaryLookupSource.OFFLINE) menuString(R.string.dict_offline) else menuString(R.string.dict_online))
            }
            Box {
                IconButton(onClick = { showOptions = true }) { Icon(Icons.Outlined.MoreVert, menuString(R.string.dict_options)) }
                DropdownMenu(expanded = showOptions, onDismissRequest = { showOptions = false }) {
                    DropdownMenuItem(
                        text = { Text(menuString(R.string.translate_title)) },
                        leadingIcon = { Icon(Icons.Outlined.Translate, null) },
                        enabled = result != null || query.isNotBlank(),
                        onClick = {
                            showOptions = false
                            translationText = result?.translationContent() ?: query.trim()
                        }
                    )
                    // From the reader, "Search Google" takes the pack's place (owner, 21 December 2026); the pack is still
                    // managed from Study hub's dictionary page, the only place it can be downloaded or removed.
                    DropdownMenuItem(text = { Text(menuString(R.string.dict_search_google)) },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        enabled = (result?.displayedWord ?: query).isNotBlank(),
                        modifier = Modifier.testTag("dictionary-search-google"),
                        onClick = { showOptions = false; searchGoogle(context, result?.displayedWord ?: query) })
                    if (onClose == null) DropdownMenuItem(text = { Text(menuString(R.string.dict_offline_pack_title)) }, onClick = { showOptions = false; showPackDetails = true })
                    if (lookupSource == DictionaryLookupSource.OFFLINE) DropdownMenuItem(text = { Text(menuString(R.string.dict_source_license)) },
                        onClick = { showOptions = false; showSource = true })
                    if (lookupSource == DictionaryLookupSource.ONLINE) result?.meaning?.sourceUrl?.let { sourceUrl ->
                        DropdownMenuItem(text = { Text(menuString(R.string.dict_source)) }, onClick = {
                            showOptions = false
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(sourceUrl))) }
                        })
                    }
                }
            }
            if (onClose != null) IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, menuString(R.string.dict_close)) }
        }
        OutlinedTextField(query, {
            query = it.take(80)
            if (onClose == null && lookupSource == DictionaryLookupSource.OFFLINE) { browsing = true; browsePrefix = query; browsePages = emptyList() }
        }, singleLine = true,
            label = { Text(if (browsing && pack != null) menuString(R.string.dict_filter_word_list) else menuString(R.string.dict_word_or_phrase)) }, modifier = Modifier.fillMaxWidth().testTag("dictionary-query"),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { search() }),
            trailingIcon = { IconButton(onClick = { search() }, enabled = query.isNotBlank() && !loading && canLookUp(query),
                modifier = Modifier.testTag("dictionary-search")) { Icon(Icons.Outlined.Search, menuString(R.string.dict_search_definitions)) } })

        if (lookupSource == DictionaryLookupSource.OFFLINE && pack == null) {
            Text(menuString(R.string.dict_download_prompt), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            OfflineDictionaryDownloadControls(work, onDownload = { DictionaryDownloadWorker.enqueue(context) }, onCancel = ::cancelDownload)
        }
        if (lookupSource == DictionaryLookupSource.OFFLINE && onClose == null && pack != null) {
            if (browsing) OfflineDictionaryWordList(
                prefix = browsePrefix, after = browsePages.lastOrNull(), pageNumber = browsePages.size + 1,
                onPrefixChange = { browsePrefix = it; query = it; browsePages = emptyList() },
                onPrevious = { browsePages = browsePages.dropLast(1) },
                onNext = { if (browsePages.lastOrNull() != it) browsePages = browsePages + it }, onOpenWord = { search(it) })
            else TextButton(onClick = { browsing = true; query = browsePrefix }, modifier = Modifier.testTag("dictionary-browse")) {
                Text(menuString(R.string.dict_back_to_list))
            }
        }
        if (loading) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(menuString(R.string.dict_looking_up, submitted), style = MaterialTheme.typography.bodyMedium)
        }
        error?.let { Text(it, color = colors.error) }
        result?.takeUnless { browsing }?.let { found ->
            val entry = found.entry
            val senses = entry?.senses ?: found.meaning.senses.ifEmpty {
                if (found.meaning.definition == VocabularyLookup.UNAVAILABLE) emptyList()
                else listOf(DictionarySense("", found.meaning.definition, found.meaning.examples, emptyList()))
            }
            // The word card (owner chose sketch A, 21 December 2026): the word in the book's serif with its sound,
            // its saved state and its kinds; the meanings grouped by kind as a printed dictionary does.
            DictionaryWordCard(
                word = found.displayedWord,
                pronunciation = found.meaning.pronunciation,
                kinds = senses.map { it.partOfSpeech }.filter { it.isNotBlank() }.distinct(),
                note = when {
                    entry != null && found.displayedWord != found.word -> "${found.word} → ${found.displayedWord}"
                    else -> null
                },
                saved = found.saved,
                savedLabel = if (senses.isNotEmpty()) menuString(R.string.dict_saved_to_vocab) else menuString(R.string.dict_saved_to_vocab_no_meaning),
                canSave = !saveLookupsAutomatically && senses.isNotEmpty() && !saving,
                onSave = {
                    val savingRequest = request
                    error = null
                    saving = true
                    scope.launch {
                        try {
                            val saved = saveDictionaryLookupResult(context, found)
                            if (request == savingRequest) result = saved
                            savedCallback(saved.notes)
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (_: Exception) { if (request == savingRequest) error = resources.getString(R.string.dict_save_error) }
                        finally { saving = false }
                    }
                },
                onSpeak = { speak(listOf(IndexedValue(-1, found.displayedWord))) }
            )
            if (senses.isEmpty()) DictionaryNotFound(
                if (found.source == DictionaryLookupSource.OFFLINE) menuString(R.string.dict_not_found_offline) else menuString(R.string.dict_not_found_online)
            ) { searchGoogle(context, found.displayedWord) }
            val spokenParts = spokenEntry(found.displayedWord, senses)
            senses.withIndex().groupBy { it.value.partOfSpeech.trim() }.forEach { (kind, group) ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (kind.isNotBlank()) Text(kind.uppercase(), style = MaterialTheme.typography.labelLarge,
                        color = VernMaterial.ink(), letterSpacing = androidx.compose.ui.unit.TextUnit(1.2f, androidx.compose.ui.unit.TextUnitType.Sp))
                    group.forEachIndexed { index, (place, sense) ->
                        val read = speaking == place
                        Row(Modifier.fillMaxWidth()
                            .background(if (read) VernMaterial.ink().copy(alpha = .12f) else Color.Transparent, MaterialTheme.shapes.medium)
                            .clickable(onClickLabel = menuString(R.string.ui_listen)) {
                                if (read) stopSpeaking() else speak(listOf(spokenParts[place + 1]))
                            }.testTag("dictionary-meaning-$place"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(localizedUiValue(index + 1), style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant,
                                modifier = Modifier.widthIn(min = 18.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                sense.pronunciation?.takeIf { it != group.getOrNull(index - 1)?.value?.pronunciation }?.let {
                                    Text(it, style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = colors.onSurfaceVariant)
                                }
                                Text(sense.definition, style = MaterialTheme.typography.bodyLarge)
                                sense.examples.forEach { example -> DictionaryExample(example) }
                                if (sense.synonyms.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    sense.synonyms.forEach { synonym -> SuggestionChip(onClick = { search(synonym) }, label = { Text(synonym) }) }
                                }
                            }
                        }
                    }
                }
            }
            if (entry?.ownList == true) Text(menuString(R.string.dict_own_list), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (senses.isNotEmpty()) FilledTonalButton(onClick = { if (speaking != null) stopSpeaking() else speak(spokenParts) },
                    modifier = Modifier.testTag("dictionary-listen")) {
                    Icon(if (speaking != null) Icons.Filled.Stop else Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(menuString(if (speaking != null) R.string.ui_stop else R.string.ui_listen))
                }
                if (senses.isNotEmpty()) FilledTonalButton(onClick = { copyTextToClipboard(context, "Dictionary definition", "${found.displayedWord}\n${found.meaning.definition}\n${found.meaning.examples.joinToString("\n")}") }) {
                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(menuString(R.string.dict_copy_definition))
                }
                FilledTonalButton(onClick = { translationText = found.translationContent() }) {
                    Icon(Icons.Outlined.Translate, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(menuString(R.string.translate_title))
                }
                if (senses.isNotEmpty()) FilledTonalButton(onClick = { searchGoogle(context, found.displayedWord) }) {
                    Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(menuString(R.string.dict_google_short))
                }
            }
        }
        if (request.isBlank() && lookupSource == DictionaryLookupSource.ONLINE) Text(
            if (!saveLookupsAutomatically) menuString(R.string.dict_optional_save_hint)
            else menuString(R.string.dict_online_hint), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
    }
}

/** The whole entry for the voice: the word (-1), then each meaning with its examples and similar words. */
internal fun spokenEntry(word: String, senses: List<DictionarySense>): List<IndexedValue<String>> =
    listOf(IndexedValue(-1, word)) + senses.mapIndexed { index, sense ->
        val previous = senses.getOrNull(index - 1)?.partOfSpeech?.trim()
        val kind = sense.partOfSpeech.trim().takeIf { it.isNotEmpty() && it != previous }
        IndexedValue(index, listOfNotNull(kind, "${index + 1}", sense.definition,
            sense.examples.takeIf { it.isNotEmpty() }?.joinToString(". ", "For example: "),
            sense.synonyms.takeIf { it.isNotEmpty() }?.joinToString(", ", "Similar words: "))
            .joinToString(" ") { com.veritas.reader.tts.NeuralSpeechText.closed(it) })
    }

/** The looked-up word: large in the book's serif, its sound and its kinds, with saving at hand. */
@Composable
private fun DictionaryWordCard(
    word: String, pronunciation: String?, kinds: List<String>, note: String?, saved: Boolean, savedLabel: String,
    canSave: Boolean, onSave: () -> Unit, onSpeak: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().vernCard(VeritasPackStyle.cardShape()).padding(20.dp).testTag("dictionary-word-card"),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(word, style = MaterialTheme.typography.headlineLarge.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif),
                modifier = Modifier.weight(1f))
            IconButton(onClick = onSpeak, modifier = Modifier.testTag("dictionary-speak")) {
                Icon(Icons.AutoMirrored.Outlined.VolumeUp, menuString(R.string.dict_say_word), tint = VernMaterial.ink())
            }
            IconButton(onClick = onSave, enabled = canSave || saved, modifier = Modifier.testTag("dictionary-save-vocabulary")) {
                Icon(if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    menuString(if (saved) R.string.dict_saved_vocabs else R.string.dict_save_vocabs), tint = VernMaterial.ink())
            }
        }
        val line = listOfNotNull(pronunciation?.takeIf { it.isNotBlank() }, kinds.takeIf { it.isNotEmpty() }?.joinToString(" · ")).joinToString(" · ")
        if (line.isNotBlank()) Text(line, style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = colors.onSurfaceVariant)
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = VernMaterial.ink()) }
        if (saved) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.CheckCircle, null, Modifier.size(16.dp), tint = VernMaterial.ink())
            Text(savedLabel, style = MaterialTheme.typography.bodySmall, color = VernMaterial.ink())
        }
    }
}

/** An example in a quiet quote block, a bar at its side. */
@Composable
private fun DictionaryExample(text: String) {
    val bar = VernMaterial.ink().copy(alpha = .5f)
    Text("\u201C$text\u201D", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().drawBehind { drawRect(bar, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
            .padding(start = 12.dp, top = 2.dp, bottom = 2.dp))
}

/** Neither source knew the word: say so kindly, with Google one tap away. */
@Composable
private fun DictionaryNotFound(message: String, onGoogle: () -> Unit) {
    Column(Modifier.fillMaxWidth().vernCard(VeritasPackStyle.cardShape()).padding(20.dp).testTag("dictionary-not-found"),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(onClick = onGoogle, modifier = Modifier.testTag("dictionary-not-found-google")) {
            Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(menuString(R.string.dict_search_google))
        }
    }
}

/** When neither dictionary knows a word: Google's own definition card for it, in the browser. */
internal fun searchGoogle(context: android.content.Context, word: String) {
    val term = word.trim().take(80)
    if (term.isEmpty()) return
    val uri = Uri.parse("https://www.google.com/search?q=" + Uri.encode("define $term"))
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** The whole entry for translation: every meaning with its examples and synonyms, so a learner reads all of it in their language. */
private fun SavedDictionaryLookup.translationContent(): String = buildString {
    append(displayedWord)
    val definitions = entry?.senses ?: meaning.senses
    if (definitions.isEmpty()) {
        if (meaning.definition != VocabularyLookup.UNAVAILABLE) append("\n\n").append(meaning.definition)
        meaning.examples.forEach { append("\n“").append(it).append("”") }
    } else {
        definitions.forEachIndexed { index, sense ->
            append("\n\n").append(index + 1).append(". ")
            if (sense.partOfSpeech.isNotBlank()) append(sense.partOfSpeech).append(": ")
            append(sense.definition)
            sense.examples.forEach { append("\n“").append(it).append("”") }
            if (sense.synonyms.isNotEmpty()) append("\n").append(sense.synonyms.joinToString(", "))
        }
    }
}

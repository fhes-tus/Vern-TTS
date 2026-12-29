package com.veritas.reader.ui.screens

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.CircularProgressIndicator
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.SpeechDelivery
import com.veritas.reader.TtsEngineOption
import com.veritas.reader.TtsVoiceOption
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.VoiceManager
import com.veritas.reader.VoiceSettings
import com.veritas.reader.tts.DownloadState
import com.veritas.reader.tts.OfflineEngineType
import com.veritas.reader.tts.OfflineVoiceDescriptor
import com.veritas.reader.tts.VoiceModelManager
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.RadioButton
import com.veritas.reader.ui.kit.Slider
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.dangerTextColors
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.text.style.TextOverflow
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.FilledIconButton
import com.veritas.reader.voicePresets
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceStudioDialog(
    settings: VoiceSettings,
    engines: List<TtsEngineOption>,
    voices: List<TtsVoiceOption>,
    loadingVoices: Boolean,
    onRefreshEngines: () -> Unit,
    onLoadVoices: () -> Unit,
    onUseSystemDefault: () -> Unit,
    onEngineSelected: (TtsEngineOption) -> Unit,
    onLanguageSelected: (String) -> Unit,
    onShowNetworkVoicesChange: (Boolean) -> Unit,
    onVoiceSelected: (TtsVoiceOption) -> Unit,
    onPreviewVoice: (TtsVoiceOption) -> Unit,
    onPreviewActiveVoiceWithPreset: (Float, Float) -> Unit = { _, _ -> },
    onPresetSelected: (String, Float, Float) -> Unit,
    onAddLanguageVoice: () -> Unit,
    onOpenSystemTtsSettings: () -> Unit,
    onDismiss: () -> Unit,
    onVoiceShapingChange: (Boolean) -> Unit = {},
    forBook: Boolean = false
) {
    val downloadContext = LocalContext.current
    val downloadScope = rememberCoroutineScope()
    var pendingDownload by remember { mutableStateOf<OfflineVoiceDescriptor?>(null) }
    var pendingDelete by remember { mutableStateOf<OfflineVoiceDescriptor?>(null) }
    pendingDelete?.let { voice ->
        AlertDialog(onDismissRequest = { pendingDelete = null },
            title = { Text(menuString(R.string.voice_delete_title, voice.name)) },
            text = { Text(menuString(when (voice.engineType) {
                OfflineEngineType.KITTEN -> R.string.voice_delete_shared_notice
                else -> R.string.voice_delete_notice
            })) },
            confirmButton = { TextButton(onClick = {
                pendingDelete = null
                VoiceManager.releasePreviewEngine()
                downloadScope.launch {
                    if (!VoiceModelManager.deleteVoice(downloadContext, voice.id)) {
                        android.widget.Toast.makeText(downloadContext, R.string.voice_delete_failed, android.widget.Toast.LENGTH_LONG).show()
                    }
                    onRefreshEngines(); onLoadVoices()
                }
            }, colors = dangerTextColors()) { Text(menuString(R.string.ui_delete_voice_model)) } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(menuString(R.string.ui_cancel)) } })
    }
    pendingDownload?.let { voice ->
        AlertDialog(onDismissRequest = { pendingDownload = null },
            title = { Text(menuString(R.string.voice_download_title,
                if (voice.engineType == OfflineEngineType.PIPER) voice.name
                else VoiceModelManager.availablePackages.first { it.engineType == voice.engineType }.title)) },
            text = { Text(menuString(R.string.voice_download_notice,
                java.text.NumberFormat.getNumberInstance(LocalConfiguration.current.locales[0]).apply { maximumFractionDigits = 1 }
                    .format(VoiceModelManager.downloadSizeMb(voice)),
                menuString(when(voice.engineType) {
                    OfflineEngineType.KITTEN -> R.string.voice_kitten_help
                    else -> R.string.voice_lite_help
                }))) },
            confirmButton = { TextButton(onClick = {
                pendingDownload = null
                downloadScope.launch {
                    if(VoiceModelManager.downloadVoice(downloadContext,voice)) { onRefreshEngines(); onLoadVoices() }
                }
            }) { Text(menuString(R.string.ui_download)) } },
            dismissButton = { TextButton(onClick = { pendingDownload = null }) { Text(menuString(R.string.ui_cancel)) } })
    }
    val currentLocale = LocalConfiguration.current.locales[0]
    val voiceShapingLabel = menuString(R.string.ui_voice_shaping)
    val voiceDownloadStates by VoiceModelManager.downloadState.collectAsState()
    var browsingLanguage by rememberSaveable { mutableStateOf<String?>(null) }
    var voiceSearchQuery by rememberSaveable { mutableStateOf("") }
    var expandedEngine by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf(VoiceFilter.ALL) }
    var phoneDirectoryExpanded by rememberSaveable { mutableStateOf(false) }
    var presetsOpen by rememberSaveable { mutableStateOf(false) }

    val vernVoices by produceState<List<TtsVoiceOption>>(emptyList(), voices) {
        value = withContext(Dispatchers.IO) { VoiceManager.loadVeritasVoices(downloadContext) }
    }
    val visibleVoices = remember(voices, vernVoices, settings.showNetworkVoices, currentLocale) {
        (voices + vernVoices)
            .distinctBy { it.enginePackage to it.name }
            .filter { settings.showNetworkVoices || !it.requiresNetwork }
            .sortedWith(
                compareBy<TtsVoiceOption>(
                    { if (it.localeTag.startsWith("en", ignoreCase = true)) 0 else 1 },
                    { when (it.localeTag.uppercase(Locale.ROOT)) { "EN-US" -> 0; "EN-GB" -> 1; else -> 2 } },
                    { it.localeTag.lowercase(Locale.ROOT) },
                    { VoiceManager.isVeritasEngine(it.enginePackage) },
                    { it.label.lowercase(currentLocale) }
                )
            )
    }
    val languageTags = remember(visibleVoices) { visibleVoices.map { it.localeTag }.distinct() }
    val selectedLanguageTag = listOfNotNull(browsingLanguage, settings.localeTag.takeIf { it.isNotBlank() }, currentLocale.toLanguageTag())
        .firstOrNull { it in languageTags } ?: languageTags.firstOrNull() ?: settings.localeTag
    // Neural and Most natural show Vern's voices whatever language is picked above (owner, 21 December 2026):
    // Kitten is English (US) only, and a reader on another language should still find it.
    val anyLanguage = filter == VoiceFilter.NEURAL || filter == VoiceFilter.NATURAL
    val filteredLanguageVoices = remember(visibleVoices, selectedLanguageTag, voiceSearchQuery, currentLocale, anyLanguage) {
        val query = voiceSearchQuery.trim()
        if (query.isBlank()) {
            visibleVoices.filter { anyLanguage || selectedLanguageTag.isBlank() || it.localeTag == selectedLanguageTag }
        } else {
            visibleVoices.filter { voice ->
                voice.name.contains(query, ignoreCase = true) ||
                    voice.label.contains(query, ignoreCase = true) ||
                    voice.localeTag.contains(query, ignoreCase = true) ||
                    Locale.forLanguageTag(voice.localeTag).getDisplayName(currentLocale).contains(query, ignoreCase = true)
            }
        }
    }
    val selectedVoice = voices.firstOrNull {
        it.name == settings.voiceName &&
            it.enginePackage == (VoiceManager.engineForVoice(settings.voiceName) ?: settings.enginePackage)
    }
    val activeVoiceDisplayName = selectedVoice?.label?.takeIf { it.isNotBlank() } ?: settings.displayName

    fun showEngineVoices(enginePackage: String) {
        voiceSearchQuery = ""
        expandedEngine = enginePackage
        if (visibleVoices.none { it.enginePackage == enginePackage && it.localeTag == selectedLanguageTag }) {
            browsingLanguage = visibleVoices.firstOrNull { it.enginePackage == enginePackage }?.localeTag
        }
    }

    LaunchedEffect(settings.enginePackage) {
        onRefreshEngines()
        onLoadVoices()
    }

    var moreOpen by rememberSaveable { mutableStateOf(false) }
    // Read again when coming back from More options, where the online voice is switched on and off.
    val cloud = remember(moreOpen) { com.veritas.reader.CloudVoiceStore.load(downloadContext) }
    FullScreenSettingsScaffold(title = menuString(R.string.vc_title), onBack = onDismiss) {
        if (cloud.enabled) SheetGroup {
            SheetItem(menuString(R.string.vc_online_now), "${cloud.provider.title} · ${menuString(R.string.vc_online_detail)}", onClick = { moreOpen = true })
        } else VoiceNowCard(
            name = localizedSettingsOption(activeVoiceDisplayName),
            detail = selectedVoice?.let { voiceProviderLabel(it, currentLocale) } ?: voiceLanguageLabel(settings.localeTag, currentLocale),
            settings = settings,
            onSample = onPreviewActiveVoiceWithPreset,
            onChange = onPresetSelected
        )
        SettingsNote(menuString(if (forBook) R.string.voice_speed_this_book else R.string.voice_speed_all_books))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SettingsHubSectionTitle(menuString(R.string.voice_choose_individual)) }
                var languagesOpen by remember { mutableStateOf(false) }
                TextButton(onClick = { languagesOpen = true }, modifier = Modifier.testTag("voice-library-language"), enabled = languageTags.isNotEmpty()) {
                    Text(voiceLanguageLabel(selectedLanguageTag, currentLocale), maxLines = 1)
                    Icon(Icons.Default.ArrowDropDown, null)
                }
                DropdownMenu(languagesOpen, { languagesOpen = false }) {
                    DropdownMenuItem(text = { Text(menuString(R.string.voice_studio_use_language_default)) }, onClick = {
                        languagesOpen = false
                        onLanguageSelected(selectedLanguageTag)
                    })
                    Spacer(Modifier.height(8.dp))
                    languageTags.forEach { localeTag ->
                        DropdownMenuItem(
                            text = { Text(voiceLanguageLabel(localeTag, currentLocale)) },
                            modifier = Modifier.testTag("voice-library-language-$localeTag"),
                            trailingIcon = if (localeTag == selectedLanguageTag) {
                                { Icon(Icons.Default.Check, contentDescription = menuString(R.string.ui_selected)) }
                            } else null,
                            onClick = {
                                languagesOpen = false
                                voiceSearchQuery = ""
                                browsingLanguage = localeTag
                            }
                        )
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VoiceFilter.entries.forEach { choice ->
                    FilterChip(filter == choice, {
                        filter = choice
                        if (choice == VoiceFilter.ONLINE && !settings.showNetworkVoices) onShowNetworkVoicesChange(true)
                    }, label = { Text(menuString(choice.label), maxLines = 1) }, modifier = Modifier.testTag("voice-filter-${choice.name}"))
                }
            }
            if (visibleVoices.size > 12) OutlinedTextField(
                value = voiceSearchQuery,
                onValueChange = { voiceSearchQuery = it },
                label = { Text(menuString(R.string.ui_search_voices_or_languages)) },
                trailingIcon = if (voiceSearchQuery.isNotBlank()) {
                    { TextButton(onClick = { voiceSearchQuery = "" }) { Text(menuString(R.string.ui_clear)) } }
                } else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            VoiceList(
                voices = filteredLanguageVoices.filter(filter::accepts),
                engines = engines, settings = settings, loading = loadingVoices, showAll = voiceSearchQuery.isNotBlank(),
                expandedEngine = expandedEngine, downloadStates = voiceDownloadStates, activeHere = !cloud.enabled,
                onToggleGroup = { engine -> expandedEngine = if (expandedEngine == engine) null else engine },
                onSelect = onVoiceSelected, onPreview = onPreviewVoice, onDownload = { pendingDownload = it }
            )
        }
        SheetGroup {
            SheetItem(menuString(R.string.vc_more), menuString(R.string.vc_more_detail), Modifier.testTag("voice-more"), onClick = { moreOpen = true })
        }
    }

    if (moreOpen) FullScreenSettingsScaffold(title = menuString(R.string.vc_more), onBack = { moreOpen = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SheetGroup {
                SheetItem(
                    menuString(R.string.ui_voice_presets),
                    menuString(
                        R.string.voice_studio_preset_values,
                        localizedSettingsOption(settings.profileName),
                        voiceMultiplier(settings.preferredRate, currentLocale),
                        voiceMultiplier(settings.preferredPitch, currentLocale)
                    ),
                    Modifier.testTag("voice-studio-customize"), onClick = { presetsOpen = true }
                )
                SheetSwitchItem(voiceShapingLabel, null, settings.voiceShaping,
                    Modifier.testTag("voice-shaping-toggle").semantics { contentDescription = voiceShapingLabel }, onChange = onVoiceShapingChange)
            }
            SettingsNote(menuString(R.string.ui_turn_off_the_app_s_tone_profile_speed_and_pitch_stay_as_selected))
        }
        SheetGroup {
            VoiceStudioEnginePicker(
                settings = settings,
                engines = engines,
                onUseSystemDefault = { moreOpen = false; showEngineVoices(""); onUseSystemDefault() },
                onSelect = { engine ->
                    moreOpen = false
                    showEngineVoices(engine.packageName)
                    val needsDownload = VoiceManager.isVeritasEngine(engine.packageName) &&
                        vernVoices.none { it.enginePackage == engine.packageName && VoiceModelManager.isVoiceInstalled(downloadContext, it.name) }
                    if (!needsDownload && settings.enginePackage != engine.packageName) onEngineSelected(engine)
                }
            )
            SheetSwitchItem(menuString(R.string.ui_include_online_network_voices), null, settings.showNetworkVoices, onChange = onShowNetworkVoicesChange)
        }
        DownloadedVoices(voiceDownloadStates) { pendingDelete = it }
        SheetGroup {
            ExpandItem(menuString(R.string.cloud_more_phone_voices), menuString(R.string.voice_studio_phone_more_hint), phoneDirectoryExpanded) {
                phoneDirectoryExpanded = !phoneDirectoryExpanded
            }
            if (phoneDirectoryExpanded) {
                PhoneVoiceDirectory()
                SheetItem(menuString(R.string.voice_studio_refresh_engines), onClick = { onRefreshEngines(); onLoadVoices() }, trailing = null)
                SheetItem(menuString(R.string.ui_add_language_voice), onClick = onAddLanguageVoice)
                SheetItem(menuString(R.string.ui_system_tts_settings), onClick = onOpenSystemTtsSettings)
            }
        }
        CloudVoiceSettingsPanel(
            onUsePhoneVoice = onUseSystemDefault,
            previewRate = SpeechDelivery.userRate(settings.preferredRate),
            previewPitch = SpeechDelivery.userPitch(settings.preferredPitch)
        )
    }
    if (presetsOpen) VoiceStudioPresetsDialog(
        settings = settings,
        onPreview = onPreviewActiveVoiceWithPreset.takeUnless { cloud.enabled },
        onApply = { name, rate, pitch ->
            onPresetSelected(name, rate, pitch)
            presetsOpen = false
        },
        onDismiss = { presetsOpen = false }
    )
}

private enum class VoiceFilter(val label: Int) {
    ALL(R.string.ui_all), NATURAL(R.string.vc_natural), OFFLINE(R.string.vc_offline), ONLINE(R.string.vc_online),
    /** Vern's own downloadable voices: Kitten and Vern Lite (Piper). */
    NEURAL(R.string.vc_neural);

    fun accepts(voice: TtsVoiceOption): Boolean = when (this) {
        ALL -> true
        NATURAL -> voice.quality >= android.speech.tts.Voice.QUALITY_VERY_HIGH
        OFFLINE -> !voice.requiresNetwork
        ONLINE -> voice.requiresNetwork
        NEURAL -> VoiceManager.isVeritasEngine(voice.enginePackage)
    }
}

/** The voice in use with the three things people change: hear it, its speed, its pitch. */
@Composable
private fun VoiceNowCard(name: String, detail: String, settings: VoiceSettings, onSample: (Float, Float) -> Unit, onChange: (String, Float, Float) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    var rate by remember(settings.preferredRate) { mutableStateOf(SpeechDelivery.userRate(settings.preferredRate)) }
    var pitch by remember(settings.preferredPitch) { mutableStateOf(SpeechDelivery.userPitch(settings.preferredPitch)) }
    fun save() {
        val preset = voicePresets().firstOrNull { it.rate == rate && it.pitch == pitch }
        onChange(preset?.name ?: settings.profileName, rate, pitch)
    }
    Card(Modifier.fillMaxWidth().testTag("voice-now"), shape = VeritasPackStyle.cardShape()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                PersonBadge(name, scheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                FilledIconButton(onClick = { onSample(rate, pitch) }, modifier = Modifier.size(52.dp).testTag("voice-now-sample")) {
                    Icon(Icons.Filled.PlayArrow, menuString(R.string.ui_sample), Modifier.size(26.dp))
                }
            }
            VoiceStudioDeliverySlider(menuString(R.string.ui_speed), rate, .5f..2f, locale, ::save) { rate = it }
            VoiceStudioDeliverySlider(menuString(R.string.ui_pitch), pitch, .7f..1.4f, locale, ::save) { pitch = it }
        }
    }
}

// Three per engine before "Show all" (owner, 16 December 2026).
private const val VOICES_SHOWN = 3

/**
 * Voices by where they come from, the one in use first. A package that is not on the phone yet is one row, because
 * its voices come and go together.
 */
@Composable
private fun VoiceList(
    voices: List<TtsVoiceOption>,
    engines: List<TtsEngineOption>,
    settings: VoiceSettings,
    loading: Boolean,
    showAll: Boolean,
    expandedEngine: String?,
    downloadStates: Map<String, DownloadState>,
    activeHere: Boolean,
    onToggleGroup: (String) -> Unit,
    onSelect: (TtsVoiceOption) -> Unit,
    onPreview: (TtsVoiceOption) -> Unit,
    onDownload: (OfflineVoiceDescriptor) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
    if (loading) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(menuString(R.string.ui_loading_voice_models), style = MaterialTheme.typography.bodyMedium)
    } else if (voices.isEmpty()) SettingsNote(menuString(R.string.vc_none))

    val activeEngine = VoiceManager.engineForVoice(settings.voiceName) ?: settings.enginePackage
    val models = remember { VoiceModelManager.availableVoices.associateBy { it.id } }
    fun installed(voice: TtsVoiceOption) = models[voice.name]?.let { VoiceModelManager.isVoiceInstalled(context, it.id) } ?: true
    fun active(voice: TtsVoiceOption) = activeHere && voice.enginePackage == activeEngine && voice.name == settings.voiceName
    val groups = voices.groupBy { it.enginePackage }.toList()
        .sortedWith(compareBy({ it.first != activeEngine }, { (_, group) -> group.none(::installed) }))
    groups.forEach { (engine, group) ->
        val title = when (engine) {
            VoiceManager.VERITAS_LITE -> "Vern Lite"
            VoiceManager.KITTEN -> "Kitten"
            else -> engines.firstOrNull { it.packageName == engine }?.label ?: menuString(R.string.voice_studio_phone_engine)
        }
        val shared = group.firstNotNullOfOrNull { models[it.name] }?.takeIf { it.engineType != OfflineEngineType.PIPER }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (shared != null && group.none(::installed)) {
                val state = group.firstNotNullOfOrNull { voice -> VoiceModelManager.stateFor(voice.name, downloadStates)?.takeIf { it is DownloadState.Downloading || it is DownloadState.Failed } }
                SheetGroup {
                    Column(Modifier.fillMaxWidth().sheetRow().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp).testTag("voice-group-$engine")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(title, style = MaterialTheme.typography.bodyLarge)
                                Text(voicePackageSummary(shared, locale), Modifier.testTag("voice-package-summary-$engine"),
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (state !is DownloadState.Downloading) TextButton(onClick = { onDownload(shared) }, modifier = Modifier.testTag("voice-get-$engine")) {
                                Text(menuString(R.string.vc_get, VoiceModelManager.downloadSizeMb(shared).roundToInt()))
                            }
                        }
                        if (state is DownloadState.Downloading) DownloadProgress(state) {
                            scope.launch { VoiceModelManager.availableVoices.filter { it.engineType == shared.engineType }.forEach { VoiceModelManager.cancelDownload(context, it.id) } }
                        } else if (state is DownloadState.Failed) DownloadError(state)
                    }
                }
                return@Column
            }
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val ordered = group.sortedWith(compareBy({ !active(it) }, { !installed(it) }))
            val expanded = showAll || expandedEngine == engine || group.size <= VOICES_SHOWN + 1
            SheetGroup {
                ordered.forEachIndexed { index, voice ->
                    val state = VoiceModelManager.stateFor(voice.name, downloadStates)
                    if (!expanded && index >= VOICES_SHOWN && state !is DownloadState.Downloading && state !is DownloadState.Failed) return@forEachIndexed
                    val model = models[voice.name]
                    val here = installed(voice)
                    val upgrade = model != null && VoiceModelManager.needsQualityUpgrade(context, model.id)
                    val current = active(voice)
                    Column(
                        Modifier.fillMaxWidth().sheetRow()
                            .selectable(selected = current, enabled = here, role = Role.RadioButton) { onSelect(voice) }
                            .padding(start = if (here) 4.dp else 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (here) IconButton(onClick = { onPreview(voice) }) {
                                Icon(Icons.AutoMirrored.Outlined.VolumeUp, menuString(R.string.ui_preview_voice), tint = VernMaterial.ink())
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(model?.name ?: voice.label.ifBlank { voice.name }, style = MaterialTheme.typography.bodyLarge)
                                Text(voiceProviderLabel(voice, locale), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (current) Icon(Icons.Default.Check, null, Modifier.padding(horizontal = 8.dp).size(22.dp), tint = VernMaterial.ink())
                            if (model != null && state !is DownloadState.Downloading && (!here || upgrade)) TextButton(onClick = { onDownload(model) }) {
                                Text(if (upgrade && here) menuString(R.string.settings_update_voice_size, model.downloadSizeMb.toInt())
                                    else menuString(R.string.vc_get, model.downloadSizeMb.toInt()))
                            }
                        }
                        if (model != null && state is DownloadState.Downloading) DownloadProgress(state) { scope.launch { VoiceModelManager.cancelDownload(context, model.id) } }
                        if (state is DownloadState.Failed) DownloadError(state)
                    }
                }
                if (!showAll && group.size > VOICES_SHOWN + 1) ExpandItem(if (expanded) menuString(R.string.vc_show_fewer) else menuString(R.string.vc_show_all, group.size), null, expanded,
                    Modifier.testTag("voice-group-$engine")) { onToggleGroup(engine) }
            }
        }
    }
}

/** What Vern's own voices take up, and the way to remove them. */
@Composable
private fun DownloadedVoices(downloadStates: Map<String, DownloadState>, onDelete: (OfflineVoiceDescriptor) -> Unit) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val installed = remember(downloadStates) { VoiceModelManager.availableVoices.filter { VoiceModelManager.isVoiceInstalled(context, it.id) } }
    val packages = installed.filter { it.engineType != OfflineEngineType.PIPER }.distinctBy { it.engineType }
    val single = installed.filter { it.engineType == OfflineEngineType.PIPER }
    if (installed.isEmpty()) return
    SettingsSection(menuString(R.string.vc_downloaded)) {
        SheetGroup {
            (packages + single).forEach { voice ->
                val whole = voice.engineType != OfflineEngineType.PIPER
                SheetItem(if (whole) VoiceModelManager.availablePackages.first { it.engineType == voice.engineType }.title else voice.name,
                    if (whole) voicePackageSummary(voice, locale) else voiceLanguageLabel(voice.localeTag, locale), onClick = { onDelete(voice) }) {
                    Icon(Icons.Outlined.Delete, menuString(R.string.ui_delete_voice_model), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun VoiceStudioEnginePicker(
    settings: VoiceSettings,
    engines: List<TtsEngineOption>,
    onUseSystemDefault: () -> Unit,
    onSelect: (TtsEngineOption) -> Unit
) {
    val options = listOf(
        TtsEngineOption(VoiceManager.KITTEN, "Kitten"),
        TtsEngineOption(VoiceManager.VERITAS_LITE, "Vern Lite")
    ) + engines.filterNot { VoiceManager.isVeritasEngine(it.packageName) }
    val current = options.firstOrNull { it.packageName == settings.enginePackage }?.label
        ?: settings.engineLabel.ifBlank { settings.enginePackage }
    val engineLabel = menuString(R.string.voice_studio_phone_engine)
    PickItem(engineLabel, localizedSettingsOption(current), Modifier.semantics { contentDescription = engineLabel }) { close ->
        DropdownMenuItem(
            text = { Text(menuString(R.string.ui_use_system_default)) },
            onClick = { close(); onUseSystemDefault() }
        )
        options.forEach { engine ->
            DropdownMenuItem(
                text = { Text(engine.label) },
                trailingIcon = if (settings.enginePackage == engine.packageName) {
                    { Icon(Icons.Default.Check, contentDescription = menuString(R.string.ui_selected)) }
                } else null,
                onClick = {
                    close()
                    onSelect(engine)
                }
            )
        }
    }
}

/** A row that shows or hides the rows under it. */
@Composable
internal fun ExpandItem(title: String, detail: String?, expanded: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val state = menuString(if (expanded) R.string.voice_list_expanded else R.string.voice_list_collapsed)
    SheetItem(title, detail, modifier.semantics { stateDescription = state }, enabled, onClick = onClick) {
        Icon(Icons.Default.ArrowDropDown, null, Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DownloadProgress(state: DownloadState.Downloading, onCancel: () -> Unit) {
    Column(Modifier.padding(end = 8.dp)) {
        LinearProgressIndicator(progress = { (state.percent / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(downloadStateLabel(state), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onCancel) { Text(menuString(R.string.voice_cancel_download)) }
        }
    }
}

@Composable
private fun DownloadError(state: DownloadState.Failed) = Text(if (state.messageId != 0) menuString(state.messageId) else state.reason,
    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)

@Composable
private fun voicePackageSummary(model: OfflineVoiceDescriptor, locale: Locale): String = menuString(
    R.string.voice_shared_package_size,
    NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }.format(VoiceModelManager.downloadSizeMb(model)),
    VoiceModelManager.availableVoices.count { it.engineType == model.engineType }
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceStudioPresetsDialog(
    settings: VoiceSettings,
    onPreview: ((Float, Float) -> Unit)?,
    onApply: (String, Float, Float) -> Unit,
    onDismiss: () -> Unit
) {
    val presets = remember { voicePresets() }
    var profile by rememberSaveable(settings.profileName) { mutableStateOf(settings.profileName) }
    var rate by rememberSaveable(settings.preferredRate) { mutableStateOf(SpeechDelivery.userRate(settings.preferredRate)) }
    var pitch by rememberSaveable(settings.preferredPitch) { mutableStateOf(SpeechDelivery.userPitch(settings.preferredPitch)) }
    val preset = presets.firstOrNull { it.name.equals(profile, ignoreCase = true) }
    val locale = LocalConfiguration.current.locales[0]

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(menuString(R.string.ui_voice_presets)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { choice ->
                        FilterChip(
                            selected = choice == preset,
                            onClick = {
                                profile = choice.name
                                rate = choice.rate
                                pitch = choice.pitch
                            },
                            label = { Text(localizedSettingsOption(choice.name)) }
                        )
                    }
                }
                preset?.let {
                    Text(menuString(it.summaryRes), style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(12.dp))
                VoiceStudioDeliverySlider(menuString(R.string.ui_speed), rate, .5f..2f, locale) { rate = it }
                VoiceStudioDeliverySlider(menuString(R.string.ui_pitch), pitch, .7f..1.4f, locale) { pitch = it }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onPreview != null) {
                        FilledTonalButton(onClick = { onPreview(rate, pitch) }, modifier = Modifier.testTag("voice-preset-preview")) {
                            Text(menuString(R.string.ui_sample))
                        }
                    }
                    TextButton(onClick = {
                        rate = preset?.rate ?: 1f
                        pitch = preset?.pitch ?: 1f
                    }) { Text(menuString(R.string.ui_reset)) }
                }
                if (onPreview == null) {
                    Text(menuString(R.string.voice_studio_cloud_preview_help), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(profile, rate, pitch) }) { Text(menuString(R.string.ui_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(menuString(R.string.ui_cancel)) } }
    )
}

@Composable
private fun VoiceStudioDeliverySlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    locale: Locale,
    onDone: () -> Unit = {},
    onChange: (Float) -> Unit
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(menuString(R.string.voice_studio_multiplier, voiceMultiplier(value, locale)))
    }
    Slider(
        value = value,
        onValueChange = { onChange((it * 100f).roundToInt() / 100f) },
        valueRange = range,
        onValueChangeFinished = onDone,
        modifier = Modifier.semantics { contentDescription = label }
    )
}

private fun voiceMultiplier(value: Float, locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(value)

@Composable
private fun voiceLanguageLabel(localeTag: String, displayLocale: Locale): String {
    if (localeTag.isBlank()) return localizedSettingsOption(menuString(R.string.settings_option_default_language))
    val locale = Locale.forLanguageTag(localeTag)
    return locale.getDisplayName(displayLocale).ifBlank { localeTag }
}

@Composable
private fun voiceProviderLabel(voice: TtsVoiceOption, displayLocale: Locale): String =
    "${voiceLanguageLabel(voice.localeTag, displayLocale)} · " +
        menuString(if (voice.requiresNetwork) R.string.settings_option_network_voice else R.string.settings_option_offline_voice)

@Composable
private fun downloadStateLabel(state: DownloadState.Downloading): String =
    menuString(when {
        state.retrying -> R.string.voice_download_retrying
        state.queued -> R.string.settings_queued
        state.installing -> R.string.settings_installing
        state.totalBytes <= 0 -> R.string.settings_downloading
        else -> R.string.settings_downloading_percent
    }, state.percent)

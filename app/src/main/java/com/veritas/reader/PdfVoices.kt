package com.veritas.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.veritas.reader.ui.screens.ReaderVoiceListSheet
import com.veritas.reader.ui.screens.VoiceEngineControls
import com.veritas.reader.ui.screens.VoiceStudioDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class PdfVoiceScreen { LIST, SETTINGS }

/**
 * The reader's voice list over the PDF, and the full voice settings from its last row. Both used to open Vern's main
 * screen instead, which closed the PDF and the reader behind it, so leaving them ended on Home (22 December 2026).
 */
@Composable
internal fun VeritasPdfViewerActivity.PdfVoices(state: PdfChromeState) {
    val screen = state.voices.value ?: return
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(repository.loadVoiceSettings()) }
    var engines by remember { mutableStateOf(emptyList<TtsEngineOption>()) }
    var voices by remember { mutableStateOf(emptyList<TtsVoiceOption>()) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf<Job?>(null) }
    var reading by remember { mutableStateOf<Job?>(null) }
    fun save(update: VoiceSettings) {
        settings = update
        saving?.cancel()
        // As in the reader: the screen shows every step at once, the voice takes up only the value settled on.
        saving = lifecycleScope.launch { delay(150); saveViewerVoice(update) }
    }
    fun loadVoices() {
        reading?.cancel()
        loading = true
        reading = scope.launch {
            voices = withContext(Dispatchers.IO) {
                runCatching { VoiceManager.loadVoices(applicationContext, settings.enginePackage) }.getOrDefault(emptyList())
            }
            loading = false
        }
    }
    fun loadEngines() { engines = VoiceManager.loadInstalledEngines(applicationContext) }
    when (screen) {
        PdfVoiceScreen.LIST -> ReaderVoiceListSheet(
            voices = voices,
            voiceSettings = settings,
            loading = loading,
            onLoadVoices = ::loadVoices,
            onBack = { state.voices.value = null; state.showSettings.value = true },
            // The sheet's last row dismisses it and then opens the settings, so only a plain dismissal ends here.
            onDismiss = { state.voices.value = null },
            onVoiceSelected = { save(settings.withVoice(it, engines)) },
            onPreviewVoice = { previewVoiceOption(applicationContext, it, settings.voiceShaping) },
            onOpenAdvanced = { state.voices.value = PdfVoiceScreen.SETTINGS },
            engineControls = VoiceEngineControls(
                engines = engines,
                onEngineSelected = { save(settings.withEngine(applicationContext, it)) },
                onUseSystemDefault = { save(settings.withSystemVoice()) },
                onRefreshEngines = ::loadEngines
            )
        )
        PdfVoiceScreen.SETTINGS -> VoiceStudioDialog(
            settings = settings.withDelivery(bookDelivery.of(document?.id)),
            forBook = true,
            engines = engines,
            voices = voices,
            loadingVoices = loading,
            onRefreshEngines = ::loadEngines,
            onLoadVoices = ::loadVoices,
            onUseSystemDefault = { save(settings.withSystemVoice()) },
            onEngineSelected = { save(settings.withEngine(applicationContext, it)) },
            onLanguageSelected = { save(settings.withSystemVoice().copy(localeTag = it)) },
            onShowNetworkVoicesChange = { save(settings.copy(showNetworkVoices = it)) },
            onVoiceSelected = { save(settings.withVoice(it, engines)) },
            onPreviewVoice = { previewVoiceOption(applicationContext, it, settings.voiceShaping) },
            onPreviewActiveVoiceWithPreset = { rate, pitch -> previewVoiceSettings(applicationContext, settings, rate, pitch) },
            onPresetSelected = { _, rate, pitch -> document?.let { bookDelivery.change(it.id, rate, pitch) } },
            onAddLanguageVoice = { openTtsDataInstaller(this) },
            onOpenSystemTtsSettings = { openSystemTtsSettings(this) },
            onDismiss = { state.voices.value = null },
            onVoiceShapingChange = { save(settings.copy(voiceShaping = it)) }
        )
    }
}

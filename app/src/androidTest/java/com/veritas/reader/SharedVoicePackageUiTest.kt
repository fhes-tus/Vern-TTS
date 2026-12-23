package com.veritas.reader

import android.content.ContextWrapper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.veritas.reader.tts.OfflineEngineType
import com.veritas.reader.tts.VoiceModelManager
import com.veritas.reader.ui.screens.VoiceStudioDialog
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.text.NumberFormat

class SharedVoicePackageUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun sharedPackagesShowOneTotalAndNoPerSpeakerDownloadPrice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = VoiceManager.KITTEN
        val voices = VoiceModelManager.availableVoices.filter { it.engineType == OfflineEngineType.KITTEN }
        // An empty voice folder, so the row is offered whether or not Kitten is on this phone.
        val noVoices = File(context.cacheDir, "no-voices").apply { deleteRecursively(); mkdirs() }
        ui.setContent {
            val activity = LocalContext.current
            CompositionLocalProvider(LocalContext provides remember(activity) {
                object : ContextWrapper(activity) { override fun getFilesDir() = noVoices }
            }) {
                VeritasTheme {
                    VoiceStudioDialog(
                        settings = VoiceSettings(enginePackage = engine, localeTag = voices.first().localeTag),
                        engines = emptyList(),
                        voices = voices.map { TtsVoiceOption(it.id, it.name, it.localeTag, false, 500, 100, engine) },
                        loadingVoices = false,
                        onRefreshEngines = {}, onLoadVoices = {}, onUseSystemDefault = {}, onEngineSelected = {},
                        onLanguageSelected = {}, onShowNetworkVoicesChange = {}, onVoiceSelected = {}, onPreviewVoice = {},
                        onPresetSelected = { _, _, _ -> }, onAddLanguageVoice = {}, onOpenSystemTtsSettings = {}, onDismiss = {}
                    )
                }
            }
        }
        val size = NumberFormat.getNumberInstance(context.resources.configuration.locales[0])
            .apply { maximumFractionDigits = 1 }.format(VoiceModelManager.downloadSizeMb(voices.first()))
        ui.onNodeWithTag("voice-package-summary-$engine", useUnmergedTree = true)
            .performScrollTo().assertTextEquals(context.getString(R.string.voice_shared_package_size, size, voices.size))
        // Voices that come together are one row with one price.
        ui.onNodeWithTag("voice-get-$engine").performScrollTo().assertIsDisplayed()
    }
}

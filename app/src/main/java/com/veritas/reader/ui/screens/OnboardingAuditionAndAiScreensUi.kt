package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.aiAssistantIcon
import com.veritas.reader.ui.AiStudyFocusOptions
import com.veritas.reader.ui.VoiceAuditionPreset
import com.veritas.reader.ui.VoiceAuditionPresets

/** Offers the starting voices, with a sample of the chosen one. */
@Composable
fun OnboardingVoiceAuditionScreen(
    selectedPreset: VoiceAuditionPreset,
    onSelectPreset: (VoiceAuditionPreset) -> Unit,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        OnboardingHeading(menuString(R.string.vern_setup_listen), menuString(R.string.vern_setup_listen_body))
        SheetGroup {
            VoiceAuditionPresets.forEach { preset ->
                ChoiceItem(preset.title, preset.description, preset.id == selectedPreset.id) { onSelectPreset(preset) }
            }
        }
        PlayButton(isPlaying, menuString(R.string.ui_listen_to_a_sample), onClick = onTogglePlay)
    }
}

/** Chooses the AI app for Ask AI and what it should help with first. */
@Composable
fun OnboardingAiSelectionScreen(
    selectedAi: String,
    onSelectAi: (String) -> Unit,
    selectedFocus: String,
    onSelectFocus: (String) -> Unit
) {
    val assistants = listOf(
        "gemini" to "Google Gemini",
        "chatgpt" to "ChatGPT",
        "claude" to "Claude",
        "copilot" to "Copilot",
        "perplexity" to "Perplexity",
        "grok" to "xAI Grok"
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        OnboardingHeading(menuString(R.string.vern_setup_assistant), menuString(R.string.vern_setup_assistant_body))
        SheetGroup {
            assistants.forEach { (id, name) ->
                ChoiceItem(name, selected = selectedAi.equals(id, ignoreCase = true),
                    leading = { Icon(aiAssistantIcon(id), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }) { onSelectAi(id) }
            }
        }
        SettingsSection(menuString(R.string.ui_primary_study_focus)) {
            SheetGroup {
                AiStudyFocusOptions.forEach { option ->
                    ChoiceItem(localizedCatalogLabel(option.label), selected = selectedFocus == option.id) { onSelectFocus(option.id) }
                }
            }
        }
    }
}

/** What Vern does, in three lines. */
@Composable
fun OnboardingFeatureShowcaseScreen() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        OnboardingHeading(menuString(R.string.vern_setup_welcome), menuString(R.string.vern_setup_welcome_body))
        listOf(
            R.string.l10n_original_canvas_text_studio to "Read a PDF as it was printed, or as clean text that follows the voice sentence by sentence.",
            R.string.l10n_translation_spoken_read_out to "Translate a passage and hear both the original and the translation.",
            R.string.l10n_on_device_reading_insights to "See your reading days, hours and history. They stay on this phone."
        ).forEach { (title, detail) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(menuString(title), style = MaterialTheme.typography.titleLarge)
                Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

package com.veritas.reader.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.veritas.reader.AiPromptLauncher
import com.veritas.reader.AskAiSettings
import com.veritas.reader.CustomAiHandoffCard
import com.veritas.reader.GeminiStudyService
import com.veritas.reader.R
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.aiAssistantIcon
import com.veritas.reader.aiAssistantOptions
import com.veritas.reader.installedPackageForOption
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.vernCard
import com.veritas.reader.ui.kit.vernWell

private const val SELECTION = "{selection}"

/** One page for everything AI: which app answers, what is sent to it, and what Vern can make by itself. */
@Composable
fun AiSettingsDialog(
    settings: AskAiSettings,
    onSettingsChange: (AskAiSettings) -> Unit,
    onInstallAssistant: (String) -> Unit,
    onOpenStudyTools: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var keyOpen by rememberSaveable { mutableStateOf(false) }
    var moreApps by rememberSaveable { mutableStateOf(false) }
    var writing by rememberSaveable { mutableStateOf(false) }
    var keyVersion by remember { mutableIntStateOf(0) }
    val hasKey = remember(keyVersion) { GeminiStudyService.hasApiKey(context) }
    val provider = remember(keyVersion) { GeminiStudyService.getProvider(context) }
    val ready = aiAssistantOptions.filter { it.packageName.isBlank() || installedPackageForOption(context, it) != null }
    val missing = aiAssistantOptions - ready.toSet()

    FullScreenSettingsScaffold(title = menuString(R.string.ai_title), onBack = onDismiss) {
        SettingsSection(menuString(R.string.ai_ask_with)) {
            val tiles = ready.sortedBy { it.packageName.isBlank() }
            (tiles.map { it.id } + listOfNotNull("more".takeIf { missing.isNotEmpty() })).chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    row.forEach { id ->
                        val option = tiles.firstOrNull { it.id == id }
                        if (option == null) AppTile(Icons.Filled.Add, menuString(R.string.ai_more_apps), false, Modifier.weight(1f)) { moreApps = true }
                        else AppTile(aiAssistantIcon(option.id), if (option.packageName.isBlank()) menuString(R.string.ai_ask_me) else localizedCatalogLabel(option.label),
                            settings.assistantId == option.id, Modifier.weight(1f).testTag("ai-app-${option.id}")) {
                            onSettingsChange(settings.copy(assistantId = option.id, assistantLabel = option.label,
                                packageName = installedPackageForOption(context, option) ?: option.packageName))
                        }
                    }
                    repeat(4 - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }

        SettingsSection(menuString(R.string.ai_sent)) { PromptCard(settings.promptTemplate) { onSettingsChange(settings.copy(promptTemplate = it)) } }

        SettingsSection(menuString(R.string.ai_inside), menuString(R.string.ui_ai_output_can_contain_mistakes_keep_the_original_passage_availabl)) {
            SheetGroup {
                SheetItem(menuString(R.string.ai_study), menuString(R.string.ai_study_detail), Modifier.testTag("ai-study"), onClick = onOpenStudyTools)
                SheetItem(menuString(R.string.ai_key), if (hasKey) provider.label else menuString(R.string.ai_key_none), Modifier.testTag("ai-key"), onClick = { keyOpen = true })
                SheetItem(menuString(R.string.ai_write), menuString(R.string.ai_write_detail), onClick = { writing = true })
            }
        }
    }

    if (moreApps) PagedSheet("ai-apps-sheet", Unit, null, { moreApps = false }) {
        SheetHeader(menuString(R.string.ai_ask_with), menuString(R.string.ui_install_from_play_store))
        SheetGroup {
            missing.forEach { option ->
                SheetItem(localizedCatalogLabel(option.label), leading = { Icon(aiAssistantIcon(option.id), null, Modifier.size(24.dp)) },
                    onClick = { moreApps = false; onInstallAssistant(option.packageName) }) {
                    Icon(Icons.Outlined.FileDownload, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (writing) PagedSheet("ai-write-sheet", Unit, null, { writing = false }) {
        CustomAiHandoffCard { instructions, passage -> AiPromptLauncher.launchCustomPrompt(context, instructions, passage, settings) }
    }
    if (keyOpen) GeminiApiKeyDialog { keyOpen = false; keyVersion++ }
}

@Composable
private fun AppTile(icon: ImageVector, label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(modifier.clip(shape).selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 6.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).then(if (selected) Modifier.border(2.5.dp, VernMaterial.ink(), RoundedCornerShape(20.dp)) else Modifier).padding(5.dp)
            .vernCard(RoundedCornerShape(15.dp), lift = 3.dp), Alignment.Center) {
            Icon(icon, null, Modifier.size(24.dp), tint = if (selected) VernMaterial.ink() else MaterialTheme.colorScheme.onSurface)
        }
        Text(label, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The request as the other app will receive it, with a line from a book standing in for what the reader selects. */
@Composable
private fun PromptCard(template: String, onChange: (String) -> Unit) {
    val explain = "${menuString(R.string.ai_explain_prompt)}\n\n$SELECTION"
    val summarise = "${menuString(R.string.ai_summarise_prompt)}\n\n$SELECTION"
    var own by rememberSaveable { mutableStateOf(template != explain && template != summarise) }
    var draft by rememberSaveable(template) { mutableStateOf(template) }
    Card(Modifier.fillMaxWidth(), shape = VeritasPackStyle.compactShape()) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!own && template == explain, { own = false; onChange(explain) }, label = { Text(menuString(R.string.ai_explain), maxLines = 1) })
                FilterChip(!own && template == summarise, { own = false; onChange(summarise) }, label = { Text(menuString(R.string.ai_summarise), maxLines = 1) })
                FilterChip(own, { own = true }, label = { Text(menuString(R.string.ai_own), maxLines = 1) }, modifier = Modifier.testTag("ai-prompt-own"))
            }
            if (own) {
                OutlinedTextField(draft, { draft = it; onChange(it) }, Modifier.fillMaxWidth().heightIn(min = 120.dp).testTag("ai-prompt-field"),
                    label = { Text(menuString(R.string.ui_prompt_template)) })
                SettingsNote(menuString(R.string.ui_use_selection_where_the_selected_text_should_appear))
            }
            val shade = SpanStyle(background = MaterialTheme.colorScheme.primary.copy(alpha = .22f))
            val sample = "“${menuString(R.string.ai_sample)}”"
            Text(buildAnnotatedString {
                draft.replace("\n\n", "\n").split(SELECTION).forEachIndexed { index, part ->
                    if (index > 0) withStyle(shade) { append(sample) }
                    append(part)
                }
            }, Modifier.fillMaxWidth().vernWell(RoundedCornerShape(12.dp)).padding(12.dp), style = MaterialTheme.typography.bodyMedium)
            SettingsNote(menuString(R.string.ai_shaded))
        }
    }
}

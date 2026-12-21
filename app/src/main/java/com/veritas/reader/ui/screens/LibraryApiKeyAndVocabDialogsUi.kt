package com.veritas.reader.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Bolt
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import com.veritas.reader.AiProvider
import com.veritas.reader.GeminiStudyService
import com.veritas.reader.IconChatGPT
import com.veritas.reader.IconClaude
import com.veritas.reader.IconGemini
import com.veritas.reader.R
import com.veritas.reader.SavedDocument
import com.veritas.reader.VocabularyEntry
import com.veritas.reader.copyTextToClipboard
import com.veritas.reader.shareVocabularyAsImage
import com.veritas.reader.shareVocabularyAsWords
import kotlinx.coroutines.launch
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.vernTextFieldColors
import com.veritas.reader.ui.kit.dangerButtonColors
import com.veritas.reader.ui.kit.VernMaterial


/**
 * AI provider and key, as a full-screen sheet (owner, 21 December 2026; it was a tall dialog with a cloud of chips).
 * Top to bottom: what it is for, the provider as a list (one line each on where keys come from), the key with show
 * and paste and a link to get one, the model, a test, and Save fixed at the bottom so it is always in reach.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun GeminiApiKeyDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var selectedProvider by remember { mutableStateOf(GeminiStudyService.getProvider(context)) }
    val configuredProfile = remember(selectedProvider) { GeminiStudyService.profileFor(context, selectedProvider) }
    var keyDraft by remember(selectedProvider) { mutableStateOf(configuredProfile.apiKey) }
    var modelDraft by remember(selectedProvider) { mutableStateOf(configuredProfile.model) }
    var endpointDraft by remember(selectedProvider) { mutableStateOf(configuredProfile.endpoint) }
    val legacyKey = remember(selectedProvider) { GeminiStudyService.legacyKeyForSetup(context, selectedProvider) }
    val saveScope = androidx.compose.runtime.rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var saveError by remember(selectedProvider) { mutableStateOf<String?>(null) }
    var testing by remember(selectedProvider) { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    // Cleared by any edit, so a result never describes a different key.
    var testResult by remember(selectedProvider, keyDraft, modelDraft, endpointDraft) { mutableStateOf<Pair<Boolean, String>?>(null) }
    val scheme = MaterialTheme.colorScheme
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun save() {
        val provider = selectedProvider
        saving = true
        saveError = null
        saveScope.launch {
            try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    GeminiStudyService.saveProfile(context, provider, modelDraft, endpointDraft, keyDraft)
                }
                onDismiss()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: IllegalArgumentException) {
                saveError = error.message
            } catch (_: Exception) {
                saveError = com.veritas.reader.AppText.get(context, R.string.study_ai_save_failed)
            } finally {
                saving = false
            }
        }
    }

    com.veritas.reader.ui.kit.ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() }, sheetState = sheetState, containerColor = scheme.surface,
        dragHandle = null
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight().imePadding().testTag("ai-provider-sheet")) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(menuString(R.string.ui_ai_provider_key_setup), style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss, enabled = !saving) { Icon(Icons.Filled.Close, menuString(R.string.ui_cancel)) }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Text(menuString(R.string.ui_connect_any_ai_model_to_generate_flashcards_quizzes_and_study_sum),
                    style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)

                SettingsSection(menuString(R.string.ui_provider)) {
                    SheetGroup {
                        AiProvider.entries.forEach { provider ->
                            ChoiceItem(
                                title = provider.label,
                                detail = providerHint(provider),
                                selected = selectedProvider == provider,
                                enabled = !saving,
                                modifier = Modifier.testTag("ai-provider-${provider.id}"),
                                leading = { Icon(providerIcon(provider), null, Modifier.size(22.dp)) },
                                onClick = { selectedProvider = provider }
                            )
                        }
                    }
                }

                SettingsSection(menuString(R.string.l10n_dynamic_081, localizedUiValue(selectedProvider.label)),
                    note = menuString(R.string.ui_keys_are_saved_locally_on_your_device_only).trim()) {
                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = { keyDraft = it },
                        enabled = !saving,
                        visualTransformation = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None
                            else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                        placeholder = { Text(menuString(R.string.ui_add_api_key)) },
                        singleLine = true,
                        trailingIcon = {
                            Row {
                                IconButton(onClick = { showKey = !showKey }) {
                                    Icon(Icons.Filled.Visibility, tint = if (showKey) VernMaterial.ink() else MaterialTheme.colorScheme.onSurfaceVariant, contentDescription =
                                        menuString(if (showKey) R.string.ai_hide_key else R.string.ai_show_key))
                                }
                                if (keyDraft.isBlank()) IconButton(onClick = {
                                    val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                                    clip?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                                        ?.takeIf { it.isNotBlank() }?.let { keyDraft = it }
                                }) { Icon(Icons.Filled.ContentPaste, menuString(R.string.ai_paste_key)) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("ai-key-field")
                    )
                    if (selectedProvider == AiProvider.CUSTOM) OutlinedTextField(
                        value = endpointDraft,
                        onValueChange = {
                            if (endpointDraft.trim() != it.trim()) keyDraft = ""
                            endpointDraft = it
                        },
                        enabled = !saving,
                        label = { Text(menuString(R.string.ui_api_endpoint_url)) },
                        placeholder = { Text(selectedProvider.defaultEndpoint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (legacyKey.isNotBlank() && keyDraft.isBlank() && endpointDraft == configuredProfile.endpoint) {
                        SettingsNote(menuString(R.string.study_ai_legacy_key_hint))
                        TextButton(onClick = { keyDraft = legacyKey }, enabled = !saving) { Text(menuString(R.string.study_ai_reuse_legacy_key)) }
                    }
                    providerKeyPage(selectedProvider)?.let { url ->
                        TextButton(onClick = {
                            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                        }, modifier = Modifier.testTag("ai-get-key")) {
                            Icon(Icons.Filled.Language, null, Modifier.size(18.dp))
                            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                            Text(menuString(R.string.ai_get_key))
                        }
                    }
                }

                SettingsSection(menuString(R.string.ui_model)) {
                    if (selectedProvider.recommendedModels.isNotEmpty()) {
                        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            selectedProvider.recommendedModels.forEach { recModel ->
                                FilterChip(
                                    selected = modelDraft.trim() == recModel,
                                    onClick = { modelDraft = recModel },
                                    enabled = !saving,
                                    leadingIcon = if (modelDraft.trim() == recModel) {
                                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                                    } else null,
                                    label = { Text(recModel) })
                            }
                        }
                    }
                    OutlinedTextField(
                        value = modelDraft,
                        onValueChange = { modelDraft = it },
                        enabled = !saving,
                        label = { Text(menuString(R.string.ui_model_name_id)) },
                        placeholder = { Text(selectedProvider.defaultModel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.veritas.reader.ui.kit.FilledTonalButton(
                        enabled = !saving && !testing && keyDraft.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().testTag("ai-test-key"),
                        onClick = {
                            testing = true
                            testResult = null
                            saveError = null
                            saveScope.launch {
                                testResult = try {
                                    val draft = com.veritas.reader.AiStudyProfile.create(selectedProvider, modelDraft, endpointDraft, keyDraft)
                                    GeminiStudyService.testProfile(draft)
                                    true to com.veritas.reader.AppText.get(context, R.string.study_with_key_works)
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (invalid: IllegalArgumentException) {
                                    false to invalid.message.orEmpty()
                                } catch (failure: Exception) {
                                    false to com.veritas.reader.aiProblemMessage(context, failure)
                                }
                                testing = false
                            }
                        }
                    ) { Text(menuString(if (testing) R.string.study_with_key_testing else R.string.study_with_key_test)) }
                    testResult?.let { (ok, message) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning, null,
                                tint = if (ok) VernMaterial.ink() else scheme.error, modifier = Modifier.size(18.dp))
                            Text(message, style = MaterialTheme.typography.bodyMedium, color = if (ok) scheme.onSurface else scheme.error)
                        }
                    }
                }
                saveError?.let { Text(it, color = scheme.error, style = MaterialTheme.typography.bodySmall) }
            }
            Button(
                enabled = !saving,
                onClick = ::save,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp)
                    .heightIn(min = 52.dp).testTag("ai-save")
            ) { Text(menuString(R.string.ui_save)) }
        }
    }
}

private fun providerIcon(provider: AiProvider): androidx.compose.ui.graphics.vector.ImageVector = when (provider) {
    AiProvider.GEMINI -> IconGemini
    AiProvider.OPENAI -> IconChatGPT
    AiProvider.ANTHROPIC -> IconClaude
    AiProvider.GROQ -> Icons.Outlined.Bolt
    AiProvider.OPENROUTER -> Icons.Filled.Language
    AiProvider.CUSTOM -> Icons.Filled.Settings
}

@Composable
private fun providerHint(provider: AiProvider): String = when (provider) {
    AiProvider.GEMINI -> menuString(R.string.ui_free_tier_available_at_aistudio_google_com)
    AiProvider.OPENAI -> menuString(R.string.ui_obtain_keys_from_platform_openai_com)
    AiProvider.ANTHROPIC -> menuString(R.string.ui_obtain_keys_from_console_anthropic_com)
    AiProvider.GROQ -> menuString(R.string.ui_ultra_fast_inference_at_console_groq_com)
    AiProvider.OPENROUTER -> menuString(R.string.ui_access_hundreds_of_models_at_openrouter_ai)
    AiProvider.CUSTOM -> menuString(R.string.ui_any_standard_openai_compatible_api_base_url)
}

/** Where each provider hands out keys; a custom server has no such page. */
private fun providerKeyPage(provider: AiProvider): String? = when (provider) {
    AiProvider.GEMINI -> "https://aistudio.google.com/apikey"
    AiProvider.OPENAI -> "https://platform.openai.com/api-keys"
    AiProvider.ANTHROPIC -> "https://console.anthropic.com/settings/keys"
    AiProvider.GROQ -> "https://console.groq.com/keys"
    AiProvider.OPENROUTER -> "https://openrouter.ai/keys"
    AiProvider.CUSTOM -> null
}

@Composable
internal fun VocabularyEntryRow(
    entry: VocabularyEntry,
    document: SavedDocument,
    onOpenDocumentAt: (SavedDocument, Int) -> Unit,
    onRemoveVocabularyWord: (String, String) -> Unit,
    onRefreshVocabularyMeaning: (String, VocabularyEntry) -> Unit
) {
    val context = LocalContext.current
    var itemMenuExpanded by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(menuString(R.string.ui_delete_vocabulary_word)) },
            text = { Text(menuString(R.string.l10n_dynamic_082, localizedUiValue(entry.word))) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onRemoveVocabularyWord(document.id, entry.word)
                    }
                , colors = dangerButtonColors()) {
                    Text(menuString(R.string.ui_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(menuString(R.string.ui_cancel)) }
            }
        )
    }

    val scheme = MaterialTheme.colorScheme
    val quiet = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.Bottom) {
                Text(entry.word, style = MaterialTheme.typography.titleLarge, color = scheme.onBackground)
                if (!entry.pronunciation.isNullOrBlank()) Text(entry.pronunciation, style = quiet)
            }
            Text(entry.explanation, style = MaterialTheme.typography.bodyLarge, color = scheme.onBackground)
            entry.examples.forEach { Text("“$it”", style = quiet, fontStyle = FontStyle.Italic) }
            if (!entry.contextSentence.isNullOrBlank()) Text("“${entry.contextSentence}”", style = quiet, fontStyle = FontStyle.Italic)
            entry.meaningSourceUrl?.let { url ->
                SourceLink(if (url.startsWith("https://en-word.net/")) "Definition: Open English WordNet" else menuString(R.string.ui_definition_wiktionary)) {
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                }
            }
            SourceLink(entry.source, enabled = entry.sentenceIndex >= 0) { onOpenDocumentAt(document, entry.sentenceIndex) }
        }

        Box {
            IconButton(onClick = { itemMenuExpanded = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = menuString(R.string.ui_entry_actions),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            DropdownMenu(
                expanded = itemMenuExpanded,
                onDismissRequest = { itemMenuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text(if (com.veritas.reader.VocabularyLookup.needsDefinition(entry.explanation)) menuString(R.string.ui_find_meaning) else menuString(R.string.ui_refresh_meaning)) },
                    onClick = { itemMenuExpanded = false; onRefreshVocabularyMeaning(document.id, entry) },
                    leadingIcon = { Icon(Icons.Filled.Language, contentDescription = null) }
                )
                DropdownMenuItem(
                    text = { Text(menuString(R.string.ui_share_as_text)) },
                    onClick = {
                        itemMenuExpanded = false
                        shareVocabularyAsWords(
                            context = context,
                            bookTitle = document.title,
                            entry = entry
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) }
                )
                DropdownMenuItem(
                    text = { Text(menuString(R.string.ui_share_as_image)) },
                    onClick = {
                        itemMenuExpanded = false
                        shareVocabularyAsImage(
                            context = context,
                            bookTitle = document.title,
                            authorName = "",
                            entry = entry
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) }
                )
                DropdownMenuItem(
                    text = { Text(menuString(R.string.ui_copy)) },
                    onClick = {
                        itemMenuExpanded = false
                        val vocabText = buildString {
                            append(entry.word)
                            if (!entry.pronunciation.isNullOrBlank()) append(" (${entry.pronunciation})")
                            append("\n").append(entry.explanation)
                            if (!entry.contextSentence.isNullOrBlank()) append("\n\"${entry.contextSentence}\"")
                        }
                        copyTextToClipboard(context, "Vocabulary Word", vocabText)
                    },
                    leadingIcon = { Icon(Icons.Filled.ContentPaste, contentDescription = null) }
                )
                DropdownMenuItem(
                    text = { Text(menuString(R.string.ui_delete), color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        itemMenuExpanded = false
                        showDeleteConfirm = true
                    },
                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) }
                )
            }
        }
    }
}

@Composable
private fun SourceLink(text: String, enabled: Boolean = true, onClick: () -> Unit) = Text(text, style = MaterialTheme.typography.bodySmall,
    color = if (enabled) VernMaterial.ink() else MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.clickable(enabled = enabled, onClick = onClick).padding(vertical = 4.dp))

package com.veritas.reader.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
    // Cleared by any edit, so a result never describes a different key.
    var testResult by remember(selectedProvider, keyDraft, modelDraft, endpointDraft) { mutableStateOf<String?>(null) }

    val fieldColors = vernTextFieldColors(androidx.compose.material3.AlertDialogDefaults.containerColor)
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = {
            Text(menuString(R.string.ui_ai_provider_key_setup))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    menuString(R.string.ui_connect_any_ai_model_to_generate_flashcards_quizzes_and_study_sum),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    menuString(R.string.ui_provider),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiProvider.entries.forEach { provider ->
                        val icon = when (provider) {
                            AiProvider.GEMINI -> IconGemini
                            AiProvider.OPENAI -> IconChatGPT
                            AiProvider.ANTHROPIC -> IconClaude
                            AiProvider.GROQ -> Icons.Outlined.Bolt
                            AiProvider.OPENROUTER -> Icons.Filled.Language
                            AiProvider.CUSTOM -> Icons.Filled.Settings
                        }
                        FilterChip(
                            selected = selectedProvider == provider,
                            onClick = { selectedProvider = provider },
                            enabled = !saving,
                            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            label = { Text(provider.label) })
                    }
                }

                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    enabled = !saving,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                    label = { Text(menuString(R.string.l10n_dynamic_081, localizedUiValue(selectedProvider.label))) },
                    placeholder = { Text(menuString(R.string.ui_add_api_key)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = fieldColors
                )

                if (selectedProvider == AiProvider.CUSTOM) {
                    OutlinedTextField(
                        value = endpointDraft,
                        onValueChange = {
                            if (endpointDraft.trim() != it.trim()) keyDraft = ""
                            endpointDraft = it
                        },
                        enabled = !saving,
                        label = { Text(menuString(R.string.ui_api_endpoint_url)) },
                        placeholder = { Text(selectedProvider.defaultEndpoint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = fieldColors
                    )
                }

                if (legacyKey.isNotBlank() && keyDraft.isBlank() && endpointDraft == configuredProfile.endpoint) {
                    Text(menuString(R.string.study_ai_legacy_key_hint), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { keyDraft = legacyKey }, enabled = !saving) {
                        Text(menuString(R.string.study_ai_reuse_legacy_key))
                    }
                }

                Text(
                    menuString(R.string.ui_model),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (selectedProvider.recommendedModels.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        selectedProvider.recommendedModels.forEach { recModel ->
                            FilterChip(
                                selected = modelDraft.trim() == recModel,
                                onClick = { modelDraft = recModel },
                                enabled = !saving,
                                leadingIcon = if (modelDraft.trim() == recModel) {
                                    {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(FilterChipDefaults.IconSize)
                                        )
                                    }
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
                    modifier = Modifier.fillMaxWidth(),
                    colors = fieldColors
                )

                TextButton(
                    enabled = !saving && !testing && keyDraft.isNotBlank(),
                    onClick = {
                        testing = true
                        testResult = null
                        saveError = null
                        saveScope.launch {
                            testResult = try {
                                val draft = com.veritas.reader.AiStudyProfile.create(selectedProvider, modelDraft, endpointDraft, keyDraft)
                                GeminiStudyService.testProfile(draft)
                                com.veritas.reader.AppText.get(context, R.string.study_with_key_works)
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (invalid: IllegalArgumentException) {
                                invalid.message
                            } catch (failure: Exception) {
                                com.veritas.reader.aiProblemMessage(context, failure)
                            }
                            testing = false
                        }
                    }
                ) { Text(menuString(if (testing) R.string.study_with_key_testing else R.string.study_with_key_test)) }
                testResult?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

                saveError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

                Text(
                    when (selectedProvider) {
                        AiProvider.GEMINI -> menuString(R.string.ui_free_tier_available_at_aistudio_google_com)
                        AiProvider.OPENAI -> menuString(R.string.ui_obtain_keys_from_platform_openai_com)
                        AiProvider.ANTHROPIC -> menuString(R.string.ui_obtain_keys_from_console_anthropic_com)
                        AiProvider.GROQ -> menuString(R.string.ui_ultra_fast_inference_at_console_groq_com)
                        AiProvider.OPENROUTER -> menuString(R.string.ui_access_hundreds_of_models_at_openrouter_ai)
                        AiProvider.CUSTOM -> menuString(R.string.ui_any_standard_openai_compatible_api_base_url)
                    } + menuString(R.string.ui_keys_are_saved_locally_on_your_device_only),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !saving,
                onClick = {
                    val provider = selectedProvider
                    val model = modelDraft
                    val endpoint = endpointDraft
                    val key = keyDraft
                    saving = true
                    saveError = null
                    saveScope.launch {
                        try {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                GeminiStudyService.saveProfile(context, provider, model, endpoint, key)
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
            ) {
                Text(menuString(R.string.ui_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text(menuString(R.string.ui_cancel)) }
        }
    )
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

package com.veritas.reader.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.PronunciationRule
import com.veritas.reader.R
import com.veritas.reader.SpeechPatternRules
import com.veritas.reader.SpeechRuleDraft
import com.veritas.reader.SpeechRuleKind
import com.veritas.reader.SpeechRulePreview
import com.veritas.reader.VoiceManager
import com.veritas.reader.VoiceSettings
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.FilledTonalIconButton
import com.veritas.reader.ui.kit.OutlinedButton
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.Switch
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.vernCard
import com.veritas.reader.ui.kit.VernSegments
import com.veritas.reader.ui.kit.dangerTextColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private enum class PronunciationPage { LIST, EDIT, COMMON }

/*
 * Pronunciation, as one sheet:
 *   your words     Nguyen, says "win"  [on]      tap to change
 *   Common fixes >                               Dr., e.g., [12]: switches, nothing to type
 *   [ Add a word ]
 * Adding asks two things only: what the book says and what Vern should say, and plays the answer.
 * Patterns, regular expressions and case are still there, under More options.
 */
@Composable
fun PronunciationSheet(
    rules: List<PronunciationRule>,
    voiceSettings: VoiceSettings,
    draft: SpeechRuleDraft,
    saveError: String?,
    onDraftChange: (SpeechRuleDraft) -> Unit,
    onAddRule: () -> Unit,
    onToggleRule: (PronunciationRule) -> Unit,
    onRemoveRule: (PronunciationRule) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    // Opened from selected text: go straight to saying how that word should sound.
    var page by rememberSaveable { mutableStateOf(if (draft.find.isNotBlank()) PronunciationPage.EDIT else PronunciationPage.LIST) }
    var saving by remember { mutableStateOf(false) }
    var testInput by rememberSaveable { mutableStateOf("") }
    val validation = remember(draft) { if (draft.find.isBlank()) null else draft.error() }
    val plain = draft.kind == SpeechRuleKind.LITERAL
    val tryText = testInput.ifBlank { if (plain) draft.find else patternSample(draft) }

    // A save clears the draft; a save that failed keeps it, with the reason.
    LaunchedEffect(saving, draft, saveError) {
        if (saving && draft.find.isBlank()) { saving = false; testInput = ""; page = PronunciationPage.LIST }
        if (saveError != null) saving = false
    }
    var preview by remember { mutableStateOf<SpeechRulePreview.Result?>(null) }
    LaunchedEffect(tryText, rules, draft, voiceSettings) {
        preview = null
        delay(150)
        preview = withContext(Dispatchers.Default) { SpeechRulePreview.build(tryText, rules, draft, voiceSettings) }
    }
    DisposableEffect(Unit) { onDispose { VoiceManager.releasePreviewEngine() } }
    fun hear(text: String) {
        if (text.isNotBlank()) VoiceManager.previewVoice(context, voiceSettings.enginePackage, voiceSettings.voiceName, text,
            voiceSettings.preferredRate, voiceSettings.preferredPitch, voiceSettings.voiceShaping)
    }
    fun edit(next: SpeechRuleDraft) { testInput = ""; onDraftChange(next); page = PronunciationPage.EDIT }
    fun leaveEdit() { saving = false; testInput = ""; onDraftChange(SpeechRuleDraft()); page = PronunciationPage.LIST }

    val back: (() -> Unit)? = when (page) {
        PronunciationPage.LIST -> null
        PronunciationPage.EDIT -> ::leaveEdit
        PronunciationPage.COMMON -> { { page = PronunciationPage.LIST } }
    }
    PagedSheet("pronunciation-sheet", page, back, onDismiss, footer = when (page) {
        PronunciationPage.LIST -> ({
            Button(onClick = { edit(SpeechRuleDraft()) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("speech-rule-new")) {
                Icon(Icons.Outlined.Add, null, Modifier.padding(end = 8.dp).size(20.dp))
                Text(menuString(R.string.pron_add))
            }
        })
        PronunciationPage.EDIT -> ({
            Button(onClick = { saving = true; onAddRule() }, enabled = draft.find.isNotBlank() && validation == null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("speech-rule-save")) { Text(menuString(R.string.ui_save)) }
        })
        PronunciationPage.COMMON -> null
    }) {
        when (page) {
            PronunciationPage.LIST -> {
                SheetHeader(menuString(R.string.pron_title), menuString(R.string.ui_change_what_vern_says_without_changing_the_book))
                if (rules.isEmpty()) SheetNote(menuString(R.string.pron_empty)) else SheetGroup {
                    rules.forEach { rule -> key(rule.id) { RuleRow(rule, { onToggleRule(rule) }) { edit(SpeechRuleDraft.from(rule)) } } }
                }
                SheetGroup {
                    SheetItem(menuString(R.string.pron_common), menuString(R.string.pron_common_detail), Modifier.testTag("speech-rule-common"),
                        onClick = { page = PronunciationPage.COMMON })
                }
            }

            PronunciationPage.COMMON -> {
                SheetHeader(menuString(R.string.pron_common), onBack = back)
                SheetGroup {
                    speechRuleExamples.forEach { (label, preset) ->
                        val mine = rules.firstOrNull { SpeechPatternRules.identity(it) == SpeechPatternRules.identity(preset.rule()) }
                        SheetSwitchItem(localizedSettingsOption(label), null, mine?.enabled == true && mine.replaceWith == preset.rule().replaceWith,
                            Modifier.testTag("speech-common-$label")) {
                            // Already saved: just flip it. Otherwise the fix is added as it stands.
                            if (mine != null && mine.replaceWith == preset.rule().replaceWith) onToggleRule(mine) else { onDraftChange(preset); onAddRule() }
                        }
                    }
                }
            }

            PronunciationPage.EDIT -> {
                SheetHeader(menuString(if (draft.id == null) R.string.pron_add else R.string.pron_edit), onBack = back)
                OutlinedTextField(draft.find, { onDraftChange(draft.copy(find = it)) }, Modifier.fillMaxWidth().testTag("speech-rule-find"),
                    label = { Text(menuString(if (plain) R.string.pron_book_says else R.string.ui_match_pattern)) }, singleLine = true, 
                    isError = validation != null && !missingReply(draft))
                if (!draft.skip) OutlinedTextField(draft.replaceWith, { onDraftChange(draft.copy(replaceWith = it)) },
                    Modifier.fillMaxWidth().testTag("speech-rule-replacement"), label = { Text(menuString(R.string.pron_vern_says)) },
                    supportingText = if (plain) ({ Text(menuString(R.string.pron_hint)) }) else null, singleLine = true)
                SheetGroup {
                    SheetSwitchItem(menuString(R.string.pron_skip), null, draft.skip, Modifier.testTag("speech-action-skip")) { onDraftChange(draft.copy(skip = it)) }
                }

                // What you will hear, always in view and one tap away.
                if (draft.find.isNotBlank()) Row(
                    Modifier.fillMaxWidth().vernCard(RoundedCornerShape(SheetTileCorner)).clip(RoundedCornerShape(SheetTileCorner))
                        .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 12.dp).testTag("speech-rule-preview-panel"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(menuString(R.string.pron_will_say), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(preview?.spoken?.ifBlank { menuString(R.string.ui_nothing_will_be_spoken) } ?: "…", style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.testTag("speech-rule-preview").semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    FilledTonalIconButton(onClick = { hear(preview?.spoken.orEmpty()) }, enabled = preview?.spoken?.isNotBlank() == true,
                        modifier = Modifier.size(48.dp).testTag("speech-rule-audition")) {
                        Icon(Icons.AutoMirrored.Outlined.VolumeUp, menuString(R.string.ui_listen))
                    }
                }
                val problem = saveError ?: validation?.takeUnless { missingReply(draft) }
                if (problem != null) Text(problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("speech-rule-error").semantics { liveRegion = LiveRegionMode.Polite })

                MoreRuleOptions(draft, testInput, tryText, { testInput = it }, onDraftChange)

                if (draft.id != null) TextButton(onClick = {
                    rules.firstOrNull { it.id == draft.id }?.let(onRemoveRule)
                    leaveEdit()
                }, colors = dangerTextColors(), modifier = Modifier.testTag("speech-rule-remove")) { Text(menuString(R.string.pron_delete)) }
            }
        }
    }
}

/** Not a mistake yet: the second field is simply still empty. */
private fun missingReply(draft: SpeechRuleDraft): Boolean = !draft.skip && draft.replaceWith.isBlank()

private fun patternSample(draft: SpeechRuleDraft): String = when {
    '/' in draft.find -> "10/11, 12/13"
    "_" in draft.find -> "This _aside_ is marked."
    draft.find.startsWith("*") -> "This *note* is marked."
    else -> "As shown earlier[12], it works."
}

@Composable
private fun MoreRuleOptions(draft: SpeechRuleDraft, testInput: String, tryText: String, onTestInput: (String) -> Unit, onDraftChange: (SpeechRuleDraft) -> Unit) {
    var open by rememberSaveable { mutableStateOf(draft.kind != SpeechRuleKind.LITERAL || draft.caseSensitive) }
    var guide by rememberSaveable(draft.kind) { mutableStateOf(false) }
    SheetGroup {
        SheetItem(menuString(R.string.pron_more), menuString(R.string.pron_more_detail), Modifier.testTag("speech-rule-more"),
            onClick = { open = !open }, trailing = { Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null) })
        if (open) SheetSwitchItem(menuString(R.string.ui_match_case), null, draft.caseSensitive, Modifier.testTag("speech-rule-case")) {
            onDraftChange(draft.copy(caseSensitive = it))
        }
    }
    if (!open) return
    SheetHeading(menuString(R.string.ui_match))
    VernSegments(SpeechRuleKind.entries, draft.kind, { onDraftChange(draft.copy(kind = it)) },
        itemModifier = { Modifier.testTag("speech-kind-${it.name}") }) { Text(localizedSettingsOption(it.label)) }
    SheetNote(menuString(when (draft.kind) {
        SpeechRuleKind.LITERAL -> R.string.ui_matches_complete_words_and_phrases
        SpeechRuleKind.PATTERN -> R.string.ui_match_changing_text_with_markers_such_as_n_or_text
        SpeechRuleKind.REGEX -> R.string.ui_use_a_regular_expression_for_advanced_matching
    }))
    if (draft.kind == SpeechRuleKind.PATTERN && '/' in draft.find) SheetNote(menuString(R.string.speech_slash_context_help))
    remember(draft) { if (draft.kind == SpeechRuleKind.PATTERN && !draft.skip) SpeechPatternRules.fromExample(draft.find, draft.replaceWith) else null }
        ?.let { (find, replacement) ->
            OutlinedButton(onClick = {
                onTestInput(if (find == "{number}/{number}") draft.find + ", 15/76, yes/no" else draft.find)
                onDraftChange(draft.copy(find = find, replaceWith = replacement))
            }) { Text(menuString(R.string.speech_generalize_example)) }
        }
    OutlinedTextField(testInput, { onTestInput(it.take(4000)) }, Modifier.fillMaxWidth().testTag("speech-rule-test-input"),
        label = { Text(menuString(R.string.pron_try)) }, placeholder = { Text(tryText) }, minLines = 1, maxLines = 4)
    if (draft.kind != SpeechRuleKind.LITERAL) {
        TextButton({ guide = !guide }, modifier = Modifier.testTag("speech-rule-pattern-guide")) {
            Text(menuString(if (guide) R.string.ui_hide_syntax_guide else R.string.ui_syntax_guide))
        }
        if (guide) {
            SpeechSyntaxExample(draft.kind) { example, sample -> onDraftChange(example); onTestInput(sample) }
            SpeechSyntaxReference(draft.kind)
        }
    }
}

@Composable
private fun RuleRow(rule: PronunciationRule, onToggle: () -> Unit, onEdit: () -> Unit) {
    val error = remember(rule) { SpeechPatternRules.error(rule) }
    Row(Modifier.fillMaxWidth().sheetRow().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).testTag("speech-rule-edit-${rule.id}")
                .clickable(role = Role.Button, onClickLabel = menuString(R.string.pron_edit), onClick = onEdit)
                .heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            Text(rule.find, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (rule.replaceWith.isEmpty()) menuString(R.string.pron_not_read) else menuString(R.string.pron_says, rule.replaceWith),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (error != null) Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        Switch(rule.enabled, { onToggle() }, Modifier.padding(end = 12.dp).testTag("speech-rule-toggle-${rule.id}"))
    }
}

internal val speechRuleExamples = listOf(
    "12/13 → 12 append 13" to SpeechRuleDraft("{number}/{number}", "\$1 append \$2", SpeechRuleKind.PATTERN),
    "References [n]" to SpeechRuleDraft("[n]", kind = SpeechRuleKind.PATTERN, skip = true),
    "Underscore text" to SpeechRuleDraft("_{text}_", kind = SpeechRuleKind.PATTERN, skip = true),
    "Starred text" to SpeechRuleDraft("*{text}*", kind = SpeechRuleKind.PATTERN, skip = true),
    "Dr. → Doctor" to SpeechRuleDraft("Dr.", "Doctor"),
    "Keep marked words" to SpeechRuleDraft("_{text}_", "\$1", SpeechRuleKind.PATTERN),
    "e.g. → for example" to SpeechRuleDraft("e.g.", "for example"),
    "i.e. → that is" to SpeechRuleDraft("i.e.", "that is"),
    "etc. → etcetera" to SpeechRuleDraft("etc.", "etcetera"),
    "vs. → versus" to SpeechRuleDraft("vs.", "versus"),
    "approx. → approximately" to SpeechRuleDraft("approx.", "approximately"),
    "w/ → with" to SpeechRuleDraft("w/", "with"),
    "w/o → without" to SpeechRuleDraft("w/o", "without"),
    "ft. → featuring" to SpeechRuleDraft("([\\p{L})])\\s+ft\\.", "\$1 featuring", SpeechRuleKind.REGEX),
    "no. → number" to SpeechRuleDraft("\\bno\\.\\s*([0-9]+)", "number \$1", SpeechRuleKind.REGEX)
)

package com.veritas.reader.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.TextButton

private const val GOOGLE_TRANSLATE_LIMIT = 5_000
private const val TRANSLATE_HOST = "translate.google.com"

internal fun definitionTranslationSections(content: String): List<String> = buildList {
    var start = 0
    while (start < content.length) {
        var end = (start + GOOGLE_TRANSLATE_LIMIT).coerceAtMost(content.length)
        if (end < content.length) {
            val boundary = content.lastIndexOfAny(charArrayOf('\n', ' '), end - 1)
            if (boundary > start + GOOGLE_TRANSLATE_LIMIT / 2) end = boundary + 1
            if (Character.isHighSurrogate(content[end - 1])) end--
        }
        add(content.substring(start, end))
        start = end
    }
}

/**
 * Translates a dictionary entry inside Vern (16 December 2026, owner's phone test): the reader picks how — the phone's
 * own translator, Google Translate, or Vern's AI when a key is set — and the language from a list, and can hear the
 * result. It was Google only, with the language field hidden for short entries and Spanish as the default.
 */
@Composable
internal fun DefinitionTranslationDialog(content: String, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val prefs = remember(context) { context.getSharedPreferences("translate", android.content.Context.MODE_PRIVATE) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val run = remember { com.veritas.reader.TranslationRun() }
    val speaker = remember { TranslationSpeaker(context) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { speaker.release(); run.stop() } }
    val hasKey = remember { com.veritas.reader.GeminiStudyService.hasApiKey(context) }
    val providerLabel = remember { com.veritas.reader.GeminiStudyService.getProvider(context).label }
    val languages = remember(locale) {
        com.veritas.reader.DeviceMenuTranslation.languages.sortedBy { java.util.Locale.forLanguageTag(it).getDisplayLanguage(locale) }
    }
    fun nameOf(code: String) = java.util.Locale.forLanguageTag(code).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
    var target by rememberSaveable {
        mutableStateOf(prefs.getString("target", null)
            ?: locale.language.takeIf { it != "en" && it in com.veritas.reader.DeviceMenuTranslation.languages } ?: "fr")
    }
    var by by rememberSaveable {
        mutableStateOf(prefs.getString("dictionary_by", null)?.let { saved -> com.veritas.reader.TranslatedBy.entries.firstOrNull { it.name == saved } }
            ?.takeIf { it != com.veritas.reader.TranslatedBy.VERN || hasKey } ?: com.veritas.reader.TranslatedBy.GOOGLE)
    }
    val source by androidx.compose.runtime.produceState<String?>(null, content) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.veritas.reader.LanguageDetector.identify(content)?.substringBefore('-') ?: "en"
        }
    }
    var picking by remember { mutableStateOf(false) }
    fun start() {
        val from = source ?: "en"
        speaker.stop()
        prefs.edit().putString("target", target).putString("dictionary_by", by.name).apply()
        run.start(scope, context, com.veritas.reader.TranslationRequest(null, "", com.veritas.reader.translationParts(content), from, target, by))
    }
    // Translate as soon as the page opens, and again whenever the language or the translator changes.
    androidx.compose.runtime.LaunchedEffect(target, by, source) { if (source != null) start() }

    FullScreenSettingsScaffold(title = menuString(R.string.translate_title), onBack = onClose, scrollable = false) {
        Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOfNotNull(
                com.veritas.reader.TranslatedBy.PHONE to menuString(R.string.translate_phone),
                com.veritas.reader.TranslatedBy.GOOGLE to menuString(R.string.definition_google_translate),
                if (hasKey) com.veritas.reader.TranslatedBy.VERN to menuString(R.string.study_with_in_vern, providerLabel) else null
            ).forEach { (option, label) ->
                com.veritas.reader.ui.kit.FilterChip(selected = by == option, onClick = { by = option }, label = { Text(label) },
                    modifier = androidx.compose.ui.Modifier.testTag("definition-translate-${option.name.lowercase()}"))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("${source?.let(::nameOf) ?: "…"}  →", style = MaterialTheme.typography.bodyLarge)
            androidx.compose.foundation.layout.Box {
                com.veritas.reader.ui.kit.OutlinedButton(onClick = { picking = true }, modifier = Modifier.testTag("definition-translate-language")) {
                    Text(nameOf(target))
                }
            }
        }
        if (picking) {
            // The list takes the page while choosing: a sheet over this page slid away when the keyboard opened.
            TranslationLanguagePicker(languages, ::nameOf, target, onPick = { picking = false; target = it }, modifier = Modifier.weight(1f))
            return@FullScreenSettingsScaffold
        }
        val busy = run.stage == com.veritas.reader.TranslationStage.PREPARING || run.stage == com.veritas.reader.TranslationStage.TRANSLATING
        if (run.stage == com.veritas.reader.TranslationStage.NEEDS_DOWNLOAD) {
            Text(menuString(R.string.translate_download_needed), style = MaterialTheme.typography.bodyLarge)
            com.veritas.reader.ui.kit.Button(onClick = { run.resume(scope, context, download = true) }) { Text(menuString(R.string.reader_fonts_download)) }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        run.message?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { start() }) { Text(menuString(R.string.ui_retry)) }
        }
        val translated = run.parts.mapNotNull { it.translation }
        if (translated.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.veritas.reader.ui.kit.Button(enabled = !busy,
                    onClick = { if (speaker.speaking) speaker.stop() else speaker.speak(translated, target) },
                    modifier = Modifier.testTag("definition-translate-listen")) {
                    Text(menuString(if (speaker.speaking) R.string.ui_stop else R.string.ui_listen))
                }
            }
            if (speaker.noVoice) Text(menuString(R.string.translate_no_voice, nameOf(target)), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium)
            androidx.compose.foundation.text.selection.SelectionContainer(Modifier.weight(1f).fillMaxWidth()) {
                androidx.compose.foundation.layout.Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    translated.forEach {
                        Text(it, style = MaterialTheme.typography.bodyLarge.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content))
                    }
                    if (by != com.veritas.reader.TranslatedBy.VERN) androidx.compose.foundation.Image(
                        androidx.compose.ui.res.painterResource(R.drawable.menu_translation_google),
                        androidx.compose.ui.res.stringResource(R.string.menu_translation_attribution), Modifier.padding(top = 4.dp).height(20.dp))
                }
            }
        }
    }
}

/** Every language the translators know, with a search box so the reader need not scroll to theirs. */
@Composable
internal fun TranslationLanguagePicker(languages: List<String>, nameOf: (String) -> String, chosen: String, onPick: (String) -> Unit,
    modifier: Modifier = Modifier) {
    var query by remember { mutableStateOf("") }
    val shown = remember(query, languages) {
        val q = query.trim()
        if (q.isEmpty()) languages else languages.filter { nameOf(it).contains(q, ignoreCase = true) || it.startsWith(q, ignoreCase = true) }
    }
    androidx.compose.foundation.layout.Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(query, { query = it.take(40) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("translate-language-search"),
            label = { Text(menuString(R.string.ui_search)) })
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("translate-language-list")) {
            items(shown.size) { i ->
                val code = shown[i]
                SheetItem(nameOf(code), onClick = { onPick(code) },
                    trailing = { if (code == chosen) androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Check, null) })
            }
        }
    }
}

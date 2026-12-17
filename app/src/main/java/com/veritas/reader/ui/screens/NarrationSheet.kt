package com.veritas.reader.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.veritas.reader.BookCast
import com.veritas.reader.BookCharacter
import com.veritas.reader.CastMember
import com.veritas.reader.CastNames
import com.veritas.reader.CastVoices
import com.veritas.reader.CloudVoiceStore
import com.veritas.reader.LiteraryDialogue
import com.veritas.reader.NarrationCue
import com.veritas.reader.NarrationSettings
import com.veritas.reader.PronunciationRule
import com.veritas.reader.PronunciationRulesEngine
import com.veritas.reader.R
import com.veritas.reader.ReaderDocument
import com.veritas.reader.ReaderSentence
import com.veritas.reader.ReaderTextIndex
import com.veritas.reader.ReaderTextModelCache
import com.veritas.reader.SpeechPlan
import com.veritas.reader.TtsVoiceOption
import com.veritas.reader.VoiceManager
import com.veritas.reader.VoiceSettings
import com.veritas.reader.tts.VoiceModelManager
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.vernCard
import com.veritas.reader.ui.kit.dangerTextColors
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private enum class NarrationPage { HOME, PEOPLE, ROLE, VOICE, ADD }

/** One stretch of the passage in one voice. [start] is where it begins inside its sentence. */
private data class ScriptLine(val sentence: Int, val start: Int, val text: String, val speaker: String?, val dialogue: Boolean)

private class BookVoices(val sentences: List<ReaderSentence>, val cues: List<NarrationCue>, val people: List<CastMember>)

private val draftSaver = Saver<NarrationSettings, String>(
    save = { it.toJson().toString() },
    restore = { runCatching { NarrationSettings.fromJson(org.json.JSONObject(it)) }.getOrNull() }
)

private val personColors = listOf(Color(0xFF3D7DD8), Color(0xFFC9543F), Color(0xFF2E8B6B), Color(0xFF9A5BC4), Color(0xFFB7791F),
    Color(0xFFC2477F), Color(0xFF3B8DA6), Color(0xFF6C7A2F))

private val BookCharacter.named get() = id != "narrator" && id != "dialogue"

/*
 * Narration, as one sheet:
 *   Character voices                                              [on]
 *   Voices                  Narrator > · Other dialogue > · Elizabeth >
 *   Speaking in this book   Jane, 58 lines [+] · Choose voices for everyone
 *   From your page          the passage, with who says each part
 *   [ Listen to this page ]
 * Changes are kept as you make them, so there is nothing to apply or discard.
 */
@Composable
internal fun NarrationSheet(
    settings: NarrationSettings,
    document: ReaderDocument?,
    currentIndex: Int,
    availableVoices: List<TtsVoiceOption>,
    voiceSettings: VoiceSettings,
    pronunciationRules: List<PronunciationRule>,
    onSettingsChange: (NarrationSettings) -> Unit,
    onGetVoices: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val bookId = document?.id.orEmpty()
    var draft by rememberSaveable(stateSaver = draftSaver) { mutableStateOf(settings) }
    var page by rememberSaveable { mutableStateOf(NarrationPage.HOME) }
    var roleId by rememberSaveable { mutableStateOf("narrator") }
    val cast = remember(draft, bookId) { draft.forBook(bookId) }
    val role = cast.characterProfiles.firstOrNull { it.id == roleId }

    fun change(update: (NarrationSettings) -> NarrationSettings) { draft = update(draft) }
    fun editRole(update: (BookCharacter) -> BookCharacter) =
        change { it.copy(characterProfiles = it.characterProfiles.map { person -> if (person.id == roleId) update(person) else person }) }
    fun close() {
        if (draft != settings) onSettingsChange(draft)
        onDismiss()
    }

    // ---- The book ----
    val book by produceState<BookVoices?>(null, document) {
        value = if (document == null) null else withContext(Dispatchers.Default) {
            val sentences = ReaderTextModelCache.get(document.id, document.rawText, document.pageCount).sentences
            val cues = LiteraryDialogue.cues(sentences)
            BookVoices(sentences, cues, BookCast.find(sentences, cues))
        }
    }
    val sample = menuString(R.string.narration_sample)
    val passage = remember(book, currentIndex, sample) {
        val source = book
        if (source == null || source.sentences.isEmpty()) {
            val sentences = ReaderTextIndex.build(sample).sentences
            sentences to LiteraryDialogue.cues(sentences)
        } else {
            val from = currentIndex.coerceIn(0, source.sentences.lastIndex)
            var to = from + 1
            var letters = source.sentences[from].text.length
            while (to < source.sentences.size && to - from < 12 && letters < 700) letters += source.sentences[to++].text.length
            source.sentences.subList(from, to) to source.cues.subList(from, to)
        }
    }
    val script = remember(passage) { scriptOf(passage.first, passage.second) }
    val unvoiced = remember(book, cast) {
        val named = cast.characterProfiles.filter { it.named }
        book?.people.orEmpty().filter { person -> CastNames.find(person.name, named) { it.name } == null }
    }

    // ---- Voices ----
    val voices by produceState(emptyList<TtsVoiceOption>(), availableVoices) {
        value = withContext(Dispatchers.IO) {
            val neural = VoiceManager.loadVeritasVoices(context)
            fun usable(all: List<TtsVoiceOption>) = all.filter { !VoiceManager.isVeritasVoice(it.name) || VoiceModelManager.isVoiceInstalled(context, it.name) }
                .distinctBy { it.name }
            usable(availableVoices + neural)
        }
        val system = withContext(Dispatchers.IO) {
            VoiceManager.loadInstalledEngines(context).filterNot { VoiceManager.isVeritasEngine(it.packageName) }
        }.flatMap { engine -> runCatching { VoiceManager.loadVoices(context, engine.packageName) }.getOrDefault(emptyList()) }
        value = (value + system.filterNot { VoiceManager.isVeritasVoice(it.name) }).distinctBy { it.name }
    }
    val cloud = remember { runCatching { CloudVoiceStore.load(context).enabled }.getOrDefault(false) }
    val readingVoice = menuString(R.string.narration_reading_voice)
    fun voiceName(person: BookCharacter): String =
        person.voiceName?.let { name -> voices.firstOrNull { it.name == name }?.let(::shortVoiceName) ?: person.voiceName.substringAfterLast('_') } ?: readingVoice
    val narratorName = menuString(R.string.narration_status_narrator)
    val dialogueName = menuString(R.string.narration_dialogue)
    fun nameOf(person: BookCharacter) = when (person.id) { "narrator" -> narratorName; "dialogue" -> dialogueName; else -> person.name }
    val neutral = MaterialTheme.colorScheme.outline
    fun colorOf(speaker: String?): Color = speaker?.let { personColors[(it.lowercase().hashCode() and Int.MAX_VALUE) % personColors.size] } ?: neutral

    // ---- Listening ----
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf<Job?>(null) }
    var playingAt by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var playFailed by remember { mutableStateOf(false) }
    fun stop() {
        playing?.cancel()
        playing = null; playingAt = null
        VoiceManager.releasePreviewEngine()
    }
    DisposableEffect(Unit) { onDispose { playing?.cancel(); VoiceManager.releasePreviewEngine() } }
    LaunchedEffect(cast, page) { if (playing != null) stop() }
    suspend fun say(voice: VoiceSettings, text: String, rate: Float, pitch: Float): Boolean = withTimeout(30_000) {
        suspendCancellableCoroutine { done ->
            VoiceManager.previewVoice(context, voice.enginePackage, voice.voiceName, text, rate, pitch,
                onFinished = { problem -> if (done.isActive) done.resume(problem == null) })
            done.invokeOnCancellation { VoiceManager.releasePreviewEngine() }
        }
    }
    fun start(block: suspend () -> Boolean) {
        stop()
        playFailed = false
        playing = scope.launch {
            playFailed = try { !block() } catch (_: TimeoutCancellationException) { true }
            playing = null; playingAt = null
        }
    }
    suspend fun readPassage(): Boolean {
        val (sentences, cues) = passage
        val rules = PronunciationRulesEngine.compile(pronunciationRules)
        sentences.forEachIndexed { index, sentence ->
            val pause = LiteraryDialogue.transitionPause(cues.getOrNull(index - 1), cues[index], true, true)
            // The same plan playback uses, so what you hear here is what the book will sound like.
            SpeechPlan.segments("preview", "", index, sentence.text, voiceSettings, cast, voiceSettings.preferredRate,
                voiceSettings.preferredPitch, rules, cues[index], stripSpeakerLabel = true, leadingPauseMs = pause).forEach { part ->
                if (part.spoken.text.isNotBlank()) {
                    playingAt = index to part.sourceStart
                    if (part.leadingPauseMs > 0) delay(part.leadingPauseMs)
                    if (!say(part.voice, part.spoken.text, part.rate, part.pitch)) return false
                }
            }
        }
        return true
    }
    /** A line this person really says in the book, so a voice is judged on the right words. */
    fun lineFor(person: BookCharacter): String {
        val source = book ?: return sample
        fun speaks(cue: NarrationCue) = when (person.id) {
            "narrator" -> !cue.dialogue
            "dialogue" -> cue.dialogue
            else -> cue.dialogue && cue.speaker?.let { CastNames.couldBe(it, person.name) } == true
        }
        val from = currentIndex.coerceIn(0, source.sentences.size)
        val at = (from..source.sentences.lastIndex).firstOrNull { speaks(source.cues[it]) && source.sentences[it].text.length > 20 }
            ?: source.cues.indexOfFirst(::speaks)
        return source.sentences.getOrNull(at)?.text?.take(220) ?: sample
    }
    fun hear(person: BookCharacter) = start {
        val voice = person.voiceName?.let {
            voiceSettings.copy(voiceName = it, voiceLabel = it, enginePackage = person.enginePackage.orEmpty(), localeTag = person.localeTag)
        } ?: voiceSettings
        say(voice, lineFor(person), voiceSettings.preferredRate * person.rateMultiplier, voiceSettings.preferredPitch * person.pitchMultiplier)
    }
    fun giveVoices(people: List<CastMember>) {
        val assigned = CastVoices.assign(people, voices, voiceSettings, cast.characterProfiles.firstOrNull { it.id == "narrator" }?.voiceName,
            cast.characterProfiles.mapNotNull { it.voiceName }.toSet(), bookId) { UUID.randomUUID().toString() }
        change { it.copy(characterProfiles = it.characterProfiles + assigned) }
    }

    val back: (() -> Unit)? = when (page) {
        NarrationPage.HOME -> null
        NarrationPage.VOICE -> { { page = NarrationPage.ROLE } }
        else -> { { page = NarrationPage.HOME } }
    }
    val failed: @Composable () -> Unit = { if (playFailed) SheetNote(menuString(R.string.settings_voice_preview_failed), error = true) }
    PagedSheet(
        "narration-sheet", page, back, ::close, scrolls = page != NarrationPage.VOICE && page != NarrationPage.PEOPLE,
        footer = if (page == NarrationPage.HOME && cast.enabled) ({
            failed()
            PlayButton(playing != null, menuString(if (document == null) R.string.ui_listen else R.string.narration_listen)) {
                if (playing != null) stop() else start(::readPassage)
            }
        }) else null
    ) {
        when (page) {
            NarrationPage.HOME -> {
                SheetHeader(menuString(R.string.narration_title))
                SheetGroup {
                    SheetSwitchItem(menuString(R.string.settings_character_voices), menuString(R.string.narration_switch_detail), cast.enabled,
                        Modifier.testTag("narration-switch")) { on ->
                        // The two older switches under this one did nothing useful when they disagreed with it.
                        change { if (on) it.copy(enabled = true, dialogueDetection = true, fullCastEnabled = true) else it.copy(enabled = false) }
                    }
                }
                if (cast.enabled) {
                    if (cloud) SheetNote(menuString(R.string.narration_cloud))
                    SheetHeading(menuString(R.string.narration_voices))
                    SheetGroup {
                        cast.characterProfiles.sortedBy { when (it.id) { "narrator" -> 0; "dialogue" -> 1; else -> 2 } }.forEach { person ->
                            val name = nameOf(person)
                            SheetItem(name, listOfNotNull(voiceName(person), delivery(person)).joinToString(", "),
                                Modifier.testTag("narration-role-${person.id}"),
                                leading = { PersonBadge(name, if (person.named) colorOf(person.name) else neutral) },
                                onClick = { roleId = person.id; page = NarrationPage.ROLE })
                        }
                        SheetItem(menuString(R.string.narration_add), modifier = Modifier.testTag("narration-add"),
                            onClick = { page = NarrationPage.ADD }, trailing = { Icon(Icons.Outlined.Add, null) })
                    }
                    when {
                        document == null -> SheetNote(menuString(R.string.narration_open_book))
                        book == null -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            SheetNote(menuString(R.string.narration_finding))
                        }
                        unvoiced.isNotEmpty() -> {
                            SheetHeading(menuString(R.string.narration_in_book))
                            SheetGroup {
                                unvoiced.take(3).forEach { person -> PersonToAdd(person, colorOf(person.name)) { giveVoices(listOf(person)) } }
                                if (unvoiced.size > 3) SheetItem(menuString(R.string.narration_show_all, localizedUiValue(unvoiced.size)),
                                    onClick = { page = NarrationPage.PEOPLE })
                            }
                            if (unvoiced.size > 1) FilledTonalButton(onClick = { giveVoices(unvoiced.take(8)) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("narration-cast-all")) {
                                Text(menuString(R.string.narration_cast_all))
                            }
                        }
                        book?.people.isNullOrEmpty() -> SheetNote(menuString(R.string.narration_none))
                    }
                    SheetHeading(menuString(if (document == null) R.string.narration_example else R.string.narration_passage))
                    Column(Modifier.fillMaxWidth().vernCard(RoundedCornerShape(SheetTileCorner)).clip(RoundedCornerShape(SheetTileCorner)).padding(vertical = 8.dp)) {
                        val current = playingAt?.let { (sentence, at) -> script.lastOrNull { it.sentence == sentence && it.start <= at } }
                        script.forEachIndexed { index, line ->
                            val sameVoice = script.getOrNull(index - 1)?.let { it.dialogue == line.dialogue && it.speaker == line.speaker } == true
                            Column(Modifier.fillMaxWidth()
                                .background(if (line === current) MaterialTheme.colorScheme.primary.copy(alpha = .14f) else Color.Transparent)
                                .padding(horizontal = 16.dp, vertical = 4.dp)) {
                                if (!sameVoice) Text(if (!line.dialogue) narratorName else line.speaker ?: dialogueName,
                                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                                    color = inkOnCard(if (line.dialogue) colorOf(line.speaker) else MaterialTheme.colorScheme.onSurfaceVariant))
                                Text(line.text, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
                val neuralVoice = VoiceManager.isVeritasEngine(voiceSettings.enginePackage)
                SheetGroup {
                    SheetSwitchItem(menuString(R.string.settings_express_punctuation),
                        menuString(if (neuralVoice) R.string.settings_neural_voices_already_interpret_punctuation_naturally else R.string.narration_expression_detail),
                        cast.punctuationExpressionEnabled && !neuralVoice, enabled = !neuralVoice) { on -> change { it.copy(punctuationExpressionEnabled = on) } }
                    if (!neuralVoice && cast.punctuationExpressionEnabled) {
                        SliderItem(menuString(R.string.narration_strength), localizedUiValue((cast.punctuationExpressionStrength * 100).toInt()) + "%",
                            cast.punctuationExpressionStrength, 0f..1f) { value -> change { it.copy(punctuationExpressionStrength = value) } }
                    }
                }
            }

            NarrationPage.PEOPLE -> {
                SheetHeader(menuString(R.string.narration_in_book), onBack = back)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(SheetSeam)) {
                    items(unvoiced, key = { it.name }) { person ->
                        SheetGroup { PersonToAdd(person, colorOf(person.name)) { giveVoices(listOf(person)) } }
                    }
                }
            }

            NarrationPage.ROLE -> if (role == null) LaunchedEffect(Unit) { page = NarrationPage.HOME } else {
                SheetHeader(nameOf(role), onBack = back)
                SheetGroup {
                    SheetItem(menuString(R.string.narration_voice), voiceName(role), Modifier.testTag("narration-voice"), onClick = { page = NarrationPage.VOICE })
                    SliderItem(menuString(R.string.ui_speed), times(role.rateMultiplier), role.rateMultiplier, .5f..2f) { value ->
                        editRole { it.copy(rateMultiplier = snap(value)) }
                    }
                    SliderItem(menuString(R.string.ui_pitch), times(role.pitchMultiplier), role.pitchMultiplier, .7f..1.4f) { value ->
                        editRole { it.copy(pitchMultiplier = snap(value)) }
                    }
                }
                failed()
                PlayButton(playing != null, menuString(R.string.ui_listen)) { if (playing != null) stop() else hear(role) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { editRole { it.copy(rateMultiplier = 1f, pitchMultiplier = 1f) } },
                        enabled = role.rateMultiplier != 1f || role.pitchMultiplier != 1f) { Text(menuString(R.string.narration_reset)) }
                    if (role.named) TextButton(onClick = {
                        change { it.copy(characterProfiles = it.characterProfiles.filterNot { person -> person.id == role.id }) }
                        page = NarrationPage.HOME
                    }, colors = dangerTextColors()) { Text(menuString(R.string.ui_remove_character)) }
                }
            }

            NarrationPage.VOICE -> if (role == null) LaunchedEffect(Unit) { page = NarrationPage.HOME } else {
                var search by remember { mutableStateOf("") }
                SheetHeader(menuString(R.string.narration_voice_for, nameOf(role)), onBack = back)
                OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), placeholder = { Text(menuString(R.string.ui_search_voices)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true)
                val language = voiceSettings.localeTag.substringBefore('-')
                val shown = remember(voices, search) {
                    voices.filter { it.label.contains(search, true) || it.localeTag.contains(search, true) }
                        .sortedWith(compareBy({ language.isNotBlank() && it.localeTag.substringBefore('-') != language },
                            { it.enginePackage != voiceSettings.enginePackage }, { it.label }))
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(SheetSeam)) {
                    if (search.isBlank()) item {
                        SheetGroup {
                            VoiceChoice(readingVoice, localizedSettingsOption(voiceSettings.displayName), role.voiceName == null) {
                                editRole { it.copy(voiceName = null, enginePackage = null, localeTag = "") }
                                page = NarrationPage.ROLE
                            }
                        }
                    }
                    items(shown, key = { it.enginePackage + "/" + it.name }) { voice ->
                        SheetGroup {
                            VoiceChoice(shortVoiceName(voice), voiceDetail(voice), role.voiceName == voice.name) {
                                editRole { it.copy(voiceName = voice.name, enginePackage = voice.enginePackage, localeTag = voice.localeTag) }
                                page = NarrationPage.ROLE
                            }
                        }
                    }
                    item { SheetGroup { SheetItem(menuString(R.string.narration_more_voices), onClick = { close(); onGetVoices() }) } }
                }
            }

            NarrationPage.ADD -> {
                var name by rememberSaveable { mutableStateOf("") }
                val clean = name.trim()
                val taken = cast.characterProfiles.any { CastNames.same(it.name, clean) }
                SheetHeader(menuString(R.string.narration_add), onBack = back)
                OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth().testTag("narration-name"),
                    label = { Text(menuString(R.string.ui_name_as_it_appears_in_the_book)) }, isError = taken, singleLine = true,
                    supportingText = if (taken) ({ Text(menuString(R.string.ui_this_name_already_has_a_profile)) }) else null)
                Button(onClick = {
                    giveVoices(listOf(CastMember(clean, 0, CastNames.genderOf(clean))))
                    page = NarrationPage.HOME
                }, enabled = clean.isNotBlank() && !taken, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text(menuString(R.string.ui_add)) }
            }
        }
    }
}

/** Splits the passage wherever the voice changes. */
private fun scriptOf(sentences: List<ReaderSentence>, cues: List<NarrationCue>): List<ScriptLine> = buildList {
    sentences.forEachIndexed { index, sentence ->
        val cue = cues[index]
        if (cue.runs.isEmpty()) add(ScriptLine(index, 0, sentence.text.drop(cue.labelEnd).trim(), cue.speaker, cue.dialogue))
        else cue.runs.forEach { run ->
            val text = sentence.text.substring(run.start, run.endExclusive).trim()
            if (text.any(Char::isLetterOrDigit)) add(ScriptLine(index, run.start, text, if (run.dialogue) run.speaker ?: cue.speaker else null, run.dialogue))
        }
    }
}

private fun snap(value: Float): Float = Math.round(value * 20) / 20f

private fun times(value: Float): String = "%.2f".format(Locale.getDefault(), value).trimEnd('0', '٠', '०').trimEnd('.', ',', '٫') + "×"

/** "1.1×, higher": only what differs from normal. */
@Composable
private fun delivery(person: BookCharacter): String? = listOfNotNull(
    times(person.rateMultiplier).takeIf { kotlin.math.abs(person.rateMultiplier - 1f) >= .04f },
    when {
        person.pitchMultiplier >= 1.04f -> menuString(R.string.narration_higher)
        person.pitchMultiplier <= .96f -> menuString(R.string.narration_lower)
        else -> null
    }
).joinToString(", ").ifBlank { null }

/** "Bella (US Female • Studio)" is Bella; the rest goes on the second line. */
private fun shortVoiceName(voice: TtsVoiceOption): String = voice.label.substringBefore(" (").substringBefore(" • ").trim().ifBlank { voice.name }

@Composable
private fun voiceDetail(voice: TtsVoiceOption): String {
    val language = Locale.forLanguageTag(voice.localeTag).getDisplayName(LocalConfiguration.current.locales[0])
    val engine = when (voice.enginePackage) {
        VoiceManager.KITTEN -> "Kitten"
        VoiceManager.VERITAS_LITE -> menuString(R.string.ui_lite)
        VoiceManager.VERITAS_STUDIO -> menuString(R.string.ui_studio)
        else -> menuString(R.string.ui_system)
    }
    val gender = when (CastVoices.genderOf(voice)) {
        "Female" -> menuString(R.string.narration_female)
        "Male" -> menuString(R.string.narration_male)
        else -> null
    }
    return listOfNotNull(language.takeIf { it.isNotBlank() }, gender, engine).joinToString(", ") +
        if (voice.requiresNetwork) menuString(R.string.ui_online) else ""
}

@Composable
private fun PersonToAdd(person: CastMember, color: Color, onAdd: () -> Unit) = SheetItem(
    person.name, menuString(R.string.narration_lines, localizedUiValue(person.lines)), Modifier.testTag("narration-person-${person.name}"),
    leading = { PersonBadge(person.name, color) }, onClick = onAdd, trailing = { Icon(Icons.Outlined.Add, menuString(R.string.narration_give_voice)) }
)

@Composable
private fun VoiceChoice(name: String, detail: String, selected: Boolean, onClick: () -> Unit) = SheetItem(
    name, detail, onClick = onClick, trailing = if (selected) ({
        Icon(Icons.Filled.Check, menuString(R.string.settings_option_on), tint = inkOnCard(MaterialTheme.colorScheme.primary))
    }) else null
)

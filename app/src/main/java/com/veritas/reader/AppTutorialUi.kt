package com.veritas.reader

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.VernDialog as Dialog
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.screens.ChoiceItem
import com.veritas.reader.ui.screens.PageHeader
import com.veritas.reader.ui.screens.PageMargin
import com.veritas.reader.ui.screens.SheetGroup
import com.veritas.reader.ui.screens.VernDialogBars
import com.veritas.reader.ui.screens.menuString

internal data class TutorialFrame(
    val title: String,
    val body: String,
    val action: (() -> Unit)?
)

@Composable
internal fun TutorialDialog(
    initialName: String,
    onDismiss: (String) -> Unit,
    onImport: (String) -> Unit,
    onVoice: (String) -> Unit,
    onThemes: (String) -> Unit
) {
    val context = LocalContext.current
    var nameDraft by rememberSaveable { mutableStateOf(initialName) }
    var ttsReady by remember { mutableStateOf(false) }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    val steps = remember {
        listOf(
            TutorialFrame(
                "Welcome to Vern",
                "Read your books, PDFs and articles, or have Vern read them aloud.",
                null
            ),
            TutorialFrame(
                "What should we call you?",
                "Your name personalizes the Home tab and reading experience.",
                null
            ),
            TutorialFrame(
                "Add a reading",
                "Import PDFs, EPUBs, Word documents, text files, images, or paste texts and links.",
                { onImport(nameDraft) }),
            TutorialFrame(
                "Read your way",
                "Switch between Text, Listen and the original pages.",
                null
            ),
            TutorialFrame(
                "Listen",
                "Choose a voice, set the speed and pitch, and control playback from the player or the notification.",
                { onVoice(nameDraft) }),
            TutorialFrame(
                "Mark & remember",
                "Bookmark sentences, write notes, translate, search and fix how words are said.",
                null
            ),
            TutorialFrame(
                "Make it yours",
                "Choose a theme, colours and typeface, add a widget, and save readings as audio files.",
                { onThemes(nameDraft) }),
            TutorialFrame(
                "Ready to read?",
                "Go to Home and add your first book.",
                null
            )
        )
    }
    var stepIndex by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val engine = TextToSpeech(context.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
        }
        tts = engine
        onDispose {
            engine.stop()
            engine.shutdown()
        }
    }
    LaunchedEffect(stepIndex, ttsReady, nameDraft) {
        if (ttsReady) {
            val greeting = nameDraft.trim().ifBlank { "reader" }
            val frame = steps[stepIndex]
            val spoken = if (stepIndex == 0) {
                "Welcome to Vern. Read your books, PDFs and articles, or have Vern read them aloud."
            } else if (stepIndex == 1) {
                "What should we call you? This name will appear on your dashboard."
            } else if (stepIndex == steps.lastIndex) {
                "Ready to read, $greeting. Your setup is complete."
            } else {
                "${frame.title}. ${frame.body}"
            }
            tts?.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "vern-onboarding-$stepIndex")
        }
    }
    Dialog(
        onDismissRequest = { onDismiss(nameDraft) },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val scheme = MaterialTheme.colorScheme
        val step = steps[stepIndex]
        val last = stepIndex == steps.lastIndex
        VernDialogBars(scheme.background)
        Box(Modifier.fillMaxSize().background(scheme.background).background(VeritasPackStyle.backgroundBrush(scheme)), Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                PageHeader(menuString(R.string.ui_vern_setup)) {
                    TextButton(onClick = { onDismiss(nameDraft) }) { Text(menuString(R.string.ui_skip)) }
                }
                LinearProgressIndicator({ (stepIndex + 1f) / steps.size }, Modifier.fillMaxWidth().padding(horizontal = PageMargin).height(4.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(PageMargin), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(when (stepIndex) {
                            0 -> menuString(R.string.ui_welcome_to_vern)
                            1 -> menuString(R.string.ui_what_should_we_call_you)
                            else -> step.title
                        }, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
                        Text(when (stepIndex) {
                            0 -> menuString(R.string.vern_setup_welcome_body)
                            1 -> menuString(R.string.ui_this_is_used_to_personalize_your_home_tab_and_reading_experience)
                            else -> step.body
                        }, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                        if (step.action != null) FilledTonalButton(onClick = step.action, modifier = Modifier.padding(top = 8.dp)) { Text(menuString(R.string.ui_open)) }
                    }
                    if (stepIndex == 1) OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it.take(48) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(menuString(R.string.ui_your_preferred_name)) },
                        singleLine = true)
                    SheetGroup {
                        steps.drop(2).dropLast(1).forEachIndexed { offset, frame ->
                            ChoiceItem(frame.title, selected = offset + 2 == stepIndex) { stepIndex = offset + 2 }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    TextButton(onClick = { stepIndex-- }, enabled = stepIndex > 0) { Text(menuString(R.string.ui_back)) }
                    Button(onClick = { if (last) onDismiss(nameDraft) else stepIndex++ }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                        Text(menuString(if (last) R.string.ui_go_to_home else R.string.ui_next))
                    }
                }
            }
        }
    }
}

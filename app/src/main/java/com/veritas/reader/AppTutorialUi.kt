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

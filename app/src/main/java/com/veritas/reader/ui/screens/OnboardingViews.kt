package com.veritas.reader.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Interests
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.TutorialSpeaker
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.ui.LocalVeritasMotion
import com.veritas.reader.ui.ReadingInterestOption
import com.veritas.reader.ui.ReadingInterestOptions
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.DropdownMenuItem
import com.veritas.reader.ui.kit.FilledTonalIconButton
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.pressScale
import com.veritas.reader.ui.rememberPlaybackWavePhase
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class SetupPage(val art: Int, val title: Int, val body: Int) {
    WELCOME(R.drawable.vern_setup_read, R.string.vern_setup_welcome, R.string.vern_setup_welcome_body),
    READING(R.drawable.vern_setup_bookshelf, R.string.vern_setup_reading, R.string.vern_setup_reading_body),
    LISTENING(R.drawable.vern_setup_ready, R.string.vern_setup_listen, R.string.vern_setup_listen_body), // The headphones.
    STUDY(R.drawable.vern_setup_study, R.string.vern_setup_study, R.string.vern_setup_study_body),
    READY(R.drawable.vern_setup_listen, R.string.vern_setup_ready, R.string.vern_setup_ready_body)
}

private val SetupGutter = 24.dp
private val SetupTopBar = 56.dp
private const val SetupArtRatio = 9f / 6f
internal val OnboardingPaper = androidx.compose.ui.graphics.Color(0xFFF8F9F8)

private val setupAssistants = linkedMapOf(
    "gemini" to "Google Gemini",
    "chatgpt" to "ChatGPT",
    "claude" to "Claude",
    "copilot" to "Microsoft Copilot",
    "perplexity" to "Perplexity",
    "grok" to "Grok"
)

/**
 * First start: five pages of one plan, so the picture, title and button keep their places (owner approved, 22 December 2026):
 * the picture, a centred title and one line, the page's choice, the dots and the button. On a wide window the picture
 * stands left of the rest. The pages follow the finger, and everything on them moves with the swipe itself, so a page can
 * be turned back halfway.
 */
@Composable
fun RevampedOnboardingFlow(
    initialUserName: String,
    initialReadingInterest: String,
    initialAiAssistant: String,
    onComplete: (name: String, interest: String, aiAssistant: String, speed: Float, pitch: Float) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialRate: Float = 1f,
    initialPitch: Float = 1f
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val reduceMotion = LocalVeritasMotion.current.reduceMotion
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState { SetupPage.entries.size }

    var name by rememberSaveable {
        mutableStateOf(initialUserName.takeUnless { it.equals("Reader", true) }.orEmpty())
    }
    var interest by rememberSaveable {
        mutableStateOf(initialReadingInterest.ifBlank { "Books & Novels" })
    }
    var assistant by rememberSaveable { mutableStateOf(initialAiAssistant.ifBlank { "chooser" }) }
    var rate by rememberSaveable { mutableFloatStateOf(initialRate.coerceIn(.5f, 2f)) }
    var finishing by remember { mutableStateOf(false) }
    val step = pager.targetPage
    val last = step == SetupPage.entries.lastIndex

    DisposableEffect(context) {
        TutorialSpeaker.init(context)
        onDispose { TutorialSpeaker.shutdown() }
    }
    LaunchedEffect(step) {
        focusManager.clearFocus()
        TutorialSpeaker.stop()
    }

    // The first page rises in; with reduced motion every page fades in instead of sliding.
    val entry = remember { Animatable(0f) }
    val rise = if (reduceMotion) VeritasMotion.effectsSlow<Float>() else VeritasMotion.spatialSlow<Float>()
    LaunchedEffect(Unit) { entry.animateTo(1f, rise) }
    val turn = VeritasMotion.spatialSlow<Float>()
    fun goTo(page: Int) {
        if (finishing || page !in SetupPage.entries.indices) return
        scope.launch {
            if (reduceMotion) {
                entry.snapTo(0f)
                pager.scrollToPage(page)
                entry.animateTo(1f, rise)
            } else pager.animateScrollToPage(page, animationSpec = turn)
        }
    }

    BackHandler { goTo(step - 1) }

    OnboardingSurface(modifier) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            // Decided before the keyboard takes its room, or typing a name would switch the plan.
            val wide = maxWidth > maxHeight && maxWidth >= 600.dp
            var footHeight by remember { mutableIntStateOf(0) }
            val foot = with(LocalDensity.current) { footHeight.toDp() }
            Box(Modifier.widthIn(max = if (wide) 1040.dp else 560.dp).fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
                HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, userScrollEnabled = !finishing) { index ->
                    val page = SetupPage.entries[index]
                    val active = index == step && !finishing
                    SetupPageFrame(page, wide, foot, active, pager, { maxOf(abs(pager.away(index)), 1f - entry.value) }) {
                        when (page) {
                            SetupPage.WELCOME -> Unit
                            SetupPage.READING -> SetupReadingInterests(interest, active) { interest = it }
                            SetupPage.LISTENING -> SetupListening(rate, initialPitch, active) { rate = it }
                            SetupPage.STUDY -> SetupAssistant(assistant, active) { assistant = it }
                            SetupPage.READY -> OutlinedTextField(
                                value = name,
                                onValueChange = { name = it.take(48) },
                                enabled = active,
                                label = { Text(menuString(R.string.ui_your_name_optional)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().height(SetupTopBar).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    AnimatedVisibility(!last, enter = fadeIn(VeritasMotion.effects()), exit = fadeOut(VeritasMotion.effects())) {
                        TextButton(enabled = !finishing, onClick = { finishing = true; onDismiss() }) { Text(menuString(R.string.ui_set_up_later)) }
                    }
                }
                Column(
                    Modifier.align(Alignment.BottomEnd).fillMaxWidth(if (wide) .5f else 1f).onSizeChanged { footHeight = it.height }
                        .padding(horizontal = SetupGutter).padding(top = 12.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    SetupDots(pager)
                    val source = remember { MutableInteractionSource() }
                    val label = when {
                        finishing -> R.string.vern_setup_opening
                        step == 0 -> R.string.vern_setup_begin
                        last -> R.string.vern_setup_open
                        else -> R.string.ui_continue
                    }
                    val fade = VeritasMotion.effects<Float>()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AnimatedVisibility(step > 0,
                            enter = fadeIn(VeritasMotion.effects()) + expandHorizontally(VeritasMotion.spatial()),
                            exit = fadeOut(VeritasMotion.effects()) + shrinkHorizontally(VeritasMotion.spatial())) {
                            FilledTonalIconButton({ goTo(step - 1) }, Modifier.padding(end = 12.dp).size(52.dp), enabled = !finishing) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, menuString(R.string.ui_previous_setup_step))
                            }
                        }
                        Button(
                            onClick = {
                                if (!last) goTo(step + 1) else {
                                    finishing = true
                                    focusManager.clearFocus()
                                    onComplete(name.trim().ifBlank { "Reader" }, interest, assistant, rate, initialPitch)
                                }
                            },
                            enabled = !finishing,
                            interactionSource = source,
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp).pressScale(source)
                        ) {
                            AnimatedContent(label, transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) }, contentAlignment = Alignment.Center,
                                label = "Setup button") { Text(menuString(it)) }
                        }
                    }
                }
            }
        }
    }
}

/** How many pages [page] is from the middle of the screen: above zero once it has been passed. */
private fun PagerState.away(page: Int): Float = (currentPage - page) + currentPageOffsetFraction

/** One page: [away] is 0 while it stands still and 1 when it is gone, and everything on it moves by that. */
@Composable
private fun SetupPageFrame(page: SetupPage, wide: Boolean, foot: androidx.compose.ui.unit.Dp, active: Boolean, pager: PagerState, away: () -> Float,
    choice: @Composable () -> Unit) {
    val reduceMotion = LocalVeritasMotion.current.reduceMotion
    val towardsEnd = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    // Later parts start lower and fainter, so they come up one after another.
    fun Modifier.rises(order: Int) = graphicsLayer {
        val far = away()
        alpha = (1f - far * (1f + order * .45f)).coerceIn(0f, 1f)
        // A faded layer is cut at its edge, which held the shadows of the cards in until the page stood still.
        compositingStrategy = CompositingStrategy.ModulateAlpha
        if (!reduceMotion) translationY = far * (18 + order * 26).dp.toPx()
    }
    val art = @Composable { room: Modifier ->
        OnboardingArtwork(page.art, SetupArtRatio, room.testTag("onboarding-artwork").graphicsLayer {
            // The picture moves slower than the words, which sets it further back.
            if (!reduceMotion) translationX = towardsEnd * pager.away(page.ordinal) * size.width * .3f
            alpha = 1f - away().coerceIn(0f, 1f) * .7f
        }, shape = RectangleShape, paper = OnboardingPaper)
    }
    val words = @Composable {
        Text(menuString(page.title), Modifier.rises(0).semantics { heading() }, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(menuString(page.body), Modifier.rises(1).padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.rises(2).padding(top = 24.dp).fillMaxWidth(), contentAlignment = Alignment.Center) { choice() }
    }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().then(if (active) Modifier else Modifier.clearAndSetSemantics {})) {
        if (wide) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).fillMaxHeight().padding(vertical = 16.dp), Alignment.Center) {
                art(Modifier.width(minOf(this@BoxWithConstraints.maxWidth / 2, (this@BoxWithConstraints.maxHeight - 32.dp) * SetupArtRatio)))
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(top = SetupTopBar, bottom = foot).verticalScroll(rememberScrollState(), enabled = active)
                .padding(horizontal = SetupGutter), Arrangement.Center, Alignment.CenterHorizontally) { words() }
        } else {
            // Six kinds of reading need more of the page than the other choices.
            val artHeight = (maxHeight - SetupTopBar - foot) * if (page == SetupPage.READING) .36f else .46f
            val artWidth = minOf(maxWidth, artHeight * SetupArtRatio)
            Column(Modifier.fillMaxSize().padding(top = SetupTopBar, bottom = foot).verticalScroll(rememberScrollState(), enabled = active),
                horizontalAlignment = Alignment.CenterHorizontally) {
                art(Modifier.width(artWidth))
                Column(Modifier.padding(horizontal = SetupGutter).padding(top = 20.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) { words() }
            }
        }
    }
}

@Composable
private fun OnboardingSurface(modifier: Modifier, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = remember(context) {
        val light = com.veritas.reader.veritasColorScheme("light", context)
        light.copy(background = OnboardingPaper, surface = OnboardingPaper, onBackground = light.onSurface)
    }
    MaterialTheme(colorScheme = colors) {
        Surface(modifier.fillMaxSize().testTag("onboarding-paper"), color = OnboardingPaper, content = content)
    }
}

/** One dot a page; the one for the page in view is long, and it stretches and shrinks with the swipe. */
@Composable
private fun SetupDots(pager: PagerState) {
    val colors = MaterialTheme.colorScheme
    val count = SetupPage.entries.size
    val label = menuString(R.string.l10n_dynamic_127, localizedUiValue(pager.targetPage + 1), localizedUiValue(count))
    Row(Modifier.clearAndSetSemantics { contentDescription = label; liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp)) {
        repeat(count) { page ->
            fun near() = (1f - abs(pager.away(page))).coerceIn(0f, 1f)
            Box(
                Modifier.layout { measurable, _ ->
                    val dot = 8.dp.roundToPx()
                    val wide = dot + (20.dp.toPx() * near()).roundToInt()
                    measurable.measure(Constraints.fixed(wide, dot)).let { layout(wide, dot) { it.place(0, 0) } }
                }.graphicsLayer { alpha = .3f + .7f * near() }.clip(CircleShape).background(colors.primary)
            )
        }
    }
}

@Composable
private fun SetupReadingInterests(interest: String, active: Boolean, onInterest: (String) -> Unit) {
    val across = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ReadingInterestOptions.chunked(across).forEach { pair ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                pair.forEach { option ->
                    InterestTile(option, interest == option.label, active, Modifier.weight(1f).fillMaxHeight()) { onInterest(option.label) }
                }
            }
        }
    }
}

/** It presses in under the finger and fills with colour once chosen. */
@Composable
private fun InterestTile(option: ReadingInterestOption, selected: Boolean, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val fill by animateColorAsState(if (selected) colors.primaryContainer else colors.surfaceContainerLow, VeritasMotion.effects(), label = "Setup choice")
    val ink by animateColorAsState(if (selected) colors.onPrimaryContainer else colors.onSurface, VeritasMotion.effects(), label = "Setup choice text")
    Surface(selected, onClick, modifier.pressScale(source, .95f).semantics { role = Role.RadioButton }, enabled = active,
        shape = VeritasPackStyle.cardShape(), color = fill, contentColor = ink, interactionSource = source) {
        Column(Modifier.fillMaxSize().heightIn(min = 76.dp).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Icon(
                when (option.id) {
                    "pdf" -> Icons.Outlined.PictureAsPdf
                    "books" -> Icons.AutoMirrored.Filled.MenuBook
                    "web" -> Icons.Default.Language
                    "faith" -> Icons.Outlined.SelfImprovement
                    "mix" -> Icons.Outlined.Interests
                    else -> Icons.Outlined.School
                }, null, Modifier.size(26.dp))
            Text(menuString(option.shown), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SetupListening(rate: Float, pitch: Float, active: Boolean, onRate: (Float) -> Unit) {
    val sample = menuString(R.string.vern_setup_preview_script)
    val playing = TutorialSpeaker.previewActive && active
    val effect = VeritasMotion.effectsFast<Float>()
    var timedOut by remember { mutableStateOf(false) }
    LaunchedEffect(playing) {
        if (playing) {
            delay(20_000)
            TutorialSpeaker.stop()
            timedOut = true
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.widthIn(max = 380.dp).fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            val listen = menuString(if (playing) R.string.ui_stop_preview else R.string.ui_listen_to_a_sample)
            FilledTonalIconButton(
                onClick = {
                    timedOut = false
                    if (playing) TutorialSpeaker.stop() else TutorialSpeaker.speakWithTuning(sample, rate, pitch)
                },
                enabled = active,
                modifier = Modifier.size(56.dp).semantics { contentDescription = listen }
            ) {
                AnimatedContent(playing, transitionSpec = { fadeIn(effect).togetherWith(fadeOut(effect)) }, label = "Voice sample play control") {
                    Icon(if (it) Icons.Default.Stop else Icons.Default.PlayArrow, null)
                }
            }
            SetupPreviewWave(playing, Modifier.weight(1f))
            val speed = menuString(R.string.l10n_dynamic_128, localizedUiValue(String.format(Locale.ROOT, "%.2f", rate)))
            Text(localizedUiValue(rate) + "×", Modifier.semantics { contentDescription = speed }, style = MaterialTheme.typography.titleMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            listOf(
                R.string.vern_setup_relaxed to .9f,
                R.string.vern_setup_natural to 1f,
                R.string.vern_setup_faster to 1.25f
            ).forEach { (label, value) ->
                FilterChip(selected = abs(rate - value) < .01f, onClick = { TutorialSpeaker.stop(); onRate(value) }, enabled = active, label = { Text(menuString(label)) })
            }
        }
        if (timedOut || TutorialSpeaker.previewError != null) {
            Text(menuString(R.string.vern_setup_audio_unavailable), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SetupPreviewWave(playing: Boolean, modifier: Modifier = Modifier) {
    val motion = VeritasMotion.scheme
    val phase = rememberPlaybackWavePhase(playing && !motion.reduceMotion)
    val amplitude = animateFloatAsState(
        targetValue = if (playing && !motion.reduceMotion) 1f else 0f,
        animationSpec = motion.slowSpatial(),
        label = "Voice sample waveform amplitude"
    )
    val color by animateColorAsState(
        targetValue = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        animationSpec = motion.fastEffects(),
        label = "Voice sample waveform color"
    )
    Canvas(modifier.height(28.dp)) {
        val barCount = 27
        val stride = size.width / barCount
        for (index in 0 until barCount) {
            val envelope = sin((index + 1) * Math.PI / (barCount + 1)).toFloat()
            val pulse = (1f + sin(phase.value + index * .69f)) / 2f
            val halfHeight = size.height * (.08f + envelope * (.07f + amplitude.value * (.12f + .16f * pulse)))
            val x = (index + .5f) * stride
            drawLine(
                color = color,
                start = Offset(x, center.y - halfHeight),
                end = Offset(x, center.y + halfHeight),
                strokeWidth = minOf(2.dp.toPx(), stride / 2f),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun SetupAssistant(assistant: String, active: Boolean, onAssistant: (String) -> Unit) {
    val choose = menuString(R.string.vern_setup_choose_assistant)
    SheetGroup {
        PickItem(menuString(R.string.vern_setup_assistant), setupAssistants[assistant] ?: choose, enabled = active) { close ->
            (listOf("chooser" to choose) + setupAssistants.toList()).forEach { (id, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        close()
                        onAssistant(id)
                    },
                    trailingIcon = if (id == assistant) {
                        { Icon(Icons.Default.Check, null) }
                    } else null
                )
            }
        }
    }
}

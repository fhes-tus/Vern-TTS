package com.veritas.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import com.veritas.reader.ui.OnboardingController
import com.veritas.reader.ui.OnboardingStep
import com.veritas.reader.ui.ReaderUi
import com.veritas.reader.ui.ReaderViewModel
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.completeQuestTour
import com.veritas.reader.ui.completeRevampedOnboarding
import com.veritas.reader.ui.createWelcomeDocumentSilently
import com.veritas.reader.ui.withVisibility
import com.veritas.reader.ui.finishConfettiCelebration
import com.veritas.reader.ui.screens.ConfettiOverlay
import com.veritas.reader.ui.screens.OnboardingSpotlightOverlay
import com.veritas.reader.ui.screens.RevampedOnboardingFlow
import com.veritas.reader.ui.screens.menuString


@Composable
internal fun MainOnboardingAndTourHost(
    viewModel: ReaderViewModel,
    uiState: ReaderUi
) {
    val step = OnboardingController.activeStep
    // The setup opens into the app: it grows a little and clears away.
    AnimatedVisibility(uiState.showTutorial && !uiState.hasCompletedOnboarding && step == null, enter = EnterTransition.None,
        exit = fadeOut(VeritasMotion.effectsSlow()) + scaleOut(VeritasMotion.spatialSlow(), 1.08f)) {
        // Opened from Settings, it is drawn before Settings slides away; the other way round Home showed first, still pushed aside.
        LaunchedEffect(Unit) {
            repeat(2) { withFrameNanos { } }
            viewModel.updateState { it.withVisibility(VeritasScreen.SETTINGS_HUB, false) }
        }
        RevampedOnboardingFlow(
            initialUserName = uiState.userName,
            initialReadingInterest = uiState.readingInterest,
            initialAiAssistant = uiState.askAiSettings.assistantId,
            initialRate = uiState.voiceSettings.preferredRate,
            initialPitch = uiState.voiceSettings.preferredPitch,
            onComplete = { name, interest, aiAssistant, speed, pitch ->
                viewModel.createWelcomeDocumentSilently()
                viewModel.completeRevampedOnboarding(name, interest, aiAssistant, speed, pitch, showFirstChapterPrompt = true)
            },
            onDismiss = {
                viewModel.createWelcomeDocumentSilently()
                viewModel.completeRevampedOnboarding(
                    name = uiState.userName.ifBlank { "Reader" },
                    interest = uiState.readingInterest,
                    aiAssistant = uiState.askAiSettings.assistantId,
                    speedRate = uiState.voiceSettings.preferredRate,
                    pitchRate = uiState.voiceSettings.preferredPitch,
                    showFirstChapterPrompt = false
                )
            }
        )
    }
    if (step != null) {
        val context = LocalContext.current
        val words = menuString(step.titleRes) + ". " + menuString(step.bodyRes)
        DisposableEffect(Unit) {
            TutorialSpeaker.init(context)
            onDispose { TutorialSpeaker.shutdown() }
        }
        // Each step is read aloud.
        LaunchedEffect(words) { TutorialSpeaker.speak(words) }
        val previous = { if (step.ordinal > 0) OnboardingController.activeStep = OnboardingStep.entries[step.ordinal - 1] }
        BackHandler(onBack = previous)
        OnboardingSpotlightOverlay(
            step = step,
            onNext = {
                val next = OnboardingStep.entries.getOrNull(step.ordinal + 1)
                if (next == null) viewModel.completeQuestTour()
                OnboardingController.activeStep = next
            },
            onBack = previous,
            onDismiss = { OnboardingController.activeStep = null }
        )
    }

    if (uiState.showConfetti) {
        ConfettiOverlay(
            onFinished = {
                viewModel.finishConfettiCelebration()
            }
        )
    }
}

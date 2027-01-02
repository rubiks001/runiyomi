package eu.kanade.presentation.more.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.RocketLaunch
import soup.compose.material.motion.animation.materialSharedAxisX
import soup.compose.material.motion.animation.rememberSlideDistance
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.InfoScreen

@Composable
fun OnboardingScreen(
    onComplete: () -> Unit,
    onRestoreBackup: () -> Unit,
) {
    val slideDistance = rememberSlideDistance()

    val context = LocalContext.current
    val graph = remember { context.appGraph }
    // Someone can go through the setup again later, and has accepted the terms and chosen a layout by then
    val isFirstTime = remember { !graph.basePreferences.shownOnboardingFlow.get() }

    var currentStep by rememberSaveable { mutableIntStateOf(0) }
    val steps = remember {
        listOfNotNull(
            TermsStep().takeIf { isFirstTime },
            LayoutStep(),
            ThemeStep(),
            StorageStep(),
            PermissionStep(),
            GuidesStep(onRestoreBackup = onRestoreBackup),
        )
    }
    val isLastStep = currentStep == steps.lastIndex
    val appLayout = remember { graph.uiPreferences.appLayout }
    // The default, unless the user goes through the setup again later
    var previousLayout by rememberSaveable { mutableStateOf(appLayout.get()) }
    LaunchedEffect(Unit) {
        if (!isFirstTime) return@LaunchedEffect
        graph.today.refresh()
        val start = graph.today.startLayout()
        if (start != null && !appLayout.isSet()) {
            previousLayout = start
            appLayout.set(start)
        }
    }

    BackHandler(enabled = currentStep != 0) {
        currentStep--
    }

    InfoScreen(
        icon = MaterialSymbols.Rounded.RocketLaunch,
        headingText = stringResource(MR.strings.onboarding_heading),
        subtitleText = stringResource(MR.strings.onboarding_description),
        acceptText = stringResource(
            when {
                steps[currentStep] is TermsStep -> MR.strings.terms_start_accept
                isLastStep -> MR.strings.onboarding_action_finish
                else -> MR.strings.onboarding_action_next
            },
        ),
        canAccept = steps[currentStep].isComplete,
        onAcceptClick = {
            val step = currentStep
            steps[step].onAccept {
                when {
                    isLastStep -> onComplete()
                    // It may take a moment, and "Next" can be tapped twice
                    currentStep == step -> currentStep++
                }
            }
        },
        rejectText = stringResource(MR.strings.onboarding_action_skip).takeIf { steps[currentStep] is LayoutStep },
        onRejectClick = {
            appLayout.set(previousLayout)
            currentStep++
        },
    ) {
        Box(
            modifier = Modifier
                .padding(vertical = MaterialTheme.padding.small)
                .clip(MaterialTheme.shapes.small)
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AnimatedContent(
                targetState = currentStep,
                transitionSpec = {
                    materialSharedAxisX(
                        forward = targetState > initialState,
                        slideDistance = slideDistance,
                    )
                },
                label = "stepContent",
            ) {
                steps[it].Content()
            }
        }
    }
}

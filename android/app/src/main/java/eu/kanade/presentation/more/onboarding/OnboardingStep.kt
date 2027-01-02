package eu.kanade.presentation.more.onboarding

import androidx.compose.runtime.Composable

internal interface OnboardingStep {

    val isComplete: Boolean

    /** Goes on with [next], right away unless there is something to do first. */
    fun onAccept(next: () -> Unit) = next()

    @Composable
    fun Content()
}

package eu.kanade.presentation.more.settings.screen

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import eu.kanade.presentation.more.settings.Preference
import mihon.app.di.appGraph
import runiyomi.problem.CrashSending
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

/** What Rubiks may tell and ask, and what the app may send after a crash. */
object SettingsNewsScreen : SearchableSettings {

    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = MR.strings.pref_category_news

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val preferences = remember { context.appGraph.uiPreferences }
        val crashes = remember { context.appGraph.crashes }
        val areMessagesOn by preferences.showMessages.collectAsState()
        var isTurningOff by rememberSaveable { mutableStateOf(false) }
        if (isTurningOff) {
            AlertDialog(
                onDismissRequest = { isTurningOff = false },
                title = { Text(stringResource(MR.strings.pref_messages_off_title)) },
                text = { Text(stringResource(MR.strings.pref_messages_off_text)) },
                confirmButton = { Button(onClick = { isTurningOff = false }) { Text(stringResource(MR.strings.pref_messages_keep)) } },
                dismissButton = {
                    TextButton(
                        onClick = {
                            preferences.showMessages.set(false)
                            isTurningOff = false
                        },
                    ) { Text(stringResource(MR.strings.pref_messages_turn_off)) }
                },
            )
        }
        return listOf(
            Preference.PreferenceItem.SwitchPreference(
                preference = preferences.showMessages,
                title = stringResource(MR.strings.pref_messages),
                subtitle = stringResource(if (areMessagesOn) MR.strings.pref_messages_summary else MR.strings.pref_messages_off_summary),
                // Off only after the pop-up
                onValueChanged = { isOn ->
                    if (!isOn) isTurningOff = true
                    isOn
                },
            ),
            Preference.PreferenceItem.SwitchPreference(
                preference = preferences.askSurveys,
                title = stringResource(MR.strings.pref_ask_surveys),
                subtitle = stringResource(MR.strings.pref_ask_surveys_summary),
            ),
            Preference.PreferenceGroup(
                title = stringResource(MR.strings.pref_category_crashes),
                preferenceItems = listOf(
                    Preference.PreferenceItem.ListPreference(
                        preference = crashes.sending,
                        entries = CrashSending.entries.associateWith { stringResource(it.title) },
                        title = stringResource(MR.strings.pref_send_crashes),
                    ),
                ),
            ),
        )
    }
}

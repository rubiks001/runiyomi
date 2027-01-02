package runiyomi.translate

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.presentation.more.settings.screen.SearchableSettings
import eu.kanade.tachiyomi.extension.model.InstallStep
import eu.kanade.tachiyomi.util.system.openInBrowser
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import runiyomi.desk.Sure
import runiyomi.rubiks.TransightCredit
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

/** Everything about translating pages. Most of it only makes sense once the add-on is there. */
object SettingsTranslateScreen : SearchableSettings {

    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = MR.strings.translate_title

    @Composable
    override fun RowScope.AppBarAction() {
        BetaTag(Modifier.padding(end = 16.dp))
    }

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val addon = remember { context.appGraph.translateAddon }
        val preferences = remember { context.appGraph.translatePreferences }
        val state by addon.state.collectAsState()
        // It may have been installed or removed in the meantime
        LifecycleResumeEffect(Unit) {
            scope.launch { addon.refresh() }
            onPauseOrDispose {}
        }
        val now = state ?: return listOf(
            Preference.PreferenceItem.CustomPreference(stringResource(MR.strings.translate_title)) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { GetAddon(addon) }
            },
        )
        return listOf(
            getLanguages(preferences, now),
            getTranslator(addon, preferences, now),
            getReader(preferences),
            getDownloads(addon, now),
            Preference.PreferenceGroup(
                title = "Transight",
                preferenceItems = listOf(
                    Preference.PreferenceItem.CustomPreference("Transight") {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { TransightCredit() }
                    },
                ),
            ),
        )
    }

    @Composable
    private fun getLanguages(preferences: TranslatePreferences, state: AddonState): Preference.PreferenceGroup {
        val withAi by preferences.withAi.collectAsState()
        val chosen by preferences.target.collectAsState()
        val all = state.languages.associateWith(::translateLanguage).entries.sortedBy { it.value }.associate { it.key to it.value }
        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.translate_languages),
            preferenceItems = listOf(
                Preference.PreferenceItem.ListPreference(
                    preference = preferences.target,
                    entries = all.filterKeys { withAi || it in state.free },
                    title = stringResource(MR.strings.translate_into),
                    subtitle = if (chosen.isEmpty()) stringResource(MR.strings.translate_not_chosen) else "%s",
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = preferences.source,
                    entries = mapOf(TranslatePreferences.DETECT to stringResource(MR.strings.translate_detect)) + all,
                    title = stringResource(MR.strings.translate_from),
                ),
            ),
        )
    }

    @Composable
    private fun getTranslator(addon: TranslateAddon, preferences: TranslatePreferences, state: AddonState): Preference.PreferenceGroup {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val withAi by preferences.withAi.collectAsState()
        val maker = state.makers.first { it.id == state.maker }
        var asksKey by remember { mutableStateOf(false) }
        if (asksKey) {
            KeyDialog(state, onGet = { context.openInBrowser(it.link) }, onClose = { asksKey = false }) { whose, key ->
                scope.launch { addon.chooseAi(state.modelOf(whose), key) }
            }
        }
        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.pref_category_general),
            preferenceItems = buildList {
                add(
                    Preference.PreferenceItem.ListPreference(
                        preference = preferences.withAi,
                        entries = mapOf(false to stringResource(MR.strings.translate_by_phone), true to stringResource(MR.strings.translate_by_ai)),
                        title = stringResource(MR.strings.translate_by),
                        onValueChanged = {
                            if (it && !state.hasKey) asksKey = true
                            true
                        },
                    ),
                )
                if (!withAi) {
                    add(Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.translate_private)))
                    return@buildList
                }
                add(
                    Preference.PreferenceItem.BasicListPreference(
                        value = state.model,
                        entries = state.models.associate { it.id to state.nameOf(it) },
                        title = stringResource(MR.strings.translate_ai_model),
                        onValueChanged = { addon.chooseAi(it) },
                    ),
                )
                add(
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(MR.strings.translate_ai_key, maker.name),
                        subtitle = stringResource(if (state.hasKey) MR.strings.translate_ai_key_there else MR.strings.translate_ai_key_none),
                        onClick = { asksKey = true },
                    ),
                )
                add(Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.translate_ai_note, maker.company)))
            },
        )
    }

    @Composable
    private fun getReader(preferences: TranslatePreferences) = Preference.PreferenceGroup(
        title = stringResource(MR.strings.pref_category_reader),
        preferenceItems = listOf(
            Preference.PreferenceItem.SwitchPreference(
                preference = preferences.showButton,
                title = stringResource(MR.strings.translate_button),
            ),
            Preference.PreferenceItem.ListPreference(
                preference = preferences.ahead,
                entries = (0..5).associateWith { "$it" },
                title = stringResource(MR.strings.translate_ahead),
            ),
        ),
    )

    @Composable
    private fun getDownloads(addon: TranslateAddon, state: AddonState): Preference.PreferenceGroup {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val translator = remember { context.appGraph.pageTranslator }
        val downloading by addon.downloading.collectAsState()
        val step by addon.step.collectAsState()
        var removes by remember { mutableStateOf<String?>(null) }
        var clears by remember { mutableStateOf(0) }
        val size by produceState(0L, clears) { value = translator.size() }
        val latest by produceState<AddonRelease?>(null) { value = addon.latest() }
        val comics = stringResource(MR.strings.translate_comic_reader)
        removes?.let { what ->
            Sure(
                title = if (what == TranslateAddon.COMICS) comics else translateLanguage(what),
                text = stringResource(MR.strings.translate_remove_sure),
                action = stringResource(MR.strings.action_remove),
                cancel = stringResource(MR.strings.action_cancel),
                onClose = { removes = null },
            ) { scope.launch { addon.remove(what) } }
        }
        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.translate_on_phone),
            preferenceItems = buildList {
                if (state.couldReadComics) {
                    add(
                        Preference.PreferenceItem.TextPreference(
                            title = comics,
                            subtitle = when {
                                downloading == TranslateAddon.COMICS -> stringResource(MR.strings.translate_getting_comics)
                                state.readsComics -> stringResource(MR.strings.translate_tap_remove)
                                else -> stringResource(MR.strings.translate_comics)
                            },
                            onClick = { if (state.readsComics) removes = TranslateAddon.COMICS else addon.download(listOf(TranslateAddon.COMICS)) },
                        ),
                    )
                }
                // English is part of the add-on
                for (code in state.ready.filter { it != "en" && it != "zh-Hant" }.sortedBy(::translateLanguage)) {
                    add(Preference.PreferenceItem.TextPreference(title = translateLanguage(code), subtitle = stringResource(MR.strings.translate_tap_remove), onClick = { removes = code }))
                }
                add(
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(MR.strings.translate_clear),
                        subtitle = Formatter.formatShortFileSize(context, size),
                        onClick = { scope.launch { translator.clear(); clears++ } },
                    ),
                )
                val isNewer = (latest?.code ?: 0) > addon.installedCode
                add(
                    Preference.PreferenceItem.TextPreference(
                        title = "Transight for Runiyomi ${state.version}",
                        subtitle = when {
                            !step.isCompleted() -> stringResource(if (step == InstallStep.Installing) MR.strings.ext_installing else MR.strings.ext_downloading)
                            isNewer -> stringResource(MR.strings.translate_update, latest!!.version)
                            else -> stringResource(MR.strings.ext_uninstall)
                        },
                        onClick = { if (isNewer) addon.install() else addon.uninstall() },
                    ),
                )
            },
        )
    }

    /** @param onKey gets null for the key when the one that's there stays. */
    @Composable
    private fun KeyDialog(state: AddonState, onGet: (AiMaker) -> Unit, onClose: () -> Unit, onKey: (AiMaker, String?) -> Unit) {
        var id by remember { mutableStateOf(state.maker) }
        var key by remember(id) { mutableStateOf("") }
        val maker = state.makers.first { it.id == id }
        val hasKey = id in state.keys
        // Someone who came for the one they already use, and types nothing, can only want to take its key away
        val removes = key.isBlank() && hasKey && id == state.maker
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text(stringResource(MR.strings.translate_ai_key, maker.name)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.makers.forEach { one -> FilterChip(selected = one.id == id, onClick = { id = one.id }, label = { Text(one.name) }) }
                    }
                    Text(stringResource(MR.strings.translate_ai_note, maker.company))
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        supportingText = if (hasKey) ({ Text(stringResource(MR.strings.translate_ai_key_there)) }) else null,
                    )
                    TextButton(onClick = { onGet(maker) }) { Text(stringResource(MR.strings.translate_ai_key_get)) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = key.isNotBlank() || hasKey,
                    onClick = {
                        onKey(maker, if (key.isBlank() && !removes) null else key.trim())
                        onClose()
                    },
                ) { Text(stringResource(if (removes) MR.strings.action_remove else MR.strings.action_save)) }
            },
            dismissButton = { TextButton(onClick = onClose) { Text(stringResource(MR.strings.action_cancel)) } },
        )
    }
}

package runiyomi.translate

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.tachiyomi.extension.model.InstallStep
import eu.kanade.tachiyomi.util.system.copyToClipboard
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.ContentCopy
import mihon.icons.materialsymbols.rounded.Translate
import runiyomi.desk.Choice
import runiyomi.desk.Hint
import runiyomi.desk.Tick
import runiyomi.rubiks.TransightCredit
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/** A language in the app's own language, with its script where there are two: "Chinese (Simplified Han)". */
fun translateLanguage(code: String): String = Locale.forLanguageTag(code).getDisplayName(Locale.getDefault()).replaceFirstChar { it.titlecase(Locale.getDefault()) }

/** What to tell someone about it. */
val TranslateProblem.text: StringResource get() = when (this) {
    TranslateProblem.Missing -> MR.strings.translate_about
    is TranslateProblem.Pack -> MR.strings.translate_error_pack
    TranslateProblem.Pair -> MR.strings.translate_error_pair
    TranslateProblem.Key -> MR.strings.translate_error_key
    TranslateProblem.Credit -> MR.strings.translate_error_credit
    TranslateProblem.Busy -> MR.strings.translate_error_busy
    TranslateProblem.Offline -> MR.strings.translate_error_offline
    TranslateProblem.Space -> MR.strings.translate_error_space
    TranslateProblem.Big -> MR.strings.translate_error_big
    is TranslateProblem.Other -> MR.strings.translate_error_other
}

/** The megabytes of these downloads. English is part of the add-on. */
fun downloadSize(languages: List<String>): Int = languages.sumOf { if (it == "en") 0 else if (it == TranslateAddon.COMICS) 21L else 40L }.toInt()

/** Turns translation on and off. Holding it opens its choices. */
@Composable
fun TranslateButton(isOn: Boolean, onClick: () -> Unit, onHold: () -> Unit) {
    val state = stringResource(if (isOn) MR.strings.on else MR.strings.off)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(40.dp)
            .combinedClickable(
                interactionSource = null,
                indication = ripple(bounded = false, radius = 20.dp),
                role = Role.Switch,
                onLongClickLabel = stringResource(MR.strings.translate_title),
                onLongClick = onHold,
                onClick = onClick,
            )
            .semantics { stateDescription = state },
    ) {
        Icon(
            imageVector = MaterialSymbols.Rounded.Translate,
            contentDescription = stringResource(MR.strings.translate_action),
            tint = if (isOn) MaterialTheme.colorScheme.primary else LocalContentColor.current,
        )
    }
}

/** Says over the page that its translation is on the way, or why it isn't. */
@Composable
fun TranslateNotice(translation: ReaderTranslation, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val isOn by translation.isOn.collectAsState()
    val isWorking by translation.isWorking.collectAsState()
    val problem by translation.problem.collectAsState()
    val context = LocalContext.current
    val addon = remember { context.appGraph.translateAddon }
    val downloading by addon.downloading.collectAsState()
    val failure by addon.trouble.collectAsState()
    AnimatedVisibility(visible = isOn && (isWorking || problem != null), enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp).heightIn(min = 40.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                val trouble = problem
                val missing = (trouble as? TranslateProblem.Pack)?.languages
                if (trouble == null || (missing != null && downloading != null)) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = MaterialTheme.colorScheme.inversePrimary, strokeWidth = 2.dp)
                    if (trouble == null) {
                        Text(stringResource(MR.strings.translate_working), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
                    } else {
                        // Or a screen reader would say every percent
                        val name = downloadName(downloading)
                        Text(downloadName(addon), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp).clearAndSetSemantics { contentDescription = name })
                    }
                } else {
                    val text = when {
                        // The download stopped
                        missing != null && failure != null -> stringResource(failure!!.text)
                        missing != null -> stringResource(MR.strings.translate_error_pack, missing.joinToString(transform = ::translateLanguage))
                        trouble == TranslateProblem.Missing -> stringResource(MR.strings.translate_addon_missing)
                        else -> stringResource(trouble.text)
                    }
                    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false).padding(vertical = 8.dp))
                    TextButton(
                        onClick = {
                            when {
                                missing != null -> addon.download(missing)
                                trouble == TranslateProblem.Missing -> onOpen()
                                else -> translation.retry()
                            }
                        },
                    ) {
                        val label = when {
                            missing != null && failure == null -> stringResource(MR.strings.action_download) + " · " + Formatter.formatShortFileSize(context, downloadSize(missing) * 1_000_000L)
                            trouble == TranslateProblem.Missing -> stringResource(MR.strings.action_download)
                            else -> stringResource(MR.strings.action_retry)
                        }
                        Text(label, color = MaterialTheme.colorScheme.inversePrimary)
                    }
                }
            }
        }
    }
}

/** Gets the add-on, asks for the languages, downloads what's missing and turns it on. */
@Composable
fun TranslateSheet(translation: ReaderTranslation, onDismissRequest: () -> Unit) {
    val context = LocalContext.current
    val addon = remember { context.appGraph.translateAddon }
    val state by addon.state.collectAsState()
    var wasAsked by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { addon.forgetTrouble() }
    // It may have been installed by hand in the meantime
    LifecycleResumeEffect(Unit) {
        scope.launch {
            addon.refresh()
            wasAsked = true
        }
        onPauseOrDispose {}
    }
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(MR.strings.translate_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f, fill = false).semantics { heading() })
                BetaTag()
            }
            val now = state
            when {
                now != null -> Start(translation, addon, now, onDismissRequest)
                wasAsked -> GetAddon(addon)
            }
        }
    }
}

/** What it is, and the button that installs it. */
@Composable
fun GetAddon(addon: TranslateAddon) {
    val step by addon.step.collectAsState()
    Text(stringResource(MR.strings.translate_about))
    Hint(stringResource(MR.strings.translate_private))
    if (step == InstallStep.Error) Text(stringResource(MR.strings.translate_get_failed), color = MaterialTheme.colorScheme.error)
    if (step.isCompleted()) {
        // Nobody should be surprised by what it costs on mobile data
        val size by produceState<Long?>(null) { value = addon.latest()?.forPhone()?.size }
        Button(onClick = addon::install, modifier = Modifier.fillMaxWidth()) {
            Text(listOfNotNull(stringResource(MR.strings.translate_get), size?.let { Formatter.formatShortFileSize(LocalContext.current, it) }).joinToString(" · "))
        }
    } else {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Hint(stringResource(if (step == InstallStep.Installing) MR.strings.ext_installing else MR.strings.ext_downloading))
    }
    TransightCredit()
}

@Composable
private fun Start(translation: ReaderTranslation, addon: TranslateAddon, state: AddonState, onClose: () -> Unit) {
    val preferences = LocalContext.current.appGraph.translatePreferences
    val isOn by translation.isOn.collectAsState()
    val problem by translation.problem.collectAsState()
    val downloading by addon.downloading.collectAsState()
    val trouble by addon.trouble.collectAsState()
    val withAi = preferences.withAi.get() && state.hasKey
    var target by remember { mutableStateOf(preferences.likelyTarget(state.languages)) }
    var source by remember { mutableStateOf(preferences.source.get()) }
    val readsComics = source.isEmpty() || source == "ja" || source.startsWith("zh")
    var wantsComics by remember { mutableStateOf(true) }
    var isStarting by remember { mutableStateOf(false) }

    val found = (problem as? TranslateProblem.Pack)?.languages.orEmpty()
    val languages = if (withAi) emptyList() else (listOf(source, target) + found).filter { it.isNotEmpty() && it in state.free + "zh-Hant" }.distinct()
    val offersComics = state.couldReadComics && !state.readsComics && readsComics
    val needed = languages.filter { it !in state.ready } + listOfNotNull(TranslateAddon.COMICS.takeIf { offersComics && wantsComics })

    fun start() {
        addon.forgetTrouble()
        val isOther = target != preferences.target.get() || source != preferences.source.get()
        preferences.target.set(target)
        preferences.source.set(source)
        if (isOn && isOther) translation.restart() else if (isOn) translation.retry() else translation.turn(true)
        onClose()
    }
    // The downloads it was waiting for are here
    LaunchedEffect(isStarting, downloading, trouble, state) {
        if (isStarting && downloading == null) {
            if (trouble != null) isStarting = false else if (needed.isEmpty()) start()
        }
    }

    val isBusy = downloading != null
    Choice(stringResource(MR.strings.translate_into), names(state.languages.filter { withAi || it in state.free }), target, enabled = !isBusy) { target = it }
    Choice(stringResource(MR.strings.translate_from), listOf(TranslatePreferences.DETECT to stringResource(MR.strings.translate_detect)) + names(state.languages), source, enabled = !isBusy) { source = it }
    if (offersComics && !isBusy) Tick(stringResource(MR.strings.translate_comics), wantsComics) { wantsComics = it }
    if (withAi) {
        Hint(stringResource(MR.strings.translate_ai_note, state.makers.first { it.id == state.maker }.company))
    } else {
        Hint(stringResource(MR.strings.translate_private))
    }
    trouble?.takeIf { !isBusy }?.let { Text(stringResource(it.text), color = MaterialTheme.colorScheme.error) }
    if (isBusy) {
        DownloadBar(addon)
        Hint(downloadName(addon))
    } else {
        if (needed.isNotEmpty()) Hint(stringResource(MR.strings.translate_needs, downloadSize(needed)))
        Button(
            onClick = {
                if (needed.isEmpty()) {
                    start()
                } else {
                    isStarting = true
                    addon.download(needed)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(if (needed.isEmpty()) MR.strings.translate_action else MR.strings.translate_get_and_start)) }
        if (isOn) {
            TextButton(
                onClick = {
                    translation.turn(false)
                    onClose()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(MR.strings.translate_stop)) }
        }
        Hint(stringResource(MR.strings.translate_hold))
    }
}

/** What is being downloaded now, and how far that is if it's known. */
@Composable
fun downloadName(addon: TranslateAddon): String {
    val what by addon.downloading.collectAsState()
    val share by addon.share.collectAsState()
    return withShare(downloadName(what), share)
}

@Composable
private fun downloadName(what: String?): String = when (what) {
    null -> ""
    TranslateAddon.COMICS -> stringResource(MR.strings.translate_getting_comics)
    else -> stringResource(MR.strings.translate_getting, translateLanguage(what))
}

@Composable
private fun DownloadBar(addon: TranslateAddon) {
    val share by addon.share.collectAsState()
    val now = share ?: 0f
    if (now > 0f) LinearProgressIndicator(progress = { now }, modifier = Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
}

internal fun withShare(text: String, share: Float?, locale: Locale = Locale.getDefault()): String {
    if (share == null || share <= 0f) return text
    // Rounded down, as 100% that still goes on looks stuck
    val percent = NumberFormat.getPercentInstance(locale).apply { roundingMode = RoundingMode.DOWN }
    return "$text ${percent.format(share)}"
}

private fun names(languages: List<String>) = languages.map { it to translateLanguage(it) }.sortedBy { it.second }

/** What a page says and what that means, to read it calmly or copy it. */
@Composable
fun PageTextSheet(read: suspend () -> List<Word>, onDismissRequest: () -> Unit) {
    val context = LocalContext.current
    var attempt by remember { mutableStateOf(0) }
    val words by produceState<Result<List<Word>>?>(null, attempt) {
        value = null
        value = try {
            Result.success(read())
        } catch (e: TranslateProblem) {
            Result.failure(e)
        }
    }
    val label = stringResource(MR.strings.translate_text)
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).semantics { heading() })
                words?.getOrNull()?.takeIf { it.isNotEmpty() }?.let { all ->
                    TextButton(onClick = { context.copyToClipboard(label, all.joinToString("\n\n") { it.text }) }) { Text(stringResource(MR.strings.translate_copy_all)) }
                }
            }
            val result = words
            val problem = result?.exceptionOrNull() as? TranslateProblem
            when {
                result == null -> Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(stringResource(MR.strings.translate_working))
                }
                problem is TranslateProblem.Pack -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val addon = context.appGraph.translateAddon
                    val downloading by addon.downloading.collectAsState()
                    val state by addon.state.collectAsState()
                    LaunchedEffect(state) { if (state?.ready.orEmpty().containsAll(problem.languages)) attempt++ }
                    Text(stringResource(MR.strings.translate_error_pack, problem.languages.joinToString(transform = ::translateLanguage)))
                    Hint(if (downloading == null) stringResource(MR.strings.translate_needs, downloadSize(problem.languages)) else downloadName(addon))
                    if (downloading == null) Button(onClick = { addon.download(problem.languages) }) { Text(stringResource(MR.strings.action_download)) } else DownloadBar(addon)
                }
                problem != null -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(problem.text))
                    Button(onClick = { attempt++ }) { Text(stringResource(MR.strings.action_retry)) }
                }
                result.getOrThrow().isEmpty() -> Text(stringResource(MR.strings.translate_text_none), Modifier.padding(24.dp))
                else -> SelectionContainer {
                    LazyColumn {
                        items(result.getOrThrow()) { word ->
                            Row(Modifier.padding(start = 24.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(word.text, style = MaterialTheme.typography.bodyLarge)
                                    Hint(word.original)
                                }
                                IconButton(onClick = { context.copyToClipboard(label, "${word.original}\n${word.text}") }) {
                                    Icon(MaterialSymbols.Rounded.ContentCopy, stringResource(MR.strings.copy), Modifier.size(20.dp))
                                }
                            }
                            HorizontalDivider(Modifier.padding(horizontal = 24.dp))
                        }
                    }
                }
            }
        }
    }
}

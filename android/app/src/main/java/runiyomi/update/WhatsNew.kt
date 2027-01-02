package runiyomi.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.icerock.moko.resources.StringResource
import eu.kanade.domain.base.BasePreferences
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.util.system.openInBrowser
import kotlinx.coroutines.launch
import runiyomi.brand.CubeScene
import runiyomi.today.LookPicture
import runiyomi.today.MessageLook
import runiyomi.translate.BetaTag
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import androidx.compose.ui.window.Dialog as ComposeDialog

/** What a version brought, told once after updating to it. Someone new to the app has nothing to compare it with. */
object WhatsNew {

    /** The version the notes below are about. */
    private const val VERSION_CODE = 61

    private class Page(val title: StringResource?, val name: String = "", val text: StringResource, val scene: CubeScene, val isBeta: Boolean = false)

    /** A big one, so it's told page by page. The title of the first page is the version. */
    private val pages = listOf(
        Page(null, "Runiyomi ${BuildConfig.VERSION_NAME.substringBefore('-')}", MR.strings.whats_new_hello, CubeScene.FAST),
        Page(MR.strings.translate_title, text = MR.strings.whats_new_translate, scene = CubeScene.STRIP, isBeta = true),
        Page(MR.strings.whats_new_layouts_title, text = MR.strings.whats_new_layouts, scene = CubeScene.LAYOUT),
        Page(null, "Runiyomi Originals", MR.strings.whats_new_author, CubeScene.NEW_CHAPTER),
        Page(MR.strings.support_runiyomi, text = MR.strings.whats_new_support, scene = CubeScene.SAVED),
    )

    /** Call before the version that was used last is replaced by this one. */
    fun prepare(lastVersionCode: Int, preferences: BasePreferences) {
        if (lastVersionCode in 1..<VERSION_CODE && BuildConfig.VERSION_CODE >= VERSION_CODE) {
            preferences.showWhatsNew.set(true)
        }
    }

    @Composable
    fun Dialog(preferences: BasePreferences) {
        val isNew = preferences.showWhatsNew.collectAsState()
        if (!isNew.value) return
        val context = LocalContext.current
        val close = { preferences.showWhatsNew.set(false) }
        val state = rememberPagerState { pages.size }
        val scope = rememberCoroutineScope()
        val isLast = state.currentPage == pages.lastIndex
        // Above everything, also where the system bars are
        ComposeDialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BoxWithConstraints(Modifier.weight(0.42f)) {
                        val scene = pages[state.currentPage].scene
                        LookPicture(MessageLook.RELEASE, maxHeight, cube = maxHeight * 0.5f, scene = scene, runs = Int.MAX_VALUE)
                    }
                    HorizontalPager(state, Modifier.weight(0.58f)) { at ->
                        val page = pages[at]
                        Column(
                            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(
                                text = page.title?.let { stringResource(it) } ?: page.name,
                                style = MaterialTheme.typography.headlineLarge,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.semantics { heading() },
                            )
                            if (page.isBeta) BetaTag()
                            Text(stringResource(page.text), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 460.dp))
                            if (at == 0) Text("Rubiks", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(pages.size) {
                            val isHere = it == state.currentPage
                            Box(Modifier.size(if (isHere) 22.dp else 8.dp, 8.dp).background(if (isHere) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape))
                        }
                    }
                    Row(Modifier.widthIn(max = 520.dp).fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (isLast) {
                            TextButton(
                                onClick = {
                                    close()
                                    context.openInBrowser(WEBSITE)
                                },
                            ) { Text(stringResource(MR.strings.whats_new_everything)) }
                        } else {
                            TextButton(onClick = close) { Text(stringResource(MR.strings.onboarding_action_skip)) }
                        }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { if (isLast) close() else scope.launch { state.animateScrollToPage(state.currentPage + 1) } }) {
                            Text(stringResource(if (isLast) MR.strings.whats_new_close else MR.strings.onboarding_action_next))
                        }
                    }
                }
            }
        }
    }

    private const val WEBSITE = "https://runiyomi.rubiks.website/#new"
}

package runiyomi.rubiks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.system.openInBrowser
import kotlinx.serialization.SerializationException
import logcat.LogPriority
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Public
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeScene
import runiyomi.problem.ReportProblemScreen
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import java.io.IOException

private const val RUBIKS = "https://rubiks.website"

/** The tools and games that Rubiks made besides Runiyomi. */
class MoreFromRubiksScreen : Screen() {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        Page(MR.strings.more_from_rubiks) { page ->
            for ((title, links) in listOf(MR.strings.rubiks_tools to page.tools, MR.strings.rubiks_games to page.games)) {
                if (links.isEmpty()) continue
                Title(stringResource(title))
                links.forEach { LinkCard(it) }
            }
            OutlinedButton(onClick = { context.openInBrowser(RUBIKS) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(stringResource(MR.strings.rubiks_website))
            }
        }
    }
}

/** What donations are for, and how to give one. Paying happens on the website of the service. */
class SupportScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        Page(MR.strings.support_runiyomi) { page ->
            CubeAnimation(CubeScene.SAVED, Modifier.height(112.dp).align(Alignment.CenterHorizontally), runs = 2)
            Text(
                text = page.intro,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            Ways(page)
            page.parts.forEach {
                Title(it.title)
                Text(it.text, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (page.contact.isNotEmpty()) {
                TextButton(onClick = { navigator.push(ReportProblemScreen()) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(MR.strings.report_problem))
                }
            }
        }
    }
}

/** The buttons. What they lead to is only known by the website, which the admins can change at any time. */
@Composable
private fun ColumnScope.Ways(page: RubiksPage) {
    val context = LocalContext.current
    var donations by remember { mutableStateOf<Donations?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    var hasFailed by remember { mutableStateOf(false) }
    LaunchedEffect(tries) {
        hasFailed = false
        try {
            donations = context.appGraph.rubiksPages.donations()
        } catch (e: IOException) {
            logcat(LogPriority.INFO, e)
            hasFailed = true
        } catch (e: SerializationException) {
            logcat(LogPriority.WARN, e)
            hasFailed = true
        }
    }
    val known = donations
    when {
        known != null -> {
            val written = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
            if (known.note.isNotEmpty()) Text(known.note, style = written, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp))
            known.ways.forEach { way ->
                Button(
                    onClick = { context.openInBrowser(way.link) },
                    shape = MaterialTheme.shapes.large,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(way.text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        Text(way.name, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                }
            }
            if (known.ways.isEmpty()) Hint(page.empty)
        }
        hasFailed -> {
            Hint(page.failed)
            OutlinedButton(onClick = { tries++ }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(MR.strings.action_retry)) }
        }
        else -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(8.dp))
    }
}

@Composable
private fun Hint(text: String) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Text(text, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(16.dp))
    }
}

@Composable
private fun Page(title: StringResource, content: @Composable ColumnScope.(RubiksPage) -> Unit) {
    val navigator = LocalNavigator.currentOrThrow
    val context = LocalContext.current
    val pages = remember { context.appGraph.rubiksPages }
    val page by pages.page.collectAsState()
    LaunchedEffect(Unit) { pages.load() }
    Scaffold(
        topBar = { AppBar(title = stringResource(title), navigateUp = navigator::pop, scrollBehavior = it) },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(contentPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content(page)
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
}

/** Where the translation comes from, and the way to the whole app. */
@Composable
fun TransightCredit() {
    val context = LocalContext.current
    val pages = remember { context.appGraph.rubiksPages }
    val page by pages.page.collectAsState()
    LaunchedEffect(Unit) { pages.load() }
    val transight = page.apps.find { it.id == "transight" } ?: return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(MR.strings.translate_credit), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinkCard(transight.copy(text = transight.url.substringAfter("://")))
    }
}

@Composable
private fun LinkCard(link: RubiksLink) {
    val context = LocalContext.current
    Card(
        onClick = { context.openInBrowser(link.url) },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AsyncImage(
                model = remember(link) { context.appGraph.rubiksPages.picture(link) },
                contentDescription = null,
                modifier = Modifier.size(48.dp).clip(MaterialTheme.shapes.medium),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(link.name, style = MaterialTheme.typography.titleMedium)
                Text(link.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(MaterialSymbols.Rounded.Public, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

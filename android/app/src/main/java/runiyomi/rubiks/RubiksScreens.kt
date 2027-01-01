package runiyomi.rubiks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.system.openInBrowser
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Public
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeScene
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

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
                links.forEach { LinkCard(it, hasPicture = true) }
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
        val context = LocalContext.current
        Page(MR.strings.support_runiyomi) { page ->
            CubeAnimation(CubeScene.SAVED, Modifier.height(112.dp).align(Alignment.CenterHorizontally), runs = 2)
            Text(
                text = page.intro,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            page.ways.forEach { LinkCard(it, hasPicture = false) }
            page.parts.forEach {
                Title(it.title)
                Text(it.text, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (page.contact.isNotEmpty()) {
                TextButton(onClick = { context.openInBrowser(page.contact) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(MR.strings.report_problem))
                }
            }
        }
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

@Composable
private fun LinkCard(link: RubiksLink, hasPicture: Boolean) {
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
            if (hasPicture) {
                AsyncImage(
                    model = remember(link) { context.appGraph.rubiksPages.picture(link) },
                    contentDescription = null,
                    modifier = Modifier.size(48.dp).clip(MaterialTheme.shapes.medium),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(link.name, style = MaterialTheme.typography.titleMedium)
                Text(link.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(MaterialSymbols.Rounded.Public, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

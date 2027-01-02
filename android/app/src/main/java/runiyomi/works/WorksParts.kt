package runiyomi.works

import android.graphics.BitmapFactory
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import mihon.app.di.appGraph
import runiyomi.account.AccountRefusal
import runiyomi.desk.AuthorScreen
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import java.io.IOException

// What the screens about an author's manga are made of.

@Composable
internal fun Said.text() = stringResource(string, *values.toTypedArray())

@Composable
internal fun size(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

/**
 * One screen about what the author publishes. What isn't on this phone yet is loaded, and words about what happened come from below.
 *
 * @param bottom stays at the bottom, for what should always be in reach.
 */
@Composable
internal fun WorksPage(
    title: String,
    viewModel: WorksViewModel,
    bottom: @Composable (Works) -> Unit = {},
    whole: @Composable ((Works, Modifier) -> Unit)? = null,
    content: @Composable ColumnScope.(Works) -> Unit = {},
) {
    val navigator = LocalNavigator.currentOrThrow
    val all by viewModel.all.collectAsState()
    val state by viewModel.state.collectAsState()
    val token by viewModel.preferences.token.collectAsState()
    val notices = remember { SnackbarHostState() }
    val said = state.said?.text()
    LaunchedEffect(Unit) { if (all == null) viewModel.load() }
    LaunchedEffect(token) { if (token.isEmpty()) navigator.popUntil { it is AuthorScreen } }
    LaunchedEffect(state.said) {
        if (said == null || all == null) return@LaunchedEffect
        notices.showSnackbar(said)
        viewModel.heard()
    }
    Scaffold(
        topBar = { AppBar(title = title, navigateUp = navigator::pop, scrollBehavior = it) },
        bottomBar = { all?.let { bottom(it) } },
        snackbarHost = { SnackbarHost(notices) },
    ) { contentPadding ->
        val works = all
        when {
            works != null && whole != null -> whole(works, Modifier.fillMaxSize().padding(contentPadding))
            else -> Column(
                modifier = Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(contentPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Keeps its place, so that nothing jumps
                if (state.isBusy && works != null) LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp)) else Box(Modifier.height(4.dp))
                Column(
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when {
                        works != null -> content(works)
                        state.isBusy || said == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(32.dp))
                        else -> {
                            Text(said, color = MaterialTheme.colorScheme.error)
                            OutlinedButton(onClick = viewModel::load, modifier = Modifier.fillMaxWidth()) { Text(stringResource(MR.strings.action_retry)) }
                        }
                    }
                }
            }
        }
    }
}

/** What an admin wrote, or why something was removed. */
@Composable
internal fun AdminNote(text: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(MR.strings.author_note), style = MaterialTheme.typography.labelLarge)
            Text(text, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
        }
    }
}

private sealed interface Shown {
    data object Loading : Shown
    data object Failed : Shown
    class Picture(val image: ImageBitmap) : Shown
}

/** A picture that only some can open. [attempt] changes when it should be tried once more. */
@Composable
private fun rememberPrivatePicture(key: String, width: Int, attempt: Int, load: suspend () -> ByteArray): Shown {
    val pictures = LocalContext.current.appGraph.privatePictures
    return produceState<Shown>(Shown.Loading, key, attempt) {
        value = Shown.Loading
        value = try {
            val data = pictures.get(key, load)
            withContext(Dispatchers.Default) { decode(data, width) }?.let { Shown.Picture(it) } ?: Shown.Failed
        } catch (_: IOException) {
            Shown.Failed
        } catch (_: AccountRefusal) {
            Shown.Failed
        } catch (_: SerializationException) {
            Shown.Failed
        }
    }.value
}

private fun decode(data: ByteArray, width: Int): ImageBitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, options)
    options.inSampleSize = Integer.highestOneBit((options.outWidth / width).coerceAtLeast(1))
    options.inJustDecodeBounds = false
    return BitmapFactory.decodeByteArray(data, 0, data.size, options)?.asImageBitmap()
}

/** @param key null where there is no cover. */
@Composable
internal fun PrivateCover(key: String?, modifier: Modifier = Modifier, load: suspend () -> ByteArray) {
    val shape = modifier.aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small)
    val shown = key?.let { rememberPrivatePicture(it, width = 240, attempt = 0, load) }
    if (shown is Shown.Picture) {
        Image(shown.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = shape)
    } else {
        Box(shape.background(MaterialTheme.colorScheme.surfaceContainerHighest))
    }
}

/**
 * All pages of a chapter below each other, for its author or for an admin.
 *
 * @param isAdmin whose eyes it's seen with, as each of them has another way to the pages.
 */
class WorkPagesScreen(private val title: String, private val chapter: Int, private val pages: Int, private val isAdmin: Boolean) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val graph = LocalContext.current.appGraph
        // Each keeps its height once it's known, so that nothing jumps on the way back
        val shapes = remember { mutableStateMapOf<Int, Float>() }
        Scaffold(topBar = { AppBar(title = title, navigateUp = navigator::pop, scrollBehavior = it) }) { contentPadding ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding, horizontalAlignment = Alignment.CenterHorizontally) {
                items(pages, key = { it }) { at ->
                    var attempt by remember { mutableStateOf(0) }
                    val shown = rememberPrivatePicture("page $chapter ${at + 1}", width = 1080, attempt) {
                        if (isAdmin) graph.adminWebsite.page(chapter, at + 1) else graph.worksWebsite.page(chapter, at + 1)
                    }
                    if (shown is Shown.Picture) LaunchedEffect(shown) { shapes[at] = shown.image.width.toFloat() / shown.image.height }
                    Box(Modifier.widthIn(max = 720.dp).fillMaxWidth().aspectRatio(shapes[at] ?: (2f / 3f)), contentAlignment = Alignment.Center) {
                        when (shown) {
                            is Shown.Picture -> Image(shown.image, contentDescription = "${at + 1}", contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
                            Shown.Loading -> CircularProgressIndicator()
                            Shown.Failed -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("${at + 1}", textAlign = TextAlign.Center)
                                OutlinedButton(onClick = { attempt++ }) { Text(stringResource(MR.strings.action_retry)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

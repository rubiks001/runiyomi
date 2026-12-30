package runiyomi.saved

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderPageImageView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import logcat.LogPriority
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Crop
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Edit
import mihon.icons.materialsymbols.rounded.Share
import okio.BufferedSource
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** Shows one image at a time. Swiping goes to the next one, and a tap hides or shows the buttons. */
@Composable
fun SavedPageViewer(
    pages: List<SavedPage>,
    current: String?,
    read: suspend (SavedPage) -> BufferedSource,
    onShow: (SavedPage) -> Unit,
    onClose: () -> Unit,
    onShare: (SavedPage) -> Unit,
    onEdit: (SavedPage) -> Unit,
    onRename: (SavedPage) -> Unit,
    onDelete: (SavedPage) -> Unit,
) {
    val currentPages by rememberUpdatedState(pages)
    val pagerState = rememberPagerState(
        initialPage = pages.indexOfFirst { it.uri == current }.coerceAtLeast(0),
        pageCount = { currentPages.size },
    )
    var showButtons by rememberSaveable { mutableStateOf(true) }

    // After deleting an image this is the one that took its place
    LaunchedEffect(pagerState) {
        snapshotFlow { currentPages.getOrNull(pagerState.currentPage) }
            .filterNotNull()
            .distinctUntilChanged { old, new -> old.uri == new.uri }
            .collect { onShow(it) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        HorizontalPager(
            state = pagerState,
            key = { currentPages.getOrNull(it)?.uri ?: it },
            pageSpacing = 16.dp,
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            pages.getOrNull(index)?.let { page ->
                SavedPageImage(page = page, read = read, onClick = { showButtons = !showButtons })
            }
        }

        val page = pages.getOrNull(pagerState.currentPage)
        if (showButtons && page != null) {
            val barColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
            AppBar(
                title = page.title,
                subtitle = "${pagerState.currentPage + 1} / ${pages.size}",
                navigateUp = onClose,
                backgroundColor = barColor,
                modifier = Modifier.align(Alignment.TopCenter),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(barColor)
                    .navigationBarsPadding()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                AppBarActions(
                    listOf(
                        AppBar.Action(
                            title = stringResource(MR.strings.action_share),
                            icon = MaterialSymbols.Rounded.Share,
                            onClick = { onShare(page) },
                        ),
                        AppBar.Action(
                            title = stringResource(MR.strings.saved_pages_edit),
                            icon = MaterialSymbols.Rounded.Crop,
                            onClick = { onEdit(page) },
                        ),
                        AppBar.Action(
                            title = stringResource(MR.strings.saved_pages_rename),
                            icon = MaterialSymbols.Rounded.Edit,
                            onClick = { onRename(page) },
                        ),
                        AppBar.Action(
                            title = stringResource(MR.strings.action_delete),
                            icon = MaterialSymbols.Rounded.Delete,
                            onClick = { onDelete(page) },
                        ),
                    ),
                )
            }
        }
    }
}

private enum class Loading { RUNNING, DONE, FAILED }

/** Uses the reader's own image view, so every format it reads and its zooming work here too. */
@Composable
private fun SavedPageImage(
    page: SavedPage,
    read: suspend (SavedPage) -> BufferedSource,
    onClick: () -> Unit,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    var view by remember { mutableStateOf<ReaderPageImageView?>(null) }
    var loading by remember(page.version) { mutableStateOf(Loading.RUNNING) }

    LaunchedEffect(view, page.version) {
        val imageView = view ?: return@LaunchedEffect
        try {
            val source = read(page)
            imageView.onImageLoaded = { loading = Loading.DONE }
            imageView.onImageLoadError = { loading = Loading.FAILED }
            imageView.setImage(
                source = source,
                isAnimated = ImageUtil.isAnimatedAndSupported(source),
                config = ReaderPageImageView.Config(zoomDuration = 500),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            page.logcat(LogPriority.ERROR, e)
            loading = Loading.FAILED
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context ->
                ReaderPageImageView(context).apply { onViewClicked = { currentOnClick() } }.also { view = it }
            },
            onRelease = { it.recycle() },
            modifier = Modifier.fillMaxSize(),
        )
        when (loading) {
            Loading.RUNNING -> CircularProgressIndicator()
            Loading.FAILED -> Text(stringResource(MR.strings.saved_pages_open_failed), color = Color.White)
            Loading.DONE -> {}
        }
    }
}

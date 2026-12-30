package website.rubiks.runiyomi.app

import androidx.compose.foundation.focusable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import kotlinx.coroutines.launch
import okio.IOException
import okio.Path
import kotlin.math.abs
import website.rubiks.runiyomi.local.ChapterKind
import website.rubiks.runiyomi.local.LocalLibrary
import website.rubiks.runiyomi.local.OpenChapter

@Composable
fun ReaderScreen(state: AppState, screen: Screen.Reader, ask: (PendingDelete) -> Unit) {
    var chapter by remember { mutableStateOf<OpenChapter?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var mode by remember { mutableStateOf(state.mode(screen.manga.path)) }
    // Survives rotation. -1 until the saved position is known.
    var saved by rememberSaveable { mutableIntStateOf(-1) }
    val page = saved.coerceAtLeast(0)
    var choosing by remember { mutableStateOf(false) }
    val episode = screen.chapter.kind == ChapterKind.VIDEO
    LaunchedEffect(reload) {
        try {
            val opened = state.open(screen.chapter)
            if (saved < 0) saved = state.startPage(screen.chapter).let { if (episode) it else it.coerceIn(0, maxOf(0, opened.pages.lastIndex)) }
            chapter = opened
        } catch (e: IOException) {
            error = e.message ?: "This chapter couldn't be opened"
        }
    }
    val pages = chapter?.pages.orEmpty()
    LaunchedEffect(page, pages.size) {
        if (pages.isNotEmpty() && !episode) state.savePosition(screen.chapter, page.coerceAtMost(pages.lastIndex), pages.size)
    }
    val current = pages.getOrNull(page.coerceIn(0, maxOf(0, pages.lastIndex)))
    Column(Modifier.fillMaxSize()) {
        if (!state.fullscreen) {
            Bar(
                screen.chapter.name, back = { state.back() },
                status = if (pages.isEmpty() || episode) null else "${page.coerceAtMost(pages.lastIndex) + 1} / ${pages.size}",
                actions = buildList {
                    if (!episode) add(Action("Reading mode") { choosing = true })
                    if (state.platform.playsVideo && pages.any(LocalLibrary::isVideo)) {
                        add(Action(if (state.sound) "Turn sound off" else "Turn sound on") { state.toggleSound() })
                    }
                    if (current != null && !episode) {
                        add(Action("Save page") { state.savePage(chapter!!, current, screen) })
                        if (screen.chapter.kind == ChapterKind.FOLDER) {
                            add(Action("Delete page") { ask(PendingDelete(current.name) { state.delete(current, it) { reload++ } }) })
                        }
                    }
                },
            )
        }
        if (choosing) {
            ModeDialog(mode, close = { choosing = false }, useByDefault = { state.setDefaultMode(mode) }) {
                mode = it
                state.setMode(screen.manga.path, it)
            }
        }
        val toggle = { state.fullscreen = !state.fullscreen }
        val open = chapter
        when {
            error != null -> Text(error!!, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error)
            open == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            open.pages.isEmpty() -> Text("This chapter has no pages.", Modifier.padding(24.dp))
            episode -> Episode(state, open, page) { seconds, length ->
                saved = seconds
                state.savePosition(screen.chapter, seconds, length)
            }
            mode == ReadingMode.JOINED || mode == ReadingMode.SPACED ->
                Continuous(state, open, page, if (mode == ReadingMode.SPACED) 16 else 0, toggle) { saved = it }
            else -> key(mode) { Paged(state, open, mode, page, toggle) { saved = it } }
        }
    }
}

@Composable
private fun ModeDialog(current: ReadingMode, close: () -> Unit, useByDefault: () -> Unit, choose: (ReadingMode) -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text("How should this manga read?") },
        text = {
            Column {
                for (option in ReadingMode.entries) {
                    Row(Modifier.fillMaxWidth().clickable { close(); choose(option) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(option == current, onClick = { close(); choose(option) })
                        Text(option.label)
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { Text("Close") } },
        dismissButton = { TextButton({ close(); useByDefault() }) { Text("Use current for all manga") } },
    )
}

@Composable
private fun Paged(state: AppState, chapter: OpenChapter, mode: ReadingMode, start: Int, toggle: () -> Unit, onPage: (Int) -> Unit) {
    val pager = rememberPagerState(start.coerceIn(chapter.pages.indices)) { chapter.pages.size }
    LaunchedEffect(pager.currentPage) { onPage(pager.currentPage) }
    val nextKey = when (mode) {
        ReadingMode.LEFT_TO_RIGHT -> Key.DirectionRight
        ReadingMode.RIGHT_TO_LEFT -> Key.DirectionLeft
        ReadingMode.BOTTOM_TO_TOP -> Key.DirectionUp
        else -> Key.DirectionDown
    }
    val previousKey = when (nextKey) {
        Key.DirectionRight -> Key.DirectionLeft
        Key.DirectionLeft -> Key.DirectionRight
        Key.DirectionUp -> Key.DirectionDown
        else -> Key.DirectionUp
    }
    val turn: suspend (Int) -> Unit = { step ->
        pager.animateScrollToPage((pager.targetPage + step).coerceIn(chapter.pages.indices))
    }
    val scope = rememberCoroutineScope()
    val horizontal = mode == ReadingMode.LEFT_TO_RIGHT || mode == ReadingMode.RIGHT_TO_LEFT
    val reversed = mode == ReadingMode.RIGHT_TO_LEFT || mode == ReadingMode.BOTTOM_TO_TOP
    // Tap an edge to turn the page, or the middle to show and hide the controls.
    val zoom = remember { ZoomState() }
    LaunchedEffect(pager.currentPage) { zoom.reset() }
    val modifier = Modifier.fillMaxSize().clipToBounds().turnWithKeys(nextKey, previousKey, turn).zoomGestures(zoom) {
        // At the edge of a zoomed page the drag turns the page instead.
        val moved = zoom.pan(it)
        if (horizontal) moved.x != 0f || abs(it.y) > abs(it.x) else moved.y != 0f || abs(it.x) > abs(it.y)
    }.pointerInput(mode) {
        detectTapGestures(onDoubleTap = { zoom.toggle(it) }) { tap ->
            val place = if (horizontal) tap.x / size.width else tap.y / size.height
            when {
                place < 0.3f -> scope.launch { turn(if (reversed) 1 else -1) }
                place > 0.7f -> scope.launch { turn(if (reversed) -1 else 1) }
                else -> toggle()
            }
        }
    }
    val content: @Composable (Int) -> Unit = { index ->
        Page(state, chapter, chapter.pages[index], index == pager.currentPage, ContentScale.Fit, Modifier.fillMaxSize().then(if (index == pager.currentPage) Modifier.zoomed(zoom) else Modifier))
    }
    val keys: (Int) -> Any = { chapter.pages[it].toString() }
    if (horizontal) {
        HorizontalPager(pager, modifier, reverseLayout = reversed, beyondViewportPageCount = 1, key = keys) { content(it) }
    } else {
        VerticalPager(pager, modifier, reverseLayout = reversed, beyondViewportPageCount = 1, key = keys) { content(it) }
    }
}

@Composable
private fun Continuous(state: AppState, chapter: OpenChapter, start: Int, gap: Int, toggle: () -> Unit, onPage: (Int) -> Unit) {
    val list = rememberLazyListState(start.coerceIn(chapter.pages.indices))
    // Remembered so pages keep their height when scrolling back, instead of jumping.
    val shapes = remember { mutableStateMapOf<Path, Float>() }
    LaunchedEffect(list) {
        snapshotFlow {
            // The last page may never reach the top of the screen, so the end of the list counts as reaching it.
            val atEnd = list.layoutInfo.totalItemsCount > 0 && !list.canScrollForward
            if (atEnd) chapter.pages.lastIndex else list.firstVisibleItemIndex
        }.collect(onPage)
    }
    val zoom = remember { ZoomState() }
    LazyColumn(
        Modifier.fillMaxSize().clipToBounds().turnWithKeys(Key.DirectionDown, Key.DirectionUp) { step ->
            list.animateScrollBy(list.layoutInfo.viewportSize.height * 0.85f * step)
        }.zoomGestures(zoom) {
            // The list scrolls up and down by itself; only its two ends need extra room to look around.
            val stuck = (it.y > 0 && !list.canScrollBackward) || (it.y < 0 && !list.canScrollForward)
            zoom.pan(if (stuck) it else it.copy(y = 0f))
            false
        }.pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom.toggle(it) }) { toggle() } }.zoomed(zoom),
        list, verticalArrangement = Arrangement.spacedBy(gap.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(chapter.pages, key = { it.toString() }) { page ->
            val visible by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.any { it.key == page.toString() } } }
            Page(
                state, chapter, page, visible, ContentScale.FillWidth,
                Modifier.widthIn(max = 900.dp).fillMaxWidth().aspectRatio(shapes[page] ?: 0.7f),
            ) { shapes[page] = it }
        }
    }
}

@Composable
private fun Episode(state: AppState, chapter: OpenChapter, startAt: Int, onPosition: (Int, Int) -> Unit) {
    var failed by remember { mutableStateOf(false) }
    val start = remember { startAt }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            !state.platform.playsVideo -> Text("Videos can't be played on this device yet.")
            failed -> Text("${chapter.pages.first().name} can't be played")
            else -> state.platform.Video(
                VideoRequest(
                    chapter.files, chapter.pages.first(), state.sound, episode = true, startAtSeconds = start,
                    // The credits count as finished.
                    onPosition = { seconds, length -> onPosition(if (seconds >= length * 0.95) length else seconds, length) },
                    onError = { failed = true },
                ),
                Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun Page(
    state: AppState, chapter: OpenChapter, page: Path, showing: Boolean, scale: ContentScale, modifier: Modifier, onShape: (Float) -> Unit = {},
) {
    var failed by remember(page) { mutableStateOf(false) }
    val context = LocalPlatformContext.current
    Box(modifier, contentAlignment = Alignment.Center) {
        if (LocalLibrary.isVideo(page)) {
            if (!state.platform.playsVideo) Text("Videos can't be played on this device yet.")
            // Only what is on screen plays, so a chapter full of clips doesn't drain the battery.
            else if (showing && !failed) {
                state.platform.Video(
                    VideoRequest(chapter.files, page, state.sound, episode = false, onShape = onShape, onError = { failed = true }),
                    Modifier.fillMaxSize(),
                )
            }
        } else {
            val request = remember(chapter, page) { pageRequest(context, chapter, page) }
            AsyncImage(
                request, page.name, Modifier.fillMaxSize(), contentScale = scale,
                onSuccess = { with(it.result.image) { if (width > 0 && height > 0) onShape(width.toFloat() / height) } },
                onError = { failed = true },
            )
        }
        if (failed) Text("${page.name} can't be shown")
    }
}

fun pageRequest(context: PlatformContext, chapter: OpenChapter, page: Path): ImageRequest {
    val key = "${chapter.key}!$page"
    return ImageRequest.Builder(context).data(page).fileSystem(chapter.files).memoryCacheKey(key).diskCacheKey(key).build()
}

/** 75 seconds is "1:15", an hour is "1:00:00". */
fun clock(seconds: Int): String {
    fun two(value: Int) = value.toString().padStart(2, '0')
    val hours = seconds / 3600
    val minutes = seconds / 60 % 60
    return if (hours > 0) "$hours:${two(minutes)}:${two(seconds % 60)}" else "$minutes:${two(seconds % 60)}"
}

@Composable
private fun Modifier.turnWithKeys(next: Key, previous: Key, turn: suspend (Int) -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    return onPreviewKeyEvent { event ->
        val step = when (event.key) {
            next, Key.Spacebar, Key.PageDown -> 1
            previous, Key.PageUp -> -1
            else -> return@onPreviewKeyEvent false
        }
        if (event.type == KeyEventType.KeyDown) scope.launch { turn(step) }
        true
    }.focusRequester(focus).focusable()
}

package website.rubiks.runiyomi.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import okio.Path
import website.rubiks.runiyomi.library.LibraryItem
import website.rubiks.runiyomi.library.Position
import website.rubiks.runiyomi.library.ReadingProgress
import website.rubiks.runiyomi.local.ChapterKind
import website.rubiks.runiyomi.local.LocalManga

/** A delete waiting for the user to confirm it. */
class PendingDelete(val name: String, val trashAllowed: Boolean = true, val confirm: (permanently: Boolean) -> Unit)

@Composable
fun App(state: AppState) {
    MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        var pending by remember { mutableStateOf<PendingDelete?>(null) }
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(state) {
            // Not keyed on the message: clearing it would cancel the snackbar as soon as it appeared.
            snapshotFlow { state.message }.filterNotNull().collectLatest { text ->
                snackbar.showSnackbar(text)
                if (state.message == text) state.message = null
            }
        }
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                when (val screen = state.screen) {
                    Screen.Library -> LibraryScreen(state) { pending = it }
                    Screen.Saved -> SavedScreen(state) { pending = it }
                    Screen.Folders -> FolderScreen(state)
                    Screen.Trash -> TrashScreen(state) { pending = it }
                    is Screen.Manga -> MangaScreen(state, screen.path) { pending = it }
                    is Screen.Reader -> key(screen) { ReaderScreen(state, screen) { pending = it } }
                }
            }
        }
        pending?.let { DeleteDialog(it) { pending = null } }
    }
}

@Composable
private fun DeleteDialog(pending: PendingDelete, close: () -> Unit) {
    var permanently by remember(pending) { mutableStateOf(!pending.trashAllowed) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Delete \"${pending.name}\"?") },
        text = {
            Column {
                Text(
                    if (permanently) "This deletes the real file on your device. It can't be undone."
                    else "This removes the real file from its folder on your device. You can restore it from Runiyomi's trash until you empty it.",
                )
                if (pending.trashAllowed) {
                    Row(
                        Modifier.fillMaxWidth().clickable { permanently = !permanently }.padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(permanently, onCheckedChange = { permanently = it })
                        Text("Delete permanently")
                    }
                }
            }
        },
        confirmButton = { TextButton({ close(); pending.confirm(permanently) }) { Text(if (permanently) "Delete permanently" else "Move to trash") } },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

@Composable
private fun RenameDialog(path: Path, close: () -> Unit, rename: (String) -> Unit) {
    var name by remember(path) { mutableStateOf(path.name) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Rename") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name on your device") }) },
        confirmButton = { TextButton({ close(); rename(name) }, enabled = name.isNotBlank() && name != path.name) { Text("Rename") } },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

class Action(val label: String, val enabled: Boolean = true, val run: () -> Unit)

/** Shows [actions] as buttons, or inside a "More" menu where there isn't room for them. */
@Composable
fun Bar(title: String, back: (() -> Unit)? = null, status: String? = null, actions: List<Action> = emptyList()) {
    BoxWithConstraints {
        val roomy = maxWidth >= 720.dp || actions.size <= 1
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (back != null) TextButton(back) { Text("Back") }
            Text(title, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (status != null) Text(status)
            if (roomy) {
                for (action in actions) TextButton(action.run, enabled = action.enabled) { Text(action.label) }
            } else {
                var open by remember { mutableStateOf(false) }
                Box {
                    TextButton({ open = true }) { Text("More") }
                    DropdownMenu(open, { open = false }) {
                        for (action in actions) DropdownMenuItem({ Text(action.label) }, { open = false; action.run() }, enabled = action.enabled)
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderScreen(state: AppState) {
    val roots = state.platform.folderRoots
    var current by remember { mutableStateOf(state.folder?.takeIf { folder -> roots.any { folder.toString().startsWith("$it/") } } ?: roots.singleOrNull()) }
    var folders by remember { mutableStateOf(emptyList<Path>()) }
    LaunchedEffect(current) { folders = current?.let { state.foldersIn(it) } ?: roots }
    Column {
        Bar("Choose your manga folder", back = { state.back() })
        current?.let { path ->
            Text(path.toString(), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall)
            Row(Modifier.padding(horizontal = 12.dp)) {
                TextButton({ current = if (path in roots) null else path.parent }, enabled = path !in roots || roots.size > 1) { Text("Up one folder") }
                Spacer(Modifier.weight(1f))
                Button({ state.useFolder(path) }) { Text("Use this folder") }
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(folders, key = { it.toString() }) { folder ->
                val label = when {
                    current != null -> folder.name
                    folder == roots.first() -> "Phone storage"
                    else -> "SD card (${folder.name})"
                }
                Text(label, Modifier.fillMaxWidth().clickable { current = folder }.padding(horizontal = 20.dp, vertical = 14.dp))
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun Empty(text: String, action: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text(text)
        action()
    }
}

@Composable
private fun ItemMenu(rename: (() -> Unit)?, delete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton({ open = true }) { Text("Edit") }
        DropdownMenu(open, { open = false }) {
            if (rename != null) DropdownMenuItem({ Text("Rename") }, { open = false; rename() })
            DropdownMenuItem({ Text("Delete") }, { open = false; delete() })
        }
    }
}

@Composable
private fun LibraryScreen(state: AppState, ask: (PendingDelete) -> Unit) {
    var query by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<Path?>(null) }
    Column {
        Bar(
            "Library",
            actions = buildList {
                add(Action("Saved pages", enabled = state.fileAccess) { state.loadSaved(); state.screen = Screen.Saved })
                if (state.folder != null) {
                    add(Action("Trash") { state.loadTrash(); state.screen = Screen.Trash })
                    add(Action("Refresh", enabled = !state.busy) { state.refresh() })
                    add(Action("Change folder") { state.chooseFolder() })
                }
            },
        )
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!state.fileAccess) {
            Empty("Runiyomi needs access to your files so it can show, edit and delete the manga in the folder you choose.") {
                Button({ state.requestAccess() }) { Text("Allow file access") }
            }
            return@Column
        }
        if (state.folder == null) {
            Empty("Choose the folder where you keep your manga.") { Button({ state.chooseFolder() }) { Text("Choose folder") } }
            return@Column
        }
        if (state.problems.isNotEmpty()) {
            Text("${state.problems.size} items couldn't be read. First: ${state.problems.first()}", Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.error)
        }
        if (state.manga.isEmpty()) {
            if (!state.busy) Empty("No images or archives were found in ${state.folder}.")
            return@Column
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), label = { Text("Search") }, singleLine = true)
        // Loads only the covers on screen; the list itself is small.
        val shown = remember(state.manga, query) { state.manga.filter { it.title.contains(query.trim(), ignoreCase = true) } }
        LazyVerticalGrid(
            GridCells.Adaptive(140.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(shown, key = { it.path.toString() }) { manga ->
                MangaCard(
                    state, manga, open = { state.screen = Screen.Manga(manga.path) },
                    // Loose images in the chosen folder can be deleted one by one, but never the folder itself.
                    menu = if (manga.path == state.folder) null else {
                        {
                            ItemMenu({ renaming = manga.path }) {
                                ask(PendingDelete(manga.title) { state.delete(manga.path, it) })
                            }
                        }
                    },
                )
            }
        }
    }
    renaming?.let { path -> RenameDialog(path, { renaming = null }) { state.rename(path, it) } }
}

@Composable
private fun MangaCard(state: AppState, manga: LibraryItem, open: () -> Unit, menu: (@Composable () -> Unit)?) {
    val context = LocalPlatformContext.current
    val cover by produceState<Any?>(manga.cover, manga) {
        value = manga.cover ?: state.archiveCover(manga)?.let { pageRequest(context, it, it.pages.first()) }
    }
    Column {
        AsyncImage(
            cover, null,
            Modifier.fillMaxWidth().aspectRatio(0.7f).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = open),
            contentScale = ContentScale.Crop,
        )
        Text(manga.title, Modifier.fillMaxWidth().clickable(onClick = open).padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (manga.chapterCount == 1) "1 chapter" else "${manga.chapterCount} chapters", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            menu?.invoke()
        }
    }
}

@Composable
private fun MangaScreen(state: AppState, path: Path, ask: (PendingDelete) -> Unit) {
    var loading by remember { mutableStateOf(true) }
    var manga by remember { mutableStateOf<LocalManga?>(null) }
    LaunchedEffect(path, state.version) {
        manga = state.load(path)?.let { state.expand(it) }
        loading = false
    }
    MangaContent(state, path, manga, loading, ask)
}

@Composable
private fun MangaContent(state: AppState, path: Path, manga: LocalManga?, loading: Boolean, ask: (PendingDelete) -> Unit) {
    var renaming by remember { mutableStateOf<Path?>(null) }
    Column {
        Bar(manga?.title ?: path.name, back = { state.back() })
        if (manga == null) {
            if (!loading) Empty("This manga has no chapters left.")
            return@Column
        }
        var positions by remember { mutableStateOf(emptyMap<String, Position>()) }
        LaunchedEffect(manga) { positions = state.positions(manga) }
        val started = manga.chapters.filter { ReadingProgress.key(it.id) in positions }
            .maxByOrNull { positions.getValue(ReadingProgress.key(it.id)).updatedAt }
        // After a finished chapter, continue with the one after it.
        val next = started?.let {
            if (positions.getValue(ReadingProgress.key(it.id)).finished) manga.chapters.getOrNull(manga.chapters.indexOf(it) + 1) else it
        }
        if (next != null) {
            Button({ state.screen = Screen.Reader(manga, next) }, Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Text("Continue reading") }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(manga.chapters, key = { it.id.toString() }) { chapter ->
                Row(
                    Modifier.fillMaxWidth().clickable { state.screen = Screen.Reader(manga, chapter) }.padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(chapter.name)
                        positions[ReadingProgress.key(chapter.id)]?.let {
                            Text(
                                when {
                                    chapter.kind == ChapterKind.VIDEO -> if (it.finished) "Watched" else "${clock(it.page)} of ${clock(it.pages)}"
                                    it.finished -> "Read"
                                    else -> "Page ${it.page + 1} of ${it.pages}"
                                },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (chapter.path != manga.path && chapter.inside == null) {
                        ItemMenu({ renaming = chapter.path }) {
                            ask(PendingDelete(chapter.name) { state.delete(chapter.path, it) })
                        }
                    }
                }
                HorizontalDivider()
            }
        }
    }
    renaming?.let { target -> RenameDialog(target, { renaming = null }) { state.rename(target, it) } }
}

@Composable
private fun SavedScreen(state: AppState, ask: (PendingDelete) -> Unit) {
    Column {
        Bar("Saved pages", back = { state.back() })
        state.viewing?.let {
            AsyncImage(it.path, it.path.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            return@Column
        }
        if (state.saved.isEmpty()) {
            Empty("Pages you save while reading appear here.")
            return@Column
        }
        LazyVerticalGrid(
            GridCells.Adaptive(140.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(state.saved, key = { it.path.toString() }) { page ->
                Column {
                    AsyncImage(page.path, page.path.name, Modifier.fillMaxWidth().aspectRatio(0.7f).clickable { state.viewing = page }, contentScale = ContentScale.Crop)
                    Text(page.manga, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton({ ask(PendingDelete(page.path.name, trashAllowed = false) { state.deleteSaved(page) }) }) { Text("Delete") }
                }
            }
        }
    }
}

@Composable
private fun TrashScreen(state: AppState, ask: (PendingDelete) -> Unit) {
    Column {
        Bar(
            "Trash", back = { state.back() },
            actions = listOf(
                Action("Empty trash", enabled = state.trash.isNotEmpty() && !state.busy) {
                    ask(PendingDelete("everything in the trash", trashAllowed = false) { state.emptyTrash() })
                },
            ),
        )
        if (state.trash.isEmpty()) {
            Empty("The trash is empty.")
            return@Column
        }
        LazyColumn {
            items(state.trash, key = { it.id }) { entry ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(state.folder?.let { entry.originalPath.relativeTo(it).toString() } ?: entry.originalPath.name, Modifier.weight(1f))
                    TextButton({ state.restore(entry) }, enabled = !state.busy) { Text("Restore") }
                }
            }
        }
    }
}

package website.rubiks.runiyomi.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import website.rubiks.runiyomi.library.Position
import website.rubiks.runiyomi.library.ReadingProgress
import website.rubiks.runiyomi.local.*

/** A video to show. Clips between pages loop without controls; episodes have controls and a saved position. */
class VideoRequest(
    val files: FileSystem,
    val path: Path,
    val sound: Boolean,
    val episode: Boolean,
    val startAtSeconds: Int = 0,
    val onShape: (Float) -> Unit = {},
    val onPosition: (seconds: Int, length: Int) -> Unit = { _, _ -> },
    val onError: () -> Unit = {},
)

/** What each platform provides to the shared screens. */
interface Platform {
    val files: FileSystem
    val savedFolder: Path
    val background: CoroutineDispatcher
    val progress: ReadingProgress
    fun now(): Long
    /** Where the in-app folder browser starts, or empty if [pickFolder] opens the system's own picker. */
    val folderRoots: List<Path> get() = emptyList()
    fun pickFolder(): Path? = null
    fun hasFileAccess(): Boolean = true
    fun setting(key: String): String?
    fun saveSetting(key: String, value: String)

    val playsVideo: Boolean get() = false

    @Composable
    fun Video(video: VideoRequest, modifier: Modifier) {}
}

enum class ReadingMode(val label: String) {
    LEFT_TO_RIGHT("Left to right"),
    RIGHT_TO_LEFT("Right to left"),
    TOP_TO_BOTTOM("Top to bottom"),
    BOTTOM_TO_TOP("Bottom to top"),
    JOINED("Continuous, pages joined"),
    SPACED("Continuous, with gaps"),
}

sealed interface Screen {
    data object Library : Screen
    data object Saved : Screen
    data object Trash : Screen
    data object Folders : Screen
    data class Manga(val path: Path) : Screen
    data class Reader(val manga: LocalManga, val chapter: LocalChapter) : Screen
}

class AppState(val platform: Platform, private val scope: CoroutineScope) {
    var screen by mutableStateOf<Screen>(Screen.Library)
    var folder by mutableStateOf<Path?>(null); private set
    var manga by mutableStateOf<List<LocalManga>>(emptyList()); private set
    var problems by mutableStateOf<List<String>>(emptyList()); private set
    var saved by mutableStateOf<List<SavedPage>>(emptyList()); private set
    var trash by mutableStateOf<List<TrashEntry>>(emptyList()); private set
    var busy by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var fileAccess by mutableStateOf(platform.hasFileAccess()); private set
    /** True while the reader hides its controls. */
    var fullscreen by mutableStateOf(false)
    var viewing by mutableStateOf<SavedPage?>(null)

    /** Videos start silent until the user turns sound on. */
    var sound by mutableStateOf(platform.setting("sound") == "on"); private set

    fun toggleSound() {
        sound = !sound
        platform.saveSetting("sound", if (sound) "on" else "off")
    }

    /** Set by platforms where the user has to grant access to files. */
    var requestAccess: () -> Unit = {}

    private var library: LocalLibrary? = null
    private val savedPages = SavedPages(platform.files, platform.savedFolder)

    init {
        openSavedFolder()
    }

    private fun openSavedFolder() {
        if (fileAccess) platform.setting("folder")?.let { openFolder(it.toPath()) }
    }

    /** Called when the app comes back to the front, because access can be changed in system settings. */
    fun checkAccess() {
        val before = fileAccess
        fileAccess = platform.hasFileAccess()
        if (fileAccess && !before) openSavedFolder()
    }

    fun chooseFolder() {
        if (!fileAccess) return requestAccess()
        if (platform.folderRoots.isNotEmpty()) screen = Screen.Folders else platform.pickFolder()?.let(::useFolder)
    }

    fun useFolder(path: Path) {
        platform.saveSetting("folder", path.toString())
        screen = Screen.Library
        openFolder(path)
    }

    suspend fun foldersIn(path: Path): List<Path> = withContext(platform.background) {
        platform.files.listOrNull(path).orEmpty()
            .filter { !it.name.startsWith(".") && platform.files.metadataOrNull(it)?.isDirectory == true }
            .sortedWith(compareBy(NaturalOrder) { it.name })
    }

    val canGoBack get() = screen != Screen.Library

    fun back() {
        val current = screen
        when {
            viewing != null -> viewing = null
            current is Screen.Reader -> { fullscreen = false; screen = Screen.Manga(current.manga.path) }
            else -> screen = Screen.Library
        }
    }

    private fun openFolder(path: Path) {
        folder = path
        library = LocalLibrary(platform.files, path, platform::now)
        refresh()
    }

    fun refresh() = work { }

    fun rename(path: Path, name: String) = work("Renamed") { platform.progress.move(path, it.rename(path, name)) }

    fun delete(path: Path, permanently: Boolean, then: () -> Unit = {}) =
        work(if (permanently) "Deleted" else "Moved to trash", then) {
            if (permanently) it.deletePermanently(path) else it.moveToTrash(path)
        }

    fun restore(entry: TrashEntry) = work("Restored") { it.restore(entry) }

    fun emptyTrash() = work("Trash emptied") { it.emptyTrash() }

    suspend fun open(chapter: LocalChapter): OpenChapter =
        withContext(platform.background) { library!!.open(chapter) }

    /** Returns [manga] unchanged if its archive can't be read; opening the chapter then shows why. */
    suspend fun expand(manga: LocalManga): LocalManga = withContext(platform.background) {
        try {
            library!!.expand(manga)
        } catch (_: IOException) {
            manga
        }
    }

    /** The first page of an archive, for its cover. */
    suspend fun archiveCover(manga: LocalManga): OpenChapter? {
        val chapter = manga.chapters.firstOrNull()?.takeIf { it.kind == ChapterKind.ARCHIVE } ?: return null
        return try {
            open(chapter).takeIf { it.pages.isNotEmpty() }
        } catch (_: IOException) {
            null
        }
    }

    fun savePage(open: OpenChapter, page: Path, screen: Screen.Reader) = run("Page saved") {
        savedPages.save(open.files, page, screen.manga.title, screen.chapter.name)
    }

    fun loadSaved() = run(null) {}

    fun deleteSaved(page: SavedPage) = run("Deleted") { savedPages.delete(page.path) }

    /** One at a time, so an older page can't be saved over a newer one. */
    private val saving = platform.background.limitedParallelism(1)

    fun savePosition(chapter: LocalChapter, page: Int, pages: Int) {
        scope.launch(saving) { platform.progress.save(chapter.id, page, pages, platform.now()) }
    }

    /** Where to start reading: the last page seen, or the beginning if the chapter was finished. */
    suspend fun startPage(chapter: LocalChapter): Int = withContext(saving) {
        platform.progress.of(chapter.id)?.takeUnless { it.finished }?.page ?: 0
    }

    suspend fun positions(manga: LocalManga): Map<String, Position> =
        withContext(saving) { platform.progress.inManga(manga.path) }

    fun mode(manga: LocalManga): ReadingMode =
        (platform.setting("mode:${manga.path}") ?: platform.setting("mode"))
            ?.let { name -> ReadingMode.entries.find { it.name == name } } ?: ReadingMode.RIGHT_TO_LEFT

    fun setMode(manga: LocalManga, mode: ReadingMode) = platform.saveSetting("mode:${manga.path}", mode.name)

    fun setDefaultMode(mode: ReadingMode) = platform.saveSetting("mode", mode.name)

    /** Changes the library off the main thread, then reads it again so the screen matches the disk. */
    private fun work(done: String? = null, then: () -> Unit = {}, change: (LocalLibrary) -> Unit) {
        val library = library ?: return
        scope.launch {
            busy = true
            var latest: Snapshot? = null
            val error = attempt { change(library) }
            val scanError = attempt {
                val scan = library.scan()
                val entries = library.trashEntries()
                latest = Snapshot(scan, entries)
            }
            latest?.let { manga = it.scan.manga; problems = it.scan.problems; trash = it.trash }
            (error ?: scanError ?: done)?.let { message = it }
            if (error == null) then()
            busy = false
        }
    }

    private class Snapshot(val scan: ScanResult, val trash: List<TrashEntry>)

    /** Returns a message to show if [action] failed. */
    private suspend fun attempt(action: () -> Unit): String? = try {
        withContext(platform.background) { action() }
        null
    } catch (e: IOException) {
        e.message ?: "The file couldn't be changed"
    } catch (e: IllegalArgumentException) {
        e.message ?: "That isn't allowed"
    }

    private fun run(done: String?, action: () -> Unit) {
        scope.launch {
            val error = attempt(action)
            saved = withContext(platform.background) { savedPages.all() }
            (error ?: done)?.let { message = it }
        }
    }
}

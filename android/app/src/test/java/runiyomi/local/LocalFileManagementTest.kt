package runiyomi.local

import android.content.Context
import android.net.Uri
import android.text.TextUtils
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.storage.openEmptiedOutputStream
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.filter.ContentFilter
import tachiyomi.source.local.filter.CoverFilter
import tachiyomi.source.local.filter.FolderFilter
import tachiyomi.source.local.filter.OrderBy
import tachiyomi.source.local.filter.RememberOrder
import tachiyomi.source.local.image.LocalCoverManager
import tachiyomi.source.local.io.LocalMangaUrl
import tachiyomi.source.local.io.LocalSourceFileSystem
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

/** Runs the local source against real files, as mistakes here would delete the user's manga. */
class LocalFileManagementTest {

    @TempDir
    lateinit var root: File

    @TempDir
    lateinit var appFiles: File

    private lateinit var main: File
    private lateinit var added: File
    private lateinit var phone: File
    private lateinit var fileSystem: LocalSourceFileSystem
    private lateinit var source: LocalSource
    private var savedOrder = ""
    private var savedFilters = ""
    private var hidden = emptySet<String>()
    private var showsPhoneVideos = false
    private var foundOnPhone = emptySet<String>()

    // The first bytes of a PNG are enough to be recognized as an image
    private val png = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13)

    private fun File.page(path: String) = resolve(path).apply {
        parentFile!!.mkdirs()
        writeBytes(png)
    }

    private fun files() = root.walk().filter { it.isFile }.map { it.relativeTo(root).path }.toSet()

    @BeforeEach
    fun setup() {
        main = root.resolve("main").apply { mkdirs() }
        added = root.resolve("added").apply { mkdirs() }
        phone = root.resolve("phone").apply { mkdirs() }
        main.page("Naruto/Chapter 1/1.png")
        main.page("Naruto/Chapter 2/1.png")
        main.page("Bleach/Chapter 1/1.png")
        added.page("Naruto/Chapter 1/1.png")
        added.page("Pages/1.png")
        added.page("Pages/2.png")
        added.page("Pages/cover.png")
        added.page("Pages/Extra/1.png")

        val context = mockk<Context>(relaxed = true)
        every { context.filesDir } returns appFiles
        every { context.noBackupFilesDir } returns appFiles.resolve("no-backup").apply { mkdirs() }
        mockkStatic(Uri::class)
        every { Uri.decode(any()) } answers { firstArg() }
        every { Uri.fromFile(any()) } answers {
            val path = firstArg<File>().path
            mockk { every { scheme } returns "file"; every { this@mockk.toString() } returns path }
        }
        mockkStatic(TextUtils::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
        mockkStatic(UniFile::class)
        val uris = mapOf("uri:added" to mockk<Uri>(), "uri:gone" to mockk<Uri>())
        every { Uri.parse(any()) } answers { uris.getValue(firstArg()) }
        every { UniFile.fromUri(any(), uris.getValue("uri:added")) } returns UniFile.fromFile(added)
        every { UniFile.fromUri(any(), uris.getValue("uri:gone")) } returns null

        val storageManager = mockk<StorageManager> {
            every { getLocalSourceDirectory() } returns UniFile.fromFile(main)
        }
        val folders = mockk<Preference<Set<String>>> { every { get() } returns setOf("uri:added", "uri:gone") }
        val order = mockk<Preference<String>> {
            every { get() } answers { savedOrder }
            every { set(any()) } answers { savedOrder = firstArg() }
        }
        val preferences = mockk<StoragePreferences> {
            every { localFolders } returns folders
            every { localOrder } returns order
            every { localFilters } returns mockk {
                every { get() } answers { savedFilters }
                every { set(any()) } answers { savedFilters = firstArg() }
            }
            every { hiddenLocalManga } returns mockk { every { get() } answers { hidden } }
            every { showPhoneVideos } returns mockk { every { get() } answers { showsPhoneVideos } }
            every { phoneVideoFolders } returns mockk {
                every { get() } answers { foundOnPhone }
                every { set(any()) } answers { foundOnPhone = firstArg() }
            }
        }
        fileSystem = LocalSourceFileSystem(
            context,
            storageManager,
            preferences,
            mockk { every { findFolders() } answers { setOf(phone.path, added.path) } },
        )
        source = LocalSource(context, fileSystem, LocalCoverManager(context, fileSystem), preferences)
    }

    @AfterEach
    fun tearDown() = unmockkAll()

    private val addedId = LocalMangaUrl.folderId("uri:added")
    private fun addedUrl(name: String) = LocalMangaUrl.create(addedId, name)

    @Test
    fun `lists manga of every folder that can be reached`() {
        fileSystem.getMangaFolders().map { it.url } shouldContainExactlyInAnyOrder
            listOf("Naruto", "Bleach", addedUrl("Naruto"), addedUrl("Pages"))
    }

    @Test
    fun `shows a page of manga at a time, in order and without repeats`() = runBlocking<Unit> {
        repeat(130) { main.resolve("Manga ${it.toString().padStart(3, '0')}").mkdirs() }
        val pages = (1..3).map { source.getPopularManga(it) }
        pages.map { it.hasNextPage } shouldBe listOf(true, true, false)
        val titles = pages.flatMap { page -> page.mangas.map { it.title } }
        titles.size shouldBe 134
        titles shouldBe titles.sortedWith(String.CASE_INSENSITIVE_ORDER)
        pages.flatMap { page -> page.mangas.map { it.url } }.toSet().size shouldBe 134
    }

    private inline fun <reified T : Filter<*>> search(crossinline change: T.() -> Unit) = runBlocking {
        source.resetFilters()
        val filters = source.getFilterList()
        filters.filterIsInstance<T>().single().change()
        source.getSearchManga(1, "", filters).mangas.map { it.url }
    }

    @Test
    fun `sorts by size, counting the chapters`() = runBlocking<Unit> {
        main.page("Bleach/Chapter 1/2.png").writeBytes(ByteArray(5000))
        main.page("Akira.d/Volume 1.cbz").writeBytes(ByteArray(900))
        search<OrderBy> { state = Filter.Sort.Selection(OrderBy.SIZE, false) }.take(2) shouldBe listOf("Bleach", "Akira.d")
        search<OrderBy> { state = Filter.Sort.Selection(OrderBy.SIZE, true) }.takeLast(2) shouldBe
            listOf("Akira.d", "Bleach")
    }

    @Test
    fun `filters by contents, cover and folder`() = runBlocking<Unit> {
        main.page("Akira/Volume 1.cbz")
        main.page("Show/Season 1/Episode 1.mp4")
        search<ContentFilter> { state = ContentFilter.Content.ARCHIVES.ordinal } shouldBe listOf("Akira")
        search<ContentFilter> { state = ContentFilter.Content.VIDEOS.ordinal } shouldBe listOf("Show")
        search<ContentFilter> { state = ContentFilter.Content.LOOSE_PAGES.ordinal } shouldBe listOf(addedUrl("Pages"))
        search<CoverFilter> { state = CoverFilter.Cover.WITHOUT.ordinal } shouldBe
            listOf("Akira", "Bleach", "Naruto", addedUrl("Naruto"), "Show")
        search<FolderFilter> { state = 1 } shouldBe listOf("Akira", "Bleach", "Naruto", "Show")
        search<FolderFilter> { state = values.indices.last { values[it] == "uri:added".substringAfter(':') } } shouldBe
            listOf(addedUrl("Naruto"), addedUrl("Pages"))
    }

    @Test
    fun `the order is only kept when asked`() = runBlocking<Unit> {
        val descending = Filter.Sort.Selection(OrderBy.TITLE, false)
        search<OrderBy> { state = descending }.first() shouldBe addedUrl("Pages")
        source.getPopularManga(1).mangas.first().title shouldBe "Bleach"

        val filters = source.getFilterList()
        filters.filterIsInstance<OrderBy>().single().state = descending
        filters.filterIsInstance<RememberOrder>().single().state = true
        source.getSearchManga(1, "", filters)
        source.getPopularManga(1).mangas.first().title shouldBe "Pages"
        source.getFilterList().filterIsInstance<OrderBy>().single().state shouldBe descending

        search<RememberOrder> { state = false }
        source.getPopularManga(1).mangas.first().title shouldBe "Bleach"
    }

    @Test
    fun `the first page finds manga added since then`() = runBlocking<Unit> {
        source.getPopularManga(1).mangas.size shouldBe 4
        main.page("Akira/Chapter 1/1.png")
        source.getPopularManga(1).mangas.first().title shouldBe "Akira"
    }

    @Test
    fun `deleting a manga leaves the one with the same name in another folder`() = runBlocking<Unit> {
        val before = files()
        source.deleteManga(addedUrl("Naruto")) shouldBe true
        files() shouldBe before - "added/Naruto/Chapter 1/1.png"
        main.resolve("Naruto").exists() shouldBe true
    }

    @Test
    fun `deleting a chapter leaves the others`() = runBlocking<Unit> {
        val before = files()
        source.deleteChapter("Naruto/Chapter 1") shouldBe true
        files() shouldBe before - "main/Naruto/Chapter 1/1.png"
    }

    @Test
    fun `deleting loose pages leaves the cover and the chapters`() = runBlocking<Unit> {
        val before = files()
        source.deleteChapter("${addedUrl("Pages")}/${LocalMangaUrl.LOOSE_PAGES}") shouldBe true
        files() shouldBe before - setOf("added/Pages/1.png", "added/Pages/2.png")
    }

    @Test
    fun `nothing is deleted for urls that don't name a manga or chapter`() = runBlocking<Unit> {
        val before = files()
        listOf("", ".", "..", "/", "../added", "folder-$addedId:", "folder-$addedId:..", "folder-000000000000:Naruto")
            .forEach { source.deleteManga(it) shouldBe false }
        listOf("Naruto", "Naruto/", "Naruto/..", "Naruto/.", "Naruto/../Bleach", "/", "Gone/Chapter 1")
            .forEach { source.deleteChapter(it) shouldBe false }
        files() shouldBe before
        main.exists() shouldBe true
    }

    @Test
    fun `renaming keeps the file's contents and never replaces another chapter`() = runBlocking<Unit> {
        source.renameChapter("Naruto/Chapter 1", "Chapter 2") shouldBe null
        source.renameChapter("Naruto/Chapter 1", "The start") shouldBe "Naruto/The start"
        files().filter { it.startsWith("main/Naruto") } shouldContainExactlyInAnyOrder
            listOf("main/Naruto/The start/1.png", "main/Naruto/Chapter 2/1.png")

        main.page("Bleach/Volume 1.cbz")
        source.renameChapter("Bleach/Volume 1.cbz", "First") shouldBe "Bleach/First.cbz"
        main.resolve("Bleach/First.cbz").readBytes() shouldBe png
    }

    @Test
    fun `a manga whose folder is out of reach fails instead of losing its chapters`() {
        val manga = SManga.create().apply {
            url = "folder-000000000000:Naruto"
            title = "Naruto"
        }
        shouldThrow<Exception> {
            runBlocking { source.getMangaUpdate(manga, emptyList<SChapter>(), fetchDetails = false, fetchChapters = true) }
        }
    }

    private fun chapters(url: String) = runBlocking {
        val manga = SManga.create().apply {
            this.url = url
            title = url
            thumbnail_url = "none needed"
        }
        source.getMangaUpdate(manga, emptyList<SChapter>(), fetchDetails = false, fetchChapters = true).chapters
    }

    private fun listChapters(address: String) = runBlocking {
        // Without an address for the cover, like a manga that comes from a backup
        val manga = SManga.create().apply {
            url = address
            title = LocalMangaUrl.parse(address)!!.second
        }
        source.getMangaUpdate(manga, emptyList<SChapter>(), fetchDetails = false, fetchChapters = true).manga
    }

    @Test
    fun `the user's own cover is never replaced`() {
        val cover = added.resolve("Pages/cover.png").apply { writeBytes(png + 7) }
        main.page("Bleach/Cover.jpg").writeText("mine")
        listChapters(addedUrl("Pages")).thumbnail_url shouldBe cover.path
        listChapters("Bleach").thumbnail_url shouldBe main.resolve("Bleach/Cover.jpg").path
        cover.readBytes() shouldBe png + 7
        main.resolve("Bleach/Cover.jpg").readText() shouldBe "mine"
        added.resolve("Pages/cover.jpg").exists() shouldBe false
    }

    @Test
    fun `a manga without a cover gets the first page`() {
        main.resolve("Naruto/.nomedia").createNewFile()
        listChapters("Naruto").thumbnail_url shouldBe main.resolve("Naruto/cover.jpg").path
        main.resolve("Naruto/cover.jpg").readBytes() shouldBe png
    }

    @Test
    fun `nothing of a longer old file stays behind`() {
        val file = root.resolve("cover.jpg").apply { writeText("a long old cover") }
        // Like Android's folders, which don't empty a file that is opened for writing
        val opened = mockk<UniFile> {
            every { openOutputStream() } answers { FileOutputStream(RandomAccessFile(file, "rw").fd) }
        }
        opened.openEmptiedOutputStream().use { it.write("new".toByteArray()) }
        file.readText() shouldBe "new"
    }

    @Test
    fun `videos on their own are episodes`() = runBlocking<Unit> {
        main.page("Show/Episode 1.mp4")
        main.page("Show/Episode 2.MKV")
        main.page("Show/cover.png")
        chapters("Show").map { it.name } shouldBe listOf("Episode 2", "Episode 1")

        val before = files()
        source.deleteChapter("Show/Episode 1.mp4") shouldBe true
        files() shouldBe before - "main/Show/Episode 1.mp4"
    }

    @Test
    fun `videos between images are pages, and deleted with them`() = runBlocking<Unit> {
        main.page("Mixed/1.png")
        main.page("Mixed/2.webm")
        main.page("Mixed/cover.png")
        main.page("Mixed/.notes.png").writeText("mine")
        chapters("Mixed").map { it.url } shouldBe listOf("Mixed/${LocalMangaUrl.LOOSE_PAGES}")

        val before = files()
        source.deleteChapter("Mixed/${LocalMangaUrl.LOOSE_PAGES}") shouldBe true
        files() shouldBe before - setOf("main/Mixed/1.png", "main/Mixed/2.webm")
    }

    @Test
    fun `videos directly in an added folder show under its name`() = runBlocking<Unit> {
        added.page("Episode 1.mp4")
        added.page("Episode 2.mkv")
        added.page("Volume 1.cbz")
        // Things a Downloads folder is full of
        added.page("Photo.png")
        added.page("Invoice.zip")
        added.page("Contract.pdf")
        val loose = fileSystem.getMangaFolders().single { it.isLooseFiles }
        loose.title shouldBe "added"
        loose.url shouldBe addedUrl("*")
        chapters(loose.url).map { it.name } shouldBe listOf("Volume 1", "Episode 2", "Episode 1")
        source.getPopularManga(1).mangas.map { it.title } shouldBe
            listOf("added", "Bleach", "Naruto", "Naruto", "Pages")
    }

    @Test
    fun `an added folder itself is never deleted, nor what else is in it`() = runBlocking<Unit> {
        added.page("Episode 1.mp4")
        added.page("Photo.png")
        val before = files()
        source.deleteManga(addedUrl("*")) shouldBe false
        source.deleteChapter("${addedUrl("*")}/*")
        files() shouldBe before
        source.deleteChapter("${addedUrl("*")}/Episode 1.mp4") shouldBe true
        files() shouldBe before - "added/Episode 1.mp4"
    }

    @Test
    fun `nothing is written in an added folder`() = runBlocking<Unit> {
        added.page("Volume 1.cbz")
        added.page("Photo.png")
        val before = files()
        val cover = listChapters(addedUrl("Naruto")).thumbnail_url!!
        File(cover).readBytes() shouldBe png
        cover.startsWith(appFiles.path) shouldBe true
        listOf("Naruto", "*", "Pages").forEach { name ->
            val manga = SManga.create().apply {
                url = addedUrl(name)
                title = name
            }
            source.getMangaUpdate(manga, emptyList<SChapter>(), fetchDetails = true, fetchChapters = true)
        }
        files() shouldBe before
        // Also found again without reading the chapters
        source.getPopularManga(1).mangas.single { it.url == addedUrl("Naruto") }.thumbnail_url shouldBe cover
    }

    @Test
    fun `hidden folders are left out, and can be found to bring them back`() = runBlocking<Unit> {
        hidden = setOf("Bleach", addedUrl("Naruto"))
        fileSystem.getMangaFolders().map { it.url } shouldContainExactlyInAnyOrder listOf("Naruto", addedUrl("Pages"))
        fileSystem.getMangaFolders(withHidden = true).size shouldBe 4
        source.getPopularManga(1).mangas.size shouldBe 2
    }

    @Test
    fun `folders with videos on the phone show once, and only if asked`() = runBlocking<Unit> {
        phone.page("Clip 1.mp4")
        phone.page("Photo.png")
        added.page("Episode 1.mp4")
        fileSystem.getMangaFolders().none { it.title == "phone" } shouldBe true

        showsPhoneVideos = true
        // The added folder has videos on the phone too, but is there already
        fileSystem.getMangaFolders().filter { it.isLooseFiles }.map { it.title } shouldContainExactlyInAnyOrder
            listOf("added", "phone")
        // Nor is it offered twice to filter by
        fileSystem.getFolderNames("main").map { it.second } shouldBe listOf("main", "added", "gone", "phone")
        search<FolderFilter> { state = values.indexOf("added") }.contains(addedUrl("*")) shouldBe true
        val url = fileSystem.getMangaFolders().single { it.title == "phone" }.url
        fileSystem.isPhoneFolder(LocalMangaUrl.parse(url)!!.first) shouldBe true
        fileSystem.isPhoneFolder(addedId) shouldBe false
        chapters(url).map { it.name } shouldBe listOf("Clip 1")
        source.hasEpisodes(url) shouldBe true
        fileSystem.getRoots().size shouldBe 2

        showsPhoneVideos = false
        fileSystem.getMangaDirectory(url) shouldBe null
    }

    @Test
    fun `filters stay until they are reset`() = runBlocking<Unit> {
        main.page("Akira/Volume 1.cbz")
        source.hasSavedFilters() shouldBe false
        search<ContentFilter> { state = ContentFilter.Content.ARCHIVES.ordinal } shouldBe listOf("Akira")
        source.hasSavedFilters() shouldBe true
        source.getSearchManga(1, "", source.getFilterList()).mangas.map { it.url } shouldBe listOf("Akira")

        source.resetFilters()
        source.hasSavedFilters() shouldBe false

        search<FolderFilter> { state = 1 }.size shouldBe 3
        source.getFilterList().filterIsInstance<FolderFilter>().single().selectedId shouldBe ""
        // A folder that was removed since then doesn't hide everything
        savedFilters = """{"folder":"0123456789ab"}"""
        source.hasSavedFilters() shouldBe false
        savedFilters = "broken"
        source.hasSavedFilters() shouldBe false
    }
}

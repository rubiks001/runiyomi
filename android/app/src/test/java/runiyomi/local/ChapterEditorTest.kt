package runiyomi.local

import android.content.Context
import android.net.Uri
import android.text.TextUtils
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mihon.core.archive.decodeEntryName
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import runiyomi.pages.JoinLayout
import runiyomi.pages.PageArranger
import runiyomi.pages.PageJoin
import runiyomi.pages.PageOrder
import runiyomi.pages.PageOrders
import runiyomi.trash.SavedChapter
import runiyomi.trash.Trash
import runiyomi.trash.TrashLibrary
import runiyomi.trash.TrashPreferences
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.image.LocalCoverManager
import tachiyomi.source.local.io.ChapterOrders
import tachiyomi.source.local.io.FileSwap
import tachiyomi.source.local.io.LocalSourceFileSystem
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Changes real files, as mistakes here would lose the user's manga. */
class ChapterEditorTest {

    @TempDir
    lateinit var main: File

    @TempDir
    lateinit var appFiles: File

    private lateinit var naruto: File
    private lateinit var source: LocalSource
    private lateinit var pageOrders: PageOrders
    private lateinit var editor: ChapterEditor
    private lateinit var trash: Trash
    private lateinit var manage: ManageLocalManga
    private val archives = ZipFiles()
    private var pageOrder = PageOrder.NAME
    private var isReversed = false
    private var hasTrash = true

    /** The chapters' new urls, by id. */
    private val movedChapters = mutableMapOf<Long, String>()
    private val merged = mutableListOf<SavedChapter>()

    private val manga = Manga.create().copy(id = 1, url = "Naruto", title = "Naruto", source = LocalSource.ID)

    private fun chapter(id: Long, name: String) = Chapter.create().copy(id = id, mangaId = 1, url = "Naruto/$name", name = name)

    private fun page(path: String) = naruto.resolve(path).apply {
        parentFile!!.mkdirs()
        writeText("content of $path")
    }

    private fun zip(name: String) = ZipFiles.read(naruto.resolve(name))

    /** Every file of the manga with its content, as far as Android would show it. */
    private fun files() = naruto.walk().filter { it.isFile }.associate { it.relativeTo(naruto).path to it.readBytes().toList() }

    private fun hidden() = naruto.list()!!.filter { it.startsWith(".") }

    @BeforeEach
    fun setup() {
        naruto = main.resolve("Naruto").apply { mkdirs() }
        ZipFiles.write(naruto.resolve("Chapter 1.cbz"), "1.png" to "a1", "2.png" to "a2", "10.png" to "a10", "ComicInfo.xml" to "<x/>")
        ZipFiles.write(naruto.resolve("Chapter 2.cbr"), "x/1.png" to "b1", "x/2.png" to "b2", "__MACOSX/x/._1.png" to "junk")
        ZipFiles.write(naruto.resolve("Book.epub"), "text.html" to "words", "img/z.png" to "e1", "img/a.png" to "e2")
        page("Chapter 3/1.png")
        page("Chapter 3/2.png")
        page("Chapter 3/notes.txt")
        page("loose.png")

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

        // Needs a library of the phone. Images are known by their names here.
        mockkObject(ImageUtil)
        every { ImageUtil.findImageType(any<() -> InputStream>()) } returns null

        val storageManager = mockk<StorageManager> {
            every { getLocalSourceDirectory() } answers { UniFile.fromFile(main) }
        }
        val storagePreferences = mockk<StoragePreferences> {
            every { localFolders } returns mockk { every { get() } returns emptySet() }
            every { hiddenLocalManga } returns mockk { every { get() } returns emptySet() }
            every { showPhoneVideos } returns mockk { every { get() } returns false }
            every { phoneVideoFolders } returns mockk { every { get() } returns emptySet() }
        }
        val fileSystem = LocalSourceFileSystem(context, storageManager, storagePreferences, mockk())
        source = LocalSource(context, fileSystem, LocalCoverManager(context, fileSystem), storagePreferences)
        pageOrders = PageOrders(context)
        val readerPreferences = mockk<ReaderPreferences> {
            every { pageOrder } returns mockk { every { get() } answers { this@ChapterEditorTest.pageOrder } }
            every { pageArranger(any()) } answers { PageArranger(this@ChapterEditorTest.pageOrder, isReversed, firstArg()) }
        }
        editor = ChapterEditor(context, fileSystem, source, archives, pageOrders, readerPreferences)

        val library = mockk<TrashLibrary>()
        coEvery { library.saveChapters(any(), any()) } answers {
            secondArg<List<Chapter>>().associate {
                it.url to SavedChapter(it.url, it.read, it.bookmark, it.lastPageRead, pageOrder = pageOrders.get(it.url))
            }
        }
        coEvery { library.restore(any(), any(), any(), any()) } answers { merged += arg<List<SavedChapter>>(3) }
        val trashPreferences = mockk<TrashPreferences> {
            every { isEnabled } returns mockk { every { get() } answers { hasTrash } }
            every { keepDays } returns mockk { every { get() } returns 30 }
        }
        trash = Trash(
            context, fileSystem, source, mockk(), library, editor, archives, trashPreferences,
            CoroutineScope(Dispatchers.Default),
        )
        val chapters = mockk<ChapterRepository>(relaxed = true)
        coEvery { chapters.updateUrl(any(), any()) } answers { movedChapters[firstArg()] = secondArg() }
        manage = ManageLocalManga(
            source, chapters, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            pageOrders, trash, library, editor, trashPreferences,
        )
    }

    @AfterEach
    fun tearDown() = unmockkAll()

    private suspend fun convert(name: String, format: ChapterFormat) =
        manage.convertChapters(manga, listOf(chapter(7, name)), format) {}

    // Pages in archives

    @Test
    fun `a page is taken out of an archive and comes back`() = runBlocking<Unit> {
        val before = zip("Chapter 1.cbz")
        manage.deletePages(manga, "Naruto/Chapter 1.cbz", listOf("2.png")) shouldBe true
        zip("Chapter 1.cbz") shouldBe before - "2.png"
        hidden().shouldBeEmpty()

        val notice = trash.notice.value!!
        notice.count shouldBe 1
        trash.undo(notice) shouldBe true
        zip("Chapter 1.cbz") shouldBe before
        trash.list().shouldBeEmpty()
    }

    @Test
    fun `several pages in folders of an archive come back where they were`() = runBlocking<Unit> {
        ZipFiles.write(naruto.resolve("Deep.zip"), "x/1.png" to "1", "y/1.png" to "2", "y/2.png" to "3")
        val before = zip("Deep.zip")
        manage.deletePages(manga, "Naruto/Deep.zip", listOf("x/1.png", "y/1.png")) shouldBe true
        zip("Deep.zip") shouldBe mapOf("y/2.png" to "3")
        trash.list().map { it.item.title } shouldContainExactly listOf("1.png", "1.png")
        trash.restore(trash.list()) shouldBe true
        zip("Deep.zip") shouldBe before
    }

    @Test
    fun `a page comes back even if its archive is gone, and next to one with the same name`() = runBlocking<Unit> {
        manage.deletePages(manga, "Naruto/Chapter 1.cbz", listOf("2.png")) shouldBe true
        naruto.resolve("Chapter 1.cbz").delete()
        trash.restore(trash.list()) shouldBe true
        zip("Chapter 1.cbz") shouldBe mapOf("2.png" to "a2")

        ZipFiles.write(naruto.resolve("Chapter 1.cbz"), "1.png" to "a1", "2.png" to "a2")
        manage.deletePages(manga, "Naruto/Chapter 1.cbz", listOf("2.png")) shouldBe true
        ZipFiles.write(naruto.resolve("Chapter 1.cbz"), "1.png" to "a1", "2.png" to "another")
        trash.restore(trash.list()) shouldBe true
        zip("Chapter 1.cbz") shouldBe mapOf("1.png" to "a1", "2.png" to "another", "2 (2).png" to "a2")
    }

    @Test
    fun `a page of a deleted chapter goes back into it when both are restored`() = runBlocking<Unit> {
        val before = zip("Chapter 1.cbz")
        manage.deletePages(manga, "Naruto/Chapter 1.cbz", listOf("2.png")) shouldBe true
        trash.putChapters(manga, listOf(chapter(1, "Chapter 1.cbz")))
        trash.restore(trash.list()) shouldBe true
        zip("Chapter 1.cbz") shouldBe before
        naruto.list()!!.count { it.startsWith("Chapter 1") } shouldBe 1
    }

    @Test
    fun `a video goes where the user chose, whatever the setting for the trash says`() = runBlocking<Unit> {
        page("Season 1/1.mp4")
        page("Season 1/2.mp4")
        page("Film.mp4")
        val before = files()

        hasTrash = false
        manage.deletePages(manga, "Naruto/Season 1", listOf("1.mp4"), toTrash = true) shouldBe true
        trash.undo(trash.notice.value!!) shouldBe true
        files() shouldBe before
        manage.deleteChapters(manga, listOf(chapter(9, "Film.mp4")), toTrash = true) shouldBe 0
        trash.undo(trash.notice.value!!) shouldBe true
        files() shouldBe before

        hasTrash = true
        manage.deletePages(manga, "Naruto/Season 1", listOf("1.mp4"), toTrash = false) shouldBe true
        manage.deleteChapters(manga, listOf(chapter(9, "Film.mp4")), toTrash = false) shouldBe 0
        files() shouldBe before - "Season 1/1.mp4" - "Film.mp4"
        trash.list().shouldBeEmpty()
    }

    @Test
    fun `nothing changes if an archive can't be written`() = runBlocking<Unit> {
        val before = files()
        listOf<() -> Unit>({ archives.failsAfter = 1 }, { archives.failsAfter = 9; archives.isDamaging = true }).forEach {
            it()
            shouldThrow<IOException> { manage.deletePages(manga, "Naruto/Chapter 1.cbz", listOf("2.png")) }
            files() shouldBe before
            trash.list().shouldBeEmpty()
            hasTrash = false
            shouldThrow<IOException> { manage.deletePages(manga, "Naruto/Chapter 1.cbz", listOf("2.png")) }
            convert("Chapter 2.cbr", ChapterFormat.ARCHIVE) shouldBe 1
            shouldThrow<IOException> {
                manage.mergeChapters(manga, listOf(chapter(1, "Chapter 1.cbz"), chapter(3, "Chapter 3")), "All", ChapterFormat.ARCHIVE) {}
            }
            files() shouldBe before
            hasTrash = true
        }
        movedChapters.size shouldBe 0
    }

    @Test
    fun `an archive keeps at least one page, and only known pages are deleted`() = runBlocking<Unit> {
        val before = files()
        val url = "Naruto/Chapter 1.cbz"
        listOf(listOf("1.png", "2.png", "10.png"), listOf("5.png"), listOf("../Chapter 3/1.png")).forEach { names ->
            shouldThrow<IOException> { manage.deletePages(manga, url, names) }
        }
        shouldThrow<IOException> { manage.deletePages(manga, "Naruto/Chapter 2.cbr", listOf("x/1.png")) }
        files() shouldBe before
        trash.list().shouldBeEmpty()
    }

    @Test
    fun `an interrupted change is finished or taken back`() {
        val folder = UniFile.fromFile(naruto)!!
        val before = files()
        // Stopped after the old one was set aside
        naruto.resolve("Chapter 1.cbz").renameTo(naruto.resolve(".runiyomi-Chapter 1.cbz.old"))
        naruto.resolve(FileSwap.NEW).writeText("half")
        FileSwap.list(folder, mockk(relaxed = true)).map { it.name }.contains("Chapter 1.cbz") shouldBe true
        files() - FileSwap.NEW shouldBe before
        // Stopped before the old one was deleted
        naruto.resolve(".runiyomi-Chapter 1.cbz.old").writeText("old")
        FileSwap.list(folder, mockk(relaxed = true))
        files() - FileSwap.NEW shouldBe before
        // It may still be written, unless it's old
        naruto.resolve(FileSwap.NEW).run { exists() shouldBe true; setLastModified(1_000_000) }
        FileSwap.list(folder, mockk(relaxed = true))
        hidden().shouldBeEmpty()
        naruto.resolve(FileSwap.NEW).writeText("half")
        // What was left behind doesn't get in the way
        runBlocking { manage.deletePages(manga, "Naruto/Chapter 1.cbz", listOf("1.png")) shouldBe true }
        hidden().shouldBeEmpty()
    }

    // Converting

    @Test
    fun `other archives become CBZ and keep everything`() = runBlocking<Unit> {
        convert("Chapter 2.cbr", ChapterFormat.ARCHIVE) shouldBe 0
        zip("Chapter 2.cbz") shouldBe mapOf("x/1.png" to "b1", "x/2.png" to "b2")
        naruto.resolve("Chapter 2.cbr").exists() shouldBe false
        movedChapters shouldBe mapOf(7L to "Naruto/Chapter 2.cbz")
        trash.notice.value shouldBe null
        trash.restore(trash.list()) shouldBe true
        naruto.resolve("Chapter 2.cbr").exists() shouldBe true
    }

    @Test
    fun `folders become CBZ and archives become folders`() = runBlocking<Unit> {
        convert("Chapter 3", ChapterFormat.ARCHIVE) shouldBe 0
        zip("Chapter 3.cbz").keys shouldBe setOf("1.png", "2.png", "notes.txt")
        convert("Chapter 3.cbz", ChapterFormat.FOLDER) shouldBe 0
        naruto.resolve("Chapter 3/2.png").readText() shouldBe "content of Chapter 3/2.png"
        naruto.resolve("Chapter 3.cbz").exists() shouldBe false
        // The folders inside the archive aren't needed
        convert("Chapter 2.cbr", ChapterFormat.FOLDER) shouldBe 0
        naruto.resolve("Chapter 2").list()!!.sorted() shouldBe listOf("1.png", "2.png")
        // Already there
        val before = files()
        convert("Chapter 2", ChapterFormat.FOLDER) shouldBe 0
        convert("Chapter 1.cbz", ChapterFormat.ARCHIVE) shouldBe 0
        files() shouldBe before
    }

    @Test
    fun `a chapter with a folder in it stays as it is, even without a trash`() = runBlocking<Unit> {
        hasTrash = false
        page("Chapter 3/extras/3.png")
        val before = files()
        convert("Chapter 3", ChapterFormat.ARCHIVE) shouldBe 1
        shouldThrow<IOException> {
            val chapters = listOf(chapter(1, "Chapter 1.cbz"), chapter(2, "Chapter 3"))
            manage.mergeChapters(manga, chapters, "All", ChapterFormat.ARCHIVE) {}
        }
        files() shouldBe before
        hidden().shouldBeEmpty()
    }

    @Test
    fun `an EPUB keeps the order of the book, and loose images get a chapter`() = runBlocking<Unit> {
        convert("Book.epub", ChapterFormat.ARCHIVE) shouldBe 0
        zip("Book.cbz") shouldBe mapOf("001.png" to "e1", "002.png" to "e2")
        convert("*", ChapterFormat.FOLDER) shouldBe 0
        naruto.resolve("Naruto/loose.png").exists() shouldBe true
        naruto.resolve("loose.png").exists() shouldBe false
        naruto.resolve("Chapter 1.cbz").exists() shouldBe true
    }

    @Test
    fun `an existing chapter is never replaced`() = runBlocking<Unit> {
        ZipFiles.write(naruto.resolve("Chapter 2.cbz"), "1.png" to "another")
        convert("Chapter 2.cbr", ChapterFormat.ARCHIVE) shouldBe 0
        zip("Chapter 2.cbz") shouldBe mapOf("1.png" to "another")
        zip("Chapter 2 (2).cbz").size shouldBe 2
    }

    @Test
    fun `the user's page order and joined pages move along`() = runBlocking<Unit> {
        pageOrders.set("Naruto/Chapter 2.cbr", listOf("x/2.png", "x/1.png"))
        pageOrders.setJoins("Naruto/Chapter 2.cbr", listOf(PageJoin(listOf("x/2.png", "x/1.png"), JoinLayout.STACKED)))
        convert("Chapter 2.cbr", ChapterFormat.FOLDER) shouldBe 0
        pageOrders.get("Naruto/Chapter 2") shouldBe listOf("2.png", "1.png")
        pageOrders.getJoins("Naruto/Chapter 2") shouldBe listOf(PageJoin(listOf("2.png", "1.png"), JoinLayout.STACKED))
        pageOrders.get("Naruto/Chapter 2.cbr") shouldBe null
        trash.list().single().item.chapters.single().pageOrder shouldBe listOf("x/2.png", "x/1.png")
    }

    @Test
    fun `an order that an archive can't tell is kept`() = runBlocking<Unit> {
        pageOrder = PageOrder.DATE
        naruto.resolve("Chapter 3/1.png").setLastModified(2_000_000)
        naruto.resolve("Chapter 3/2.png").setLastModified(1_000_000)
        convert("Chapter 3", ChapterFormat.ARCHIVE) shouldBe 0
        pageOrders.get("Naruto/Chapter 3.cbz") shouldBe listOf("2.png", "1.png")
    }

    @Test
    fun `an archive with two files of the same name isn't changed`() = runBlocking<Unit> {
        val archive = naruto.resolve("Chapter 1.cbz")
        archive.writeBytes(archive.readBytes().toString(Charsets.ISO_8859_1).replace("2.png", "1.png").toByteArray(Charsets.ISO_8859_1))
        val before = files()
        convert("Chapter 1.cbz", ChapterFormat.FOLDER) shouldBe 1
        shouldThrow<IOException> { editor.removePages("Naruto/Chapter 1.cbz", setOf("10.png")) }
        files() shouldBe before
        hidden().shouldBeEmpty()
    }

    @Test
    fun `different names in archives stay different`() {
        decodeEntryName("第一話/1.png".toByteArray()) shouldBe "第一話/1.png"
        decodeEntryName("第一話/1.png".toByteArray(charset("windows-31j"))) shouldBe "第一話/1.png"
        // Neither of them
        val odd = listOf(0xFF, 0xFE, 0xFD).map { byteArrayOf(it.toByte(), 0x2E) }
        odd.map(::decodeEntryName).toSet().size shouldBe 3
    }

    // Merging

    @Test
    fun `merged chapters follow each other with all their pages`() = runBlocking<Unit> {
        source.chapterOrders.set("Naruto", listOf("Chapter 3", "Chapter 1.cbz", "Book.epub", "Chapter 2.cbr"))
        pageOrders.set("Naruto/Chapter 3", listOf("2.png", "1.png"))
        val chapters = listOf(
            chapter(1, "Chapter 1.cbz").copy(read = true),
            chapter(2, "Chapter 2.cbr").copy(lastPageRead = 1, bookmark = true),
            chapter(3, "Chapter 3"),
        )
        var last = 0f
        manage.mergeChapters(manga, chapters, "Volume 1: all?", ChapterFormat.ARCHIVE) { last = it } shouldBe true
        zip("Volume 1_ all_.cbz") shouldBe mapOf(
            "001.png" to "a1", "002.png" to "a2", "003.png" to "a10", "004.png" to "b1", "005.png" to "b2",
            "006.png" to "content of Chapter 3/2.png", "007.png" to "content of Chapter 3/1.png",
        )
        last shouldBe 1f
        naruto.list()!!.toSet() shouldBe setOf("Volume 1_ all_.cbz", "Book.epub", "loose.png")
        merged.single().run {
            url shouldBe "Naruto/Volume 1_ all_.cbz"
            read shouldBe false
            lastPageRead shouldBe 4
            bookmark shouldBe true
        }
        source.chapterOrders.get("Naruto") shouldBe listOf("Volume 1_ all_.cbz", "Book.epub")
        trash.list().size shouldBe 3
        trash.restore(trash.list()) shouldBe true
        zip("Chapter 1.cbz").size shouldBe 4
    }

    @Test
    fun `merging into the name of one of the chapters works`() = runBlocking<Unit> {
        val chapters = listOf(chapter(3, "Chapter 3"), chapter(1, "Chapter 1.cbz"))
        manage.mergeChapters(manga, chapters, "Chapter 3", ChapterFormat.FOLDER) {} shouldBe true
        naruto.resolve("Chapter 3").list()!!.size shouldBe 5
        naruto.resolve("Chapter 3 (2)").exists() shouldBe false
        merged.single().url shouldBe "Naruto/Chapter 3"
        trash.restore(trash.list()) shouldBe true
        naruto.resolve("Chapter 3").list()!!.size shouldBe 5
        naruto.resolve("Chapter 3 (2)").list()!!.size shouldBe 3
    }

    @Test
    fun `a merged chapter is called by the first and the last one`() {
        fun named(name: String, number: Double) = chapter(1, name).copy(name = name, chapterNumber = number)
        mergedName(listOf(named("Chapter 4", 4.0), named("Chapter 5", 5.0), named("Chapter 6.5", 6.5))) shouldBe "Chapter 4–6.5"
        mergedName(listOf(named("Ch. 4 - Home", 4.0), named("Chapter 5", 5.0))) shouldBe "Ch. 4 - Home"
        mergedName(listOf(named("Extra", -1.0), named("Chapter 5", 5.0))) shouldBe "Extra"
    }

    @Test
    fun `reading goes on in a merged chapter where it was`() {
        fun saved(read: Boolean, page: Int = 0) = SavedChapter("", read, lastPageRead = page)
        mergeProgress(listOf(saved(true), saved(true)), listOf(5, 6)).run { read shouldBe true; lastPageRead shouldBe 0 }
        mergeProgress(listOf(saved(true), saved(false, 3), saved(true)), listOf(5, 6, 7)).lastPageRead shouldBe 8
        mergeProgress(listOf(saved(false), saved(true)), listOf(5, 6)).run { read shouldBe false; lastPageRead shouldBe 0 }
    }

    // The order of chapters

    @Test
    fun `chapters are listed in the user's order, and new ones find their place`() = runBlocking<Unit> {
        suspend fun names() = source.getMangaUpdate(
            manga = SManga.create().apply { url = "Naruto"; title = "Naruto"; thumbnail_url = "there" },
            chapters = emptyList(),
            fetchDetails = false,
            fetchChapters = true,
        ).chapters.map { it.url.substringAfter('/') }.reversed()

        ZipFiles.write(naruto.resolve("Book.cbz"), "1.png" to "b")
        naruto.resolve("Book.epub").delete()
        names() shouldContainExactly listOf("*", "Book.cbz", "Chapter 1.cbz", "Chapter 2.cbr", "Chapter 3")
        manage.setChapterOrder(manga, listOf("Chapter 3", "*", "Chapter 1.cbz", "gone"))
        names() shouldContainExactly listOf("Chapter 3", "*", "Book.cbz", "Chapter 1.cbz", "Chapter 2.cbr")
        manage.setChapterOrder(manga, null)
        names().first() shouldBe "*"
    }

    @Test
    fun `chapter orders are still there after a restart`() {
        val file = appFiles.resolve("orders.json")
        ChapterOrders(file).set("A", listOf("1", "2", "3"))
        ChapterOrders(file).run {
            replace("A", listOf("2"), "two")
            replace("B", listOf("2"), "two")
        }
        ChapterOrders(file).run {
            get("A") shouldBe listOf("1", "two", "3")
            get("B") shouldBe null
        }
    }

    @Test
    fun `names keep pages apart and in order`() {
        ChapterEditor.numbered(listOf("b/x.JPG", "a"), start = 9, total = 1200) shouldBe mapOf("b/x.JPG" to "0010.jpg", "a" to "0011")
        ChapterEditor.flatNames(listOf("v/1.png", "v/2.png")).values.toList() shouldBe listOf("1.png", "2.png")
        ChapterEditor.flatNames(listOf("v1/1.png", "v2/1.png")).values.toList() shouldBe listOf("v1 - 1.png", "v2 - 1.png")
        ChapterEditor.flatNames(listOf("a:1.png", "a?1.png")).values.toList() shouldBe listOf("a_1.png", "a_1 (2).png")
        ChapterEditor.canEdit("Naruto/Vol. 1.CBZ") shouldBe true
        ChapterEditor.canEdit("Naruto/zip") shouldBe false
    }
}

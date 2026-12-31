package runiyomi.trash

import android.content.Context
import android.net.Uri
import android.text.TextUtils
import com.hippo.unifile.UniFile
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import runiyomi.saved.SavedPage
import runiyomi.saved.SavedPages
import runiyomi.trash.TrashedItem.Kind
import tachiyomi.core.common.preference.Preference
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.image.LocalCoverManager
import tachiyomi.source.local.io.LocalMangaUrl
import tachiyomi.source.local.io.LocalSourceFileSystem
import java.io.File
import kotlin.time.Duration.Companion.days

/** Runs the trash against real files, as mistakes here would lose the user's manga. */
class TrashTest {

    @TempDir
    lateinit var root: File

    @TempDir
    lateinit var appFiles: File

    private lateinit var main: File
    private lateinit var added: File
    private lateinit var fileSystem: LocalSourceFileSystem
    private lateinit var source: LocalSource
    private lateinit var trash: Trash
    private var keepDays = 30
    private var lastCleanup = 0L

    /** What the library was given back: the manga's url, its details and its chapters. */
    private val restored = mutableListOf<Triple<String, SavedManga?, List<SavedChapter>>>()
    private val restoredPictures = mutableListOf<Triple<String, String, String>>()

    private fun File.page(path: String) = resolve(path).apply {
        parentFile!!.mkdirs()
        writeText("content of $path")
    }

    /** Every file outside the trash with its content. */
    private fun files() = root.walk()
        .onEnter { it.name != TrashBox.NAME }
        .filter { it.isFile }
        .associate { it.relativeTo(root).path to it.readText() }

    private fun trashFolder(parent: File = main) = parent.resolve(TrashBox.NAME)

    private fun manga(url: String, id: Long = 1) = Manga.create().copy(id = id, url = url, title = "$url title")
    private fun chapter(url: String) = Chapter.create().copy(mangaId = 1, url = url, name = url.substringAfter('/'))

    @BeforeEach
    fun setup() {
        main = root.resolve("main").apply { mkdirs() }
        added = root.resolve("added").apply { mkdirs() }
        main.page("Naruto/Chapter 1/1.png")
        main.page("Naruto/Chapter 1/2.png")
        main.page("Naruto/Chapter 2/1.png")
        main.page("Naruto/Volume 3.cbz")
        main.page("Naruto/cover.png")
        main.page("Naruto/a.png")
        main.page("Naruto/b.png")
        main.page("Bleach/Chapter 1/1.png")
        added.page("Naruto/Chapter 1/1.png")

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
        val addedUri = mockk<Uri>()
        every { Uri.parse("uri:added") } returns addedUri
        every { UniFile.fromUri(any(), addedUri) } returns UniFile.fromFile(added)

        val storageManager = mockk<StorageManager> {
            every { getLocalSourceDirectory() } returns UniFile.fromFile(main)
        }
        val storagePreferences = mockk<StoragePreferences> {
            every { localFolders } returns mockk { every { get() } returns setOf("uri:added") }
            every { hiddenLocalManga } returns mockk { every { get() } returns emptySet() }
            every { showPhoneVideos } returns mockk { every { get() } returns false }
            every { phoneVideoFolders } returns mockk { every { get() } returns emptySet() }
        }
        fileSystem = LocalSourceFileSystem(context, storageManager, storagePreferences, mockk())
        source = LocalSource(context, fileSystem, LocalCoverManager(context, fileSystem), storagePreferences)

        val library = mockk<TrashLibrary>()
        coEvery { library.save(any()) } returns SavedManga(favoriteAt = 5, categories = listOf(2))
        coEvery { library.saveChapters(any(), any()) } answers {
            val urls = secondArg<List<Chapter>?>()?.map { it.url } ?: listOf("Naruto/Chapter 1", "Naruto/Volume 3.cbz")
            urls.associateWith { SavedChapter(it, read = true, lastPageRead = 7) }
        }
        coEvery { library.restore(any(), any(), any(), any()) } answers {
            restored += Triple(firstArg(), thirdArg(), arg(3))
        }
        val savedPages = mockk<SavedPages> {
            every { read(any()) } answers { Buffer().writeUtf8("picture ${firstArg<SavedPage>().uri}") }
            every { restore(any(), any(), any()) } answers {
                restoredPictures += Triple(
                    firstArg(),
                    secondArg(),
                    thirdArg<() -> java.io.InputStream>()().use { it.readBytes().decodeToString() },
                )
            }
        }
        val days = mockk<Preference<Int>> { every { get() } answers { keepDays } }
        val cleanup = mockk<Preference<Long>> {
            every { get() } answers { lastCleanup }
            every { set(any()) } answers { lastCleanup = firstArg() }
        }
        val preferences = mockk<TrashPreferences> {
            every { keepDays } returns days
            every { lastCleanup } returns cleanup
        }
        trash = Trash(
            context,
            fileSystem,
            source,
            savedPages,
            library,
            mockk(),
            mockk(),
            preferences,
            CoroutineScope(Dispatchers.Default),
        )
    }

    @AfterEach
    fun tearDown() = unmockkAll()

    @Test
    fun `a deleted manga comes back exactly as it was`() = runBlocking<Unit> {
        val before = files()
        trash.putManga(listOf(manga("Naruto"))).map { it.url } shouldBe listOf("Naruto")

        main.resolve("Naruto").exists() shouldBe false
        files().keys shouldBe before.keys.filterNot { it.startsWith("main/Naruto") }.toSet()
        fileSystem.getMangaFolders().map { it.url } shouldContainExactlyInAnyOrder
            listOf("Bleach", LocalMangaUrl.create(LocalMangaUrl.folderId("uri:added"), "Naruto"))
        source.deletedManga.value shouldBe setOf("Naruto")

        val item = trash.list().single()
        item.item.kind shouldBe Kind.MANGA
        item.item.title shouldBe "Naruto title"
        trash.restore(listOf(item)) shouldBe true

        files() shouldBe before
        source.deletedManga.value.shouldBeEmpty()
        trash.list().shouldBeEmpty()
        trashFolder().listFiles().orEmpty().toList().shouldBeEmpty()
        val (url, saved, chapters) = restored.single()
        url shouldBe "Naruto"
        saved shouldBe SavedManga(favoriteAt = 5, categories = listOf(2))
        chapters.map { it.url } shouldBe listOf("Naruto/Chapter 1", "Naruto/Volume 3.cbz")
        chapters.all { it.read && it.lastPageRead == 7 } shouldBe true
    }

    @Test
    fun `undo brings back everything of the last deletion`() = runBlocking<Unit> {
        val before = files()
        trash.putManga(listOf(manga("Naruto"), manga("Bleach", id = 2))).size shouldBe 2
        val notice = trash.notice.value!!
        notice.count shouldBe 2
        trash.undo(notice) shouldBe true
        files() shouldBe before
        trash.notice.value shouldBe null
    }

    @Test
    fun `a manga of an added folder stays on that folder's storage`() = runBlocking<Unit> {
        val before = files()
        val url = LocalMangaUrl.create(LocalMangaUrl.folderId("uri:added"), "Naruto")
        trash.putManga(listOf(manga(url)))
        trashFolder(added).exists() shouldBe true
        trashFolder().exists() shouldBe false
        trash.restore(trash.list())
        files() shouldBe before
        restored.single().first shouldBe url
    }

    @Test
    fun `a video directly in an added folder goes back there, and the folder is never taken`() = runBlocking<Unit> {
        added.page("Episode 1.mp4")
        added.page("Photo.png")
        val before = files()
        val url = LocalMangaUrl.create(LocalMangaUrl.folderId("uri:added"), LocalMangaUrl.LOOSE_FILES)
        trash.putManga(listOf(manga(url))).shouldBeEmpty()
        files() shouldBe before

        trash.putChapters(manga(url), listOf(chapter("$url/Episode 1.mp4"))).size shouldBe 1
        files() shouldBe before - "added/Episode 1.mp4"
        trash.restore(trash.list()) shouldBe true
        files() shouldBe before
    }

    @Test
    fun `chapters are restored one by one, with their progress`() = runBlocking<Unit> {
        val before = files()
        val chapters = listOf("Naruto/Chapter 1", "Naruto/Volume 3.cbz").map(::chapter)
        trash.putChapters(manga("Naruto"), chapters) shouldBe chapters
        files().keys shouldBe before.keys - setOf(
            "main/Naruto/Chapter 1/1.png",
            "main/Naruto/Chapter 1/2.png",
            "main/Naruto/Volume 3.cbz",
        )

        trash.restore(trash.list().filter { it.item.title == "Volume 3.cbz" }) shouldBe true
        main.resolve("Naruto/Volume 3.cbz").readText() shouldBe "content of Naruto/Volume 3.cbz"
        main.resolve("Naruto/Chapter 1").exists() shouldBe false
        restored.single().second shouldBe null
        restored.single().third.single() shouldBe SavedChapter("Naruto/Volume 3.cbz", read = true, lastPageRead = 7)

        trash.restore(trash.list())
        files() shouldBe before
    }

    @Test
    fun `images without a chapter folder leave the chapters and cover alone`() = runBlocking<Unit> {
        val before = files()
        val pages = chapter("Naruto/${LocalMangaUrl.LOOSE_PAGES}")
        trash.putChapters(manga("Naruto"), listOf(pages)) shouldBe listOf(pages)
        files().keys shouldBe before.keys - setOf("main/Naruto/a.png", "main/Naruto/b.png")
        trash.restore(trash.list())
        files() shouldBe before
        restored.single().third.single().url shouldBe pages.url
    }

    @Test
    fun `a chapter that is already gone counts as deleted, one that can't be reached doesn't`() = runBlocking<Unit> {
        val gone = chapter("Naruto/Chapter 9")
        trash.putChapters(manga("Naruto"), listOf(gone)) shouldBe listOf(gone)
        trash.putChapters(manga("Missing"), listOf(chapter("Missing/Chapter 1"))).shouldBeEmpty()
        trash.list().shouldBeEmpty()
        trash.notice.value shouldBe null
    }

    @Test
    fun `nothing is overwritten when the name was used again`() = runBlocking<Unit> {
        trash.putManga(listOf(manga("Bleach")))
        main.page("bleach/Chapter 1/1.png").writeText("new")
        trash.putChapters(manga("Naruto"), listOf(chapter("Naruto/Volume 3.cbz")))
        main.page("Naruto/Volume 3.cbz").writeText("new")

        trash.restore(trash.list()) shouldBe true
        main.resolve("bleach/Chapter 1/1.png").readText() shouldBe "new"
        main.resolve("Bleach (2)/Chapter 1/1.png").readText() shouldBe "content of Bleach/Chapter 1/1.png"
        main.resolve("Naruto/Volume 3.cbz").readText() shouldBe "new"
        main.resolve("Naruto/Volume 3 (2).cbz").readText() shouldBe "content of Naruto/Volume 3.cbz"
        restored.map { it.first } shouldContainExactlyInAnyOrder listOf("Bleach (2)", "Naruto")
        restored.flatMap { it.third }.map { it.url }.contains("Naruto/Volume 3 (2).cbz") shouldBe true
    }

    @Test
    fun `a page goes back into its chapter, even if that is gone`() = runBlocking<Unit> {
        val before = files()
        trash.putPages(manga("Naruto"), "Naruto/Chapter 1", listOf("2.png")) shouldBe 1
        files().keys shouldBe before.keys - "main/Naruto/Chapter 1/2.png"
        trash.restore(trash.list())
        files() shouldBe before

        trash.putPages(manga("Naruto"), "Naruto/Chapter 1", listOf("2.png")) shouldBe 1
        main.resolve("Naruto").deleteRecursively()
        trash.restore(trash.list()) shouldBe true
        main.resolve("Naruto/Chapter 1/2.png").readText() shouldBe "content of Naruto/Chapter 1/2.png"
        trash.putPages(manga("Naruto"), "Naruto/Chapter 1", listOf("../../Bleach")) shouldBe 0
    }

    @Test
    fun `chapters deleted before their manga find it again`() = runBlocking<Unit> {
        val before = files()
        trash.putChapters(manga("Naruto"), listOf(chapter("Naruto/Chapter 1")))
        trash.putManga(listOf(manga("Naruto")))
        trash.restore(trash.list().shuffled()) shouldBe true
        files() shouldBe before
    }

    @Test
    fun `deletes forever only what was chosen`() = runBlocking<Unit> {
        val before = files()
        trash.putChapters(manga("Naruto"), listOf("Naruto/Chapter 1", "Naruto/Chapter 2").map(::chapter))
        trash.deleteForever(trash.list().filter { it.item.title == "Chapter 1" }) shouldBe true
        trash.list().single().item.title shouldBe "Chapter 2"
        trash.restore(trash.list())
        files().keys shouldBe before.keys.filterNot { it.startsWith("main/Naruto/Chapter 1/") }.toSet()
    }

    @Test
    fun `emptying deletes the trash and nothing else`() = runBlocking<Unit> {
        trash.putManga(listOf(manga("Bleach")))
        val left = files()
        trash.empty() shouldBe true
        trash.list().shouldBeEmpty()
        trashFolder().exists() shouldBe false
        files() shouldBe left
        trash.empty() shouldBe true
    }

    @Test
    fun `only what is old enough expires, looking once a day`() = runBlocking<Unit> {
        trash.putManga(listOf(manga("Bleach")))
        val day = 1.days.inWholeMilliseconds
        val now = trash.list().single().deletedAt

        trash.deleteExpired(now + 29 * day)
        trash.list().size shouldBe 1
        // Already looked that day
        trash.deleteExpired(now + 29 * day + day / 2)
        lastCleanup shouldBe now + 29 * day

        keepDays = 0
        trash.deleteExpired(now + 1000 * day)
        trash.list().size shouldBe 1

        keepDays = 30
        trash.deleteExpired(now + 31 * day)
        trash.list().shouldBeEmpty()
    }

    @Test
    fun `pictures are copied, and only those really deleted stay in the trash`() = runBlocking<Unit> {
        val pages = listOf("one", "two").map { SavedPage(it, "Page 1.png", "Manga $it", 1, 1) }
        val copies = trash.copyPictures(pages)
        pages.all { it in copies } shouldBe true
        trash.keepCopies(copies, listOf(pages[1]))
        val item = trash.list().single()
        item.item.title shouldBe "Page 1.png"
        item.item.mangaTitle shouldBe "Manga two"
        trash.restore(listOf(item)) shouldBe true
        restoredPictures shouldBe listOf(Triple("Page 1.png", "Manga two", "picture two"))
        trash.list().shouldBeEmpty()
    }

    @Test
    fun `what can't be moved stays where it was`() = runBlocking<Unit> {
        val before = files()
        trashFolder().writeText("in the way")
        runCatching { trash.putManga(listOf(manga("Naruto"))) }.getOrDefault(emptyList()).shouldBeEmpty()
        trashFolder().delete()
        files() shouldBe before
        source.deletedManga.value.shouldBeEmpty()
    }

    @Test
    fun `finds a free name`() {
        TrashBox.freeName("A.cbz", false, emptySet()) shouldBe "A.cbz"
        TrashBox.freeName("A.cbz", false, setOf("a.cbz", "a (2).cbz")) shouldBe "A (3).cbz"
        TrashBox.freeName("Vol. 1", true, setOf("vol. 1")) shouldBe "Vol. 1 (2)"
        TrashBox.freeName("notes", false, setOf("notes")) shouldBe "notes (2)"
    }
}

package runiyomi.account

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import runiyomi.combine.MangaKey
import java.io.File
import java.io.IOException

class LibrarySyncTest {

    @TempDir
    lateinit var folder: File

    private fun library(vararg names: String) = Library(manga = names.associate { MangaKey(1, it) to SavedManga(it, read = chapterSet(1000)) })
    private fun many(count: Int) = library(*Array(count) { "m$it" })

    /** The account, with what can go wrong between a phone and it. */
    private class Server : AccountServer {
        var which = "a"
        var file: ByteArray? = null
        var version = 0
        var refusal: AccountRefusal? = null
        var before: () -> Unit = {}
        var saves = 0
        var older: ByteArray? = null

        override suspend fun load(have: Int?) = when {
            version == 0 -> Loaded.Nothing(which)
            have == version -> Loaded.Same(which)
            else -> Loaded.Save(which, version, file!!)
        }
        override suspend fun loadOlder() = older
        override suspend fun save(on: Int, file: ByteArray): Int {
            before()
            refusal?.let { throw it }
            if (on != version) throw AccountRefusal("changed", 409)
            this.file = file
            saves++
            return ++version
        }

        fun put(library: Library) { file = library.packed(); version++ }
        fun get() = file?.let(Library::unpack)
    }

    /** A phone whose manga always have their chapters. */
    private class Phone(var library: Library) : LibraryStore {
        var backups = 0
        var backupWorks = true
        override suspend fun read(known: Library) = PhoneLibrary(library, library.manga.mapValues { (key, _) -> known.manga[key]?.read ?: ChapterSet.EMPTY })
        var applying: () -> Unit = {}
        override suspend fun apply(library: Library, before: PhoneLibrary) { applying(); this.library = library }
        override suspend fun backUp() { if (!backupWorks) throw IOException("no room"); backups++ }
        val names get() = library.manga.keys.map { it.url }
    }

    private val server = Server()
    private var phones = 0
    private fun sync(phone: Phone, name: String = "phone${phones++}") = LibrarySync(server, phone, SyncedFile(File(folder, name)))
    private fun LibrarySync.now(answer: SyncAnswer? = null) = runBlocking { sync(answer) }

    @Test
    fun `the first phone saves without asking, and a second empty one gets everything`() {
        val a = Phone(library("one", "two"))
        sync(a).now() shouldBe SyncResult.Done(isSaved = true)
        val b = Phone(Library())
        sync(b).now() shouldBe SyncResult.Done(isSaved = true)
        b.names shouldContainExactlyInAnyOrder listOf("one", "two")
        server.saves shouldBe 1
    }

    @Test
    fun `whatever goes wrong on the phone is only a failed sync, and the next one does it again`() {
        server.put(library("one"))
        val phone = Phone(Library())
        val sync = sync(phone)
        phone.applying = { throw IllegalStateException("database is locked") }
        sync.now() shouldBe SyncResult.Failed("broken")
        phone.applying = {}
        sync.now() shouldBe SyncResult.Done(isSaved = true)
        phone.names shouldContainExactly listOf("one")
        server.get() shouldBe library("one")
    }

    @Test
    fun `nothing is sent when nothing changed`() {
        val sync = sync(Phone(library("one")))
        sync.now()
        repeat(3) { sync.now() shouldBe SyncResult.Done(isSaved = true) }
        server.saves shouldBe 1
    }

    @Test
    fun `two libraries that never met are only put together after asking`() {
        server.put(library("saved"))
        val phone = Phone(library("mine"))
        val sync = sync(phone)
        val ask = sync.now().shouldBeInstanceOf<SyncResult.Ask>()
        ask shouldBe SyncResult.Ask(AskWhy.FIRST, onPhone = 1, saved = 1)
        phone.names shouldContainExactly listOf("mine")
        server.saves shouldBe 0
        phone.backups shouldBe 0

        sync.now(SyncAnswer.TOGETHER)
        phone.names shouldContainExactlyInAnyOrder listOf("mine", "saved")
        server.get()!!.manga.keys.map { it.url } shouldContainExactlyInAnyOrder listOf("mine", "saved")
        phone.backups shouldBe 1
    }

    @Test
    fun `using the saved one replaces the phone's, after a backup`() {
        server.put(library("saved"))
        val phone = Phone(library("mine"))
        sync(phone).now(SyncAnswer.SAVED) shouldBe SyncResult.Done(isSaved = true)
        phone.names shouldContainExactly listOf("saved")
        phone.backups shouldBe 1
        server.saves shouldBe 0
    }

    @Test
    fun `without a backup nothing is replaced`() {
        server.put(library("saved"))
        val phone = Phone(library("mine")).apply { backupWorks = false }
        sync(phone).now(SyncAnswer.SAVED) shouldBe SyncResult.Failed("backup")
        phone.names shouldContainExactly listOf("mine")
    }

    @Test
    fun `a change by another phone at the same moment is taken along`() {
        val a = Phone(library("one"))
        val sync = sync(a)
        sync.now()
        a.library = library("one", "mine")
        server.before = { server.before = {}; server.put(library("one", "theirs")) }
        sync.now() shouldBe SyncResult.Done(isSaved = true)
        a.names shouldContainExactlyInAnyOrder listOf("one", "mine", "theirs")
        server.get() shouldBe a.library
    }

    @Test
    fun `what can't be saved yet is saved later, and nothing comes back or gets lost meanwhile`() {
        val a = Phone(library("one", "two"))
        val sync = sync(a)
        sync.now()
        a.library = library("one", "new")
        server.refusal = AccountRefusal("soon", 429, 1800)
        sync.now() shouldBe SyncResult.Done(isSaved = false, waitSeconds = 1800)
        sync.now() shouldBe SyncResult.Done(isSaved = false, waitSeconds = 1800)
        a.names shouldContainExactlyInAnyOrder listOf("one", "new")
        server.refusal = null
        sync.now() shouldBe SyncResult.Done(isSaved = true)
        server.get()!!.manga.keys.map { it.url } shouldContainExactlyInAnyOrder listOf("one", "new")
    }

    @Test
    fun `changes from elsewhere arrive even while saving isn't possible`() {
        val a = Phone(library("one"))
        val sync = sync(a)
        sync.now()
        server.put(library("one", "theirs"))
        a.library = library("one", "mine")
        server.refusal = AccountRefusal("everyone", 429, 3600)
        sync.now()
        a.names shouldContainExactlyInAnyOrder listOf("one", "mine", "theirs")
        sync.now()
        server.refusal = null
        sync.now()
        server.get()!!.manga.keys.map { it.url } shouldContainExactlyInAnyOrder listOf("one", "mine", "theirs")
    }

    @Test
    fun `an account that lost its library doesn't empty the phone`() {
        val a = Phone(library("one", "two"))
        val sync = sync(a)
        sync.now()
        server.version = 0
        server.file = null
        sync.now() shouldBe SyncResult.Done(isSaved = true)
        a.names shouldContainExactlyInAnyOrder listOf("one", "two")
        server.get()!!.manga.size shouldBe 2
    }

    @Test
    fun `another account starts from the beginning`() {
        val a = Phone(library("one", "two"))
        val sync = sync(a)
        sync.now()
        server.which = "b"
        server.version = 7
        server.file = library("other").packed()
        sync.now().shouldBeInstanceOf<SyncResult.Ask>()
        a.names shouldContainExactlyInAnyOrder listOf("one", "two")
    }

    @Test
    fun `a phone that lost most of its library asks first`() {
        val a = Phone(many(50))
        val sync = sync(a)
        sync.now()
        a.library = library("m1")
        sync.now() shouldBe SyncResult.Ask(AskWhy.MUCH_GONE, onPhone = 1, saved = 50)
        server.get()!!.manga.size shouldBe 50

        sync.now(SyncAnswer.SAVED) shouldBe SyncResult.Done(isSaved = true)
        a.library.manga.size shouldBe 50

        a.library = library("m1")
        sync.now(SyncAnswer.PHONE) shouldBe SyncResult.Done(isSaved = true)
        server.get()!!.manga.size shouldBe 1
    }

    @Test
    fun `a phone backs up before another one takes most of its library away`() {
        val a = Phone(many(50))
        val sync = sync(a)
        sync.now()
        server.put(library("m1"))
        sync.now()
        a.library.manga.size shouldBe 1
        a.backups shouldBe 1
    }

    @Test
    fun `the older copy can be brought back`() {
        val a = Phone(library("one"))
        val sync = sync(a)
        sync.now()
        server.older = library("old").packed()
        sync.now(SyncAnswer.OLDER) shouldBe SyncResult.Done(isSaved = true)
        a.names shouldContainExactly listOf("old")
        a.backups shouldBe 1
        server.get()!!.manga.keys.map { it.url } shouldContainExactly listOf("old")
    }

    @Test
    fun `a library from a newer version of the app, or a broken one, changes nothing`() {
        val phone = Phone(library("mine"))
        server.version = 1
        server.file = Library().packed(format = 9)
        sync(phone).now() shouldBe SyncResult.Failed("newer")
        server.file = "broken".toByteArray()
        sync(phone).now() shouldBe SyncResult.Failed("broken")
        phone.names shouldContainExactly listOf("mine")
        server.saves shouldBe 0
    }

    @Test
    fun `a lost note of the last sync only costs asking`() {
        val a = Phone(library("one"))
        sync(a, "same").now()
        File(folder, "same").writeText("broken")
        sync(a, "same").now() shouldBe SyncResult.Done(isSaved = true)
        a.names shouldContainExactly listOf("one")
    }

    @Test
    fun `what was known survives closing the app`() {
        val a = Phone(library("one", "two"))
        sync(a, "same").now()
        a.library = library("one")
        sync(a, "same").now()
        a.names shouldContainExactly listOf("one")
        server.get()!!.manga.keys.map { it.url } shouldContainExactly listOf("one")
    }
}

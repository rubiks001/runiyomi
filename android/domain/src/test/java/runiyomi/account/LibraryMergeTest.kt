package runiyomi.account

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test
import runiyomi.combine.CombinedGroup
import runiyomi.combine.MangaKey
import tachiyomi.domain.chapter.model.Chapter
import kotlin.random.Random

class LibraryMergeTest {

    private val one = MangaKey(1, "/one")
    private val two = MangaKey(1, "/two")
    private val local = MangaKey(0, "My folder")

    private fun chapters(count: Int, vararg read: Int) = (1..count).map { n ->
        Chapter.create().copy(id = n.toLong(), url = "/c/$n", chapterNumber = n.toDouble(), read = n in read)
    }

    /** Everything a phone has, and what the app does with it, without a database. */
    private inner class Phone(var files: Set<MangaKey> = emptySet(), vararg have: Pair<MangaKey, List<Chapter>>) {
        val manga = have.toMap().toMutableMap()
        val inCategories = mutableMapOf<MangaKey, Set<String>>()
        val last = mutableMapOf<MangaKey, LastRead>()
        var categories = listOf<String>()
        var groups = listOf<CombinedGroup>()
        var synced: Synced? = null

        fun look(known: Library) = PhoneLibrary(
            library = Library(
                categories = categories,
                manga = manga.mapValues { (key, chapters) ->
                    val read = ChapterKeys(chapters).read(known.manga[key])
                    SavedManga(key.url, inCategories[key].orEmpty(), read, last[key]?.clean(read))
                },
                groups = groups,
            ).tidy(),
            present = manga.mapValues { (key, chapters) -> ChapterKeys(chapters).present(known.manga[key]) },
        )

        /** @param loads which manga's chapters can be loaded now. */
        fun apply(library: Library, loads: (MangaKey) -> List<Chapter>) {
            (manga.keys - library.manga.keys).forEach { manga.remove(it); last.remove(it); inCategories.remove(it) }
            library.manga.forEach { (key, saved) ->
                if (key !in manga && key.source == 0L && key !in files) return@forEach
                manga[key] = manga.getOrPut(key) { loads(key) }.progress(saved)
                inCategories[key] = saved.categories
                if (saved.last == null) last.remove(key)
                saved.last?.let { if (ChapterKeys(manga.getValue(key)).find(it.chapter) != null) last[key] = it }
            }
            categories = library.categories
            groups = library.groups
        }

        private fun List<Chapter>.progress(saved: SavedManga): List<Chapter> {
            val changes = ChapterKeys(this).changes(saved.read)
            return map { chapter -> changes[chapter.id]?.let { chapter.copy(read = it) } ?: chapter }
        }

        fun sync(server: Server, choice: FirstSync = FirstSync.TOGETHER, loads: (MangaKey) -> List<Chapter> = { emptyList() }): Boolean {
            val remote = server.library
            val base = synced?.library ?: Library()
            val phone = look(base)
            val merged = mergeLibraries(synced, phone, remote ?: Library(), choice)
            apply(merged, loads)
            synced = Synced.after(merged, merged, look(merged))
            if (merged == remote) return false
            server.library = merged.packed().let(Library::unpack)
            server.library shouldBe merged
            return true
        }

        fun read(key: MangaKey, vararg numbers: Int, read: Boolean = true) {
            manga[key] = manga.getValue(key).map { if (it.chapterNumber.toInt() in numbers) it.copy(read = read) else it }
        }

        fun readOf(key: MangaKey) = manga.getValue(key).filter { it.read }.map { it.chapterNumber.toInt() }
    }

    private class Server(var library: Library? = null)

    // ---- Two phones ----

    @Test
    fun `chapters read on either phone are read on both`() {
        val server = Server()
        val a = Phone(emptySet(), one to chapters(10, 1, 2))
        val b = Phone(emptySet(), one to chapters(10, 2, 3))
        a.sync(server)
        b.sync(server)
        a.sync(server)
        a.readOf(one) shouldContainExactly listOf(1, 2, 3)

        a.read(one, 4)
        b.read(one, 5)
        a.sync(server); b.sync(server); a.sync(server)
        a.readOf(one) shouldContainExactly listOf(1, 2, 3, 4, 5)
        b.readOf(one) shouldContainExactly listOf(1, 2, 3, 4, 5)
    }

    @Test
    fun `a chapter marked as unread stays unread`() {
        val server = Server()
        val a = Phone(emptySet(), one to chapters(5, 1, 2, 3))
        val b = Phone(emptySet(), one to chapters(5))
        a.sync(server); b.sync(server)
        b.read(one, 2, read = false)
        b.sync(server); a.sync(server); b.sync(server)
        a.readOf(one) shouldContainExactly listOf(1, 3)
        b.readOf(one) shouldContainExactly listOf(1, 3)
    }

    @Test
    fun `removing a manga removes it everywhere and it doesn't come back`() {
        val server = Server()
        val a = Phone(emptySet(), one to chapters(5, 1), two to chapters(5))
        val b = Phone()
        a.sync(server); b.sync(server)
        a.manga.remove(two)
        a.sync(server); b.sync(server); a.sync(server); b.sync(server)
        a.manga.keys shouldContainExactly setOf(one)
        b.manga.keys shouldContainExactly setOf(one)
    }

    @Test
    fun `a manga that someone went on reading isn't lost because it was removed elsewhere`() {
        val server = Server()
        val a = Phone(emptySet(), one to chapters(5, 1))
        val b = Phone(emptySet(), one to chapters(5))
        a.sync(server); b.sync(server)
        a.manga.remove(one)
        b.read(one, 2)
        a.sync(server); b.sync(server); a.sync(server, loads = { chapters(5) })
        b.readOf(one) shouldContainExactly listOf(1, 2)
        a.readOf(one) shouldContainExactly listOf(1, 2)
    }

    @Test
    fun `chapters that aren't loaded yet are waited for, not taken as unread`() {
        val server = Server()
        Phone(emptySet(), one to chapters(5, 1, 2, 3)).sync(server)
        val b = Phone()
        b.sync(server)
        b.manga.getValue(one).size shouldBe 0
        b.sync(server) shouldBe false
        b.manga[one] = chapters(5)
        b.sync(server) shouldBe false
        b.readOf(one) shouldContainExactly listOf(1, 2, 3)
        // Known from now on, so this is someone's wish
        b.read(one, 3, read = false)
        b.sync(server)
        b.readOf(one) shouldContainExactly listOf(1, 2)
    }

    @Test
    fun `a local manga waits for its files`() {
        val server = Server()
        Phone(setOf(local), local to chapters(5, 1, 2)).sync(server)
        val b = Phone()
        b.sync(server)
        b.manga.keys shouldNotContain local
        b.sync(server) shouldBe false
        server.library!!.manga.keys shouldContainExactly setOf(local)

        b.files = setOf(local)
        b.manga[local] = chapters(5, 4)
        b.sync(server)
        b.readOf(local) shouldContainExactly listOf(1, 2, 4)
    }

    @Test
    fun `the place someone stopped at last counts`() {
        val server = Server()
        val a = Phone(emptySet(), one to chapters(5))
        val b = Phone(emptySet(), one to chapters(5))
        a.last[one] = LastRead(1000, 7, 100)
        a.sync(server); b.sync(server)
        b.last[one] shouldBe LastRead(1000, 7, 100)
        b.last[one] = LastRead(2000, 3, 200)
        a.last[one] = LastRead(1000, 9, 150)
        a.sync(server); b.sync(server); a.sync(server)
        a.last[one] shouldBe LastRead(2000, 3, 200)
        b.last[one] shouldBe LastRead(2000, 3, 200)
    }

    @Test
    fun `phones that number the same file differently don't undo each other`() {
        fun file(number: Double, isRead: Boolean) = listOf(Chapter.create().copy(id = 1, url = "/c/1", chapterNumber = number, read = isRead))
        for (numbers in listOf(1.0 to -1.0, -1.0 to 1.0)) {
            val a = Phone(emptySet(), one to file(numbers.first, false))
            val b = Phone(emptySet(), one to file(numbers.second, false))
            val server = Server()
            fun settle() {
                repeat(2) { a.sync(server); b.sync(server) }
                a.sync(server) shouldBe false
                b.sync(server) shouldBe false
            }
            settle()
            b.manga[one] = file(numbers.second, true)
            b.last[one] = LastRead(ChapterKeys(b.manga.getValue(one)).keyOf(b.manga.getValue(one)[0]), 0, 5)
            settle()
            b.manga.getValue(one)[0].read shouldBe true
            if (numbers.first > 0) a.manga.getValue(one)[0].read shouldBe true
            // Once both know it under both names, unread counts everywhere too
            a.manga[one] = file(numbers.first, true)
            settle()
            b.manga.getValue(one)[0].read shouldBe true
            a.manga[one] = file(numbers.first, false)
            settle()
            a.manga.getValue(one)[0].read shouldBe false
        }
    }

    @Test
    fun `a cleared history stays cleared`() {
        val server = Server()
        val a = Phone(emptySet(), one to chapters(5))
        a.last[one] = LastRead(1000, 7, 100)
        a.sync(server)
        a.last.clear()
        a.sync(server) shouldBe true
        a.sync(server) shouldBe false
        server.library!!.manga.getValue(one).last shouldBe null
    }

    @Test
    fun `a history that lost only its newest entry goes back to the one before, on every phone`() {
        val server = Server()
        val a = Phone(emptySet(), one to chapters(5))
        val b = Phone(emptySet(), one to chapters(5))
        a.last[one] = LastRead(2000, 0, 200)
        a.sync(server); b.sync(server)
        a.last[one] = LastRead(1000, 0, 100)
        a.sync(server); b.sync(server); a.sync(server) shouldBe false
        a.last[one] shouldBe LastRead(1000, 0, 100)
        b.last[one] shouldBe LastRead(1000, 0, 100)
    }

    @Test
    fun `a page in a chapter that was finished is not a place to go on`() {
        val server = Server()
        val a = Phone(emptySet(), one to chapters(5))
        val b = Phone(emptySet(), one to chapters(5))
        a.last[one] = LastRead(1000, 7, 200)
        b.read(one, 1)
        a.sync(server); b.sync(server)
        b.last[one] shouldBe LastRead(1000, 0, 200)
    }

    // ---- Categories ----

    @Test
    fun `categories keep the order that was changed last`() {
        val server = Server()
        val a = Phone().apply { categories = listOf("A", "B", "C") }
        val b = Phone()
        a.sync(server); b.sync(server)
        b.categories = listOf("C", "A", "New", "B")
        a.categories = listOf("A", "B", "C", "Mine")
        b.sync(server); a.sync(server); b.sync(server)
        a.categories shouldContainExactly listOf("C", "Mine", "A", "New", "B")
        b.categories shouldContainExactly a.categories
    }

    @Test
    fun `moving, renaming and removing categories reaches the other phone`() {
        val server = Server()
        val a = Phone(emptySet(), one to chapters(1), two to chapters(1)).apply {
            categories = listOf("Fun", "Sad")
            inCategories[one] = setOf("Fun")
            inCategories[two] = setOf("Fun", "Sad")
        }
        val b = Phone()
        a.sync(server); b.sync(server)
        b.inCategories[two] shouldBe setOf("Fun", "Sad")
        // A new name is a new category in the place of the old one
        a.categories = listOf("Joy")
        a.inCategories[one] = setOf("Joy")
        a.inCategories[two] = setOf("Joy")
        a.sync(server); b.sync(server)
        b.categories shouldContainExactly listOf("Joy")
        b.inCategories[one] shouldBe setOf("Joy")
        b.inCategories[two] shouldBe setOf("Joy")
    }

    // ---- The first sync ----

    @Test
    fun `the first sync does what was chosen`() {
        fun phones(choice: FirstSync): Pair<Phone, Server> {
            val server = Server()
            Phone(emptySet(), one to chapters(5, 1)).apply { categories = listOf("A") }.sync(server)
            val b = Phone(emptySet(), two to chapters(5, 2)).apply { categories = listOf("B") }
            b.sync(server, choice)
            return b to server
        }
        phones(FirstSync.TOGETHER).let { (b, server) ->
            b.manga.keys shouldContainExactlyInAnyOrder setOf(one, two)
            b.categories shouldContainExactly listOf("A", "B")
            server.library!!.manga.keys shouldContainExactlyInAnyOrder setOf(one, two)
        }
        phones(FirstSync.PHONE).let { (b, server) ->
            b.manga.keys shouldContainExactly setOf(two)
            server.library!!.manga.keys shouldContainExactly setOf(two)
            server.library!!.categories shouldContainExactly listOf("B")
        }
        phones(FirstSync.SAVED).let { (b, server) ->
            b.manga.keys shouldContainExactly setOf(one)
            server.library!!.manga.keys shouldContainExactly setOf(one)
        }
    }

    @Test
    fun `losing most of a library at once has to be confirmed`() {
        fun library(count: Int) = Library(manga = (1..count).associate { MangaKey(1, "/$it") to SavedManga("$it") })
        losesMuch(library(100), library(40)) shouldBe true
        losesMuch(library(100), library(60)) shouldBe false
        losesMuch(library(10), library(0)) shouldBe false
        losesMuch(library(30), library(0)) shouldBe true
    }

    // ---- Combined manga ----

    @Test
    fun `combined manga are combined on the other phone, and taken apart too`() {
        val server = Server()
        val a = Phone(emptySet(), one to chapters(1), two to chapters(1)).apply { groups = listOf(CombinedGroup(listOf(one, two), two)) }
        val b = Phone()
        a.sync(server); b.sync(server)
        b.groups shouldContainExactly listOf(CombinedGroup(listOf(one, two), two))
        b.groups = emptyList()
        b.sync(server); a.sync(server)
        a.groups shouldBe emptyList()
    }

    // ---- Anything at all ----

    @Test
    fun `a combined manga whose files aren't on the other phone stays combined`() {
        val group = CombinedGroup(listOf(local, one, two), local)
        val a = Phone(setOf(local), one to chapters(1), two to chapters(1), local to chapters(1)).apply { groups = listOf(group) }
        val pair = Phone(setOf(local), one to chapters(1), local to chapters(1)).apply { groups = listOf(CombinedGroup(listOf(local, one))) }
        for ((first, combined) in listOf(a to group, pair to CombinedGroup(listOf(local, one)))) {
            val server = Server()
            val second = Phone()
            first.sync(server)
            second.sync(server)
            second.sync(server) shouldBe false
            first.sync(server) shouldBe false
            first.groups shouldContainExactly listOf(combined)
            // Once its files are there it's combined as well
            second.files = setOf(local)
            second.sync(server)
            second.look(Library()).library.groups shouldContainExactly listOf(combined)
            // And taking it apart there still counts
            second.groups = emptyList()
            second.sync(server) shouldBe true
            first.sync(server)
            first.groups shouldBe emptyList()
        }
    }

    @Test
    fun `whatever happens on three phones, they end up the same and then stay quiet`() {
        repeat(400) { seed ->
            val random = Random(seed)
            val server = Server()
            val catalogue = (1..6).associate { MangaKey(1, "/$it") to random.nextInt(1, 30) }
            val loads = { key: MangaKey -> chapters(catalogue.getValue(key)) }
            val phones = List(3) { Phone() }
            var clock = 1L
            repeat(40) {
                val phone = phones.random(random)
                val key = catalogue.keys.random(random)
                when (random.nextInt(12)) {
                    0, 1, 2 -> phone.manga.getOrPut(key) { loads(key) }
                    3 -> { phone.manga.remove(key); phone.last.remove(key); phone.inCategories.remove(key) }
                    4, 5 -> if (key in phone.manga) {
                        val number = random.nextInt(1, 30)
                        phone.read(key, number)
                        if (number <= phone.manga.getValue(key).size) phone.last[key] = LastRead(number * 1000L, 0, clock++)
                    }
                    6 -> if (key in phone.manga) phone.read(key, random.nextInt(1, 30), read = false)
                    7 -> phone.categories = (phone.categories + "C${random.nextInt(5)}").distinct().shuffled(random)
                    8 -> phone.categories.randomOrNull(random)?.let { if (key in phone.manga) phone.inCategories[key] = setOf(it) }
                    10 -> phone.last.remove(key)
                    9 -> if (phone.manga.size > 1) phone.groups = listOf(CombinedGroup(phone.manga.keys.sortedBy { it.url }.take(2)))
                    else -> phone.sync(server, loads = if (random.nextBoolean()) loads else { _ -> emptyList() })
                }
                // What the app itself keeps in order
                phone.inCategories.replaceAll { _, names -> names.filterTo(HashSet()) { it in phone.categories } }
                phone.groups = phone.groups.filter { group -> group.members.all { it in phone.manga } }
                phone.manga.replaceAll { it, chapters -> if (chapters.isEmpty() && random.nextInt(4) == 0) loads(it) else chapters }
            }
            phones.forEach { phone -> phone.manga.replaceAll { it, chapters -> chapters.ifEmpty { loads(it) } } }
            repeat(3) { phones.forEach { it.sync(server, loads = loads) } }
            phones.forEach { it.sync(server, loads = loads) shouldBe false }
            val looks = phones.map { it.look(Library()).library }
            looks.forEach { it shouldBe looks.first() }
            looks.first() shouldBe server.library
        }
    }

    @Test
    fun `nothing read is ever lost unless someone marked it or removed the manga`() {
        repeat(200) { seed ->
            val random = Random(seed)
            val server = Server()
            val phones = List(3) { Phone(emptySet(), one to chapters(50)) }
            val read = sortedSetOf<Int>()
            repeat(30) {
                val phone = phones.random(random)
                if (random.nextInt(3) == 0) {
                    phone.sync(server)
                } else {
                    val number = random.nextInt(1, 51)
                    read += number
                    phone.read(one, number)
                }
            }
            repeat(2) { phones.forEach { it.sync(server) } }
            phones.forEach { it.readOf(one) shouldContainExactly read.toList() }
        }
    }

    // ---- Chapters ----

    @Test
    fun `chapters of several groups are one chapter, and seasons that count from one again aren't`() {
        fun chapter(id: Long, number: Double, group: String?, read: Boolean) =
            Chapter.create().copy(id = id, url = "/$id", chapterNumber = number, scanlator = group, read = read)

        // Two groups translated it. Reading one of them is reading the chapter, and the other copy is left as it is.
        val copies = listOf(chapter(1, 5.0, "X", true), chapter(2, 5.0, "Y", false))
        ChapterKeys(copies).read.toList() shouldContainExactly listOf(5000L)
        ChapterKeys(copies).changes(chapterSet(5000)) shouldBe emptyMap()
        ChapterKeys(copies.map { it.copy(read = false) }).changes(chapterSet(5000)) shouldBe mapOf(1L to true, 2L to true)
        ChapterKeys(copies).changes(chapterSet()) shouldBe mapOf(1L to false)

        // The first chapters of two seasons
        val seasons = listOf(chapter(1, 1.0, null, true), chapter(2, 1.0, null, false))
        val read = ChapterKeys(seasons).read
        read.size shouldBe 1
        read.toList() shouldNotBe listOf(1000L)
        ChapterKeys(seasons.map { it.copy(read = false) }).changes(read) shouldBe mapOf(1L to true)
    }
}

package runiyomi.account

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import runiyomi.combine.CombinedGroup
import runiyomi.combine.MangaKey
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlin.random.Random

class LibraryFormatTest {

    private val words = "the of girl who sold her shadow iron garden last summer moon dragon little night school king under red river".split(" ")

    /** With names and addresses as long as real ones. */
    private fun library(count: Int, random: Random = Random(1)): Library {
        val categories = List(8) { "Category $it" }
        val manga = (1..count).associate {
            val title = List(random.nextInt(2, 8)) { words.random(random) }.joinToString(" ")
            val sources = listOf(2499283573021220255L, 1998944621602463790L, 4088566215115473619L)
            val read = (1..random.nextInt(1, 200)).map { n -> n * 1000L } + List(random.nextInt(3)) { random.nextInt(200) * 1000L + 500 }
            MangaKey(sources.random(random), "/manga/$it-${title.replace(' ', '-')}") to SavedManga(
                title = title,
                categories = categories.shuffled(random).take(random.nextInt(3)).toSet(),
                read = chapterSet(*read.toLongArray()),
                last = LastRead(read.last(), 0, 1_798_000_000L + random.nextInt(10_000_000)),
                added = 1_700_000_000L / 60 * 60 + random.nextInt(1_000_000) * 60L,
            )
        }
        return Library(
            categories = categories,
            manga = manga,
            groups = listOf(CombinedGroup(manga.keys.take(2), manga.keys.elementAt(1))),
            stores = listOf(SavedStore("https://store.example/index.json", "Store", "S", "key", "https://store.example", null, false, null)),
            sources = mapOf(2499283573021220255L to SavedSource("MangaDex", "en")),
        )
    }

    @Test
    fun `a library comes back the same`() {
        listOf(Library(), library(2), library(300)).forEach { Library.unpack(it.packed()) shouldBe it }
    }

    @Test
    fun `chapters of every kind come back`() {
        val read = chapterSet(0, 1000, 2000, 3000, 7000, 10_500, 12_100, 999_999_000, -1, -77, -4_294_967_296)
        val manga = Library(manga = mapOf(MangaKey(-5, "") to SavedManga("日本語 \uD83D\uDE00", read = read, last = LastRead(-77, 12, 5))))
        Library.unpack(manga.packed()) shouldBe manga
        Library.unpack(manga.packed()).manga.values.single().read.toList() shouldContainExactly read.toList()
    }

    @Test
    fun `the same library is the same file, whatever order it was put together in`() {
        val library = library(100)
        val shuffled = library.copy(manga = library.manga.entries.shuffled(Random(3)).associate { it.toPair() })
        library.packed().contentEquals(shuffled.packed()) shouldBe true
    }

    @Test
    fun `a library is as small as the plan says`() {
        val sizes = listOf(50, 200, 1000, 5000).associateWith { library(it).packed().size }
        println(sizes)
        sizes.getValue(200) shouldBeLessThan 12 * 1024
        sizes.getValue(5000) shouldBeLessThan 256 * 1024
    }

    @Test
    fun `what isn't a library is refused`() {
        shouldThrow<LibraryFormatException> { Library.unpack(ByteArray(0)) }
        shouldThrow<LibraryFormatException> { Library.unpack("no library".toByteArray()) }
        val packed = library(50).packed()
        shouldThrow<LibraryFormatException> { Library.unpack(packed.copyOf(packed.size / 2)) }
        repeat(300) { seed ->
            val random = Random(seed)
            val broken = packed.copyOf().also { bytes -> repeat(5) { bytes[random.nextInt(bytes.size)] = random.nextInt().toByte() } }
            try {
                Library.unpack(broken)
            } catch (_: LibraryFormatException) {
            }
        }
    }

    @Test
    fun `a small file that grows enormously is refused`() {
        val bomb = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { zip -> repeat(300) { zip.write(ByteArray(1 shl 20)) } } }
        shouldThrow<LibraryFormatException> { Library.unpack(bomb.toByteArray()) }
    }

    @Test
    fun `a library from a newer version of the app is left alone`() {
        shouldThrow<NewerLibraryException> { Library.unpack(Library().packed(format = 2)) }
    }

    @Test
    fun `sets of chapters`() {
        val set = chapterSet(5, 1, 3, 3)
        set.toList() shouldContainExactly listOf(1L, 3L, 5L)
        (3L in set) shouldBe true
        (4L in set) shouldBe false
        (set + chapterSet(4, 5)).toList() shouldContainExactly listOf(1L, 3L, 4L, 5L)
        (set - chapterSet(1, 9)).toList() shouldContainExactly listOf(3L, 5L)
        (set intersect chapterSet(1, 2, 5)).toList() shouldContainExactly listOf(1L, 5L)
        set shouldBe chapterSet(1, 3, 5)
    }
}

package runiyomi.local

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test
import tachiyomi.source.local.io.LocalMangaUrl

/** Deleting relies on these never pointing outside the chapter or manga that was chosen. */
class LocalFileNamesTest {

    private val folder = LocalMangaUrl.folderId("content://tree/primary%3AManga")

    @Test
    fun `names that could reach another folder are refused`() {
        listOf("", " ", ".", "..", "/", "a/b", "../a", "a\\b", "a\u0000").forEach {
            LocalMangaUrl.isPlainFileName(it) shouldBe false
            LocalMangaUrl.parse(it) shouldBe null
            LocalMangaUrl.parse("folder-$folder:$it") shouldBe null
        }
        listOf("Naruto", "Chapter 1.cbz", "...", "50% off #2", "進撃の巨人", "a: b").forEach {
            LocalMangaUrl.parse(it) shouldBe (null to it)
            LocalMangaUrl.parse(LocalMangaUrl.create(folder, it)) shouldBe (folder to it)
        }
    }

    @Test
    fun `chapter urls need exactly one manga and one chapter`() {
        LocalMangaUrl.splitChapter("Naruto/Chapter 1.cbz") shouldBe ("Naruto" to "Chapter 1.cbz")
        LocalMangaUrl.splitChapter("folder-$folder:Naruto/*") shouldBe ("folder-$folder:Naruto" to "*")
        listOf("Naruto", "Naruto/", "/Chapter 1", "Naruto/..", "../Naruto", "Naruto/a/b", "", "folder-$folder:/a")
            .forEach { LocalMangaUrl.splitChapter(it) shouldBe null }
    }

    @Test
    fun `the same name in two folders stays two manga`() {
        val other = LocalMangaUrl.folderId("content://tree/1234-5678%3AManga")
        LocalMangaUrl.create(folder, "Naruto") shouldNotBe LocalMangaUrl.create(other, "Naruto")
        LocalMangaUrl.create(null, "Naruto") shouldBe "Naruto"
        LocalMangaUrl.folderId("content://tree/primary%3AManga") shouldBe folder
    }
}

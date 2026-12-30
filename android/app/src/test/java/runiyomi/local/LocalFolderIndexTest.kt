package runiyomi.local

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.source.local.io.LocalFolderIndex
import java.io.File

class LocalFolderIndexTest {

    @TempDir
    lateinit var folder: File

    private val file get() = folder.resolve("covers.jsonl")
    private var searches = 0

    private fun LocalFolderIndex.look(manga: String, modified: Long, cover: String?) = get(manga, modified) {
        searches++
        cover
    }

    @Test
    fun `remembers covers, and that there is none, after a restart`() {
        LocalFolderIndex(file).run {
            look("A", 1, "a.jpg") shouldBe "a.jpg"
            look("B", 1, null) shouldBe null
        }
        LocalFolderIndex(file).run {
            look("A", 1, "other") shouldBe "a.jpg"
            look("B", 1, "other") shouldBe null
        }
        searches shouldBe 2
    }

    @Test
    fun `looks again when the folder changed or its date is unknown`() {
        val index = LocalFolderIndex(file)
        index.look("A", 1, null) shouldBe null
        index.look("A", 2, "a.jpg") shouldBe "a.jpg"
        index.look("B", 0, "b.jpg") shouldBe "b.jpg"
        index.look("B", 0, "c.jpg") shouldBe "c.jpg"
        LocalFolderIndex(file).look("A", 2, "other") shouldBe "a.jpg"
        searches shouldBe 4
    }

    @Test
    fun `a line that was cut off only loses that manga`() {
        LocalFolderIndex(file).look("A", 1, "a.jpg")
        file.appendText("{\"folder\":\"B\",\"mod")
        LocalFolderIndex(file).run {
            look("A", 1, "other") shouldBe "a.jpg"
            look("C", 1, "c.jpg") shouldBe "c.jpg"
        }
        LocalFolderIndex(file).run {
            look("A", 1, "other") shouldBe "a.jpg"
            look("C", 1, "other") shouldBe "c.jpg"
        }
    }

    @Test
    fun `old entries are cleaned up`() {
        val index = LocalFolderIndex(file)
        repeat(500) { index.look("A", it + 1L, "$it.jpg") }
        LocalFolderIndex(file).look("A", 500, "other") shouldBe "499.jpg"
        file.readLines().size shouldBe 1
    }
}

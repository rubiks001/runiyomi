package runiyomi.local

import eu.kanade.tachiyomi.source.model.Filter
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.source.local.filter.AddedFilter
import tachiyomi.source.local.filter.OrderBy
import tachiyomi.source.local.io.LocalAddedDates
import tachiyomi.source.local.io.LocalFile
import tachiyomi.source.local.io.LocalMangaFolder
import java.io.File

class LocalOrderTest {

    @TempDir
    lateinit var folder: File

    private fun manga(name: String, modified: Long): LocalMangaFolder {
        val directory = mockk<LocalFile> {
            every { this@mockk.name } returns name
            every { lastModified } returns modified
        }
        return LocalMangaFolder(name, directory)
    }

    @Test
    fun `the order is kept as chosen, and the usual one isn't kept`() {
        OrderBy.save(OrderBy.DEFAULT) shouldBe ""
        OrderBy.save(null) shouldBe ""
        listOf(true, false).forEach { ascending ->
            val chosen = Filter.Sort.Selection(OrderBy.SIZE, ascending)
            OrderBy.restore(OrderBy.save(chosen)) shouldBe chosen
        }
        listOf("", "nonsense", "9 true", "-1 false").forEach { OrderBy.restore(it) shouldBe OrderBy.DEFAULT }
    }

    @Test
    fun `manga that were there the first time have their own date, later ones the time they appeared`() {
        val file = folder.resolve("added.txt")
        LocalAddedDates(file).update(listOf(manga("Old one", 5), manga("No date", 0)), now = 100) shouldBe
            mapOf("Old one" to 5L, "No date" to 100L)
        // Changing it later doesn't count as adding it
        val all = listOf(manga("Old one", 150), manga("New one", 7))
        LocalAddedDates(file).update(all, now = 200) shouldBe
            mapOf("Old one" to 5L, "No date" to 100L, "New one" to 200L)
        LocalAddedDates(file).update(all, now = 300)["New one"] shouldBe 200L
    }

    @Test
    fun `a filter for the time only leaves out what is older`() {
        val day = 24 * 60 * 60 * 1000L
        AddedFilter.Added.ANY.since(100 * day) shouldBe null
        AddedFilter.Added.WEEK.since(100 * day) shouldBe 93 * day
    }
}

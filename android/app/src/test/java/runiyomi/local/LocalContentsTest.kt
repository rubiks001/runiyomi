package runiyomi.local

import android.net.Uri
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.source.local.io.LocalContents
import tachiyomi.source.local.io.LocalFile
import tachiyomi.source.local.io.LocalFolderIndex
import java.io.File

class LocalContentsTest {

    @TempDir
    lateinit var folder: File

    /** Looks through a manga with these [paths] twice, as the second time is answered from what was remembered. */
    private fun read(vararg paths: String): LocalContents {
        fun list(parent: String): List<LocalFile> = paths.filter { it.startsWith(parent) }
            .groupBy { it.removePrefix(parent).substringBefore('/') }
            .map { (name, inside) ->
                val path = parent + name
                val uri = mockk<Uri> { every { this@mockk.toString() } returns path }
                LocalFile(name, uri, isDirectory = inside.none { it == path }, lastModified = 1, size = 10) { null }
            }

        fun read(index: LocalFolderIndex) = LocalContents.read(list(""), index) { list("${it.uri}/") }

        val file = File(folder, "${paths.contentHashCode()}.jsonl")
        val first = read(LocalFolderIndex(file))
        read(LocalFolderIndex(file)) shouldBe first
        return first
    }

    @Test
    fun `a series of videos has episodes`() {
        read("1.mkv", "2.mkv", "cover.jpg", "2.srt").hasEpisodes shouldBe true
        read("Season 1/1.mp4", "Season 1/poster.png", "Season 1/1.ass").hasEpisodes shouldBe true
        read("Chapter 1/1.jpg", "Special/1.mp4").hasEpisodes shouldBe true
    }

    @Test
    fun `videos between pages are no episodes`() {
        read("Chapter 1/1.jpg", "Chapter 1/2.mp4").run {
            hasVideos shouldBe true
            hasEpisodes shouldBe false
            size shouldBe 20
        }
        read("1.jpg", "2.mp4").hasEpisodes shouldBe false
        read("Chapter 1/1.jpg", "Chapter 2.cbz").hasEpisodes shouldBe false
    }
}

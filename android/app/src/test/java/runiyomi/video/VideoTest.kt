package runiyomi.video

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.util.system.VideoUtil
import java.io.File
import java.io.IOException
import java.io.InputStream

class VideoTest {

    @TempDir
    lateinit var cache: File

    @Test
    fun `videos are known by their extension`() {
        listOf("a.mp4", "A.MP4", "1.2.webm", "x.mkv").forEach { VideoUtil.isVideo(it) shouldBe true }
        listOf(null, "", "mp4", "a.png", "a.gif", "a.mp4.jpg").forEach { VideoUtil.isVideo(it) shouldBe false }
    }

    @Test
    fun `upright videos recorded sideways are upright`() {
        videoRatio(1920, 1080, 0) shouldBe 1920f / 1080
        videoRatio(1920, 1080, 90) shouldBe 1080f / 1920
        videoRatio(1920, 1080, 180) shouldBe 1920f / 1080
        videoRatio(0, 1080, 0) shouldBe null
    }

    @Test
    fun `a video is unpacked once and removed with the chapter`() {
        val videos = UnpackedVideos(cache)
        var opened = 0
        val open = { opened++; "video".byteInputStream() as InputStream }
        videos.get(3, open).readText() shouldBe "video"
        videos.get(3, open).readText() shouldBe "video"
        opened shouldBe 1
        videos.close()
        cache.listFiles().orEmpty().toList().shouldBeEmpty()
        shouldThrow<IOException> { videos.get(3, open) }
    }

    @Test
    fun `half a video is never kept`() {
        val videos = UnpackedVideos(cache)
        val broken = object : InputStream() {
            override fun read(): Int = throw IOException("broken")
        }
        shouldThrow<IOException> { videos.get(0) { broken } }
        videos.get(0) { "whole".byteInputStream() }.readText() shouldBe "whole"
    }

    @Test
    fun `only leftovers from before are cleaned`() {
        val old = cache.resolve("chapter-1").apply { mkdirs(); resolve("0").writeText("x"); setLastModified(1000) }
        val new = cache.resolve("chapter-2").apply { mkdirs() }
        UnpackedVideos.clean(cache, olderThan = 2000)
        old.exists() shouldBe false
        new.exists() shouldBe true
    }
}

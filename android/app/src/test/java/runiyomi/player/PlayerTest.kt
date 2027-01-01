package runiyomi.player

import android.content.Context
import android.net.Uri
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PlayerTest {

    @TempDir
    lateinit var folder: File

    private fun episode(url: String, file: String, index: Int = 0, count: Int = 1) =
        Episode(1, url, file, file, mockk<Uri>(), emptyList(), index, count)

    private fun videos(vararg names: String) = getVideosToWatch(names.toList()) { it }

    @Test
    fun `times are easy to read`() {
        formatTime(0) shouldBe "0:00"
        formatTime(65) shouldBe "1:05"
        formatTime(3665) shouldBe "1:01:05"
        formatTime(-3) shouldBe "0:00"
    }

    @Test
    fun `speeds are easy to read`() {
        listOf(100, 150, 125, 25, 200).map(::formatSpeed) shouldBe listOf("1x", "1.5x", "1.25x", "0.25x", "2x")
    }

    @Test
    fun `subtitles belong to the video with the same name`() {
        matchSubtitle("Episode 1.mkv", "Episode 1.srt")?.second shouldBe ""
        matchSubtitle("Episode 1.mkv", "episode 1.en.ass")?.second shouldBe "en"
        matchSubtitle("Episode 1.mkv", "Episode 1 [English].vtt")?.second shouldBe "English"
        matchSubtitle("Episode 1.mkv", "Episode 10.srt") shouldBe null
        matchSubtitle("Episode 1.mkv", "Episode 2.srt") shouldBe null
        matchSubtitle("Episode 1.mkv", "Episode 1.jpg") shouldBe null
    }

    @Test
    fun `languages are told from other words`() {
        listOf("en", "pt-BR", "eng").forEach { isLanguage(it) shouldBe true }
        listOf("", "signs", "forced").forEach { isLanguage(it) shouldBe false }
    }

    @Test
    fun `a folder of videos is watched in order`() {
        videos("Ep 10.mkv", "Ep 2.mkv", "Ep 2.srt", "poster.jpg", ".hidden.mp4") shouldBe listOf("Ep 2.mkv", "Ep 10.mkv")
    }

    @Test
    fun `a folder with pages is read`() {
        videos("1.jpg", "2.mp4", "3.PNG").shouldBeEmpty()
        videos("notes.txt").shouldBeEmpty()
    }

    @Test
    fun `only local videos are episodes`() {
        isEpisodeUrl("Show/Episode 1.mkv") shouldBe true
        isEpisodeUrl("folder-0123456789ab:Show/1.mp4") shouldBe true
        isEpisodeUrl("Show/Chapter 1.cbz") shouldBe false
        isEpisodeUrl("Show/*") shouldBe false
        isEpisodeUrl("/manga/1.mp4") shouldBe false
        isEpisodeUrl("https://example.org/1.mp4") shouldBe false
    }

    @Test
    fun `an episode is watched near its end`() {
        isWatched(94_000, 100_000, 95) shouldBe false
        isWatched(95_000, 100_000, 95) shouldBe true
        isWatched(100_000, 100_000, 100) shouldBe false
        isWatched(0, 0, 95) shouldBe false
    }

    @Test
    fun `an episode of its own keeps its seconds and starts over once watched`() {
        val episode = episode("Show/1.mkv", "1.mkv")
        getProgress(episode, 61, isWatched = false, following = null) shouldBe Progress(61, false, null)
        getProgress(episode, 1300, isWatched = true, following = null) shouldBe Progress(0, true, null)
    }

    @Test
    fun `a season continues with the next video and is read after the last`() {
        val first = episode("Show/Season 1", "1.mkv", index = 0, count = 2)
        val last = episode("Show/Season 1", "2.mkv", index = 1, count = 2)
        getProgress(first, 61, false, "2.mkv") shouldBe Progress(0, false, EpisodePositions.Position("1.mkv", 61))
        getProgress(first, 1300, true, "2.mkv") shouldBe Progress(1, false, EpisodePositions.Position("2.mkv", 0))
        getProgress(last, 1300, true, null) shouldBe Progress(0, true, null)
    }

    @Test
    fun `a folder with one video isn't taken for the video itself`() {
        episode("Show/Episode 1", "video.mkv").isWholeChapter shouldBe false
        episode("Show/video.mkv", "video.mkv").isWholeChapter shouldBe true
    }

    @Test
    fun `positions in folders are kept`() {
        val context = mockk<Context> { every { filesDir } returns folder }
        val position = EpisodePositions.Position("2.mkv", 95)
        EpisodePositions(context).set("Show/Season 1", position)
        EpisodePositions(context).get("Show/Season 1") shouldBe position
        EpisodePositions(context).set("Show/Season 1", null)
        EpisodePositions(context).get("Show/Season 1") shouldBe null
    }

    @Test
    fun `the picture is as large as asked for`() {
        // A wide video on an upright phone
        getPictureSize(100f, 200f, 2f, PictureFit.FIT) shouldBe (100f to 50f)
        getPictureSize(100f, 200f, 2f, PictureFit.FILL) shouldBe (400f to 200f)
        getPictureSize(100f, 200f, 2f, PictureFit.STRETCH) shouldBe (100f to 200f)
        // An upright video on a phone on its side
        getPictureSize(200f, 100f, 0.5f, PictureFit.FIT) shouldBe (50f to 100f)
        getPictureSize(200f, 100f, 0.5f, PictureFit.FILL) shouldBe (200f to 400f)
    }

    @Test
    fun `the sides leave room for the middle`() {
        listOf(0.1f, 0.5f, 0.9f).map(::sideOf) shouldBe listOf(Side.LEFT, Side.CENTER, Side.RIGHT)
    }

    @Test
    fun `The folder of a file is shown like in a file manager`() {
        folderOf("/storage/emulated/0/Movies/Trips/Film.mp4") shouldBe "Movies/Trips"
        folderOf("/storage/emulated/0/Film.mp4") shouldBe ""
        folderOf("/storage/1A2B-3C4D/Movies/Film.mp4") shouldBe "1A2B-3C4D/Movies"
        folderOf("primary:Runi/local/Film: The end.mp4") shouldBe "Runi/local"
        folderOf("primary:Film.mp4") shouldBe ""
        folderOf("1A2B-3C4D:Movies/Film.mp4") shouldBe "1A2B-3C4D/Movies"
        folderOf("1A2B-3C4D:Film.mp4") shouldBe "1A2B-3C4D"
        folderOf("raw:/storage/emulated/0/Download/Film.mp4") shouldBe "Download"
        folderOf("msf:1000") shouldBe null
        folderOf("1000") shouldBe null
    }

    @Test
    fun `The type says the format and what is in it`() {
        describeType("Film.mp4", "video/avc") shouldBe "MP4 · H.264"
        describeType("Film.mkv", null) shouldBe "MKV"
        describeType("Film", "video/x-unknown") shouldBe "UNKNOWN"
        describeType("A film. The end", null) shouldBe null
        describeType(null, null) shouldBe null
    }

    @Test
    fun `A folder only goes with its video if nothing else is in it`() {
        isAloneIn("Film.mp4", listOf("Film.mp4", "Film.en.srt", ".nomedia")) shouldBe true
        isAloneIn("Film.mp4", listOf("Film.mp4", "Notes.pdf")) shouldBe false
        isAloneIn("Film.mp4", listOf("Film.mp4", "Other.srt")) shouldBe false
    }
}

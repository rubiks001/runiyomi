package runiyomi.local

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.chapter.service.ChapterRecognition
import tachiyomi.domain.chapter.service.missingChaptersCount
import tachiyomi.source.local.io.localChapterNumber

@Execution(ExecutionMode.CONCURRENT)
class LocalChapterNumberTest {

    @Test
    fun `A date is not a chapter number`() {
        listOf("1905-11-26", "1905.11.05", "2024_1_7", "Nemo 1905-10-15", "1905-10-15 The first night").forEach {
            localChapterNumber("Little Nemo", it) shouldBe -2.0
        }
    }

    @Test
    fun `The number next to a date still counts`() {
        localChapterNumber("Show", "2024-01-07 Ch. 12") shouldBe 12.0
        localChapterNumber("Show", "Episode 3 (2024-01-07)") shouldBe 3.0
    }

    @Test
    fun `Other names are read as before`() {
        localChapterNumber("Show", "Ep.03 The Price of Being 75") shouldBe 3.0
        localChapterNumber("Show", "Chapter 1905.11") shouldBe 1905.11
        localChapterNumber("Show", "1905-13-40") shouldBe ChapterRecognition.parseChapterNumber("Show", "1905-13-40", -1.0)
        localChapterNumber("Show", "Afterword") shouldBe -1.0
    }

    @Test
    fun `Chapters without a number are never missing`() {
        listOf(-2.0, -2.0, -1.0).missingChaptersCount() shouldBe 0
        listOf(-2.0, 1.0, 2.0, 4.0).missingChaptersCount() shouldBe 1
    }
}

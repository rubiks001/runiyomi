package runiyomi.stats

import android.content.Context
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

class ReadingLogTest {

    @TempDir
    lateinit var files: File

    private val log by lazy { ReadingLog(mockk<Context> { every { filesDir } returns files }) }

    private fun at(year: Int, month: Int = 6, day: Int = 1): Instant =
        ZonedDateTime.of(year, month, day, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toKotlinInstant()

    @Test
    fun `keeps every time in its year`(): Unit = runBlocking {
        log.add(1, 10, at(2027, 1, 1), 60_000)
        log.add(1, 10, at(2027, 12, 31), 90_500)
        log.add(2, 20, at(2028, 1, 1), 60_000)
        log.getYear(2027) shouldBe listOf(
            ReadingLog.Entry(at(2027, 1, 1), 1, 10, 60),
            ReadingLog.Entry(at(2027, 12, 31), 1, 10, 90),
        )
        log.getYear(2028).map { it.mangaId } shouldBe listOf(2L)
        log.getYear(2026) shouldBe emptyList()
    }

    @Test
    fun `leaves out chapters that were only opened`(): Unit = runBlocking {
        log.add(1, 10, at(2027), 4_999)
        log.getYear(2027) shouldBe emptyList()
    }

    @Test
    fun `forgets what is removed from the history`(): Unit = runBlocking {
        log.add(1, 10, at(2027), 60_000)
        log.add(1, 11, at(2028), 60_000)
        log.add(2, 20, at(2027), 60_000)
        log.add(2, 21, at(2027), 60_000)
        log.removeManga(1)
        log.removeChapter(20)
        log.getYear(2027).map { it.chapterId } shouldBe listOf(21L)
        log.getYear(2028) shouldBe emptyList()
        log.clear()
        log.getYear(2027) shouldBe emptyList()
        File(files, "reading").exists() shouldBe false
    }

    @Test
    fun `skips a line that was cut off`(): Unit = runBlocking {
        log.add(1, 10, at(2027), 60_000)
        File(files, "reading/2027.txt").appendText("18000 2\n")
        log.add(3, 30, at(2027), 60_000)
        log.getYear(2027).map { it.mangaId } shouldBe listOf(1L, 3L)
    }
}

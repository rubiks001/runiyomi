package runiyomi.reading

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class TimeLeftTest {

    private fun chapter(id: Long, number: Double = id.toDouble(), read: Boolean = false) =
        Chapter.create().copy(id = id, chapterNumber = number, read = read)

    private val readFour = (1L..4L).map { chapter(it, read = true) }

    @Test
    fun `goes by how long this manga's chapters took`() {
        val spent = mapOf(1L to 4.minutes, 2L to 5.minutes, 3L to 6.minutes, 4L to 2.hours)
        val chapters = readFour + chapter(5) + chapter(6)
        // The one with the phone lying around doesn't change much
        estimateTimeLeft(chapters, spent) { error("not needed") } shouldBe 12.minutes
    }

    @Test
    fun `goes by other manga until enough was read of this one`() {
        val spent = mapOf(1L to 30.minutes)
        val chapters = listOf(chapter(1, read = true), chapter(2), chapter(3))
        estimateTimeLeft(chapters, spent) { listOf(3.minutes, 4.minutes, 5.minutes, 1.seconds) } shouldBe 8.minutes
        // Better than nothing
        estimateTimeLeft(chapters, spent) { emptyList() } shouldBe 60.minutes
    }

    @Test
    fun `says nothing if it can't know, or if nothing is left`() {
        estimateTimeLeft(listOf(chapter(1)), emptyMap()) { emptyList() } shouldBe null
        estimateTimeLeft(readFour, readFour.associate { it.id to 5.minutes }) { emptyList() } shouldBe null
    }

    @Test
    fun `the same chapter from several groups counts once, and not at all when one of them was read`() {
        val spent = readFour.associate { it.id to 10.minutes }
        val chapters = readFour + chapter(5, number = 5.0) + chapter(6, number = 5.0) + chapter(7, number = 4.0)
        estimateTimeLeft(chapters, spent) { emptyList() } shouldBe 10.minutes
        // Without a number they can't be told to be the same
        estimateTimeLeft(readFour + chapter(5, -1.0) + chapter(6, -1.0), spent) { emptyList() } shouldBe 20.minutes
    }

    @Test
    fun `what was read of a chapter comes off, but some of it is always left`() {
        val spent = readFour.associate { it.id to 10.minutes }
        estimateTimeLeft(readFour + chapter(5), spent + (5L to 4.minutes)) { emptyList() } shouldBe 6.minutes
        estimateTimeLeft(readFour + chapter(5), spent + (5L to 2.hours)) { emptyList() } shouldBe 1.minutes
    }

    @Test
    fun `is rounded more the longer it is`() {
        fun check(time: Duration, expected: Duration) = time.rounded() shouldBe expected
        check(20.seconds, 1.minutes)
        check(7.minutes + 40.seconds, 7.minutes)
        check(33.minutes, 35.minutes)
        check(3.hours + 20.minutes, 3.hours + 30.minutes)
        check(61.hours + 40.minutes, 62.hours)
    }
}

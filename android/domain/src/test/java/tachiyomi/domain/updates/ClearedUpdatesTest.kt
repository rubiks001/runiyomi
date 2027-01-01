package tachiyomi.domain.updates

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import tachiyomi.domain.updates.interactor.foundAfter
import tachiyomi.domain.updates.model.UpdatesWithRelations
import kotlin.time.Instant

class ClearedUpdatesTest {

    private fun update(id: Long, foundAt: Long) = mockk<UpdatesWithRelations> {
        every { chapterId } returns id
        every { dateFetch } returns Instant.fromEpochMilliseconds(foundAt)
    }

    private val updates = listOf(update(3, 3_000), update(2, 2_000), update(1, 1_000))

    @Test
    fun `all of them are shown until the list is cleared`() {
        updates.foundAfter(0).map { it.chapterId } shouldBe listOf(3L, 2L, 1L)
    }

    @Test
    fun `only what is found after clearing comes back`() {
        updates.foundAfter(2_000).map { it.chapterId } shouldBe listOf(3L)
        updates.foundAfter(9_000) shouldBe emptyList()
    }
}

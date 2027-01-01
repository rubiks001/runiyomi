package runiyomi.account

import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/** When the account page asks the website what is saved. The website only answers so many questions a day. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountLooksTest {

    private val signedIn = MutableSharedFlow<Boolean>()
    private val lastSync = MutableSharedFlow<Long>()

    private fun looks(happens: suspend () -> Unit): List<Long> {
        val seen = mutableListOf<Long>()
        runTest(UnconfinedTestDispatcher()) {
            val job = launch { looksAtAccount(signedIn, lastSync).toList(seen) }
            happens()
            job.cancel()
        }
        return seen
    }

    @Test
    fun `One sync is one question, however often its time is reported`() {
        looks {
            signedIn.emit(true)
            listOf(0L, 0L, 500L, 500L, 500L).forEach { lastSync.emit(it) }
        } shouldBe listOf(500L)
    }

    @Test
    fun `The next sync asks again`() {
        looks {
            signedIn.emit(true)
            listOf(500L, 900L).forEach { lastSync.emit(it) }
        } shouldBe listOf(500L, 900L)
    }

    @Test
    fun `Nobody signed in, nothing to ask`() {
        looks {
            signedIn.emit(false)
            lastSync.emit(500L)
        } shouldBe emptyList()
    }
}

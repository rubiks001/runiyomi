package runiyomi.moment

import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class ConnectionMomentsTest {

    private fun changes(vararg steps: Pair<Boolean, Int>) = flow {
        steps.forEach { (isConnected, seconds) ->
            emit(isConnected)
            delay(seconds.seconds)
        }
    }.changes()

    @Test
    fun `it tells when the connection is lost and when it is back`() = runTest {
        changes(true to 10, false to 10, true to 10).toList() shouldBe listOf(false, true)
    }

    @Test
    fun `how it is when the app opens isn't a change`() = runTest {
        changes(false to 10).toList() shouldBe emptyList()
        changes(true to 10, true to 10).toList() shouldBe emptyList()
    }

    @Test
    fun `going from Wi-Fi to mobile data isn't worth a word`() = runTest {
        changes(true to 10, false to 1, true to 10).toList() shouldBe emptyList()
    }
}

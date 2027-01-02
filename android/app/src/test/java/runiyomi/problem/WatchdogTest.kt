package runiyomi.problem

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** Noticing that the app's screen stopped answering. */
class WatchdogTest {

    private var now = 0L
    private var looks = 0
    private var question: (() -> Unit)? = null
    private var works = true
    private val frozen = mutableListOf<Watchdog.Freeze>()

    private val watchdog = Watchdog(
        ask = { answer -> if (works) answer() else question = answer },
        look = { "stack ${++looks}" },
        onFreeze = { frozen += it },
    )

    private fun pass(seconds: Int) = repeat(seconds * 1000 / Watchdog.PERIOD.toInt()) {
        now += Watchdog.PERIOD
        watchdog.check(now)
    }

    @Test
    fun `Nothing is looked at while the screen answers`() {
        pass(60)
        frozen.shouldBeEmpty()
        looks shouldBe 0
    }

    @Test
    fun `A short wait is not a freeze`() {
        pass(5)
        works = false
        pass(4)
        works = true
        question?.invoke()
        pass(5)
        frozen.shouldBeEmpty()
    }

    @Test
    fun `A freeze is written down while it lasts, as the app may be closed any moment`() {
        pass(5)
        works = false
        pass(7)
        frozen shouldHaveSize 1
        frozen.last().isOver shouldBe false
        frozen.last().stacks shouldBe listOf("stack 1", "stack 2")
    }

    @Test
    fun `How long it took is known when it's over`() {
        works = false
        pass(8)
        works = true
        question?.invoke()
        pass(1)
        frozen.last().isOver shouldBe true
        frozen.last().seconds shouldBe 8
        // And then it starts anew
        val before = frozen.size
        pass(30)
        frozen shouldHaveSize before
    }

    @Test
    fun `It doesn't look all the time during a long one`() {
        works = false
        pass(300)
        frozen.last().stacks shouldHaveSize Watchdog.LOOKS.size
    }

    @Test
    fun `When the whole app was put to sleep it isn't the screen's fault`() {
        works = false
        pass(2)
        now += 600_000
        watchdog.check(now)
        pass(4)
        frozen.shouldBeEmpty()
    }

    @Test
    fun `What was going on before the app was left doesn't count`() {
        works = false
        pass(4)
        watchdog.rest()
        now += 1000
        pass(4)
        frozen.shouldBeEmpty()
    }
}

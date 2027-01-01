package runiyomi.update

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class AppUpdateTimesTest {
    private val times = AppUpdateTimes()

    @Test
    fun `it looks at once when the app starts`() {
        times.untilNextLook(5.seconds) shouldBe 0.seconds
    }

    @Test
    fun `it looks again when someone comes back, but not after a moment away`() {
        times.looked(0.seconds, worked = true)
        times.opened(2.minutes)
        times.untilNextLook(2.minutes) shouldBe 6.hours - 2.minutes
        times.opened(11.minutes)
        times.untilNextLook(11.minutes) shouldBe 0.seconds
    }

    @Test
    fun `it looks every six hours while the app stays open`() {
        times.looked(1.hours, worked = true)
        times.untilNextLook(3.hours) shouldBe 4.hours
        times.untilNextLook(8.hours) shouldBe 0.seconds
    }

    @Test
    fun `without internet it tries again soon, and at once when someone comes back`() {
        times.looked(0.seconds, worked = false)
        times.untilNextLook(10.seconds) shouldBe 50.seconds
        times.opened(10.seconds)
        times.untilNextLook(10.seconds) shouldBe 0.seconds
        // Less and less often while it stays that way
        repeat(3) { times.looked(0.seconds, worked = false) }
        times.untilNextLook(0.seconds) shouldBe 8.minutes
        repeat(20) { times.looked(0.seconds, worked = false) }
        times.untilNextLook(0.seconds) shouldBe 6.hours
        times.looked(0.seconds, worked = true)
        times.looked(0.seconds, worked = false)
        times.untilNextLook(0.seconds) shouldBe 1.minutes
    }

    @Test
    fun `a version that was shown doesn't come back every time the app is opened`() {
        times.mayShow("0.17.0", 0.seconds) shouldBe true
        times.shown("0.17.0", 0.seconds)
        times.mayShow("0.17.0", 1.hours) shouldBe false
        times.mayShow("0.17.0", 6.hours) shouldBe true
        times.mayShow("0.18.0", 1.hours) shouldBe true
    }
}

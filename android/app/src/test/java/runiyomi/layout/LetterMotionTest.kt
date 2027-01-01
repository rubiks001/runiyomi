package runiyomi.layout

import androidx.compose.ui.unit.dp
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.math.abs

class LetterMotionTest {

    @Test
    fun `the letters stand still in every layout while nothing is touched`() {
        AppLayout.entries.forEach { layout ->
            (-10..10).forEach {
                val motion = layout.letterMotion(it.toFloat(), wave = 0f)
                abs(motion.away.value) shouldBe 0f
                motion.scale shouldBe 1f
                abs(motion.turn) shouldBe 0f
                motion.alpha shouldBe 1f
            }
        }
    }

    @Test
    fun `the letter at the finger stands out in every layout, and those far away don't move`() {
        AppLayout.entries.forEach { layout ->
            layout.letterMotion(0f, wave = 1f).scale shouldBeGreaterThan 1.2f
            layout.letterMotion(12f, wave = 1f).away.value shouldBeLessThan 0.01f
        }
    }

    @Test
    fun `every layout moves in its own way`() {
        val looks = AppLayout.entries.map { layout ->
            listOf(0f, 1f, 3f).map { layout.letterMotion(it, wave = 1f).run { listOf(away.value, scale, turn, alpha) } }
        }
        looks.distinct().size shouldBe AppLayout.entries.size
        AppLayout.entries.map { it.handleStyle }.distinct().size shouldBe AppLayout.entries.size
    }

    @Test
    fun `it never becomes invisible or leaves the page while it swings`() {
        AppLayout.entries.forEach { layout ->
            (-20..20).forEach {
                val motion = layout.letterMotion(it / 2f, wave = 1.4f)
                motion.alpha shouldBeGreaterThan 0.05f
                (motion.away < 80.dp) shouldBe true
            }
        }
    }
}

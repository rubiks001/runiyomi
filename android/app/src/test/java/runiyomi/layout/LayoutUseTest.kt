package runiyomi.layout

import eu.kanade.domain.ui.UiPreferences
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore

class LayoutUseTest {

    private fun usedOn(vararg days: Long) = days.fold(LayoutUse()) { use, day -> use.usedOn(day) }

    @Test
    fun `a day counts once, however often the app is opened`() {
        usedOn(100, 100, 100, 101).days shouldBe 2
    }

    @Test
    fun `a clock that is set back doesn't count days again`() {
        usedOn(100, 101, 99, 100, 101) shouldBe usedOn(100, 101)
    }

    @Test
    fun `it takes two weeks and a few days of use to know a layout`() {
        LayoutUse().isKnown shouldBe false
        // Every day for less than two weeks
        usedOn(*LongArray(14) { 100L + it }).isKnown shouldBe false
        usedOn(*LongArray(15) { 100L + it }).isKnown shouldBe true
        // Hardly ever, over a long time
        usedOn(100, 130, 160).isKnown shouldBe false
        // Every third day
        usedOn(*LongArray(7) { 100L + it * 3 }).isKnown shouldBe true
    }

    @Test
    fun `a new rating replaces the old one`() {
        val first = usedOn(100).rated(3).copy(isSent = true)
        val second = first.rated(5)
        second.cubes shouldBe 5
        second.mark shouldBe first.mark
        second.isSent shouldBe false
        second.wasAsked shouldBe true
    }

    @Test
    fun `ratings of two layouts can't be put together`() {
        LayoutUse().rated(4).mark shouldNotBe LayoutUse().rated(4).mark
    }

    @Test
    fun `an update keeps the layout of whoever never chose one`() {
        fun layoutAfter(lastVersionCode: Int, chosen: AppLayout? = null): AppLayout? {
            val preferences = UiPreferences(InMemoryPreferenceStore())
            chosen?.let(preferences.appLayout::set)
            LayoutRatings.keepLayout(lastVersionCode, preferences)
            return preferences.appLayout.run { if (isSet()) get() else null }
        }
        layoutAfter(53) shouldBe AppLayout.CLASSIC
        layoutAfter(53, chosen = AppLayout.GLASS) shouldBe AppLayout.GLASS
        // New to the app
        layoutAfter(0) shouldBe null
    }

    @Test
    fun `it can be stored and read, also when a later version knows more`() {
        val use = usedOn(100, 101).rated(4)
        val json = Json { ignoreUnknownKeys = true }
        json.decodeFromString<LayoutUse>(json.encodeToString(use)) shouldBe use
        json.decodeFromString<LayoutUse>("""{"days":3,"mood":"good"}""") shouldBe LayoutUse(days = 3)
    }
}

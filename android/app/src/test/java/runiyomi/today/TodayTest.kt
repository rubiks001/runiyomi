package runiyomi.today

import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.ui.UiPreferences
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import runiyomi.account.AccountRefusal
import runiyomi.layout.AppLayout
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import java.io.IOException
import java.time.LocalDate

/** What the website says each day: the layout for new users, and short questions that are asked once. */
class TodayTest {

    private val day = LocalDate.of(2027, 1, 10)
    private val tea = Survey(1, "choice", "Tea or coffee?", listOf("Tea", "Coffee"), ends = "2027-01-15")
    private val cubes = Survey(2, "cubes", "How do you like it?", ends = "2027-01-20")

    private val website = mockk<TodayWebsite>(relaxed = true)
    private val store = InMemoryPreferenceStore()
    private val ui = UiPreferences(store)
    private val base = mockk<BasePreferences> { every { shownOnboardingFlow } returns store.getBoolean("shown", true) }
    private val json = Json { ignoreUnknownKeys = true }
    private val today by lazy { Today(store, ui, base, website, json) }

    @BeforeEach
    fun setUp() {
        coEvery { website.load(any()) } returns News("GLASS", listOf(tea, cubes))
    }

    @Test
    fun `The website is asked once a day`() = runTest {
        today.refresh(day, "en")
        today.refresh(day, "en")
        coVerify(exactly = 1) { website.load("en") }
        today.refresh(day.plusDays(1), "en")
        coVerify(exactly = 2) { website.load("en") }
    }

    @Test
    fun `Another language is asked for at once`() = runTest {
        today.refresh(day, "en")
        today.refresh(day, "de")
        coVerify(exactly = 1) { website.load("de") }
    }

    @Test
    fun `Without a connection it tries again the next time, and keeps what it knew`() = runTest {
        today.refresh(day, "en")
        coEvery { website.load(any()) } throws IOException()
        today.refresh(day.plusDays(1), "en")
        today.toAsk(day.plusDays(1)) shouldBe tea
        coEvery { website.load(any()) } returns News()
        today.refresh(day.plusDays(1), "en")
        today.toAsk(day.plusDays(1)) shouldBe null
    }

    @Test
    fun `A question is asked once, and the next one after it`() = runTest {
        today.refresh(day, "en")
        today.toAsk(day) shouldBe tea
        today.skip(tea)
        today.toAsk(day) shouldBe cubes
        today.answer(cubes, 4, "en")
        today.toAsk(day) shouldBe null
        // Also when the website still lists it
        today.refresh(day.plusDays(1), "en")
        today.toAsk(day.plusDays(1)) shouldBe null
    }

    @Test
    fun `Nobody is asked what is over, what this version doesn't know, or when they don't want to`() = runTest {
        coEvery { website.load(any()) } returns News(surveys = listOf(Survey(3, "drawing", "Draw a cat"), tea))
        today.refresh(day, "en")
        today.toAsk(day) shouldBe tea
        today.toAsk(LocalDate.of(2027, 1, 16)) shouldBe null
        ui.askSurveys.set(false)
        today.toAsk(day) shouldBe null
        ui.askSurveys.set(true)
        base.shownOnboardingFlow.set(false)
        today.toAsk(day) shouldBe null
    }

    @Test
    fun `An answer waits for a connection and is sent once`() = runTest {
        coEvery { website.send(any()) } throws IOException()
        today.answer(tea, 2, "de")
        today.send()
        coEvery { website.send(any()) } returns Unit
        today.send()
        today.send()
        coVerify(exactly = 2) { website.send(match { it.survey == 1 && it.answer == 2 && it.lang == "de" }) }
    }

    @Test
    fun `An answer that isn't taken any more is dropped, but not one that came too early`() = runTest {
        today.answer(tea, 1, "en")
        coEvery { website.send(any()) } throws AccountRefusal("everyone", 429, null)
        today.send()
        coEvery { website.send(any()) } throws AccountRefusal("over", 409, null)
        today.send()
        today.send()
        coVerify(exactly = 2) { website.send(any()) }
    }

    @Test
    fun `Answers to two questions can't be put together`() = runTest {
        val marks = mutableListOf<String>()
        coEvery { website.send(any()) } answers { marks += firstArg<SurveyAnswer>().mark }
        today.answer(tea, 1, "en")
        today.answer(cubes, 1, "en")
        today.send()
        marks.size shouldBe 2
        marks[0] shouldNotBe marks[1]
    }

    @Test
    fun `The layout for new users is one that this version has`() = runTest {
        today.startLayout() shouldBe null
        today.refresh(day, "en")
        today.startLayout() shouldBe AppLayout.GLASS
        coEvery { website.load(any()) } returns News("HOLOGRAM")
        today.refresh(day.plusDays(1), "en")
        today.startLayout() shouldBe null
    }
}

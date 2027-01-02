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
    fun `The website says how soon it can be asked again`() = runTest {
        coEvery { website.load(any()) } returns News(again = 900)
        today.refresh(day, "en", now = 0)
        today.refresh(day, "en", now = 899_000)
        coVerify(exactly = 1) { website.load(any()) }
        today.refresh(day, "en", now = 900_000)
        coVerify(exactly = 2) { website.load(any()) }
        // Whatever it says, it isn't asked all the time
        coEvery { website.load(any()) } returns News(again = 0)
        today.refresh(day, "en", now = 2_000_000)
        today.refresh(day, "en", now = 2_100_000)
        coVerify(exactly = 3) { website.load(any()) }
    }

    @Test
    fun `A connection that comes back is used at once, but a website that says no gets a rest`() = runTest {
        coEvery { website.load(any()) } throws IOException()
        today.refresh(day, "en", now = 0)
        today.refresh(day, "en", now = 60_000)
        coVerify(exactly = 2) { website.load(any()) }
        coEvery { website.load(any()) } throws AccountRefusal("503", 503)
        today.refresh(day, "en", now = 120_000)
        today.refresh(day, "en", now = 180_000)
        coVerify(exactly = 3) { website.load(any()) }
    }

    @Test
    fun `Whoever turned messages off sees none, and sees them when they are on again`() = runTest {
        val message = Message(1, "Hello", "We are back.")
        coEvery { website.load(any()) } returns News(messages = listOf(message))
        today.refresh(day, "en")
        ui.showMessages.set(false)
        today.toShow() shouldBe null
        ui.showMessages.set(true)
        today.toShow() shouldBe message
    }

    @Test
    fun `A message is shown once, the oldest first`() = runTest {
        val (first, second) = Message(1, "Hello", "We are back.") to Message(2, "News", "Look here.", "https://example.com")
        coEvery { website.load(any()) } returns News(messages = listOf(first, second))
        today.refresh(day, "en")
        today.toShow() shouldBe first
        today.shown(first)
        today.toShow() shouldBe second
        today.shown(second)
        today.toShow() shouldBe null
        today.refresh(day.plusDays(1), "en")
        today.toShow() shouldBe null
    }

    @Test
    fun `A message waits until someone new has set up the app, and leads only to safe places`() = runTest {
        base.shownOnboardingFlow.set(false)
        coEvery { website.load(any()) } returns News(messages = listOf(Message(1, "Hello", "We are back.", "javascript:alert(1)")))
        today.refresh(day, "en")
        today.toShow() shouldBe null
        base.shownOnboardingFlow.set(true)
        today.toShow()?.safeLink shouldBe null
        Message(1, "", "", "https://example.com").safeLink shouldBe "https://example.com"
    }

    @Test
    fun `Another language is asked for at once`() = runTest {
        today.refresh(day, "en")
        today.refresh(day, "de")
        coVerify(exactly = 1) { website.load("de") }
    }

    @Test
    fun `Whoever sends a message sees it at once`() = runTest {
        coEvery { website.load(any()) } returns News(again = 900)
        today.refresh(day, "en", now = 0)
        val hello = Message(1, "Hello", "We are back.")
        coEvery { website.load(any()) } returns News(messages = listOf(hello), again = 900)
        today.forget()
        today.refresh(day, "en", now = 1_000)
        today.toShow() shouldBe hello
        // After that it rests as usual
        today.refresh(day, "en", now = 2_000)
        coVerify(exactly = 2) { website.load(any()) }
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

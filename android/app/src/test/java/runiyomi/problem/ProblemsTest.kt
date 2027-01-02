package runiyomi.problem

import eu.kanade.domain.ui.UiPreferences
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import runiyomi.account.AccountRefusal
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.i18n.MR

/** Reporting a problem from the app, and hearing when it's fixed. */
class ProblemsTest {

    private val website = mockk<ProblemWebsite>(relaxed = true)
    private val store = InMemoryPreferenceStore()
    private val problems = Problems(store, website, UiPreferences(store), Json { ignoreUnknownKeys = true })

    private fun says(vararg news: ProblemNews.One) = coEvery { website.news(any()) } returns ProblemNews(news.toList())

    @Test
    fun `What was sent is kept, with the newest first`() = runTest {
        problems.tell("a", ProblemKind.READING, "  The reader stays black.  ", now = 1)
        problems.tell("b", ProblemKind.DOWNLOADS, "Downloads stop at half.", now = 2)

        problems.sent.get().map { it.mark to it.text } shouldBe listOf("b" to "Downloads stop at half.", "a" to "The reader stays black.")
    }

    @Test
    fun `The same number says that two reports are from one phone`() = runTest {
        val all = mutableListOf<ProblemToSend>()
        coEvery { website.send(capture(all)) } returns Unit
        problems.tell("a", ProblemKind.READING, "The reader stays black.")
        problems.tell("b", ProblemKind.READING, "And now it's white.")

        all.map { it.sender }.distinct() shouldHaveSize 1
        all.first().sender shouldNotBe ""
        all.first().about.keys shouldBe setOf("version", "android", "phone", "lang", "layout")
    }

    @Test
    fun `What didn't arrive isn't kept as sent`() = runTest {
        coEvery { website.send(any()) } throws IOException()
        shouldThrow<IOException> { problems.tell("a", ProblemKind.READING, "The reader stays black.") }
        problems.sent.get() shouldBe emptyList()
    }

    @Test
    fun `Trying again doesn't make two of it`() = runTest {
        problems.tell("a", ProblemKind.READING, "The reader stays black.")
        problems.tell("a", ProblemKind.READING, "The reader stays black.")
        problems.sent.get() shouldHaveSize 1
    }

    @Test
    fun `A fixed one is told once`() = runTest {
        problems.tell("a", ProblemKind.READING, "The reader stays black.")
        says(ProblemNews.One("a", "fixed", "Fixed in 1.0.1."))
        problems.refresh("2027-01-10")

        val news = problems.toHear()
        news?.isFixed shouldBe true
        news?.answer shouldBe "Fixed in 1.0.1."
        problems.heard("a")
        problems.toHear() shouldBe null
        // Nothing is open any more
        problems.refresh("2027-01-11")
        coVerify(exactly = 1) { website.news(any()) }
    }

    @Test
    fun `An answer to an open one is told too, and the same answer isn't told again`() = runTest {
        problems.tell("a", ProblemKind.READING, "The reader stays black.")
        says(ProblemNews.One("a", "open", "Which phone is it?"))
        problems.refresh("2027-01-10")
        problems.toHear()?.answer shouldBe "Which phone is it?"
        problems.heard("a")
        problems.refresh("2027-01-11")
        problems.toHear() shouldBe null
    }

    @Test
    fun `The website is asked once a day, unless someone looks`() = runTest {
        problems.refresh("2027-01-10")
        coVerify(exactly = 0) { website.news(any()) }
        problems.tell("a", ProblemKind.READING, "The reader stays black.")
        says(ProblemNews.One("a"))
        problems.refresh("2027-01-10")
        problems.refresh("2027-01-10")
        coVerify(exactly = 1) { website.news(any()) }
        problems.refresh("2027-01-10", isAsked = true)
        coVerify(exactly = 2) { website.news(any()) }
        problems.toHear() shouldBe null
    }

    @Test
    fun `Without a connection nothing is lost`() = runTest {
        problems.tell("a", ProblemKind.READING, "The reader stays black.")
        coEvery { website.news(any()) } throws IOException()
        problems.refresh("2027-01-10")
        coEvery { website.news(any()) } throws AccountRefusal("broken", 503, null)
        problems.refresh("2027-01-10")
        problems.sent.get() shouldHaveSize 1
        coVerify(exactly = 2) { website.news(any()) }
    }

    @Test
    fun `Long texts are cut to what the website takes`() = runTest {
        val sent = slot<ProblemToSend>()
        coEvery { website.send(capture(sent)) } returns Unit
        problems.tell("a", ProblemKind.OTHER, "x".repeat(5000))
        sent.captured.text.length shouldBe 2000
        problems.sent.get().single().text.length shouldBe 300
    }

    @Test
    fun `Every refusal has words`() {
        problemError("phone") shouldBe MR.strings.problem_limit
        problemError("offline") shouldBe MR.strings.account_problem_offline_now
        problemError("something new") shouldBe MR.strings.problem_failed
    }

    @Test
    fun `A problem gets fixed, and an idea is done`() {
        fun sent(kind: ProblemKind, state: String) = SentProblem("a", kind.id, "Some words.", 1, state)

        sent(ProblemKind.READING, SentProblem.OPEN).word shouldBe MR.strings.problem_received
        sent(ProblemKind.READING, SentProblem.FIXED).word shouldBe MR.strings.problem_fixed
        sent(ProblemKind.IDEA, SentProblem.OPEN).word shouldBe MR.strings.problem_received
        sent(ProblemKind.IDEA, SentProblem.FIXED).word shouldBe MR.strings.problem_done
    }
}

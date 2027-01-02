package runiyomi.desk

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.coEvery
import io.mockk.mockk
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import runiyomi.account.AccountRefusal
import runiyomi.problem.ProblemKind
import runiyomi.today.MessageLook

/** What the admin pages say, and what they send. */
class AdminTextTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `The activity says who did what`() {
        Entry(who = "a@b.c", what = "yes", about = "Kim", was = "out").did shouldBe "let back in"
        Entry(who = "a@b.c", what = "yes", about = "Kim", was = "asked").did shouldBe "accepted"
        Entry(who = "a@b.c", what = "in", was = "google").did shouldBe "signed in with Google"
        // Something newer than this app is still shown
        Entry(who = "a@b.c", what = "flew").did shouldBe "flew"
    }

    @Test
    fun `Something deleted for good is told apart from what was only removed`() {
        Entry(who = "a", what = "work-destroy", about = "Lighthouse, chapter 2").did shouldBe "deleted for good"
        Entry(who = "a", what = "destroy", about = "Kim").did shouldBe "deleted for good the account of"
        WorksDesk.Deleted("chapter", 1, "Lighthouse", number = 2.5, name = "Storm").what shouldBe "Lighthouse, chapter 2.5: Storm"
        WorksDesk.Deleted("series", 1, "Lighthouse").what shouldBe "Lighthouse"
    }

    @Test
    fun `What only super admins may do isn't there for others`() {
        json.decodeFromString<WorksDesk>("""{"waiting":[]}""").gone shouldBe emptyList()
        json.decodeFromString<WorksDesk>("""{"gone":[{"kind":"series","id":1,"title":"A","pen":"Ada","number":null,"name":null,"pages":4,"size":9,"until":5}]}""").gone.single().until shouldBe 5
        json.decodeFromString<Requests>("""{"authors":[]}""").isSuper shouldBe false
        json.decodeFromString<Requests>("""{"authors":[],"super":true}""").isSuper shouldBe true
    }

    @Test
    fun `A change says how it was before`() {
        Entry(who = "a", what = "rights", was = "authors", note = "authors, surveys").said shouldBe "Authors → Authors, Surveys"
        Entry(who = "a", what = "rights", was = "authors", note = "").said shouldBe "Authors → Nothing"
        Entry(who = "a", what = "setting", was = "Open", note = "Paused").said shouldBe "Open → Paused"
        Entry(who = "a", what = "more", was = "asked", note = "Which one?").said shouldBe "“Which one?”"
        Entry(who = "a", what = "yes").said shouldBe null
    }

    @Test
    fun `A yearly event can go on into the next year`() {
        val event = YearlyEvent(on = true, open = false, starts = "2027-12-01", ends = "2027-12-31", from = "12-01", to = "12-31")
        event.says(LocalDate.of(2027, 1, 1)) shouldBe "It opens on 1 December 2027, in 334 days, and ends on 31 December 2027."
        event.copy(open = true).says(LocalDate.of(2027, 12, 31)) shouldBe "It’s open now, until 31 December 2027. 1 day left."
        event.copy(on = false).says(LocalDate.of(2027, 1, 1)) shouldBe "It’s turned off, so the app doesn’t show it."
    }

    @Test
    fun `A message needs a title and a text, in English first`() {
        val hello = MessageWords("Hello", "We are back.")
        messageProblem(mapOf("en" to hello)) shouldBe null
        messageProblem(emptyMap()) shouldBe "en"
        messageProblem(mapOf("en" to MessageWords("Hello", " "))) shouldBe "en"
        messageProblem(mapOf("en" to hello, "de" to MessageWords("Hallo"))) shouldBe "de"
        messageWords(mapOf("zh" to hello, "de" to MessageWords(" ", ""), "en" to MessageWords(" Hello ", "We are back.\n"))) shouldBe mapOf("en" to hello, "zh" to hello)
        Entry(who = "a", what = "message-add", about = "Hello", note = "2027-01-10 to 2027-01-12").said shouldBe "10 Jan 2027 to 12 Jan 2027"
    }

    @Test
    fun `The ways to donate have names and words, and can change places`() {
        val desk = json.decodeFromString<DonationDesk>(
            """{"note":"","ways":[{"brand":"paypal","link":"https://paypal.me/a","words":"coffee","on":true},{"brand":"other","name":"My bank","link":"https://example.com/a","words":"own","own":"Feed my cat","on":false}],"seen":"x","most":12,"brands":[{"id":"paypal","name":"PayPal","example":"e"}],"buttons":[{"id":"coffee","text":"Buy me a coffee"}]}""",
        )
        desk.ways.map { desk.nameOf(it) to desk.textOf(it) } shouldBe listOf("PayPal" to "Buy me a coffee", "My bank" to "Feed my cat")
        desk.moved(0, 1).ways.map { it.brand } shouldBe listOf("other", "paypal")
        desk.moved(1, 0).ways.map { it.brand } shouldBe listOf("other", "paypal")
        desk.with(1, desk.ways[1].copy(on = true)).ways.map { it.on } shouldBe listOf(true, true)
    }

    private val tea = Words("Tea or coffee?", listOf("Tea", "Coffee"))

    @Test
    fun `A survey needs an English question and two to six answers`() {
        surveyProblem(Survey.CHOICE, mapOf("en" to tea)) shouldBe null
        surveyProblem(Survey.CHOICE, mapOf("en" to tea.copy(question = ""))) shouldBe "en"
        surveyProblem(Survey.CHOICE, mapOf("en" to tea.copy(answers = listOf("Tea")))) shouldBe "en"
        surveyProblem(Survey.CHOICE, mapOf("en" to tea.copy(answers = List(7) { "Tea $it" }))) shouldBe "en"
        surveyProblem(Survey.CHOICE, mapOf("en" to tea.copy(answers = listOf("Tea", "x".repeat(81))))) shouldBe "en"
        surveyProblem(Survey.CUBES, mapOf("en" to Words("How is it?"))) shouldBe null
    }

    @Test
    fun `Another language has as many answers, or none of it`() {
        surveyProblem(Survey.CHOICE, mapOf("en" to tea, "de" to Words("Tee oder Kaffee?", listOf("Tee")))) shouldBe "de"
        surveyProblem(Survey.CHOICE, mapOf("en" to tea, "de" to Words("", listOf("Tee", "Kaffee")))) shouldBe "de"
        surveyWords(Survey.CHOICE, mapOf("en" to tea, "de" to Words(" ", listOf(" ")))) shouldBe mapOf("en" to tea)
        surveyWords(Survey.CUBES, mapOf("en" to tea)) shouldBe mapOf("en" to Words("Tea or coffee?"))
    }

    @Test
    fun `The languages are sent in one order, or a survey that started would look changed`() {
        surveyWords(Survey.CHOICE, mapOf("zh" to tea, "de" to tea, "en" to tea, "ar" to tea)).keys.toList() shouldBe listOf("en", "ar", "de", "zh")
    }

    @Test
    fun `The ready-made questions are in every language`() {
        val ready = json.decodeFromString<List<ReadySurvey>>(File("src/main/assets/desk/surveys.json").readText())
        ready.isNotEmpty() shouldBe true
        ready.forEach {
            it.words.keys shouldBe (SURVEY_LANGUAGES + "en").toSet()
            surveyProblem(it.kind, it.words) shouldBe null
        }
    }

    @Test
    fun `An answer of the website with something new in it can still be read`() {
        json.decodeFromString<Admin>("""{"email":"a@b.c","super":true,"rights":["authors"],"agreed":true,"terms":"2027-01-01","new":1}""") shouldBe
            Admin("a@b.c", isSuper = true, rights = listOf("authors"), agreed = true, terms = "2027-01-01")
    }

    @Test
    fun `The activity knows what was decided about manga`() {
        Entry(who = "a", what = "work-no", was = "open", note = "Copied").let {
            it.did shouldBe "took away"
            it.said shouldBe "“Copied”"
        }
        Entry(who = "a", what = "work-no", was = "waiting").did shouldBe "declined"
        Entry(who = "a", what = "work-adult", was = "no", note = "yes").let {
            it.did shouldBe "marked as 18+"
            it.said shouldBe null
        }
        Right.names("authors, works") shouldBe "Authors, Manga"
    }

    @Test
    fun `Manga are found by title or author, in the order that is wanted`() {
        val all = listOf(WorksDesk.Listed(1, "beta", "Ada", updated = 1, reads = 9), WorksDesk.Listed(2, "Alpha", "Kim", updated = 2, size = 5))
        all.fitting("", "updated").map { it.id } shouldBe listOf(2, 1)
        all.fitting("", "reads").map { it.id } shouldBe listOf(1, 2)
        all.fitting("", "title").map { it.id } shouldBe listOf(2, 1)
        all.fitting(" ADA ", "size").map { it.id } shouldBe listOf(1)
    }

    @Test
    fun `Every ready message can be sent, and its look is one the app can draw`() {
        val (looks, ready) = json.decodeFromString<ReadyMessages>(File("src/main/assets/desk/messages.json").readText())
        looks.map { it.id } shouldBe listOf(Messages.PLAIN) + MessageLook.entries.map { it.id }
        ready.forEach { one ->
            MessageLook.of(one.look) shouldNotBe null
            one.words.keys shouldBe (SURVEY_LANGUAGES + "en").toSet()
            messageProblem(one.words) shouldBe null
        }
    }

    @Test
    fun `One part that is broken doesn't lock the others`() = runTest {
        val website = mockk<AdminWebsite>(relaxed = true)
        coEvery { website.me() } returns Admin("a@b.c", isSuper = true, rights = Right.entries.map { it.id }, agreed = true)
        coEvery { website.analytics() } throws AccountRefusal("broken", 503, null)
        coEvery { website.authors() } returns Requests(listOf(Request(1, state = "asked"), Request(2, state = "yes")))
        coEvery { website.works() } returns WorksDesk()

        val seen = Overview.load(website)

        seen.analytics shouldBe null
        seen.waiting shouldBe listOf(Triple("Authors", "1", "author wants to publish"))
        seen.tiles shouldBe emptyList()
    }

    @Test
    fun `Someone who isn't signed in any more is told so`() = runTest {
        val website = mockk<AdminWebsite>(relaxed = true)
        coEvery { website.me() } returns Admin("a@b.c", isSuper = true, rights = Right.entries.map { it.id }, agreed = true)
        coEvery { website.works() } throws AccountRefusal("token", 401, null)

        shouldThrow<AccountRefusal> { Overview.load(website) }.status shouldBe 401
    }

    @Test
    fun `Everything a phone can report has a name here`() {
        ProblemKind.entries.filter { it.id !in PROBLEM_KINDS } shouldBe emptyList()
        problemKind("idea") shouldBe "Idea or feedback"
    }

    @Test
    fun `Problems are found by what was written and by the phone`() {
        val all = listOf(
            ProblemDesk.Problem(1, "reading", "The reader stays black", mapOf("version" to "1.0.0", "phone" to "Google Pixel 7", "lang" to "de")),
            ProblemDesk.Problem(2, "looks", "IllegalStateException", mapOf("version" to "1.0.1"), state = ProblemDesk.FIXED),
        )
        all.sought("", "pixel black").map { it.id } shouldBe listOf(1)
        all.sought("looks", "").map { it.id } shouldBe listOf(2)
        all.sought("", "German").map { it.id } shouldBe listOf(1)
        all.sought("looks", "pixel") shouldBe emptyList()
        all.first().from() shouldBe "1.0.0 · Google Pixel 7 · German"
        ProblemDesk(all).of(ProblemDesk.OPEN).map { it.id } shouldBe listOf(1)
    }

    @Test
    fun `Only super admins are told about problems`() = runTest {
        val website = mockk<AdminWebsite>(relaxed = true)
        coEvery { website.problems() } returns ProblemDesk(listOf(ProblemDesk.Problem(1, "reading", "Black")))
        coEvery { website.crashes() } returns CrashDesk(listOf(CrashDesk.One(1, "crash", "Error in Trash.restore"), CrashDesk.One(2, "freeze", "Stuck", state = ProblemDesk.FIXED)))
        coEvery { website.me() } returns Admin("a@b.c", isSuper = true, agreed = true)
        Overview.load(website).waiting shouldBe listOf(Triple("Problems", "1", "problem to look at"), Triple("Crashes", "1", "crash to look at"))
        coEvery { website.me() } returns Admin("a@b.c", agreed = true)
        Overview.load(website).waiting shouldBe emptyList()
    }
}

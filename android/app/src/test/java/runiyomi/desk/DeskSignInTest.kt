package runiyomi.desk

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import runiyomi.account.AccountDoors
import runiyomi.account.AccountRefusal
import runiyomi.account.Proof
import runiyomi.account.SignedIn
import runiyomi.account.codeIn
import runiyomi.works.ChapterSender
import runiyomi.works.MyWorks
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.i18n.MR

/** Signing in as an author and as an admin, and what an author sends. */
@OptIn(ExperimentalCoroutinesApi::class)
class DeskSignInTest {

    private val store = InMemoryPreferenceStore()
    private val mine = AuthorPreferences(store)
    private val theirs = AdminPreferences(store)
    private val authors = mockk<AuthorWebsite>(relaxed = true)
    private val admins = mockk<AdminWebsite>(relaxed = true)
    private val works = mockk<MyWorks>(relaxed = true)
    private val sender = mockk<ChapterSender>(relaxed = true)
    private val ticket = "t".repeat(43)

    private val author by lazy { AuthorViewModel(authors, mine, works, sender) }
    private val admin by lazy { AdminViewModel(admins, theirs) }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        for (website in listOf(authors, admins)) {
            coEvery { website.doors() } returns AccountDoors(google = true, email = true, terms = "2027-01-01")
            every { website.newSecret() } returns "a secret"
        }
        coEvery { authors.signIn(any(), any(), true) } returns SignedIn("token", made = true)
        coEvery { authors.signIn(any(), any(), false) } throws AccountRefusal("none", 404, null)
        coEvery { authors.look() } returns Author("new")
        coEvery { admins.signIn(any(), any(), any()) } returns SignedIn("key")
        coEvery { admins.me() } returns Admin("a@b.c", agreed = true)
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun signInAsAuthor() {
        author.choose(isNew = true)
        author.sendCode(" me@example.com ")
        author.enterCode("123456")
    }

    @Test
    fun `An author's account is another one than the reader's, and only made when wanted`() {
        author.sendCode("me@example.com")
        author.enterCode("123456")
        author.state.value.unknown shouldBe Proof.Email("me@example.com", "123456")
        mine.token.get() shouldBe ""

        author.createUnknown()
        mine.token.get() shouldBe "token"
        theirs.token.get() shouldBe ""
        author.author.value shouldBe Author("new")
    }

    @Test
    fun `An author who deleted their account is asked before it comes back`() {
        coEvery { authors.signIn(any(), any(), any(), false) } throws AccountRefusal("leaving", 410, 86_400)
        coEvery { authors.signIn(any(), any(), any(), true) } returns SignedIn("token", back = true)
        mine.goneAt.set(7)
        signInAsAuthor()
        author.state.value.leaving?.proof shouldBe Proof.Email("me@example.com", "123456")
        mine.token.get() shouldBe ""

        author.bringBack()
        mine.token.get() shouldBe "token"
        mine.goneAt.get() shouldBe 0
        author.state.value.isBack shouldBe true
        author.state.value.hadOne shouldBe false
    }

    @Test
    fun `After deleting, the phone knows until when it can come back`() {
        signInAsAuthor()
        coEvery { authors.delete() } returns 5_000
        author.delete()
        mine.goneAt.get() shouldBe 5_000
        mine.token.get() shouldBe ""
        author.wasDeleted.value shouldBe false
    }

    @Test
    fun `Who came by email has shown that the address is theirs`() {
        signInAsAuthor()
        author.knownEmail shouldBe "me@example.com"
        author.ask("Kim", " https://example.com ", "About my manga")
        coVerify(exactly = 1) { authors.ask(AuthorWishes("Kim", "https://example.com", "About my manga", "2027-01-01", "me@example.com")) }
        coVerify(exactly = 2) { authors.look() }
    }

    @Test
    fun `Who came with Google confirms an address first`() {
        author.choose(isNew = true)
        author.googleAddress()
        author.googleAnswered(ticket)
        coVerify(exactly = 1) { authors.signIn(Proof.Google(ticket, "a secret"), any(), true) }
        author.knownEmail shouldBe null

        author.confirm("me@example.com")
        author.confirmSentTo.value shouldBe "me@example.com"
        coEvery { authors.prove("me@example.com", "000000") } throws AccountRefusal("code", 401, null)
        author.prove("000000")
        author.state.value.error shouldBe MR.strings.account_error_code
        author.knownEmail shouldBe null

        // Checked at once, and not only together with the whole form
        coEvery { authors.look() } returns Author("new", email = "me@example.com")
        author.prove("123456")
        author.state.value.error shouldBe null
        author.knownEmail shouldBe "me@example.com"
        author.confirmed.value shouldBe "me@example.com"
        coVerify(exactly = 0) { authors.ask(any()) }

        author.ask("Kim", "https://example.com", "About my manga")
        coVerify(exactly = 1) { authors.ask(match { it.email == "me@example.com" }) }
    }

    @Test
    fun `The form says what is still missing, and the tick comes last`() {
        val empty = RequestDraft()
        empty.missing() shouldBe listOf(Part.PEN, Part.LINK, Part.ABOUT, Part.ADDRESS)
        empty.copy(pen = " ", link = "a.b", about = "Short", address = "me@example.com").missing() shouldBe listOf(Part.PEN, Part.CODE)
        val full = RequestDraft(pen = "Kim", link = "example.com", about = "About my manga", isConfirmed = true, isTicked = true)
        full.missing() shouldBe emptyList()
        full.copy(about = "Short").missing() shouldBe listOf(Part.LONGER)
        full.copy(isTicked = false).missing() shouldBe listOf(Part.TICK)
        full.copy(isTicked = false, isConfirmed = false, wasSent = true).missing() shouldBe listOf(Part.CODE)
    }

    @Test
    fun `A code can be typed with other digits, or come with its text`() {
        codeIn("١٢٣٤٥٦") shouldBe "123456"
        codeIn(" 123 456 is your Runiyomi author code") shouldBe "123456"
        codeIn("12a") shouldBe "12"
    }

    @Test
    fun `A request that was decided meanwhile shows how it is now`() {
        signInAsAuthor()
        coEvery { authors.ask(any()) } throws AccountRefusal("changed", 409, null)
        coEvery { authors.look() } returns Author("yes")
        author.ask("Kim", "https://example.com", "About my manga")
        author.author.value shouldBe Author("yes")
        author.state.value.error shouldBe null
    }

    @Test
    fun `What is wrong with a request is said, and everything stays`() {
        signInAsAuthor()
        coEvery { authors.ask(any()) } throws AccountRefusal("link", 400, null)
        author.ask("Kim", "example", "About my manga")
        author.state.value.error shouldBe MR.strings.author_error_link
        author.author.value shouldBe Author("new")
    }

    @Test
    fun `Someone who was signed out by the website sees the sign-in again`() {
        mine.token.set("old")
        coEvery { authors.look() } throws AccountRefusal("signed-out", 401, null)
        author.author.value shouldBe null
        mine.token.get() shouldBe ""
        author.state.value.doors shouldNotBe null
    }

    @Test
    fun `An admin signs in, and stays so without a connection`() {
        admin.sendCode("a@b.c")
        admin.enterCode("123456")
        theirs.token.get() shouldBe "key"
        admin.me.value shouldBe Admin("a@b.c", agreed = true)

        coEvery { admins.me() } throws java.io.IOException()
        val later = AdminViewModel(admins, theirs)
        later.me.value shouldBe null
        later.state.value.error shouldBe MR.strings.account_problem_offline_now
        theirs.token.get() shouldBe "key"
    }

    @Test
    fun `A Google account that isn't an admin's is told so`() {
        admin.googleAddress()
        admin.googleAnswered("none")
        admin.state.value.isStranger shouldBe true
        theirs.token.get() shouldBe ""
        coVerify(exactly = 0) { admins.signIn(any(), any(), any()) }

        admin.googleAddress()
        admin.googleAnswered("cancelled")
        admin.state.value.isStranger shouldBe false
        admin.state.value.error shouldBe null
    }

    @Test
    fun `An admin accepts the terms that count now`() {
        coEvery { admins.me() } returns Admin("a@b.c", agreed = false, terms = "2027-02-02") andThen Admin("a@b.c", agreed = true)
        theirs.token.set("key")
        admin.me.value?.agreed shouldBe false
        admin.agree()
        coVerify(exactly = 1) { admins.agree("2027-02-02") }
        admin.me.value?.agreed shouldBe true
    }

    @Test
    fun `Signing out works without a connection too`() {
        theirs.token.set("key")
        coEvery { admins.signOut(any()) } throws java.io.IOException()
        admin.signOut()
        theirs.token.get() shouldBe ""
        admin.me.value shouldBe null
    }

    @Test
    fun `Who signs out leaves nothing of their manga on the phone`() {
        signInAsAuthor()
        author.signOut()
        verify(exactly = 1) { works.forget() }
        verify(exactly = 1) { sender.forgetAll() }
    }
}

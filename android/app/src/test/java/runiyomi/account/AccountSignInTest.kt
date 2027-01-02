package runiyomi.account

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.i18n.MR

/** Signing in and creating an account are two things: nobody gets an account without having asked for one. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountSignInTest {

    private val website = mockk<AccountWebsite>(relaxed = true)
    private val sync = mockk<AccountSync>(relaxed = true)
    private val preferences = AccountPreferences(InMemoryPreferenceStore())
    private val email = Proof.Email("me@example.com", "123456")
    private val google = Proof.Google("t".repeat(43), "a secret")

    private val viewModel by lazy { AccountViewModel(website, sync, preferences) }
    private val state get() = viewModel.state.value

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { sync.isSignedIn } returns flowOf(false)
        every { sync.isWorking } returns MutableStateFlow(false)
        every { sync.question } returns MutableStateFlow(null)
        every { website.newSecret() } returns google.secret
        coEvery { website.doors() } returns AccountDoors(google = true, email = true)
        // A website that knows nobody yet
        coEvery { website.signIn(any(), any(), false) } throws AccountRefusal("none", 404, null)
        coEvery { website.signIn(any(), any(), true) } returns SignedIn("token", made = true)
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun enterCode() {
        viewModel.sendCode(" me@example.com ")
        viewModel.enterCode("123456")
    }

    @Test
    fun `Signing in without an account says so and makes none`() {
        enterCode()

        state.unknown shouldBe email
        state.error shouldBe null
        verify(exactly = 0) { sync.signedIn(any(), any()) }
        coVerify(exactly = 0) { website.signIn(any(), any(), true) }
    }

    @Test
    fun `The same code creates it when someone wants to`() {
        enterCode()
        viewModel.createUnknown()

        coVerify(exactly = 1) { website.signIn(email, any(), true) }
        verify(exactly = 1) { sync.signedIn("token", "m…@example.com") }
        state.unknown shouldBe null
        state.codeFor shouldBe null
        state.hadOne shouldBe false
    }

    @Test
    fun `Creating one asks for the other email and makes it at once`() {
        viewModel.choose(isNew = true)
        enterCode()

        coVerify(exactly = 1) { website.sendCode("me@example.com", any(), true) }
        verify(exactly = 1) { sync.signedIn("token", any()) }
    }

    @Test
    fun `Creating one that is there already signs in and says so`() {
        coEvery { website.signIn(any(), any(), true) } returns SignedIn("token", made = false)
        viewModel.choose(isNew = true)
        enterCode()

        verify(exactly = 1) { sync.signedIn("token", any()) }
        state.hadOne shouldBe true
    }

    @Test
    fun `Google works the same, and what was chosen outlives the app`() {
        viewModel.choose(isNew = true)
        viewModel.googleAddress()
        // Android closed the app while the browser was open
        val next = AccountViewModel(website, sync, preferences)
        next.googleAnswered(google.ticket)

        coVerify(exactly = 1) { website.signIn(google, any(), true) }
        verify(exactly = 1) { sync.signedIn("token", AccountViewModel.GOOGLE) }
    }

    @Test
    fun `An unknown Google account is offered a new account`() {
        viewModel.googleAddress()
        viewModel.googleAnswered(google.ticket)
        state.unknown shouldBe google

        viewModel.createUnknown()
        verify(exactly = 1) { sync.signedIn("token", AccountViewModel.GOOGLE) }
    }

    @Test
    fun `A code that ran out meanwhile leads back to the code`() {
        enterCode()
        coEvery { website.signIn(any(), any(), true) } throws AccountRefusal("code", 401, null)
        viewModel.createUnknown()

        state.unknown shouldBe null
        state.codeFor shouldBe "me@example.com"
        state.error shouldBe MR.strings.account_error_code
    }

    private fun deleted() {
        coEvery { website.signIn(any(), any(), any(), false) } throws AccountRefusal("leaving", 410, 86_400)
        coEvery { website.signIn(any(), any(), any(), true) } returns SignedIn("token", back = true)
    }

    @Test
    fun `A deleted account is only brought back when someone says so`() {
        deleted()
        val before = System.currentTimeMillis()
        enterCode()

        state.leaving?.proof shouldBe email
        (state.leaving!!.goneAt - before in 86_400_000L..86_460_000L) shouldBe true
        state.unknown shouldBe null
        state.error shouldBe null
        verify(exactly = 0) { sync.signedIn(any(), any()) }

        viewModel.bringBack()
        verify(exactly = 1) { sync.signedIn("token", "m…@example.com") }
        state.leaving shouldBe null
        state.isBack shouldBe true
    }

    @Test
    fun `The same goes for Google, and for who wanted a new one at that address`() {
        deleted()
        viewModel.choose(isNew = true)
        viewModel.googleAddress()
        viewModel.googleAnswered(google.ticket)
        state.leaving?.proof shouldBe google

        viewModel.bringBack()
        verify(exactly = 1) { sync.signedIn("token", AccountViewModel.GOOGLE) }
        state.hadOne shouldBe false
    }

    @Test
    fun `Who doesn't want it back can go on without`() {
        deleted()
        enterCode()
        viewModel.choose(isNew = false)
        state.leaving shouldBe null
        state.codeFor shouldBe null
        coVerify(exactly = 0) { website.signIn(any(), any(), any(), true) }
    }

    @Test
    fun `The whole address is only kept for the email about deleting, and not for Google`() {
        viewModel.choose(isNew = true)
        enterCode()
        preferences.email.get() shouldBe "me@example.com"
        viewModel.googleAddress()
        viewModel.googleAnswered(google.ticket)
        preferences.email.get() shouldBe ""
    }

    @Test
    fun `Deleting only says that it's gone when it is`() {
        viewModel.choose(isNew = true)
        coEvery { sync.delete() } returns 5_000
        viewModel.delete()
        // The next step is to sign in again, not to create one
        state.isNew shouldBe false
        state.wasDeleted shouldBe false
        coEvery { sync.delete() } returns null
        viewModel.delete()
        state.wasDeleted shouldBe true
    }

    private fun withoutTerms(made: Boolean) {
        coEvery { website.doors() } returns AccountDoors(email = true, terms = "2027-01-01")
        coEvery { website.signIn(any(), any(), true) } returns SignedIn("token", made = made, agreed = false)
        viewModel.choose(isNew = true)
        enterCode()
    }

    @Test
    fun `Nothing is synced before the terms are accepted`() {
        withoutTerms(made = true)
        state.pending shouldNotBe null
        verify(exactly = 0) { sync.signedIn(any(), any()) }

        viewModel.agree()
        coVerify(exactly = 1) { website.agree("2027-01-01", "token") }
        verify(exactly = 1) { sync.signedIn("token", "m…@example.com") }
        state.pending shouldBe null
    }

    @Test
    fun `Who doesn't accept them has no new account, and keeps an old one`() {
        withoutTerms(made = true)
        viewModel.decline()
        coVerify(exactly = 1) { website.delete("token") }
        state.pending shouldBe null
        // Nor does their address stay on the phone
        preferences.email.get() shouldBe ""

        withoutTerms(made = false)
        viewModel.decline()
        coVerify(exactly = 1) { website.delete(any()) }
        coVerify(exactly = 1) { website.signOut("token") }
        verify(exactly = 0) { sync.signedIn(any(), any()) }
    }

    @Test
    fun `Terms that have just changed are asked for again`() {
        withoutTerms(made = true)
        coEvery { website.agree(any(), any()) } throws AccountRefusal("terms", 409, null)
        coEvery { website.doors() } returns AccountDoors(email = true, terms = "2027-02-02")
        viewModel.agree()
        state.error shouldBe MR.strings.account_terms_changed
        state.pending shouldNotBe null

        coEvery { website.agree(any(), any()) } returns Unit
        viewModel.agree()
        coVerify(exactly = 1) { website.agree("2027-02-02", "token") }
        verify(exactly = 1) { sync.signedIn("token", any()) }
    }

    @Test
    fun `Who was signed in already can accept them without signing in again`() {
        preferences.token.set("mine")
        every { sync.isSignedIn } returns flowOf(true)
        coEvery { website.doors() } returns AccountDoors(email = true, terms = "2027-01-01")
        viewModel.agree()
        coVerify(exactly = 1) { website.agree("2027-01-01", "mine") }
        verify(exactly = 0) { sync.signedIn(any(), any()) }
    }
}

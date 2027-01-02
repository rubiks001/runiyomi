package runiyomi.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import tachiyomi.i18n.MR
import java.io.IOException

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class AccountViewModel(
    private val website: AccountWebsite,
    private val sync: AccountSync,
    val preferences: AccountPreferences,
) : ViewModel(), SignInActions {

    /**
     * @param doors the ways to sign in, null while that isn't known.
     * @param isNew whether someone is creating an account, not signing in to one.
     * @param codeFor the address a code was sent to.
     * @param unknown what was right, but belongs to no account yet.
     * @param leaving what was right, but belongs to an account that was deleted.
     * @param pending an account that is signed in to, but has to accept the terms before anything is saved in it.
     * @param hadOne whether someone created an account that was there already.
     * @param isBack whether a deleted account has just come back.
     * @param info what the website says is saved, null while that isn't known.
     */
    data class State(
        override val doors: AccountDoors? = null,
        override val isBusy: Boolean = false,
        override val isNew: Boolean = false,
        override val codeFor: String? = null,
        override val unknown: Proof? = null,
        override val leaving: Leaving? = null,
        val pending: Pending? = null,
        override val error: StringResource? = null,
        val info: AccountInfo? = null,
        val waiting: Int = 0,
        val wasDeleted: Boolean = false,
        val hadOne: Boolean = false,
        val isBack: Boolean = false,
    ) : SignInState

    data class Pending(val token: String, val door: String, val isMade: Boolean)

    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()

    val isWorking = sync.isWorking
    val question = sync.question

    init {
        sync.isSignedIn.onEach { if (!it) loadDoors() }.launchIn(viewModelScope)
        looksAtAccount(sync.isSignedIn, preferences.lastSync.changes()).onEach { loadInfo() }.launchIn(viewModelScope)
        sync.askAgain()
    }

    override fun loadDoors() = work {
        mutableState.update { it.copy(doors = null) }
        mutableState.update { it.copy(doors = website.doors()) }
    }

    private fun loadInfo() {
        viewModelScope.launch {
            val waiting = sync.waiting()
            mutableState.update { it.copy(waiting = waiting) }
            try {
                val info = website.info()
                mutableState.update { it.copy(info = info) }
            } catch (_: IOException) {
                // Only the date of the older copy is missing then
            } catch (_: SerializationException) {
            }
        }
    }

    /** Signing in and creating an account look alike, but nobody gets an account without having chosen so. */
    override fun choose(isNew: Boolean) = mutableState.update { it.copy(isNew = isNew, unknown = null, leaving = null, codeFor = null, error = null) }

    override fun sendCode(email: String) = work {
        website.sendCode(email.trim(), websiteLanguage(), mutableState.value.isNew)
        mutableState.update { it.copy(codeFor = email.trim()) }
    }

    override fun enterCode(code: String) = work {
        val email = mutableState.value.codeFor ?: return@work
        signIn(Proof.Email(email, code))
    }

    /** Creates the account that was missing, with the same code or the same answer of Google. */
    override fun createUnknown() {
        val proof = mutableState.value.unknown ?: return
        mutableState.update { it.copy(isNew = true) }
        work { signIn(proof) }
    }

    override fun bringBack() {
        val proof = mutableState.value.leaving?.proof ?: return
        work { signIn(proof, back = true) }
    }

    private suspend fun signIn(proof: Proof, back: Boolean = false) {
        val isNew = mutableState.value.isNew
        val signedIn = try {
            website.signIn(proof, websiteLanguage(), isNew, back)
        } catch (e: AccountRefusal) {
            val leaving = Leaving.of(e, proof)
            mutableState.update { it.copy(unknown = proof.takeIf { e.reason == NO_ACCOUNT }, leaving = leaving) }
            if (e.reason == NO_ACCOUNT || leaving != null) return
            throw e
        }
        val door = when (proof) {
            is Proof.Email -> hide(proof.email)
            is Proof.Google -> GOOGLE
        }
        preferences.googleSecret.delete()
        preferences.email.set((proof as? Proof.Email)?.email.orEmpty())
        mutableState.update { it.copy(codeFor = null, unknown = null, leaving = null, hadOne = isNew && !signedIn.made && !signedIn.back, isBack = signedIn.back) }
        if (signedIn.agreed) {
            sync.signedIn(signedIn.token, door)
        } else {
            mutableState.update { it.copy(pending = Pending(signedIn.token, door, signedIn.made)) }
        }
    }

    /** Accepts the terms, for the account that waits for it or the one that is used already. */
    fun agree() = work {
        val pending = mutableState.value.pending
        val terms = (mutableState.value.doors ?: website.doors()).terms
        try {
            website.agree(terms, pending?.token ?: preferences.token.get())
        } catch (e: AccountRefusal) {
            // They changed while someone was reading them
            if (e.reason == TERMS) website.doors().let { doors -> mutableState.update { it.copy(doors = doors) } }
            throw e
        }
        mutableState.update { it.copy(pending = null, info = it.info?.copy(agreed = true)) }
        if (pending != null) sync.signedIn(pending.token, pending.door)
    }

    /** Leaves nothing behind of an account that was made just now. */
    fun decline() {
        val pending = mutableState.value.pending ?: return
        mutableState.update { it.copy(pending = null, hadOne = false) }
        preferences.email.delete()
        work { if (pending.isMade) website.delete(pending.token) else website.signOut(pending.token) }
    }

    override fun useOtherEmail() = mutableState.update { it.copy(codeFor = null, error = null) }

    /** @return the page to open in the browser. */
    override fun googleAddress(): String {
        val secret = website.newSecret()
        preferences.googleSecret.set(secret)
        preferences.googleIsNew.set(mutableState.value.isNew)
        mutableState.update { it.copy(error = null) }
        return website.googleAddress(secret)
    }

    /** @param result what the browser brought back: a ticket, or why there is none. */
    fun googleAnswered(result: String) {
        val secret = preferences.googleSecret.get()
        when {
            result == "cancelled" || secret.isEmpty() -> Unit
            result.length != TICKET_LENGTH -> mutableState.update { it.copy(error = MR.strings.account_error_google) }
            else -> {
                mutableState.update { it.copy(isNew = preferences.googleIsNew.get()) }
                work { signIn(Proof.Google(result, secret)) }
            }
        }
    }

    fun syncNow(answer: SyncAnswer? = null) = sync.syncNow(answer)

    fun signOut() = work {
        sync.signOut()
        mutableState.update { it.copy(isNew = false) }
    }

    fun delete() = work {
        val goneAt = sync.delete()
        mutableState.update { it.copy(info = null, isNew = false, wasDeleted = goneAt == null) }
    }

    fun hadOneShown() = mutableState.update { it.copy(hadOne = false) }

    fun returnShown() = mutableState.update { it.copy(isBack = false) }

    fun deletionShown() = mutableState.update { it.copy(wasDeleted = false) }

    private fun work(block: suspend () -> Unit) {
        viewModelScope.launch {
            mutableState.update { it.copy(isBusy = true, error = null) }
            try {
                block()
            } catch (e: AccountRefusal) {
                mutableState.update { it.copy(error = errorText(e.reason)) }
            } catch (_: IOException) {
                mutableState.update { it.copy(error = MR.strings.account_problem_offline_now) }
            } catch (_: SerializationException) {
                mutableState.update { it.copy(error = MR.strings.account_problem_broken) }
            } finally {
                mutableState.update { it.copy(isBusy = false) }
            }
        }
    }

    companion object {
        const val GOOGLE = "google"
        private const val TICKET_LENGTH = 43
        private const val NO_ACCOUNT = "none"
        private const val TERMS = "terms"

        /** Enough to recognise one's own address, and not for anyone who looks over the shoulder. */
        internal fun hide(email: String): String {
            val (name, place) = email.split('@', limit = 2)
            return "${name.take(1)}…@$place"
        }

        internal fun errorText(reason: String) = when (reason) {
            "email" -> MR.strings.account_error_email
            "code", "signed-out" -> MR.strings.account_error_code
            TERMS -> MR.strings.account_terms_changed
            "codes" -> MR.strings.account_error_codes
            "quick", "place" -> MR.strings.account_error_quick
            "emails", "everyone", "mail", "off" -> MR.strings.account_not_open
            else -> MR.strings.account_problem_broken
        }

        internal fun problemText(reason: String) = when (reason) {
            "", AccountSync.ASKING -> null
            "offline" -> MR.strings.account_problem_offline
            "everyone", "place", "quick" -> MR.strings.account_problem_everyone
            "full" -> MR.strings.account_problem_full
            "large" -> MR.strings.account_problem_large
            "newer" -> MR.strings.account_problem_newer
            "backup" -> MR.strings.account_problem_backup
            else -> MR.strings.account_problem_broken
        }
    }
}

/** Every sync that is worth asking the website about, once: a preference reports the same value more than once. */
internal fun looksAtAccount(isSignedIn: Flow<Boolean>, lastSync: Flow<Long>): Flow<Long> =
    combine(isSignedIn, lastSync) { signedIn, time -> if (signedIn) time else 0 }.distinctUntilChanged().filter { it > 0 }

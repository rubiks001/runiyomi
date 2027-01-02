package runiyomi.desk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.icerock.moko.resources.StringResource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import runiyomi.account.AccountDoors
import runiyomi.account.AccountRefusal
import runiyomi.account.AccountViewModel
import runiyomi.account.Leaving
import runiyomi.account.Proof
import runiyomi.account.SignInActions
import runiyomi.account.SignInState
import runiyomi.account.SignedIn
import runiyomi.account.Website
import runiyomi.account.websiteLanguage
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.i18n.MR
import java.io.IOException

/** What the phone keeps about someone who signed in as an author or an admin. None of it is part of a backup. */
abstract class DeskPreferences(store: PreferenceStore, name: String) {

    /** Empty when nobody is signed in. */
    val token: Preference<String> = store.getString(Preference.appStateKey("${name}_token"), "")

    /** The address of who signed in by email, as Google doesn't tell one. */
    val email: Preference<String> = store.getString(Preference.appStateKey("${name}_email"), "")

    /** Until when the account that was deleted here can come back, in milliseconds since 1970, or 0. Only authors can do that. */
    val goneAt: Preference<Long> = store.getLong(Preference.appStateKey("${name}_gone_at"), 0)

    /** Both are kept, as Android may close the app while the browser is open. See the same ones for readers. */
    val googleSecret: Preference<String> = store.getString(Preference.appStateKey("${name}_google_secret"), "")
    val googleIsNew: Preference<Boolean> = store.getBoolean(Preference.appStateKey("${name}_google_new"), false)
}

/** @param door what the website calls it, "author" or "admin". */
abstract class DeskWebsite(protected val website: Website, protected val preferences: DeskPreferences, private val door: String) {

    suspend fun doors(): AccountDoors = website.json.decodeFromString(website.text("GET", "/api/options", ""))

    suspend fun sendCode(email: String, language: String, isNew: Boolean) {
        website.call("POST", "/api/$door/code", "", website.body(CodeRequest(email, language, isNew, app = true))) {}
    }

    /** @param back whether an account that was deleted may come back, see the same one for readers. */
    suspend fun signIn(proof: Proof, language: String, isNew: Boolean, back: Boolean = false): SignedIn {
        val request = when (proof) {
            is Proof.Email -> SignInRequest(language, website.device, isNew, back, app = true, email = proof.email, code = proof.code)
            is Proof.Google -> SignInRequest(language, website.device, isNew, back, app = true, ticket = proof.ticket, secret = proof.secret)
        }
        return website.json.decodeFromString(website.text("POST", "/api/$door/login", "", website.body(request)))
    }

    suspend fun signOut(token: String) = website.call("POST", "/api/$door/logout", token, website.body(emptyMap<String, String>())) {}

    fun newSecret(): String = website.newSecret()

    fun googleAddress(secret: String): String = website.googleAddress(secret, door)

    protected suspend inline fun <reified T> get(path: String): T = website.json.decodeFromString(website.text("GET", path, preferences.token.get()))

    protected suspend inline fun <reified T> send(method: String, path: String, value: T) = website.call(method, path, preferences.token.get(), website.body(value)) {}

    @Serializable
    private class CodeRequest(val email: String, val lang: String, val new: Boolean, val app: Boolean)

    /** @param app whether someone stays signed in for longer, as on a phone that is theirs. */
    @Serializable
    private class SignInRequest(
        val lang: String,
        val device: String,
        val new: Boolean,
        val back: Boolean,
        val app: Boolean,
        val email: String? = null,
        val code: String? = null,
        val ticket: String? = null,
        val secret: String? = null,
    )
}

/** Signing in as an author or as an admin. What is behind it comes from the two that build on this. */
abstract class DeskViewModel(private val website: DeskWebsite, val preferences: DeskPreferences) : ViewModel(), SignInActions {

    /**
     * @param isStranger whether Google's answer was right, but belongs to nobody who may come in.
     * @param hadOne whether someone created an account that was there already.
     * @param isBack whether a deleted account has just come back.
     */
    data class State(
        override val doors: AccountDoors? = null,
        override val isBusy: Boolean = false,
        override val isNew: Boolean = false,
        override val codeFor: String? = null,
        override val unknown: Proof? = null,
        override val leaving: Leaving? = null,
        override val error: StringResource? = null,
        val isStranger: Boolean = false,
        val hadOne: Boolean = false,
        val isBack: Boolean = false,
    ) : SignInState

    protected val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()

    private val isSignedIn get() = preferences.token.get().isNotEmpty()

    /** Loads what is behind the sign-in. */
    protected abstract suspend fun load()

    /** Takes what was loaded off the screen. */
    protected abstract fun forget()

    /** To be called once everything of the class is there. */
    protected fun start() = if (isSignedIn) refresh() else loadDoors()

    fun refresh() = work { load() }

    override fun loadDoors() = work {
        mutableState.update { it.copy(doors = null) }
        mutableState.update { it.copy(doors = website.doors()) }
    }

    override fun choose(isNew: Boolean) = mutableState.update { it.copy(isNew = isNew, unknown = null, leaving = null, codeFor = null, error = null, isStranger = false) }

    override fun useOtherEmail() = mutableState.update { it.copy(codeFor = null, error = null) }

    override fun sendCode(email: String) = work {
        website.sendCode(email.trim(), websiteLanguage(), state.value.isNew)
        mutableState.update { it.copy(codeFor = email.trim()) }
    }

    override fun enterCode(code: String) = work {
        val email = state.value.codeFor ?: return@work
        signIn(Proof.Email(email, code))
    }

    override fun createUnknown() {
        val proof = state.value.unknown ?: return
        mutableState.update { it.copy(isNew = true) }
        work { signIn(proof) }
    }

    override fun bringBack() {
        val proof = state.value.leaving?.proof ?: return
        work { signIn(proof, back = true) }
    }

    private suspend fun signIn(proof: Proof, back: Boolean = false) {
        val isNew = state.value.isNew
        val signedIn = try {
            website.signIn(proof, websiteLanguage(), isNew, back)
        } catch (e: AccountRefusal) {
            val leaving = Leaving.of(e, proof)
            mutableState.update { it.copy(unknown = proof.takeIf { e.reason == NOBODY }, leaving = leaving) }
            if (e.reason == NOBODY || leaving != null) return
            throw e
        }
        preferences.googleSecret.delete()
        preferences.email.set((proof as? Proof.Email)?.email.orEmpty())
        preferences.goneAt.delete()
        preferences.token.set(signedIn.token)
        mutableState.update { it.copy(codeFor = null, unknown = null, leaving = null, hadOne = isNew && !signedIn.made && !signedIn.back, isBack = signedIn.back) }
        load()
    }

    override fun googleAddress(): String {
        val secret = website.newSecret()
        preferences.googleSecret.set(secret)
        preferences.googleIsNew.set(state.value.isNew)
        mutableState.update { it.copy(error = null, isStranger = false) }
        return website.googleAddress(secret)
    }

    /** @param result what the browser brought back: a ticket, or why there is none. */
    fun googleAnswered(result: String) {
        val secret = preferences.googleSecret.get()
        when {
            result == "cancelled" || secret.isEmpty() -> Unit
            result == NOBODY -> mutableState.update { it.copy(isStranger = true) }
            result.length != TICKET_LENGTH -> mutableState.update { it.copy(error = MR.strings.account_error_google) }
            else -> {
                mutableState.update { it.copy(isNew = preferences.googleIsNew.get()) }
                work { signIn(Proof.Google(result, secret)) }
            }
        }
    }

    fun hadOneShown() = mutableState.update { it.copy(hadOne = false) }

    fun returnShown() = mutableState.update { it.copy(isBack = false) }

    fun signOut() {
        val token = preferences.token.get()
        // The phone forgets it at once. Without a connection the website does so after a while.
        signedOut()
        viewModelScope.launch {
            try {
                website.signOut(token)
            } catch (_: IOException) {
            } catch (_: AccountRefusal) {
            }
        }
    }

    /** What is left to do when nobody is signed in any more. */
    fun signedOut() {
        preferences.token.delete()
        preferences.email.delete()
        forget()
        mutableState.update { State(doors = it.doors) }
        if (state.value.doors == null) loadDoors()
    }

    protected fun work(block: suspend () -> Unit) {
        viewModelScope.launch {
            mutableState.update { it.copy(isBusy = true, error = null, isStranger = false) }
            try {
                block()
            } catch (e: AccountRefusal) {
                if (e.reason == SIGNED_OUT) signedOut() else mutableState.update { it.copy(error = errorText(e.reason)) }
            } catch (_: IOException) {
                mutableState.update { it.copy(error = MR.strings.account_problem_offline_now) }
            } catch (_: SerializationException) {
                mutableState.update { it.copy(error = MR.strings.account_problem_broken) }
            } finally {
                mutableState.update { it.copy(isBusy = false) }
            }
        }
    }

    protected open fun errorText(reason: String): StringResource = AccountViewModel.errorText(reason)

    companion object {
        const val SIGNED_OUT = "signed-out"
        private const val NOBODY = "none"
        private const val TICKET_LENGTH = 43
    }
}

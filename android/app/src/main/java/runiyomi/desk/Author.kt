package runiyomi.desk

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import runiyomi.account.AccountRefusal
import runiyomi.account.Website
import runiyomi.account.websiteLanguage
import runiyomi.works.ChapterSender
import runiyomi.works.MyWorks
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.i18n.MR

@Inject
@SingleIn(AppScope::class)
class AuthorPreferences(store: PreferenceStore) : DeskPreferences(store, "author")

/**
 * Someone who publishes, or wants to. Times are in milliseconds since 1970.
 *
 * @param state new, asked (waits for an admin), more (an admin asked something), yes, no, or out (shut out).
 * @param again from when someone who was declined can ask again.
 * @param paused whether new requests are paused.
 */
@Serializable
data class Author(
    val state: String,
    val email: String? = null,
    val pen: String? = null,
    val link: String? = null,
    val about: String? = null,
    val note: String? = null,
    val asked: Long? = null,
    val again: Long? = null,
    val paused: Boolean = false,
) {
    fun canAsk(now: Long) = when (state) {
        "new" -> !paused
        "more" -> true
        "no" -> !paused && (again ?: 0) <= now
        else -> false
    }
}

/** @param code shows that [email] is theirs, where that isn't known yet. */
data class AuthorWishes(val pen: String, val link: String, val about: String, val terms: String, val email: String, val code: String?)

@Inject
@SingleIn(AppScope::class)
class AuthorWebsite(website: Website, preferences: AuthorPreferences) : DeskWebsite(website, preferences, "author") {

    suspend fun look(): Author = get("/api/author")

    suspend fun confirm(email: String) = send("POST", "/api/author/confirm", Confirmation(email, websiteLanguage()))

    suspend fun ask(wishes: AuthorWishes) = with(wishes) { send("PUT", "/api/author/request", Request(pen, link, about, terms, email, mine = true, code)) }

    suspend fun signOutEverywhere() = send("POST", "/api/author/logout?all", emptyMap<String, String>())

    suspend fun delete() = send("DELETE", "/api/author", emptyMap<String, String>())

    @Serializable
    private class Confirmation(val email: String, val lang: String)

    @Serializable
    private class Request(
        val pen: String,
        val link: String,
        val about: String,
        val terms: String,
        val email: String,
        val mine: Boolean,
        val code: String? = null,
    )
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class AuthorViewModel(
    private val website: AuthorWebsite,
    preferences: AuthorPreferences,
    private val works: MyWorks,
    private val sender: ChapterSender,
) : DeskViewModel(website, preferences) {

    private val mutableAuthor = MutableStateFlow<Author?>(null)
    val author: StateFlow<Author?> = mutableAuthor.asStateFlow()

    private val mutableConfirmSentTo = MutableStateFlow<String?>(null)

    /** The address that a code was sent to, for who came with Google. */
    val confirmSentTo: StateFlow<String?> = mutableConfirmSentTo.asStateFlow()

    private val mutableWasDeleted = MutableStateFlow(false)
    val wasDeleted: StateFlow<Boolean> = mutableWasDeleted.asStateFlow()

    /** Null, when someone has to show first that an address is theirs. */
    val knownEmail: String? get() = author.value?.email ?: preferences.email.get().ifEmpty { null }

    init {
        start()
    }

    override suspend fun load() {
        mutableAuthor.value = website.look()
    }

    override fun forget() {
        mutableAuthor.value = null
        mutableConfirmSentTo.value = null
        works.forget()
        sender.forgetAll()
    }

    fun confirm(email: String) = work {
        website.confirm(email.trim())
        mutableConfirmSentTo.value = email.trim()
    }

    /** @param address where we can write to, with the [code] that was sent there. Neither counts when [knownEmail] is there. */
    fun ask(pen: String, link: String, about: String, address: String, code: String) = work {
        val known = knownEmail
        val terms = (state.value.doors ?: website.doors().also { doors -> mutableState.update { it.copy(doors = doors) } }).terms
        try {
            website.ask(AuthorWishes(pen.trim(), link.trim(), about.trim(), terms, known ?: address.trim(), code.trim().takeIf { known == null }))
        } catch (e: AccountRefusal) {
            // They changed while someone was writing
            if (e.reason == "terms") mutableState.update { it.copy(doors = null) }
            // Decided in the meantime, or sent from somewhere else: show how it is now
            if (e.reason != "changed") throw e
        }
        load()
    }

    fun signOutEverywhere() = work {
        website.signOutEverywhere()
        signedOut()
    }

    fun delete() = work {
        website.delete()
        signedOut()
        mutableWasDeleted.value = true
    }

    fun deletionShown() {
        mutableWasDeleted.value = false
    }

    override fun errorText(reason: String) = when (reason) {
        "link" -> MR.strings.author_error_link
        "wrong" -> MR.strings.author_error_wrong
        "waiting" -> MR.strings.author_error_waiting
        "later" -> MR.strings.author_error_later
        "paused" -> MR.strings.author_paused
        else -> super.errorText(reason)
    }
}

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
import runiyomi.account.Goodbye
import runiyomi.account.Website
import runiyomi.account.goneAt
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

data class AuthorWishes(val pen: String, val link: String, val about: String, val terms: String, val email: String)

/** Something that an author has to fill in. [LONGER] is when there is too little about the manga. */
enum class Part { PEN, LINK, ABOUT, ADDRESS, CODE, LONGER, TICK }

/**
 * What an author has filled in so far.
 *
 * @param address where we can write to. It only counts once it's confirmed.
 * @param wasSent whether the code is on its way to the address.
 */
data class RequestDraft(
    val pen: String = "",
    val link: String = "",
    val about: String = "",
    val address: String = "",
    val wasSent: Boolean = false,
    val isConfirmed: Boolean = false,
    val isTicked: Boolean = false,
) {
    /** What is left to do. The last two only count when nothing else is left. */
    fun missing(): List<Part> {
        val empty = listOfNotNull(
            Part.PEN.takeIf { pen.isBlank() },
            Part.LINK.takeIf { link.isBlank() },
            Part.ABOUT.takeIf { about.isBlank() },
            (if (wasSent || address.isNotBlank()) Part.CODE else Part.ADDRESS).takeIf { !isConfirmed },
        )
        return when {
            empty.isNotEmpty() -> empty
            about.trim().length < 10 -> listOf(Part.LONGER)
            !isTicked -> listOf(Part.TICK)
            else -> emptyList()
        }
    }
}

@Inject
@SingleIn(AppScope::class)
class AuthorWebsite(website: Website, preferences: AuthorPreferences) : DeskWebsite(website, preferences, "author") {

    suspend fun look(): Author = get("/api/author")

    suspend fun confirm(email: String) = send("POST", "/api/author/confirm", Confirmation(email, websiteLanguage()))

    /** With the right [code] the address is theirs, and the website remembers that. */
    suspend fun prove(email: String, code: String) = send("PUT", "/api/author/confirm", Proven(email, code))

    suspend fun ask(wishes: AuthorWishes) = with(wishes) { send("PUT", "/api/author/request", Request(pen, link, about, terms, email, mine = true)) }

    suspend fun signOutEverywhere() = send("POST", "/api/author/logout?all", emptyMap<String, String>())

    /** @return until when the account can come back, or null when nothing was in it and it's gone. */
    suspend fun delete(): Long? {
        val goodbye = Goodbye(preferences.email.get().ifEmpty { null }, websiteLanguage(), website.device)
        return website.goneAt(website.text("DELETE", "/api/author", preferences.token.get(), website.body(goodbye)))
    }

    @Serializable
    private class Confirmation(val email: String, val lang: String)

    @Serializable
    private class Proven(val email: String, val code: String)

    @Serializable
    private class Request(
        val pen: String,
        val link: String,
        val about: String,
        val terms: String,
        val email: String,
        val mine: Boolean,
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

    private val mutableConfirmed = MutableStateFlow<String?>(null)

    /** The address that was just confirmed, to say so. */
    val confirmed: StateFlow<String?> = mutableConfirmed.asStateFlow()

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
        mutableConfirmed.value = null
        works.forget()
        sender.forgetAll()
    }

    fun confirm(email: String) = work {
        website.confirm(email.trim())
        mutableConfirmSentTo.value = email.trim()
    }

    fun prove(code: String) = work {
        val email = confirmSentTo.value ?: return@work
        website.prove(email, code)
        load()
        mutableConfirmed.value = email
    }

    /** Only once [knownEmail] is there. */
    fun ask(pen: String, link: String, about: String) = work {
        val email = knownEmail ?: return@work
        val terms = (state.value.doors ?: website.doors().also { doors -> mutableState.update { it.copy(doors = doors) } }).terms
        try {
            website.ask(AuthorWishes(pen.trim(), link.trim(), about.trim(), terms, email))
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
        val goneAt = website.delete()
        signedOut()
        preferences.goneAt.set(goneAt ?: 0)
        mutableWasDeleted.value = goneAt == null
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

package runiyomi.desk

import androidx.lifecycle.ViewModel
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import runiyomi.account.Website
import tachiyomi.core.common.preference.PreferenceStore

// What the website tells admins, see site/admin.js and the files next to it. Days are written as 2027-01-31 and are in UTC, times are in
// milliseconds since 1970.

/** @param rights what this admin may use, see [Right]. */
@Serializable
data class Admin(
    val email: String,
    @SerialName("super") val isSuper: Boolean = false,
    val rights: List<String> = emptyList(),
    val agreed: Boolean = false,
    val terms: String = "",
) {
    fun can(right: Right) = right.id in rights
}

enum class Right(val title: String) {
    AUTHORS("Authors"),
    ANALYTICS("Analytics"),
    SURVEYS("Surveys"),
    MESSAGES("Messages"),
    SCHEDULE("Schedule"),
    SETTINGS("Settings"),
    ACTIVITY("Activity"),
    WORKS("Manga"),
    ;

    val id = name.lowercase()

    companion object {
        /** The names of what is in [rights], as the activity keeps it: "authors, surveys". */
        fun names(rights: String?) = rights.orEmpty().split(", ").mapNotNull { id -> entries.find { it.id == id }?.title }.joinToString().ifEmpty { "Nothing" }
    }
}

/** @param isSuper whether who asks may delete an account for good. */
@Serializable
data class Requests(val authors: List<Request> = emptyList(), @SerialName("super") val isSuper: Boolean = false) {
    val waiting get() = authors.count { it.state == "asked" }
}

/** An author as admins see them. [by] is only there for super admins. [leaving] is until when an account that was deleted can come back. */
@Serializable
data class Request(
    val id: Int,
    val state: String,
    val email: String? = null,
    val pen: String? = null,
    val link: String? = null,
    val about: String? = null,
    val asked: Long? = null,
    val note: String? = null,
    val decided: Long? = null,
    val by: String? = null,
    val lang: String = "en",
    val leaving: Long? = null,
)

/** Something that was counted on a day. */
interface Counted {
    val day: String
    val n: Int
}

@Serializable
data class Downloads(
    val version: String = "",
    val file: String? = null,
    val device: String? = null,
    val via: String? = null,
    override val day: String = "",
    val country: String? = null,
    override val n: Int = 0,
) : Counted

@Serializable
data class DayCount(override val day: String, override val n: Int) : Counted

@Serializable
data class LanguageCount(val lang: String? = null, val n: Int = 0)

@Serializable
data class Analytics(
    val today: String,
    val downloads: List<Downloads> = emptyList(),
    val ratings: List<Rating> = emptyList(),
    val best: String? = null,
    val enough: Int = 0,
    val accounts: Accounts = Accounts(),
    val authors: AuthorCounts = AuthorCounts(),
    val use: Use = Use(),
) {
    @Serializable
    data class Rating(val layout: String, val name: String, val n: Int = 0, val average: Double? = null)

    @Serializable
    data class Accounts(val all: Int = 0, val syncing: Int = 0, val active: Int = 0, val phones: Int = 0, val days: List<DayCount> = emptyList())

    @Serializable
    data class AuthorCounts(val states: Map<String, Int> = emptyMap(), val languages: List<LanguageCount> = emptyList())

    /** How much of the free plan is used. */
    @Serializable
    data class Use(
        val bytes: Long = 0,
        val room: Long = 1,
        val writesToday: Long = 0,
        val writesADay: Long = 1,
        val emailsToday: Long = 0,
        val emailsADay: Long = 1,
        val emailsThisMonth: Long = 0,
        val emailsAMonth: Long = 1,
    ) {
        val fullest get() = maxOf(bytes.toDouble() / room, emailsThisMonth.toDouble() / emailsAMonth)
    }
}

@Serializable
data class Words(val question: String = "", val answers: List<String> = emptyList())

@Serializable
data class Surveys(val today: String, val surveys: List<Survey> = emptyList())

@Serializable
data class Survey(
    val id: Int,
    val kind: String,
    val words: Map<String, Words>,
    val starts: String,
    val ends: String,
    val stopped: Long? = null,
    val by: String = "",
    val open: Boolean = false,
    val results: Results = Results(),
) {
    @Serializable
    data class Results(val n: Int = 0, val answers: List<Int> = emptyList(), val average: Double? = null, val days: List<DayCount> = emptyList(), val languages: List<LanguageCount> = emptyList())

    val question get() = words["en"]?.question.orEmpty()

    /** Each answer, and how many chose it. Those of cubes are how many cubes there were. */
    val counts get() = results.answers.mapIndexed { i, n -> (if (kind == CUBES) cubes(i + 1) else words["en"]?.answers?.getOrNull(i).orEmpty()) to n }

    companion object {
        const val CHOICE = "choice"
        const val CUBES = "cubes"
        private fun cubes(n: Int) = if (n == 1) "1 cube" else "$n cubes"
    }
}

/** A question that is there to start from, in every language. The website has the same ones in survey-words.js. */
@Serializable
data class ReadySurvey(val name: String, val kind: String, val words: Map<String, Words>)

@Serializable
data class MessageWords(val title: String = "", val text: String = "")

/** What is there to start from, with the names of all looks. The website has the same in message-words.js. */
@Serializable
data class ReadyMessages(val looks: List<Look>, val ready: List<Ready>) {
    @Serializable
    data class Look(val id: String, val name: String)

    @Serializable
    data class Ready(val name: String, val look: String, val words: Map<String, MessageWords>)
}

@Serializable
data class Messages(val today: String, val messages: List<Sent> = emptyList()) {

    /** @param open whether the app shows it now. */
    @Serializable
    data class Sent(
        val id: Int,
        val words: Map<String, MessageWords>,
        val look: String = PLAIN,
        val link: String? = null,
        val starts: String,
        val ends: String,
        val stopped: Long? = null,
        val made: Long = 0,
        val by: String = "",
        val open: Boolean = false,
    )

    companion object {
        const val PLAIN = "plain"
    }
}

@Serializable
data class Schedule(val today: String, val event: YearlyEvent, val surveys: List<Coming> = emptyList()) {
    @Serializable
    data class Coming(val id: Int, val question: String, val starts: String, val ends: String)
}

/** @param from a day of any year, as 12-31. */
@Serializable
data class YearlyEvent(
    val on: Boolean = true,
    val name: String = "",
    val from: String,
    val to: String,
    val open: Boolean = false,
    val starts: String = "",
    val ends: String = "",
)

/**
 * @param layout the one that new users start with: an id, empty for the app's own choice, or [BEST].
 * @param uploads whether authors can send and change anything.
 * @param adult whether there can be 18+ manga.
 */
@Serializable
data class SharedSettings(val layout: String = "", val paused: Boolean = false, val uploads: Boolean = false, val adult: Boolean = false, val best: String? = null, val layouts: List<Layout> = emptyList()) {
    @Serializable
    data class Layout(val id: String, val name: String)

    fun nameOf(id: String?) = layouts.find { it.id == id }?.name

    companion object {
        const val BEST = "BEST"
    }
}

/**
 * How people can donate, and everything there is to choose from. Only for super admins.
 *
 * @param seen what the list is now. It goes back with a change, so that nobody writes over someone else's.
 * @param most how many ways there can be.
 */
@Serializable
data class DonationDesk(
    val note: String = "",
    val ways: List<DonationWay> = emptyList(),
    val seen: String = "",
    val most: Int = 12,
    val brands: List<Brand> = emptyList(),
    val buttons: List<Said> = emptyList(),
) {
    @Serializable
    data class Brand(val id: String, val name: String, val example: String = "")

    @Serializable
    data class Said(val id: String, val text: String)

    fun nameOf(way: DonationWay) = way.name ?: brands.find { it.id == way.brand }?.name ?: way.brand

    fun textOf(way: DonationWay) = way.own ?: buttons.find { it.id == way.words }?.text ?: way.words

    /** With the way at [from] one place further up or down. */
    fun moved(from: Int, to: Int) = copy(ways = ways.toMutableList().apply { add(to, removeAt(from)) })

    fun with(at: Int, way: DonationWay) = copy(ways = ways.mapIndexed { i, one -> if (i == at) way else one })
}

/**
 * @param words which of the ready texts the button has, or [OWN] for the one in [own].
 * @param name only for another website than the known services.
 */
@Serializable
data class DonationWay(val brand: String, val link: String, val words: String, val on: Boolean = true, val name: String? = null, val own: String? = null) {
    companion object {
        const val OWN = "own"
        const val OTHER = "other"
    }
}

@Serializable
data class Log(val entries: List<Entry> = emptyList(), val more: Boolean = false, val people: List<String> = emptyList())

@Serializable
data class Entry(
    val id: Int = 0,
    val at: Long = 0,
    val who: String,
    val what: String,
    val about: String? = null,
    val was: String? = null,
    val note: String? = null,
)

/** What to show of the activity. Empty means everything. */
data class Wanted(val who: String = "", val what: String = "", val from: String = "", val to: String = "")

/** Where the app crashed or froze. The same crash from many phones is one of them. Only for super admins. */
@Serializable
data class CrashDesk(val crashes: List<One> = emptyList()) {

    /**
     * @param what as in site/crashes.js: crash, freeze, native, memory.
     * @param title the error and where it was.
     * @param came whether it was ticked off as fixed, and a newer version crashed the same way.
     * @param versions of the app that it happened in, the newest first.
     * @param texts what people wrote about it, the newest first.
     */
    @Serializable
    data class One(
        val id: Int,
        val what: String,
        val title: String,
        val state: String = ProblemDesk.OPEN,
        val note: String = "",
        val n: Int = 1,
        val phones: Int = 1,
        val since: Long = 0,
        val came: Boolean = false,
        val versions: List<String> = emptyList(),
        val texts: List<String> = emptyList(),
    )

    fun of(state: String) = crashes.filter { it.state == state }
}

/** One time that it happened. */
@Serializable
data class CrashReport(val text: String = "", val about: Map<String, String> = emptyMap(), val steps: String = "", val log: String = "", val made: Long = 0)

/**
 * What users say is broken. Only for super admins.
 *
 * @param aDay how many reports one phone can send in a day, one of [choices].
 */
@Serializable
data class ProblemDesk(val problems: List<Problem> = emptyList(), val aDay: Int = 0, val choices: List<Int> = emptyList()) {

    /**
     * @param about what the phone says about itself: version, android, phone, lang, layout.
     * @param why what made it spam, see [whySpam].
     * @param note only for super admins.
     * @param answer what the phone that sent it shows.
     * @param n how often, for mistakes of the website itself.
     * @param before how many were sent from the same phone before this one.
     */
    @Serializable
    data class Problem(
        val id: Int,
        val kind: String,
        val text: String,
        val about: Map<String, String> = emptyMap(),
        val log: String = "",
        val mail: String = "",
        val state: String = OPEN,
        val why: String? = null,
        val note: String = "",
        val answer: String = "",
        val n: Int = 1,
        val made: Long = 0,
        val since: Long = 0,
        val blocked: Boolean = false,
        val before: Int = 0,
    ) {
        val isFromWebsite get() = kind == "server"
    }

    fun of(state: String) = problems.filter { it.state == state }

    companion object {
        const val OPEN = "open"
        const val FIXED = "fixed"
        const val SPAM = "spam"
    }
}

@Serializable
data class Team(val supers: List<String> = emptyList(), val admins: List<Member> = emptyList()) {
    @Serializable
    data class Member(val id: Int, val email: String, val added: Long = 0, val by: String = "", val rights: List<String> = emptyList())
}

@Inject
@SingleIn(AppScope::class)
class AdminPreferences(store: PreferenceStore) : DeskPreferences(store, "admin")

@Inject
@SingleIn(AppScope::class)
class AdminWebsite(website: Website, preferences: AdminPreferences) : DeskWebsite(website, preferences, "admin") {

    suspend fun me(): Admin = get("/api/admin")
    suspend fun agree(terms: String) = post("agree", mapOf("terms" to terms))

    suspend fun authors(): Requests = get("/api/admin/authors")
    suspend fun decide(id: Int, state: String, note: String) = post("decide", Decision(id, state, note))

    suspend fun analytics(): Analytics = get("/api/admin/analytics")

    suspend fun surveys(): Surveys = get("/api/admin/surveys")
    suspend fun saveSurvey(id: Int?, kind: String, words: Map<String, Words>, starts: String, ends: String) =
        post("survey", SurveyToSave(kind, words.mapValues { (_, one) -> SentWords(one.question, one.answers.takeIf { kind == Survey.CHOICE }) }, starts, ends, id))
    suspend fun endSurvey(id: Int) = post("survey/end", mapOf("id" to id))
    suspend fun removeSurvey(id: Int) = post("survey/remove", mapOf("id" to id))

    suspend fun messages(): Messages = get("/api/admin/messages")
    suspend fun sendMessage(words: Map<String, MessageWords>, look: String, link: String, starts: String, ends: String) =
        post("message", MessageToSend(words.mapValues { (_, one) -> SentMessage(one.title, one.text) }, look, link, starts, ends))
    suspend fun endMessage(id: Int) = post("message/end", mapOf("id" to id))
    suspend fun removeMessage(id: Int) = post("message/remove", mapOf("id" to id))

    suspend fun schedule(): Schedule = get("/api/admin/schedule")
    suspend fun saveEvent(on: Boolean, name: String, from: String, to: String) = post("event", EventToSave(on, name, from, to))

    suspend fun settings(): SharedSettings = get("/api/admin/settings")
    suspend fun setLayout(layout: String) = post("setting", LayoutSetting("layout", layout))
    suspend fun setPaused(paused: Boolean) = post("setting", SwitchSetting("paused", paused))
    suspend fun setUploads(open: Boolean) = post("setting", SwitchSetting("uploads", open))
    suspend fun setAdult(allowed: Boolean) = post("setting", SwitchSetting("adult", allowed))

    suspend fun donations(): DonationDesk = get("/api/admin/donations")
    suspend fun saveDonations(desk: DonationDesk) = post("donations", DonationsToSave(desk.ways.map { DonationWayToSave(it.brand, it.link, it.words, it.on, it.name.orEmpty(), it.own.orEmpty()) }, desk.note, desk.seen))

    suspend fun problems(): ProblemDesk = get("/api/admin/problems")
    suspend fun changeProblem(id: Int, state: String? = null, note: String? = null, answer: String? = null) = post("problem", ProblemChange(id, state, note, answer))
    suspend fun blockProblems(id: Int, block: Boolean) = post("problem/block", ProblemBlock(id, block))
    suspend fun limitProblems(aDay: Int) = post("problems/limit", mapOf("aDay" to aDay))

    suspend fun emptySpam() = post("problems/empty", emptyMap<String, String>())

    suspend fun crashes(): CrashDesk = get("/api/admin/crashes")
    suspend fun crashReports(id: Int): List<CrashReport> = get<CrashReports>("/api/admin/crash?id=$id").reports
    suspend fun changeCrash(id: Int, state: String? = null, note: String? = null) = post("crash", CrashChange(id, state, note))
    suspend fun removeCrash(id: Int) = post("crash/remove", mapOf("id" to id))

    suspend fun works(): WorksDesk = get("/api/admin/works")
    suspend fun work(series: Int): DeskWork = get("/api/admin/work?series=$series")
    suspend fun workCover(series: Int): ByteArray = website.call("GET", "/api/admin/cover?series=$series", preferences.token.get()) { it.body.bytes() }
    suspend fun page(chapter: Int, n: Int): ByteArray = website.call("GET", "/api/admin/page?chapter=$chapter&n=$n", preferences.token.get()) { it.body.bytes() }
    suspend fun decideChapter(chapter: Int, state: String, note: String) = post("works/decide", ChapterDecision(chapter, state, note))
    suspend fun decideWork(series: Int, state: String, note: String) = post("works/series", WorkDecision(series, state, note))
    suspend fun labelWork(series: Int, adult: Boolean) = post("works/adult", WorkLabel(series, adult))
    /** Deletes something for good now, before its thirty days are over. Only for super admins. @param kind series or chapter. */
    suspend fun destroyWork(kind: String, id: Int) = post("works/destroy", Destroyed(kind, id))
    suspend fun destroyAuthor(id: Int) = post("author/destroy", mapOf("id" to id))
    suspend fun closeReports(series: Int) = post("works/reports", mapOf("series" to series))

    /** @param before only what is older than this entry. */
    suspend fun log(wanted: Wanted = Wanted(), before: Int? = null): Log {
        val address = HttpUrl.Builder().scheme("https").host("localhost").encodedPath("/api/admin/log").apply {
            mapOf("who" to wanted.who, "what" to wanted.what, "from" to wanted.from, "to" to wanted.to, "before" to before?.toString().orEmpty())
                .filterValues { it.isNotEmpty() }
                .forEach { (name, value) -> addQueryParameter(name, value) }
        }.build()
        return get(listOfNotNull(address.encodedPath, address.encodedQuery).joinToString("?"))
    }

    suspend fun team(): Team = get("/api/admin/team")
    suspend fun add(email: String): Boolean = website.json.decodeFromString<Added>(
        website.text("POST", "/api/admin/add", preferences.token.get(), website.body(mapOf("email" to email))),
    ).mailed
    suspend fun remove(id: Int) = post("remove", mapOf("id" to id))
    suspend fun setRights(id: Int, rights: List<String>) = post("rights", Rights(id, rights))

    private suspend inline fun <reified T> post(what: String, value: T) = send("POST", "/api/admin/$what", value)

    @Serializable
    private class ProblemChange(val id: Int, val state: String? = null, val note: String? = null, val answer: String? = null)

    @Serializable
    private class CrashChange(val id: Int, val state: String? = null, val note: String? = null)

    @Serializable
    private class CrashReports(val reports: List<CrashReport> = emptyList())

    @Serializable
    private class ProblemBlock(val id: Int, val block: Boolean)

    @Serializable
    private class Decision(val id: Int, val state: String, val note: String)

    @Serializable
    private class SentWords(val question: String, val answers: List<String>? = null)

    @Serializable
    private class SurveyToSave(val kind: String, val words: Map<String, SentWords>, val starts: String, val ends: String, val id: Int? = null)

    @Serializable
    private class SentMessage(val title: String, val text: String)

    @Serializable
    private class MessageToSend(val words: Map<String, SentMessage>, val look: String, val link: String, val starts: String, val ends: String)

    /** Everything is written out, as the website doesn't guess. */
    @Serializable
    private class DonationWayToSave(val brand: String, val link: String, val words: String, val on: Boolean, val name: String, val own: String)

    @Serializable
    private class DonationsToSave(val ways: List<DonationWayToSave>, val note: String, val seen: String)

    @Serializable
    private class EventToSave(val on: Boolean, val name: String, val from: String, val to: String)

    @Serializable
    private class LayoutSetting(val name: String, val value: String)

    @Serializable
    private class SwitchSetting(val name: String, val value: Boolean)

    @Serializable
    private class ChapterDecision(val chapter: Int, val state: String, val note: String)

    @Serializable
    private class WorkDecision(val series: Int, val state: String, val note: String)

    @Serializable
    private class WorkLabel(val series: Int, val adult: Boolean)

    @Serializable
    private class Destroyed(val kind: String, val id: Int)

    @Serializable
    private class Rights(val id: Int, val rights: List<String>)

    @Serializable
    private class Added(val mailed: Boolean = false)
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class AdminViewModel(
    val website: AdminWebsite,
    preferences: AdminPreferences,
) : DeskViewModel(website, preferences) {

    private val mutableMe = MutableStateFlow<Admin?>(null)
    val me: StateFlow<Admin?> = mutableMe.asStateFlow()

    init {
        start()
    }

    override suspend fun load() {
        mutableMe.value = website.me()
    }

    override fun forget() {
        mutableMe.value = null
    }

    /** Nothing else opens before an admin has accepted the terms. */
    fun agree() = work {
        val terms = me.value?.terms ?: return@work
        try {
            website.agree(terms)
        } finally {
            // Also when they changed while someone was reading them
            load()
        }
    }
}

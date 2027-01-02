package runiyomi.problem

import android.os.Build
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.tachiyomi.BuildConfig
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import logcat.LogPriority
import runiyomi.account.Website
import runiyomi.account.websiteLanguage
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR

/** What a problem is about, as in site/problems.js. */
enum class ProblemKind(val title: StringResource) {
    READING(MR.strings.pref_category_reader),
    LIBRARY(MR.strings.label_library),
    SOURCES(MR.strings.label_extensions),
    DOWNLOADS(MR.strings.pref_category_downloads),
    VIDEO(MR.strings.local_filter_videos),
    TRANSLATE(MR.strings.translate_title),
    ACCOUNT(MR.strings.account),
    LOOKS(MR.strings.pref_category_layout),
    IDEA(MR.strings.problem_idea),
    OTHER(MR.strings.originals_other),
    ;

    val id = name.lowercase()
}

/**
 * Something that was reported on this phone.
 *
 * @param mark a random number for this report alone. Only who knows it can ask how it's going.
 * @param isHeard whether the news about it were shown.
 */
@Serializable
data class SentProblem(
    val mark: String,
    val kind: String,
    val text: String,
    val at: Long,
    val state: String = OPEN,
    val answer: String = "",
    val isHeard: Boolean = true,
) {
    val isFixed get() = state == FIXED

    /** An idea isn't something broken, so it's never called fixed. */
    val isIdea get() = kind == ProblemKind.IDEA.id

    /** How it's going, in a word. */
    val word get() = if (!isFixed) MR.strings.problem_received else if (isIdea) MR.strings.problem_done else MR.strings.problem_fixed

    companion object {
        const val OPEN = "open"
        const val FIXED = "fixed"
    }
}

@Serializable
data class ProblemNews(val problems: List<One> = emptyList()) {
    @Serializable
    data class One(val mark: String, val state: String = SentProblem.OPEN, val answer: String = "")
}

@Serializable
data class ProblemToSend(
    val mark: String,
    val sender: String,
    val kind: String,
    val text: String,
    val about: Map<String, String>,
    val mail: String,
    val log: String,
)

@Inject
class ProblemWebsite(private val website: Website) {
    suspend fun send(problem: ProblemToSend) {
        website.text("POST", "/api/problem", "", website.body(problem))
    }

    suspend fun news(marks: List<String>): ProblemNews =
        website.json.decodeFromString(website.text("POST", "/api/problem/news", "", website.body(mapOf("marks" to marks))))
}

/** Telling Rubiks what doesn't work, and hearing when it does again. */
@Inject
@SingleIn(AppScope::class)
class Problems(
    store: PreferenceStore,
    private val website: ProblemWebsite,
    private val uiPreferences: UiPreferences,
    json: Json,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Made for the first report. It says which reports are from the same phone, and nothing else. */
    private val phone = store.getString(Preference.appStateKey("problem_phone"), "")
    private val askedOn = store.getString(Preference.appStateKey("problem_asked_on"), "")

    /** The newest first. */
    val sent: Preference<List<SentProblem>> = store.getObjectFromString(
        key = Preference.appStateKey("problems_sent"),
        defaultValue = emptyList(),
        serializer = { json.encodeToString(ListSerializer(SentProblem.serializer()), it) },
        deserializer = { runCatching { json.decodeFromString(ListSerializer(SentProblem.serializer()), it) }.getOrDefault(emptyList()) },
    )

    /** What goes along with every report. */
    fun about(): Map<String, String> = mapOf(
        "version" to BuildConfig.VERSION_NAME,
        "android" to Build.VERSION.RELEASE.orEmpty(),
        "phone" to "${Build.MANUFACTURER} ${Build.MODEL}",
        "lang" to websiteLanguage(),
        "layout" to uiPreferences.appLayout.get().name,
    )

    /** The random number of this phone, which crashes are sent with too. */
    fun sender(): String {
        if (phone.get().isEmpty()) phone.set(UUID.randomUUID().toString())
        return phone.get()
    }

    /**
     * Throws when it didn't arrive.
     *
     * @param mark the same one when it's tried again, so that it can't arrive twice.
     */
    suspend fun tell(mark: String, kind: ProblemKind, text: String, mail: String = "", log: String = "", now: Long = System.currentTimeMillis()) {
        val said = text.trim().take(LONGEST)
        website.send(ProblemToSend(mark, sender(), kind.id, said, about(), mail.trim(), log))
        sent.set((listOf(SentProblem(mark, kind.id, said.take(300), now)) + sent.get()).distinctBy { it.mark }.take(KEPT))
    }

    /** Call when the app is opened. It asks once a day, and only while something is open. */
    fun opened() {
        scope.launch { refresh() }
    }

    suspend fun refresh(day: String = LocalDate.now().toString(), isAsked: Boolean = false) {
        val open = sent.get().filterNot { it.isFixed }.map { it.mark }
        if (open.isEmpty() || (!isAsked && askedOn.get() == day)) return
        try {
            val news = website.news(open).problems.associateBy { it.mark }
            askedOn.set(day)
            sent.set(
                sent.get().map { old ->
                    val new = news[old.mark] ?: return@map old
                    val isNew = (new.state == SentProblem.FIXED && !old.isFixed) || (new.answer.isNotEmpty() && new.answer != old.answer)
                    old.copy(state = new.state, answer = new.answer, isHeard = old.isHeard && !isNew)
                },
            )
        } catch (e: IOException) {
            logcat(LogPriority.INFO, e)
        } catch (e: SerializationException) {
            logcat(LogPriority.WARN, e)
        }
    }

    /** News about a report that weren't shown yet. */
    fun toHear(): SentProblem? = sent.get().find { !it.isHeard }

    fun heard(mark: String? = null) {
        if (sent.get().any { !it.isHeard }) sent.set(sent.get().map { if (mark == null || it.mark == mark) it.copy(isHeard = true) else it })
    }

    /** The app's own errors since it was started, the newest ones. Android doesn't let it see those of other apps. */
    suspend fun errorLog(): String = withContext(Dispatchers.IO) {
        try {
            ProcessBuilder("logcat", "-d", "-v", "time", "*:E").redirectErrorStream(true).start().inputStream.bufferedReader().use { it.readText() }.takeLast(LOG)
        } catch (e: IOException) {
            logcat(LogPriority.WARN, e)
            ""
        }
    }

    companion object {
        const val SHORTEST = 10
        const val LONGEST = 2000
        const val LOG = 12_000
        private const val KEPT = 20
    }
}

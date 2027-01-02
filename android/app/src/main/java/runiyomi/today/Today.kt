package runiyomi.today

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.tachiyomi.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import logcat.LogPriority
import runiyomi.account.AccountRefusal
import runiyomi.account.websiteLanguage
import runiyomi.layout.AppLayout
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.util.system.logcat
import java.io.IOException
import java.time.LocalDate
import java.util.UUID

/**
 * A short question from the website, in the app's language.
 *
 * @param kind "choice" between [answers], or "cubes", a rating from 1 to 5. There can be others one day.
 * @param ends the last day it's asked, as 2027-01-31.
 */
@Serializable
data class Survey(
    val id: Int,
    val kind: String,
    val question: String,
    val answers: List<String> = emptyList(),
    val ends: String = "",
) {
    val isCubes get() = kind == "cubes"
    val isKnown get() = isCubes || (kind == "choice" && answers.isNotEmpty())
}

/**
 * Something an admin tells everyone who uses the app.
 *
 * @param look the id of a [MessageLook], null for a plain one.
 */
@Serializable
data class Message(val id: Int, val title: String, val text: String, val link: String? = null, val look: String? = null) {
    val safeLink get() = link?.takeIf { it.startsWith("https://") }
}

/**
 * @param layout the name of the layout that new users start with, null for the app's own choice.
 * @param again in how many seconds the website wants to be asked again, at the earliest.
 */
@Serializable
data class News(
    val layout: String? = null,
    val surveys: List<Survey> = emptyList(),
    val messages: List<Message> = emptyList(),
    val again: Long = 3600,
)

/** @param mark a random number for this answer alone, so that nobody is counted twice and nothing can be put together. */
@Serializable
data class SurveyAnswer(
    val survey: Int,
    val answer: Int,
    val mark: String,
    val lang: String,
    val version: String,
    val test: Boolean,
)

/** What the website says each day and in between, and the answers that go back to it. */
@Inject
@SingleIn(AppScope::class)
class Today(
    store: PreferenceStore,
    private val uiPreferences: UiPreferences,
    private val basePreferences: BasePreferences,
    private val website: TodayWebsite,
    private val json: Json,
) {
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val news = store.stored("today_news", News(), News.serializer())

    /** The day and the language the news are of. */
    private val newsOf = store.getString(Preference.appStateKey("today_news_of"), "")

    private val askedAt = store.getLong(Preference.appStateKey("today_asked_at"), 0)

    /** After the website said no. */
    private var restsSince: Long? = null

    /** Messages that were closed. */
    private val seen = store.stored("today_seen", emptySet(), SetSerializer(Int.serializer()))

    /** Questions that were answered or skipped. */
    private val done = store.stored("today_done", emptySet(), SetSerializer(Int.serializer()))
    private val waiting = store.stored("today_waiting", emptyList(), ListSerializer(SurveyAnswer.serializer()))

    private fun <T> PreferenceStore.stored(key: String, default: T, serializer: KSerializer<T>) = getObjectFromString(
        key = Preference.appStateKey(key),
        defaultValue = default,
        serializer = { json.encodeToString(serializer, it) },
        deserializer = { runCatching { json.decodeFromString(serializer, it) }.getOrDefault(default) },
    )

    /** Says when there may be something new to show. */
    val changes: Flow<Unit> = merge(news.changes(), seen.changes(), uiPreferences.showMessages.changes(), basePreferences.shownOnboardingFlow.changes()).map {}

    /** Call when the app is opened, and now and then while it stays open. It costs nothing when there is nothing to do. */
    fun opened() {
        scope.launch {
            send()
            refresh()
        }
    }

    /** Asks the website, not more often than it wants. Without a connection it's tried again the next time. */
    suspend fun refresh(
        day: LocalDate = LocalDate.now(),
        language: String = websiteLanguage(),
        now: Long = System.currentTimeMillis(),
    ) = lock.withLock {
        val rest = news.get().again.coerceIn(SHORTEST, LONGEST) * 1000
        // A clock that was turned back doesn't count
        if (restsSince?.let { now - it in 0..<rest } == true) return@withLock
        val of = "$day $language"
        if (newsOf.get() == of && now - askedAt.get() in 0..<rest) return@withLock
        try {
            news.set(website.load(language))
            newsOf.set(of)
            askedAt.set(now)
            restsSince = null
        } catch (e: IOException) {
            if (e is AccountRefusal) restsSince = now
            logcat(LogPriority.INFO, e)
        } catch (e: SerializationException) {
            logcat(LogPriority.WARN, e)
        }
    }

    /** The next [refresh] asks the website, however recently it was asked. */
    fun forget() {
        restsSince = null
        newsOf.set("")
    }

    /** What someone new to the app starts with, if the website has a say in it and this version has that layout. */
    fun startLayout(): AppLayout? = AppLayout.entries.find { it.name == news.get().layout }

    /** The oldest message that wasn't closed yet. */
    fun toShow(): Message? = news.get().messages.takeIf { uiPreferences.showMessages.get() && basePreferences.shownOnboardingFlow.get() }?.find { it.id !in seen.get() }

    fun shown(message: Message) = seen.set(seen.get() + message.id)

    fun toAsk(day: LocalDate = LocalDate.now()): Survey? {
        if (!uiPreferences.askSurveys.get() || !basePreferences.shownOnboardingFlow.get()) return null
        return news.get().surveys.find { it.isKnown && it.id !in done.get() && it.ends >= day.toString() }
    }

    fun skip(survey: Survey) = done.set(done.get() + survey.id)

    /** Keeps the answer until [send]. */
    fun answer(survey: Survey, answer: Int, language: String = websiteLanguage()) {
        waiting.set(
            waiting.get() + SurveyAnswer(
                survey = survey.id,
                answer = answer,
                mark = UUID.randomUUID().toString(),
                lang = language,
                version = BuildConfig.VERSION_NAME.substringBefore('-'),
                test = BuildConfig.DEBUG,
            ),
        )
        skip(survey)
    }

    fun sendSoon() {
        scope.launch { send() }
    }

    /** What can't be sent now is kept for the next time, unless the website will never take it. */
    suspend fun send() = lock.withLock {
        for (answer in waiting.get()) {
            try {
                website.send(answer)
            } catch (e: IOException) {
                val isRefused = e is AccountRefusal && e.status in REFUSED
                if (!isRefused) continue
            }
            waiting.set(waiting.get() - answer)
        }
    }

    private companion object {
        /** It's wrong, or the question is over. */
        val REFUSED = setOf(400, 409)

        /** In seconds. */
        const val SHORTEST = 300L
        const val LONGEST = 86_400L
    }
}

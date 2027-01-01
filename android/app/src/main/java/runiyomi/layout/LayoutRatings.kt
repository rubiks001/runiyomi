package runiyomi.layout

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.jsonMime
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import logcat.LogPriority
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.core.common.Constants
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.util.system.logcat
import java.io.IOException
import java.time.LocalDate
import java.util.UUID

/**
 * How a layout was used and rated on this phone.
 *
 * @param days on how many different days it was used, from [first] to [last], which are days since 1970.
 * @param cubes the rating from 1 to 5, or 0.
 * @param mark a random number for this layout. The website replaces a rating by a newer one with the same mark.
 */
@Serializable
data class LayoutUse(
    val days: Int = 0,
    val first: Long = 0,
    val last: Long = 0,
    val wasAsked: Boolean = false,
    val cubes: Int = 0,
    val mark: String = "",
    val isSent: Boolean = false,
) {
    fun usedOn(day: Long) = when {
        days == 0 -> copy(days = 1, first = day, last = day)
        // The clock can also have been set back
        day <= last -> this
        else -> copy(days = days + 1, last = day)
    }

    fun rated(cubes: Int) = copy(
        wasAsked = true,
        cubes = cubes,
        mark = mark.ifEmpty { UUID.randomUUID().toString() },
        isSent = false,
    )

    /** Known well enough for an opinion. */
    val isKnown get() = days >= MIN_DAYS && last - first >= MIN_AGE
}

// Not in a private companion object, as that would hide the serializer
private const val MIN_DAYS = 7
private const val MIN_AGE = 14

/**
 * Asks once for each layout how someone likes it, and sends the answer to the website if there is one. What the ratings
 * lead to is only for people who are new: the layout someone uses never changes by itself.
 */
@Inject
@SingleIn(AppScope::class)
class LayoutRatings(
    preferenceStore: PreferenceStore,
    private val uiPreferences: UiPreferences,
    private val basePreferences: BasePreferences,
    private val network: NetworkHelper,
    private val json: Json,
) {
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val uses = AppLayout.entries.associateWith { layout ->
        preferenceStore.getObjectFromString(
            key = Preference.appStateKey("layout_use_${layout.name}"),
            defaultValue = LayoutUse(),
            serializer = json::encodeToString,
            deserializer = { runCatching { json.decodeFromString<LayoutUse>(it) }.getOrDefault(LayoutUse()) },
        )
    }

    private val best = preferenceStore.getString(Preference.appStateKey("layout_best"), "")
    private val bestDay = preferenceStore.getLong(Preference.appStateKey("layout_best_day"), 0)

    /** The name of the highest rated layout, which can be one that this version doesn't have. Empty if there is none. */
    val bestName: Preference<String> = best

    fun use(layout: AppLayout): Preference<LayoutUse> = uses.getValue(layout)

    /** Call when the app is opened. */
    fun opened(today: Long = LocalDate.now().toEpochDay()) {
        if (!basePreferences.shownOnboardingFlow.get()) return
        val preference = uiPreferences.appLayout
        val layout = preference.get()
        // Whoever uses the app keeps their layout when new users start with another one
        if (!preference.isSet()) preference.set(layout)
        use(layout).run { set(get().usedOn(today)) }
        scope.launch { send() }
    }

    /** The layout to ask about, if it's time to. */
    fun toAsk(): AppLayout? {
        if (!uiPreferences.askLayoutRating.get()) return null
        return uiPreferences.appLayout.get().takeIf { use(it).get().run { isKnown && !wasAsked } }
    }

    fun skip(layout: AppLayout) = use(layout).run { set(get().copy(wasAsked = true)) }

    fun rate(layout: AppLayout, cubes: Int) {
        use(layout).run { set(get().rated(cubes)) }
        scope.launch { send() }
    }

    /** Sends what couldn't be sent before too. Without a connection it's kept for the next time. */
    private suspend fun send() {
        lock.withLock {
            uses.forEach { (layout, preference) ->
                val use = preference.get()
                if (use.cubes == 0 || use.isSent) return@forEach
                val isDone = quietly { post(layout, use) } ?: false
                // Not if it was changed in the meantime
                if (isDone && preference.get() == use) preference.set(use.copy(isSent = true))
            }
        }
    }

    private suspend fun post(layout: AppLayout, use: LayoutUse): Boolean {
        val rating = Rating(
            layout = layout.name,
            cubes = use.cubes,
            version = BuildConfig.VERSION_NAME.substringBefore('-'),
            mark = use.mark,
            test = BuildConfig.DEBUG,
        )
        val body = json.encodeToString(rating).toRequestBody(jsonMime)
        try {
            network.client.newCall(POST(ADDRESS, body = body)).awaitSuccess().close()
        } catch (e: HttpException) {
            // Trying again wouldn't change that it isn't accepted
            if (e.code != 400) throw e
        }
        return true
    }

    /** Asks the website for the highest rated layout, once a day at most. */
    suspend fun refreshBest(today: Long = LocalDate.now().toEpochDay()) = withContext(Dispatchers.IO) {
        if (bestDay.get() == today) return@withContext
        val answer = quietly {
            with(json) { network.client.newCall(GET(ADDRESS)).awaitSuccess().parseAs<Best>() }
        } ?: return@withContext
        best.set(answer.best.orEmpty())
        bestDay.set(today)
    }

    private inline fun <T> quietly(block: () -> T): T? = try {
        block()
    } catch (e: IOException) {
        null
    } catch (e: HttpException) {
        logcat(LogPriority.WARN, e)
        null
    }

    @Serializable
    private data class Rating(
        val layout: String,
        val cubes: Int,
        val version: String,
        val mark: String,
        val test: Boolean,
    )

    @Serializable
    private data class Best(val best: String? = null)

    companion object {
        private const val ADDRESS = "${Constants.URL_WEBSITE}/ratings"

        /** Up to 0.14.0 the layout was only stored when someone chose one. */
        private const val LAST_WITHOUT_STORING = 53

        /**
         * Keeps Classic for whoever had it without choosing it, also when a later version starts new users with another
         * layout. Call before the version that was used last is replaced by this one.
         */
        fun keepLayout(lastVersionCode: Int, preferences: UiPreferences) {
            val layout = preferences.appLayout
            if (lastVersionCode in 1..LAST_WITHOUT_STORING && !layout.isSet()) layout.set(AppLayout.CLASSIC)
        }
    }
}

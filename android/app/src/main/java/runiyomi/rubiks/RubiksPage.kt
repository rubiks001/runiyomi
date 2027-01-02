package runiyomi.rubiks

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import logcat.LogPriority
import runiyomi.account.Website
import runiyomi.account.websiteAddress
import runiyomi.account.websiteLanguage
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Something else by Rubiks. [kind] is "tool" or "game". */
@Serializable
data class RubiksLink(
    val id: String,
    val name: String,
    val url: String,
    val text: String = "",
    val kind: String = "",
    val icon: String = "",
)

/** The website writes it for each language, see `more` in site/build.py. The same files are inside the app. */
@Serializable
data class RubiksPage(
    val intro: String = "",
    val parts: List<Part> = emptyList(),
    val contact: String = "",
    val empty: String = "",
    val failed: String = "",
    val apps: List<RubiksLink> = emptyList(),
) {
    @Serializable
    data class Part(val title: String, val text: String)

    val tools get() = apps.filter { it.kind == "tool" }
    val games get() = apps.filter { it.kind == "game" }

    /** Without links that don't lead to a website. */
    fun checked() = copy(
        contact = contact.takeIf(::isSafe).orEmpty(),
        apps = apps.filter { isSafe(it.url) },
    )

}

/**
 * How people can donate, as it was chosen on the admin page, see site/donations.js.
 *
 * @param note a message above the ways.
 */
@Serializable
data class Donations(val note: String = "", val ways: List<Way> = emptyList()) {

    /** @param text what the button says. */
    @Serializable
    data class Way(val name: String, val link: String, val text: String)

    fun checked() = copy(ways = ways.filter { isSafe(it.link) })
}

private fun isSafe(url: String) = url.startsWith("https://")

/** Shows the copy inside the app at once, and a newer one from the website when there is one. */
@Inject
@SingleIn(AppScope::class)
class RubiksPages(
    private val context: Context,
    private val network: NetworkHelper,
    private val json: Json,
    private val website: Website,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var language = ""

    private val mutablePage = MutableStateFlow(RubiksPage())
    val page: StateFlow<RubiksPage> = mutablePage.asStateFlow()

    /** Call when something is about to show it. Costs nothing when it's known already. */
    fun load() {
        scope.launch {
            lock.withLock {
                val now = websiteLanguage()
                val kept = File(context.filesDir, "rubiks-$now.json")
                if (now != language) {
                    mutablePage.value = (kept.takeIf { it.exists() }?.readText()?.let(::read) ?: read(bundled(now)) ?: RubiksPage())
                    language = now
                }
                if (System.currentTimeMillis() - kept.lastModified() in 0..<FRESH && read(kept.readText()) != null) return@withLock
                try {
                    val text = network.client.newCall(GET("${websiteAddress(context)}/more/$now.json")).awaitSuccess().use { it.body.string() }
                    read(text)?.let {
                        kept.writeText(text)
                        mutablePage.value = it
                    }
                } catch (e: IOException) {
                    logcat(LogPriority.INFO, e)
                } catch (e: HttpException) {
                    // The app can be in a language that the website doesn't have
                    logcat(LogPriority.INFO, e)
                }
            }
        }
    }

    /** Asked for each time, so that a change is there at once. */
    suspend fun donations(): Donations = json.decodeFromString<Donations>(website.text("GET", "/api/donations?lang=${websiteLanguage()}", "")).checked()

    private fun read(text: String): RubiksPage? = try {
        // What an older version of the app kept doesn't have every text yet
        json.decodeFromString<RubiksPage>(text).checked().takeIf { it.empty.isNotEmpty() }
    } catch (e: SerializationException) {
        logcat(LogPriority.WARN, e)
        null
    }

    private fun bundled(language: String): String =
        (runCatching { context.assets.open("more/$language.json") }.getOrNull() ?: context.assets.open("more/en.json")).bufferedReader().use { it.readText() }

    /** The picture inside the app, or the one on the website for what came later. */
    fun picture(link: RubiksLink): String = if ("${link.id}.webp" in pictures) "file:///android_asset/more/${link.id}.webp" else websiteAddress(context) + link.icon

    private val pictures by lazy { context.assets.list("more").orEmpty().toSet() }

    private companion object {
        val FRESH = TimeUnit.DAYS.toMillis(1)
    }
}

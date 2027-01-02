package runiyomi.works

import android.util.LruCache
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import runiyomi.account.Website
import runiyomi.account.goneAt
import runiyomi.account.websiteLanguage
import runiyomi.desk.AuthorPreferences
import runiyomi.desk.DeskWebsite
import java.io.File

// What an author publishes, see site/works.js. Sizes are in bytes, times are in milliseconds since 1970.

/**
 * @param open whether anything can be added or changed.
 * @param adult whether there can be 18+ manga at all.
 * @param used how much room this author has taken, of [most].
 */
@Serializable
data class Works(
    val open: Boolean = false,
    val adult: Boolean = false,
    val used: Long = 0,
    val most: Long = 1,
    val limits: Limits = Limits(),
    val genres: List<Genre> = emptyList(),
    val langs: List<String> = emptyList(),
    val series: List<Work> = emptyList(),
    val gone: List<Deleted> = emptyList(),
) {
    /** Whether there is anything to show to an author. */
    val isEmpty get() = !open && series.isEmpty() && gone.isEmpty()

    @Serializable
    data class Limits(val page: Long = 5_000_000, val pages: Int = 200, val chapter: Long = 30_000_000, val cover: Long = 1_000_000)

    @Serializable
    data class Genre(val id: String, val name: String)
}

/**
 * What an author deleted, and can have back.
 *
 * @param kind series or chapter. [title] is that of the manga for both.
 * @param until when it's gone for good.
 */
@Serializable
data class Deleted(val kind: String, val id: Int, val title: String, val number: Double? = null, val name: String? = null, val until: Long = 0)

/** @param state ok, or out when an admin removed it. */
@Serializable
data class Work(
    val id: Int,
    val title: String,
    val about: String = "",
    val lang: String = "en",
    val genres: List<String> = emptyList(),
    val status: String = "ongoing",
    val direction: String = "rtl",
    val adult: Boolean = false,
    val ai: Boolean = false,
    val cover: Long? = null,
    val state: String = "ok",
    val note: String? = null,
    val chapters: List<WorkChapter> = emptyList(),
) {
    val isOut get() = state == "out"
    val hasCover get() = (cover ?: 0) > 0

    /** The number that the next chapter most likely has. One that was cut off is sent again. */
    val next get() = (chapters.filter { it.state != "up" }.maxOfOrNull { it.number } ?: 0.0).toInt() + 1
}

/** @param state up (not all pages have arrived), waiting (for an admin), open, or no. */
@Serializable
data class WorkChapter(
    val id: Int,
    val number: Double,
    val name: String? = null,
    val state: String,
    val note: String? = null,
    val pages: Int = 0,
    val size: Long = 0,
    val opened: Long? = null,
    val reads: Int = 0,
)

/** What an author writes about a manga. */
@Serializable
data class WorkDetails(
    val title: String,
    val about: String,
    val lang: String,
    val genres: List<String>,
    val status: String,
    val direction: String,
    val adult: Boolean,
    val ai: Boolean,
    val id: Int?,
)

/** Pictures that only their author or an admin can open, so that going back to one doesn't load it again. */
@Inject
@SingleIn(AppScope::class)
class PrivatePictures {
    private val recent = object : LruCache<String, ByteArray>(24_000_000) {
        override fun sizeOf(key: String, value: ByteArray) = value.size
    }

    suspend fun get(key: String, load: suspend () -> ByteArray): ByteArray = recent.get(key) ?: load().also { recent.put(key, it) }
}

@Inject
@SingleIn(AppScope::class)
class WorksWebsite(website: Website, preferences: AuthorPreferences) : DeskWebsite(website, preferences, "author") {

    suspend fun works(): Works = get("/api/author/works?lang=${websiteLanguage()}")

    /** @return the id of the new manga. */
    suspend fun add(details: WorkDetails): Int = made("/api/author/series", details)
    suspend fun change(details: WorkDetails) = send("PUT", "/api/author/series", details)
    /** @return until when it can come back, or null if it can't. */
    suspend fun removeSeries(id: Int): Long? = drop("/api/author/series?id=$id")
    suspend fun setCover(series: Int, picture: ByteArray) = website.call("PUT", "/api/author/cover?series=$series", token, picture.toRequestBody(PICTURE)) {}

    /** Takes the room for a chapter. @return its id, for [sendPage] and [finish]. */
    suspend fun begin(series: Int, number: Double, name: String, sizes: List<Long>): Int = made("/api/author/chapter", NewChapter(series, number, name, sizes))
    suspend fun sendPage(chapter: Int, n: Int, file: File) = website.call("PUT", "/api/author/page?chapter=$chapter&n=$n", token, file.asRequestBody(PICTURE)) {}

    /** @return open when readers see it now, or waiting. */
    suspend fun finish(chapter: Int): String =
        website.json.decodeFromString<Finished>(website.text("POST", "/api/author/done", token, website.body(mapOf("id" to chapter)))).state
    suspend fun rename(chapter: Int, number: Double, name: String) = send("PUT", "/api/author/chapter", Renamed(chapter, number, name))
    suspend fun removeChapter(id: Int): Long? = drop("/api/author/chapter?id=$id")

    suspend fun bringBack(one: Deleted) = send("POST", "/api/author/back", Back(one.kind, one.id))

    suspend fun cover(series: Int): ByteArray = picture("/api/author/cover?series=$series")
    suspend fun page(chapter: Int, n: Int): ByteArray = picture("/api/author/page?chapter=$chapter&n=$n")

    private val token get() = preferences.token.get()

    private suspend fun picture(path: String) = website.call("GET", path, token) { it.body.bytes() }
    private suspend fun drop(path: String): Long? = website.goneAt(website.call("DELETE", path, token) { it.body.string() })
    private suspend inline fun <reified T> made(path: String, value: T): Int =
        website.json.decodeFromString<Made>(website.text("POST", path, token, website.body(value))).id

    @Serializable
    private class NewChapter(val series: Int, val number: Double, val name: String, val sizes: List<Long>)

    @Serializable
    private class Renamed(val id: Int, val number: Double, val name: String)

    @Serializable
    private class Back(val kind: String, val id: Int)

    @Serializable
    private class Made(val id: Int)

    @Serializable
    private class Finished(val state: String)

    private companion object {
        val PICTURE = "image/*".toMediaType()
    }
}

/** What the website knows about this author's manga, the same for every screen that shows something of it. */
@Inject
@SingleIn(AppScope::class)
class MyWorks(private val website: WorksWebsite) {

    private val mutableAll = MutableStateFlow<Works?>(null)

    /** Null until it was loaded. */
    val all: StateFlow<Works?> = mutableAll.asStateFlow()

    suspend fun load() {
        mutableAll.value = website.works()
    }

    /** For when somebody else may sign in. */
    fun forget() {
        mutableAll.value = null
    }
}

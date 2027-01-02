package runiyomi.originals

import android.content.Context
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import runiyomi.account.AccountRefusal
import runiyomi.account.Website
import runiyomi.account.websiteLanguage
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

@Inject
@SingleIn(AppScope::class)
class OriginalsPreferences(store: PreferenceStore) {

    /** Whether the website has 18+ manga at all. Without any, nothing in the app speaks of it. */
    val hasAdult: Preference<Boolean> = store.getBoolean(Preference.appStateKey("originals_has_adult"), false)

    /** Whether this reader turned it on, and said that they are old enough. */
    val showsAdult: Preference<Boolean> = store.getBoolean("originals_shows_adult", false)
}

/** What a reader sees when it doesn't work. */
open class OriginalsProblem(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Nobody has published anything yet. That isn't an error, so it's said in a friendlier way. */
class OriginalsEmpty(message: String) : OriginalsProblem(message)

/** The manga that authors publish on Runiyomi's own website, see site/originals.js. It's part of the app, so there is nothing to install. */
@SingleIn(AppScope::class)
class OriginalsSource internal constructor(
    private val context: Context,
    private val website: Website,
    private val preferences: OriginalsPreferences,
    private val words: (StringResource, Array<out Any>) -> String,
    private val language: () -> String,
) : HttpSource() {

    @Inject
    constructor(context: Context, website: Website, preferences: OriginalsPreferences) :
        this(context, website, preferences, { string, values -> context.stringResource(string, *values) }, ::websiteLanguage)

    override val id = ID
    override val name = "Runiyomi Originals"
    override val lang = "all"
    override val supportsLatest = true
    override val baseUrl get() = website.address

    override fun getHomeUrl() = "$baseUrl/originals/?lang=${language()}"

    // Without a language, as whoever gets this link may read another one
    override fun getMangaUrl(manga: SManga) = "$baseUrl/originals/?manga=${manga.url.removePrefix(MANGA)}"

    // Chapters are only read in the app
    override fun getChapterUrl(chapter: SChapter) = baseUrl

    private fun say(string: StringResource, vararg values: Any) = words(string, values)

    private suspend inline fun <reified T> ask(path: String): T = try {
        website.json.decodeFromString(website.text("GET", path, ""))
    } catch (e: CancellationException) {
        throw e
    } catch (e: AccountRefusal) {
        throw OriginalsProblem(
            when (e.reason) {
                "unknown" -> say(MR.strings.originals_gone)
                "everyone" -> say(MR.strings.originals_today)
                "quick" -> say(MR.strings.account_error_quick)
                else -> say(MR.strings.account_problem_broken)
            },
            e,
        )
    }

    /** Asks what there is on the website. */
    suspend fun look() {
        preferences.hasAdult.set(ask<About>("/api/originals/about?in=${language()}").adult)
    }

    private suspend fun list(page: Int, sort: String, query: String = "", filters: List<String> = emptyList()): MangasPage {
        // Another day it can be allowed or not. Without an answer it stays as it was
        if (page == 1) runCatching { look() }.onFailure { if (it is CancellationException) throw it }
        val asked = buildList {
            if (query.isNotBlank()) add("q=" + URLEncoder.encode(query.trim(), "UTF-8"))
            add("sort=$sort")
            addAll(filters)
            if (preferences.hasAdult.get() && preferences.showsAdult.get()) add("adult=1")
            add("page=$page")
        }
        val found = ask<Shelf>("/api/originals?" + asked.joinToString("&"))
        if (page == 1 && found.series.isEmpty() && query.isBlank() && filters.isEmpty()) throw OriginalsEmpty(say(MR.strings.originals_empty) + "\n" + say(MR.strings.originals_empty_text))
        return MangasPage(found.series.map(::manga), found.more)
    }

    private fun manga(series: Series) = SManga.create().apply {
        url = "$MANGA${series.id}"
        title = series.title
        author = series.pen
        thumbnail_url = "$baseUrl/api/originals/cover?series=${series.id}&v=${series.cover}"
    }

    override suspend fun getPopularManga(page: Int) = list(page, "read")

    override suspend fun getLatestUpdates(page: Int) = list(page, "updated")

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage {
        val wanted = filters.filterIsInstance<Language>().firstOrNull()?.chosen?.let { listOf("lang=$it") }.orEmpty() +
            filters.filterIsInstance<Genres>().firstOrNull()?.state.orEmpty().filter { it.state }.map { "genre=${it.id}" }
        return list(page, filters.filterIsInstance<Order>().firstOrNull()?.chosen ?: "updated", query, wanted)
    }

    override fun getFilterList() = FilterList(
        Order(
            say(MR.strings.action_sort),
            arrayOf(say(MR.strings.originals_updated), say(MR.strings.originals_new), say(MR.strings.originals_read), say(MR.strings.works_name)),
        ),
        Language(say(MR.strings.works_language), (listOf(say(MR.strings.originals_any)) + LANGUAGES.map(::languageName)).toTypedArray()),
        Genres(say(MR.strings.works_genres), GENRES.map { (id, name) -> Genre(id, say(name)) }),
    )

    override suspend fun getMangaUpdate(manga: SManga, chapters: List<SChapter>, fetchDetails: Boolean, fetchChapters: Boolean): SMangaUpdate {
        if (!fetchDetails && !fetchChapters) return SMangaUpdate(manga, chapters)
        val series = ask<Series>("/api/originals/series?id=${manga.url.removePrefix(MANGA)}&in=${language()}")
        val details = manga(series).apply {
            description = series.about
            genre = (series.genres + listOfNotNull(say(MR.strings.originals_ai).takeIf { series.ai }, "18+".takeIf { series.adult })).joinToString()
            status = when (series.status) {
                "ongoing" -> SManga.ONGOING
                "complete" -> SManga.COMPLETED
                "paused" -> SManga.ON_HIATUS
                else -> SManga.UNKNOWN
            }
            memo = memo(series.direction)
            initialized = true
        }
        return SMangaUpdate(if (fetchDetails) details else manga, if (fetchChapters) series.chapters.map(::chapter) else chapters)
    }

    private fun chapter(chapter: Chapter) = SChapter.create().apply {
        url = "$CHAPTER${chapter.id}"
        name = listOf(say(MR.strings.display_mode_chapter, plain(chapter.number)), chapter.name.orEmpty()).filter(String::isNotEmpty).joinToString(": ")
        chapter_number = chapter.number.toFloat()
        date_upload = chapter.at ?: 0
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val id = chapter.url.removePrefix(CHAPTER)
        return List(ask<Pages>("/api/originals/pages?chapter=$id").pages) { Page(it, imageUrl = "$baseUrl/api/originals/page?chapter=$id&n=${it + 1}") }
    }

    /** Tells the admins that something is wrong with a manga. Nobody sees who did. */
    suspend fun report(mangaUrl: String, reason: String, note: String) =
        website.call("POST", "/api/originals/report", "", website.body(Report(mangaUrl.removePrefix(MANGA).toInt(), reason, note.trim()))) {}

    private class Order(name: String, values: Array<String>) : Filter.Select<String>(name, values) {
        val chosen get() = listOf("updated", "new", "read", "title")[state]
    }
    private class Language(name: String, values: Array<String>) : Filter.Select<String>(name, values) {
        val chosen get() = LANGUAGES.getOrNull(state - 1)
    }
    private class Genre(val id: String, name: String) : Filter.CheckBox(name)
    private class Genres(name: String, all: List<Genre>) : Filter.Group<Genre>(name, all)

    @Serializable
    private class About(val adult: Boolean = false)

    @Serializable
    private class Shelf(val series: List<Series> = emptyList(), val more: Boolean = false)

    @Serializable
    private class Series(
        val id: Int,
        val title: String,
        val pen: String,
        val cover: Long = 0,
        val about: String = "",
        val genres: List<String> = emptyList(),
        val status: String = "",
        val direction: String = "",
        val adult: Boolean = false,
        val ai: Boolean = false,
        val chapters: List<Chapter> = emptyList(),
    )

    @Serializable
    private class Chapter(val id: Int, val number: Double, val name: String? = null, val at: Long? = null)

    @Serializable
    private class Pages(val pages: Int)

    @Serializable
    private class Report(val series: Int, val reason: String, val note: String)

    companion object {
        /** Never to be changed: libraries and backups know the source by it. */
        const val ID = 4027161801150119L
        private const val MANGA = "/originals/"
        private const val CHAPTER = "/originals/chapter/"
        private const val DIRECTION = "direction"

        /** The same as in site/shelves.js. */
        val LANGUAGES = listOf("en", "es", "pt", "fr", "de", "id", "ru", "ar", "ja", "ko", "zh", "bn", "fil", "ha", "hi", "ig", "it", "ms", "nl", "pcm", "pl", "sw", "th", "tr", "uk", "vi", "yo")
        val GENRES = with(MR.strings) {
            linkedMapOf(
                "action" to genre_action, "adventure" to genre_adventure, "comedy" to genre_comedy, "crime" to genre_crime, "drama" to genre_drama,
                "fantasy" to genre_fantasy, "historical" to genre_historical, "horror" to genre_horror, "magic" to genre_magic, "martial" to genre_martial,
                "music" to genre_music, "mystery" to genre_mystery, "romance" to genre_romance, "school" to genre_school, "scifi" to genre_scifi,
                "slice" to genre_slice, "sports" to genre_sports, "superhero" to genre_superhero, "supernatural" to genre_supernatural, "thriller" to genre_thriller,
            )
        }

        internal fun memo(direction: String): JsonObject = buildJsonObject { put(DIRECTION, direction) }

        internal fun direction(manga: Manga) = manga.memo[DIRECTION]?.jsonPrimitive?.contentOrNull.takeIf { manga.source == ID }
    }
}

fun languageName(code: String): String = Locale.forLanguageTag(code).let { it.getDisplayLanguage(Locale.getDefault()).replaceFirstChar { first -> first.titlecase(Locale.getDefault()) } }

/** 1 and not 1.0, but 1.5. */
fun plain(number: Double): String = if (number % 1 == 0.0) number.toLong().toString() else number.toString()

/** How the author wants it to be read, where the reader has [usual] for everything and hasn't chosen anything for this manga. */
fun Manga.authorsReadingMode(usual: Int): Int {
    val sideways = ReadingMode.fromPreference(usual).let { it == ReadingMode.LEFT_TO_RIGHT || it == ReadingMode.RIGHT_TO_LEFT }
    return when (OriginalsSource.direction(this)) {
        "strip" -> ReadingMode.WEBTOON.flagValue
        "ltr" -> if (sideways) ReadingMode.LEFT_TO_RIGHT.flagValue else usual
        "rtl" -> if (sideways) ReadingMode.RIGHT_TO_LEFT.flagValue else usual
        else -> usual
    }
}

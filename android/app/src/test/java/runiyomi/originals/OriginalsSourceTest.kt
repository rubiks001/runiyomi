package runiyomi.originals

import android.content.Context
import eu.kanade.presentation.util.formattedMessage
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import runiyomi.account.AccountRefusal
import runiyomi.account.Website
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.domain.manga.model.Manga

/** What the app makes of the answers in site/originals.js. */
class OriginalsSourceTest {

    private val preferences = OriginalsPreferences(InMemoryPreferenceStore())
    private val website = mockk<Website> {
        every { json } returns Json { ignoreUnknownKeys = true }
        every { address } returns "https://example.com"
    }
    private val asked = mutableListOf<String>()
    private val source = OriginalsSource(mockk<Context>(relaxed = true), website, preferences, words = { string, values -> (listOf(string.resourceId.toString()) + values).joinToString(" ") }, language = { "fr" })

    private var adult = false
    private var isEmpty = false

    @BeforeEach
    fun setUp() {
        val path = slot<String>()
        coEvery { website.text("GET", capture(path), "", null) } answers {
            asked += path.captured
            when {
                "/about" in path.captured -> """{"genres":[{"id":"drama","name":"Drame"}],"adult":$adult}"""
                "/series?" in path.captured -> SERIES
                "/pages?" in path.captured -> """{"pages":3}"""
                "q=nothing" in path.captured || isEmpty -> """{"series":[],"more":false}"""
                else -> """{"series":[{"id":7,"title":"The Lighthouse","pen":"Ada","lang":"en","adult":false,"cover":55,"updated":1}],"more":true}"""
            }
        }
    }

    @Test
    fun `A problem is told in words only`() {
        val problem = OriginalsProblem("This manga isn't here any more.", AccountRefusal("unknown", 404))
        with(mockk<Context>()) { problem.formattedMessage } shouldBe "This manga isn't here any more."
    }

    @Test
    fun `The list has a cover and tells whether there is more`() = runTest {
        val page = source.getLatestUpdates(2)
        asked.last() shouldBe "/api/originals?sort=updated&page=2"
        page.hasNextPage shouldBe true
        with(page.mangas.single()) {
            url shouldBe "/originals/7"
            title shouldBe "The Lighthouse"
            author shouldBe "Ada"
            thumbnail_url shouldBe "https://example.com/api/originals/cover?series=7&v=55"
        }
        source.getPopularManga(1)
        asked.last() shouldBe "/api/originals?sort=read&page=1"
    }

    @Test
    fun `An empty shelf isn't an error, and only the whole shelf can be empty`() = runTest {
        source.getSearchManga(1, "nothing", FilterList()).mangas shouldBe emptyList()
        isEmpty = true
        shouldThrow<OriginalsEmpty> { source.getPopularManga(1) }
        shouldThrow<OriginalsEmpty> { source.getSearchManga(1, "", FilterList()) }
        source.getPopularManga(2).mangas shouldBe emptyList()
        source.getSearchManga(1, "", source.getFilterList().also { all -> all.filterIsInstance<Filter.Select<*>>().last().state = 1 }).mangas shouldBe emptyList()
    }

    @Test
    fun `The website has a page for all of it, and one for each manga`() {
        source.getHomeUrl() shouldBe "https://example.com/originals/?lang=fr"
        source.getMangaUrl(SManga.create().apply { url = "/originals/7" }) shouldBe "https://example.com/originals/?manga=7"
    }

    @Test
    fun `Searching sends the words and the filters`() = runTest {
        val filters = source.getFilterList()
        filters.filterIsInstance<Filter.Select<*>>().forEach { it.state = 1 }
        @Suppress("UNCHECKED_CAST")
        (filters.filterIsInstance<Filter.Group<*>>().single().state as List<Filter.CheckBox>).take(2).forEach { it.state = true }
        source.getSearchManga(1, "sea & wind", filters)
        asked.last() shouldBe "/api/originals?q=sea+%26+wind&sort=new&lang=en&genre=action&genre=adventure&page=1"
        source.getSearchManga(3, "", FilterList())
        asked.last() shouldBe "/api/originals?sort=updated&page=3"
    }

    @Test
    fun `18+ manga is only asked for where the website has any and the reader turned it on`() = runTest {
        preferences.showsAdult.set(true)
        source.getPopularManga(1)
        asked.last() shouldBe "/api/originals?sort=read&page=1"

        adult = true
        source.look()
        source.getPopularManga(1)
        asked.last() shouldBe "/api/originals?sort=read&adult=1&page=1"

        preferences.showsAdult.set(false)
        source.getPopularManga(1)
        asked.last() shouldBe "/api/originals?sort=read&page=1"
    }

    @Test
    fun `A manga and its chapters come with one question`() = runTest {
        val manga = SManga.create().apply { url = "/originals/7"; title = "Old" }
        val update = source.getMangaUpdate(manga, emptyList(), fetchDetails = true, fetchChapters = true)
        val details = update.manga
        val chapters = update.chapters
        asked shouldContainExactly listOf("/api/originals/series?id=7&in=fr")
        details.title shouldBe "The Lighthouse"
        details.description shouldBe "A keeper."
        details.status shouldBe SManga.ON_HIATUS
        details.initialized shouldBe true
        details.getGenres()!!.first() shouldBe "Drame"
        details.getGenres()!!.last() shouldBe "18+"
        chapters.map { it.url } shouldContainExactly listOf("/originals/chapter/12", "/originals/chapter/11", "/originals/chapter/10")
        chapters.map { it.chapter_number } shouldContainExactly listOf(1.5f, 1f, 0f)
        chapters[0].name shouldContain "1.5"
        chapters[1].name shouldContain "The storm"
        chapters[0].date_upload shouldBe 2000
        // Nothing that is missing for one chapter may hide the manga
        chapters[2].date_upload shouldBe 0
    }

    @Test
    fun `Pages are numbered from one on the website`() = runTest {
        val pages = source.getPageList(SChapter.create().apply { url = "/originals/chapter/12"; name = "" })
        pages.map { it.index } shouldContainExactly listOf(0, 1, 2)
        pages.map { it.imageUrl }.last() shouldBe "https://example.com/api/originals/page?chapter=12&n=3"
    }

    @Test
    fun `What went wrong is said in words`() = runTest {
        coEvery { website.text("GET", match { "/pages?" in it }, "", null) } throws AccountRefusal("everyone", 429)
        shouldThrow<OriginalsProblem> { source.getPageList(SChapter.create().apply { url = "/originals/chapter/12"; name = "" }) }
    }

    @Test
    fun `The author says how it is read, and the reader can still choose`() {
        fun manga(direction: String) = Manga.create().copy(source = OriginalsSource.ID, memo = OriginalsSource.memo(direction))
        manga("strip").authorsReadingMode(ReadingMode.RIGHT_TO_LEFT.flagValue) shouldBe ReadingMode.WEBTOON.flagValue
        manga("ltr").authorsReadingMode(ReadingMode.RIGHT_TO_LEFT.flagValue) shouldBe ReadingMode.LEFT_TO_RIGHT.flagValue
        manga("rtl").authorsReadingMode(ReadingMode.LEFT_TO_RIGHT.flagValue) shouldBe ReadingMode.RIGHT_TO_LEFT.flagValue
        // Who reads everything from top to bottom goes on doing so
        manga("rtl").authorsReadingMode(ReadingMode.WEBTOON.flagValue) shouldBe ReadingMode.WEBTOON.flagValue
        manga("?").authorsReadingMode(ReadingMode.VERTICAL.flagValue) shouldBe ReadingMode.VERTICAL.flagValue
        manga("strip").copy(source = 5).authorsReadingMode(ReadingMode.VERTICAL.flagValue) shouldBe ReadingMode.VERTICAL.flagValue
    }

    private companion object {
        const val SERIES = """{"id":7,"title":"The Lighthouse","pen":"Ada","about":"A keeper.","lang":"en","genres":["Drame"],"status":"paused","direction":"strip","adult":true,"ai":true,"cover":55,"updated":1,
            "chapters":[{"id":12,"number":1.5,"name":"","at":2000,"pages":3},{"id":11,"number":1,"name":"The storm","at":1000,"pages":9},{"id":10,"number":0,"name":null,"at":null,"pages":1}]}"""
    }
}

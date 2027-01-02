package runiyomi.translate

import android.content.Context
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.loader.PageLoader
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.domain.chapter.model.Chapter

/** What goes wrong with a page is told, and never closes the app. */
class ReaderTranslationTest {

    @TempDir
    lateinit var folder: File

    /** What would have closed the app. */
    private val crash = CompletableDeferred<Throwable>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> crash.complete(e) })
    private val preferences = TranslatePreferences(InMemoryPreferenceStore()).apply {
        target.set("en")
        remember(1, true)
    }
    private val addon = mockk<TranslateAddon> {
        every { state } returns MutableStateFlow(null)
        coEvery { refresh() } returns null
    }

    @AfterEach
    fun close() = scope.cancel()

    private fun pages(stream: () -> Nothing, loader: PageLoader = mockk(relaxed = true)) = ReaderChapter(Chapter.create()).run {
        pageLoader = loader
        List(3) { n -> ReaderPage(n, stream = stream).also { it.chapter = this; it.status = Page.State.Ready } }.also { state = ReaderChapter.State.Loaded(it) }
    }

    @Test
    fun `a next page that can't be read doesn't close the app`() = runBlocking<Unit> {
        val reader = ReaderTranslation(mockk(), addon, preferences, 1, scope)
        reader.onPage(pages({ throw FileNotFoundException("The chapter was deleted") }).first())
        withTimeoutOrNull(500) { crash.await() }.shouldBeNull()
    }

    @Test
    fun `neither does one that can't be loaded any more`() = runBlocking<Unit> {
        val reader = ReaderTranslation(mockk(), addon, preferences, 1, scope)
        val gone = mockk<PageLoader> { coEvery { loadPage(any()) } throws IllegalStateException("It was closed") }
        reader.onPage(pages({ throw FileNotFoundException() }, gone).first())
        withTimeoutOrNull(500) { crash.await() }.shouldBeNull()
    }

    @Test
    fun `the words of a page that can't be read are a trouble like any other`() = runBlocking<Unit> {
        val reader = ReaderTranslation(mockk(), addon, preferences, 1, scope)
        shouldThrow<TranslateProblem> { reader.read(pages({ throw FileNotFoundException() }).first()) }
    }

    @Test
    fun `a page that can't be kept is a trouble like any other`() = runBlocking<Unit> {
        // Nothing can be written into a folder that is a file
        val context = mockk<Context> { every { cacheDir } returns File(folder, "cache").apply { writeText("") } }
        coEvery { addon.translate(any(), any(), any(), any()) } returns ("picture".toByteArray() to listOf(Word("やあ", "Hi")))
        shouldThrow<TranslateProblem> { PageTranslator(context, addon, preferences).translate(Buffer().writeUtf8("page")) { 0 } }
    }

    @Test
    fun `turning it on and off again leaves it off`() = runBlocking<Unit> {
        // The second answer takes longer than the first
        var wait = 0L
        coEvery { addon.refresh() } coAnswers {
            wait += 200
            delay(wait)
            null
        }
        val reader = ReaderTranslation(mockk(), addon, preferences.apply { remember(1, false) }, 1, scope)
        reader.turn(true)
        reader.turn(true)
        withTimeout(5000) { reader.isOn.first { it } }
        reader.turn(false)
        delay(600)
        reader.isOn.value shouldBe false
    }
}

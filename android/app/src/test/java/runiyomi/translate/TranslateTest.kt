package runiyomi.translate

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.Buffer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import kotlin.time.times

@OptIn(ExperimentalCoroutinesApi::class)
class TranslateTest {

    @TempDir
    lateinit var folder: File

    private fun image(text: String) = Buffer().writeUtf8(text)

    // Turns

    @Test
    fun `The beta tag ends in the reader's language and never says the same twice`() {
        betaWords("ベータ") shouldBe listOf("BETA", "베타", "БЕТА", "ベータ")
        betaWords("测试版").last() shouldBe "测试版"
        betaWords("BETA").count { it == "BETA" } shouldBe 1
    }

    @Test
    fun `a download says how far it is, and goes on when nobody can say`() = runTest {
        val told = mutableListOf<Float?>()
        val answers = ArrayDeque(listOf<Float?>(0.1f, null, 0.8f))
        val result = watched(ask = { answers.removeFirst() ?: throw TranslateProblem.Other("") }, tell = { told += it }) {
            delay(3.5 * WATCH_EVERY)
            "here"
        }
        result shouldBe "here"
        told shouldContainExactly listOf(0.1f, null, 0.8f)
    }

    @Test
    fun `a download that fails isn't watched any longer`() = runTest {
        var asked = 0
        shouldThrow<TranslateProblem.Other> {
            watched(ask = { asked++; 0f }, tell = {}) {
                delay(1.5 * WATCH_EVERY)
                throw TranslateProblem.Other("")
            }
        }
        delay(10 * WATCH_EVERY)
        asked shouldBe 1
    }

    @Test
    fun `how far it is stands behind what it is, once there's something to say`() {
        withShare("Downloading…", null, Locale.US) shouldBe "Downloading…"
        withShare("Downloading…", 0f, Locale.US) shouldBe "Downloading…"
        withShare("Downloading…", 0.426f, Locale.US) shouldBe "Downloading… 42%"
    }

    @Test
    fun `the page being read goes first, then those after it`() {
        val current = 5
        listOf(3, 4, 5, 6, 7, 8).sortedBy { nearness(it, current) } shouldContainExactly listOf(5, 6, 4, 7, 3, 8)
    }

    @Test
    fun `one page at a time, and the nearest of those that wait`() = runTest {
        val turns = Turns()
        val done = mutableListOf<Int>()
        val gate = CompletableDeferred<Unit>()
        var current = 1
        launch { turns.take({ 0 }) { gate.await() } }
        runCurrent()
        for (page in listOf(1, 2, 9)) launch { turns.take({ nearness(page, current) }) { done += page } }
        runCurrent()
        done.shouldBeEmpty()
        // They turned to another page while these were waiting
        current = 9
        gate.complete(Unit)
        runCurrent()
        done shouldContainExactly listOf(9, 2, 1)
    }

    @Test
    fun `whoever leaves doesn't hold up the others`() = runTest {
        val turns = Turns()
        val done = mutableListOf<Int>()
        val first = launch { turns.take({ 0 }) { awaitCancellation() } }
        runCurrent()
        val second = launch { turns.take({ 1 }) { done += 2 } }
        launch { turns.take({ 2 }) { done += 3 } }
        runCurrent()
        second.cancel()
        runCurrent()
        first.cancel()
        runCurrent()
        done shouldContainExactly listOf(3)
    }

    // What's kept

    @Test
    fun `a translated page is found again`() {
        val pages = TranslatedPages(folder, limit = 1000)
        pages.find("a").shouldBeNull()
        pages.keep("a", byteArrayOf(1, 2, 3), listOf(Word("はい", "Yes")))
        val found = pages.find("a").shouldNotBeNull()
        found.words shouldContainExactly listOf(Word("はい", "Yes"))
        found.picture.shouldNotBeNull().readBytes().size shouldBe 3
    }

    @Test
    fun `a page without words isn't asked about twice`() {
        val pages = TranslatedPages(folder, limit = 1000)
        pages.keep("a", null, emptyList())
        pages.find("a").shouldNotBeNull().picture.shouldBeNull()
    }

    @Test
    fun `the oldest pages make room`() {
        val pages = TranslatedPages(folder, limit = 250)
        for ((n, name) in listOf("a", "b", "c").withIndex()) {
            pages.keep(name, ByteArray(100), emptyList())
            folder.listFiles()!!.filter { it.name.startsWith(name) }.forEach { it.setLastModified(1_000_000L + n * 10_000) }
        }
        pages.keep("d", ByteArray(100), emptyList())
        pages.find("a").shouldBeNull()
        pages.find("d").shouldNotBeNull().picture.shouldNotBeNull()
    }

    @Test
    fun `half a page is as good as none`() {
        val pages = TranslatedPages(folder, limit = 1000)
        pages.keep("a", ByteArray(10), emptyList())
        folder.listFiles()!!.single { it.extension == "jpg" }.delete()
        pages.find("a").shouldBeNull()
        File(folder, "b.json").writeText("{")
        pages.find("b").shouldBeNull()
    }

    @Test
    fun `another language or another translator is another page`() {
        val image = image("page")
        val key = pageKey(image, "ja", "en", "free")
        pageKey(image("page"), "ja", "en", "free") shouldBe key
        for (other in listOf(pageKey(image, null, "en", "free"), pageKey(image, "ja", "fr", "free"), pageKey(image, "ja", "en", "SONNET"), pageKey(image("other"), "ja", "en", "free"))) other shouldNotBe key
        image.size shouldBe 4
    }

    // On a page

    private class Shown {
        val all = mutableListOf<String>()
        val show: suspend (List<Buffer>) -> Unit = { images -> all += images.joinToString("+") { it.readUtf8() } }
    }

    @Test
    fun `the page is there at once, and changes when it's translated`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val shown = Shown()
        val job = launch {
            followTranslation(MutableStateFlow(true), { listOf(image("a")) }, { null }, { _, _ -> gate.await(); image("A") }, shown.show)
        }
        runCurrent()
        shown.all shouldContainExactly listOf("a")
        gate.complete(Unit)
        runCurrent()
        shown.all shouldContainExactly listOf("a", "A")
        job.cancel()
    }

    @Test
    fun `a page that was translated before doesn't show the original first`() = runTest {
        val shown = Shown()
        val job = launch { followTranslation(MutableStateFlow(true), { listOf(image("a")) }, { image("A") }, { _, _ -> error("no need") }, shown.show) }
        runCurrent()
        shown.all shouldContainExactly listOf("A")
        job.cancel()
    }

    @Test
    fun `turning it off brings the original back`() = runTest {
        val isOn = MutableStateFlow(false)
        val shown = Shown()
        val job = launch { followTranslation(isOn, { listOf(image("a"), image("b")) }, { null }, { image, _ -> image.copy().apply { writeUtf8("!") } }, shown.show) }
        runCurrent()
        isOn.value = true
        runCurrent()
        isOn.value = false
        runCurrent()
        shown.all shouldContainExactly listOf("a+b", "a!+b!", "a+b")
        job.cancel()
    }

    @Test
    fun `a page with nothing to translate isn't drawn again`() = runTest {
        val shown = Shown()
        val job = launch { followTranslation(MutableStateFlow(true), { listOf(image("a")) }, { null }, { _, _ -> null }, shown.show) }
        runCurrent()
        shown.all shouldContainExactly listOf("a")
        job.cancel()
    }

    // What went wrong

    @Test
    fun `an AI goes by its own name, and changing to another one starts with what suits most`() {
        val claude = AiMaker("CLAUDE", "Claude", "Anthropic", "", first = "OPUS")
        val gemini = AiMaker("GEMINI", "Gemini", "Google", "", first = "HELIUM")
        val models = listOf(AiModel("OPUS", "Opus 5.6", "CLAUDE"), AiModel("HAIKU", "Haiku 5.5", "CLAUDE"), AiModel("CARBON", "Gemini 4 Carbon", "GEMINI"), AiModel("HELIUM", "Gemini Helium", "GEMINI"))
        val state = AddonState("1.0.0", emptyList(), emptySet(), emptySet(), readsComics = false, couldReadComics = false, listOf(claude, gemini), models, model = "HAIKU", keys = setOf("GEMINI"))

        models.map(state::nameOf) shouldBe listOf("Claude: Opus 5.6", "Claude: Haiku 5.5", "Gemini 4 Carbon", "Gemini Helium")
        state.modelOf(claude) shouldBe "HAIKU"
        state.modelOf(gemini) shouldBe "HELIUM"
        state.hasKey shouldBe false
    }

    @Test
    fun `a page that someone leaves isn't a page that failed`() = runBlocking<Unit> {
        val isStarted = CompletableDeferred<Unit>()
        val isStopped = CountDownLatch(1)
        var seen: Throwable? = null
        val job = launch(Dispatchers.Default) {
            try {
                // The add-on answers with an error once it was told to stop
                stoppable(stop = { isStopped.countDown() }) {
                    isStarted.complete(Unit)
                    isStopped.await()
                    throw TranslateProblem.of("cancelled", emptyList(), "")
                }
            } catch (e: Throwable) {
                seen = e
                throw e
            }
        }
        isStarted.await()
        job.cancelAndJoin()

        seen.shouldBeInstanceOf<CancellationException>()
    }

    @Test
    fun `a page that failed says why`() = runBlocking<Unit> {
        shouldThrow<TranslateProblem> { stoppable(stop = {}) { throw TranslateProblem.Big } } shouldBe TranslateProblem.Big
    }

    @Test
    fun `every trouble of the add-on has a name`() {
        TranslateProblem.of("pack", listOf("ja"), "") shouldBe TranslateProblem.Pack(listOf("ja"))
        TranslateProblem.of("key", emptyList(), "") shouldBe TranslateProblem.Key
        TranslateProblem.of("something new", emptyList(), "why") shouldBe TranslateProblem.Other("why")
    }

    @Test
    fun `only a trouble that every page would have stops the rest`() {
        listOf(TranslateProblem.Missing, TranslateProblem.Pack(listOf("ja")), TranslateProblem.Key, TranslateProblem.Credit, TranslateProblem.Busy, TranslateProblem.Offline).all { it.stopsAll } shouldBe true
        listOf(TranslateProblem.Big, TranslateProblem.Other("")).none { it.stopsAll } shouldBe true
    }
}

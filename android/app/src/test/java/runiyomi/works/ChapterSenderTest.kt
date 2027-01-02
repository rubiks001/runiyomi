package runiyomi.works

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import runiyomi.account.AccountRefusal
import runiyomi.notify.LongJobs
import java.io.File
import java.io.IOException

/** Sending a chapter from the phone, also when the connection is bad. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChapterSenderTest {

    @TempDir
    lateinit var folder: File

    private val website = mockk<WorksWebsite>(relaxed = true)
    private val works = mockk<MyWorks>(relaxed = true)
    private val maker = mockk<PageMaker>()
    private val longJobs = mockk<LongJobs>(relaxed = true)
    private val manga = Work(id = 7, title = "The Lighthouse", cover = 1)
    private val arrived = mutableListOf<Int>()
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val sender by lazy { ChapterSender(File(folder, "chapters"), website, works, maker, longJobs, scope) }
    private val draft get() = sender.draft(7).value

    @BeforeEach
    fun setUp() {
        every { works.all } returns MutableStateFlow(Works(series = listOf(manga)))
        coEvery { maker.make(any(), any(), any(), any()) } answers { List(5) { File(folder, "page$it").apply { writeBytes(ByteArray(it + 1)) } } }
        coEvery { website.begin(any(), any(), any(), any()) } returns 40
        coEvery { website.sendPage(any(), any(), any()) } answers { synchronized(arrived) { arrived += secondArg<Int>() } }
        coEvery { website.finish(any()) } returns "waiting"
    }

    private fun send(number: Double? = 1.0, name: String = "") {
        sender.send(manga, number, name)
        scope.advanceUntilIdle()
    }

    @Test
    fun `Every page is sent, and then the phone forgets them`() = runTest {
        sender.choose(manga, emptyList())
        draft.pages.size shouldBe 5
        val files = draft.pages
        send(1.5, "The storm")
        coVerify(exactly = 1) { website.begin(7, 1.5, "The storm", listOf(1, 2, 3, 4, 5)) }
        arrived shouldContainExactlyInAnyOrder listOf(1, 2, 3, 4, 5)
        draft shouldBe Draft(sent = 1.5 to "waiting")
        files.any(File::exists) shouldBe false
        coVerify { works.load() }
        verify { longJobs.finish(LongJobs.Kind.SENDING) }
    }

    @Test
    fun `A page that got lost is sent again by itself`() = runTest {
        var tries = 0
        coEvery { website.sendPage(40, 2, any()) } answers { if (++tries < 4) throw IOException() else arrived += 2 }
        sender.choose(manga, emptyList())
        send()
        draft.sent shouldBe (1.0 to "waiting")
        arrived shouldContainExactlyInAnyOrder listOf(1, 2, 3, 4, 5)
    }

    @Test
    fun `After a bad connection only what is missing is sent`() = runTest {
        var isOffline = true
        coEvery { website.sendPage(40, 4, any()) } answers { if (isOffline) throw IOException() else arrived += 4 }
        sender.choose(manga, emptyList())
        send()
        draft.problem?.reason shouldBe "stopped"
        draft.isBegun shouldBe true
        draft.pages.size shouldBe 5

        isOffline = false
        send()
        draft.sent shouldBe (1.0 to "waiting")
        arrived.sorted() shouldContainExactly listOf(1, 2, 3, 4, 5)
        coVerify(exactly = 1) { website.begin(any(), any(), any(), any()) }
    }

    @Test
    fun `What the website refuses isn't tried again`() = runTest {
        coEvery { website.sendPage(40, 1, any()) } throws AccountRefusal("closed", 503)
        sender.choose(manga, emptyList())
        send()
        draft.problem?.reason shouldBe "closed"
        coVerify(exactly = 1) { website.sendPage(40, 1, any()) }
    }

    @Test
    fun `Another number makes another chapter of it`() = runTest {
        coEvery { website.finish(40) } throws IOException()
        coEvery { website.begin(any(), 2.0, any(), any()) } returns 41
        sender.choose(manga, emptyList())
        send()
        send(2.0)
        coVerify(exactly = 1) { website.removeChapter(40) }
        arrived.size shouldBe 10
        draft.sent shouldBe (2.0 to "waiting")
    }

    @Test
    fun `Choosing other pages throws away what was sent of the old ones`() = runTest {
        coEvery { website.finish(40) } throws IOException()
        sender.choose(manga, emptyList())
        send()
        draft.isBegun shouldBe true
        sender.choose(manga, emptyList())
        coVerify(exactly = 1) { website.removeChapter(40) }
        draft.isBegun shouldBe false
        draft.problem shouldBe null
    }

    @Test
    fun `One that was broken off earlier makes room`() = runTest {
        every { works.all } returns MutableStateFlow(Works(series = listOf(manga.copy(chapters = listOf(WorkChapter(30, 1.0, state = "up"), WorkChapter(31, 2.0, state = "open"))))))
        sender.choose(manga, emptyList())
        send()
        coVerify(exactly = 1) { website.removeChapter(any()) }
        coVerify(exactly = 1) { website.removeChapter(30) }
    }

    @Test
    fun `What the website has thrown away starts over`() = runTest {
        coEvery { website.finish(40) } throws AccountRefusal("missing", 409)
        sender.choose(manga, emptyList())
        send()
        draft.problem?.reason shouldBe "stopped"
        draft.isBegun shouldBe false
        send()
        coVerify(exactly = 2) { website.begin(any(), any(), any(), any()) }
    }

    @Test
    fun `Sending can be stopped and go on later`() = runTest {
        var isSlow = true
        coEvery { website.sendPage(40, 3, any()) } coAnswers { if (isSlow) awaitCancellation() else arrived += 3 }
        sender.choose(manga, emptyList())
        sender.send(manga, 1.0, "")
        draft.doing?.isSending shouldBe true
        sender.stop(7)
        scope.advanceUntilIdle()
        draft.doing shouldBe null
        draft.problem shouldBe null
        isSlow = false
        send()
        arrived.sorted() shouldContainExactly listOf(1, 2, 3, 4, 5)
    }

    @Test
    fun `Nothing is sent without pages, a number or a cover`() = runTest {
        send()
        draft.problem?.reason shouldBe "wrong"
        sender.choose(manga, emptyList())
        send(number = null)
        draft.problem?.reason shouldBe "wrong"
        sender.send(manga.copy(cover = null), 1.0, "")
        scope.advanceUntilIdle()
        draft.problem?.reason shouldBe "cover"
        coVerify(exactly = 0) { website.begin(any(), any(), any(), any()) }
    }

    @Test
    fun `A page that was taken out isn't sent`() = runTest {
        sender.choose(manga, emptyList())
        sender.remove(manga, draft.pages[1])
        send()
        coVerify { website.begin(7, 1.0, "", listOf(1, 3, 4, 5)) }
    }

    @Test
    fun `Why pages couldn't be made is kept, with the file`() = runTest {
        coEvery { maker.make(any(), any(), any(), any()) } throws WorkProblem("picture", "3.png")
        sender.choose(manga, emptyList())
        draft.problem?.of shouldBe "3.png"
        draft.doing shouldBe null
    }
}

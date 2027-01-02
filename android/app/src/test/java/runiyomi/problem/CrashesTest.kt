package runiyomi.problem

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import runiyomi.account.AccountRefusal
import tachiyomi.core.common.preference.InMemoryPreferenceStore

/** What is kept when the app crashes or freezes, and what happens with it the next time. */
class CrashesTest {

    @TempDir
    lateinit var folder: File

    private val json = Json { ignoreUnknownKeys = true }
    private val store = InMemoryPreferenceStore()
    private val sent = mutableListOf<CrashToSend>()
    private var trouble: IOException? = null
    private val box by lazy { CrashBox(folder, json) }
    private val crashes by lazy { crashes() }

    private fun crashes() = Crashes(store, box, json, sender = { "phone" }, send = { one -> trouble?.let { throw it }; sent += one })

    private fun crash(log: String = "java.lang.Error: x\n\tat runiyomi.trash.Trash.restore(Trash.kt:5)", at: Long = 1000, what: CrashKind = CrashKind.CRASH, process: Int = 7) =
        Crash(mark = "m$at", what = what, at = at, log = log, about = mapOf("version" to "1.0.0"), process = process)

    @Test
    fun `A crash is still there the next time`() {
        box.keep(crash())
        CrashBox(folder, json).get() shouldBe crash()
        box.empty()
        box.get() shouldBe null
    }

    @Test
    fun `A file that was cut off is no crash, and doesn't make one`() {
        box.keep(crash())
        folder.listFiles()!!.single().writeText("{\"mark\":")
        box.get() shouldBe null
        folder.listFiles()!!.toList().shouldBeEmpty()
    }

    @Test
    fun `The next time it is asked, and nothing was sent`() = runTest {
        box.keep(crash())
        crashes.started(emptyList())
        crashes.toAsk.value shouldBe crash()
        sent.shouldBeEmpty()
    }

    @Test
    fun `Sending takes the message along, and it's over`() = runTest {
        box.keep(crash())
        crashes.started(emptyList())
        crashes.send(crashes.toAsk.value!!, " I turned the page ")
        sent.single().text shouldBe "I turned the page"
        sent.single().mark shouldBe "m1000"
        sent.single().what shouldBe "crash"
        crashes.toAsk.value shouldBe null
        box.get() shouldBe null
    }

    @Test
    fun `What didn't arrive is still there`() = runTest {
        box.keep(crash())
        crashes.started(emptyList())
        trouble = IOException()
        shouldThrow<IOException> { crashes.send(crashes.toAsk.value!!, "") }
        crashes.toAsk.value shouldNotBe null
        box.get() shouldNotBe null
    }

    @Test
    fun `Whoever said no isn't asked about the same one again`() = runTest {
        box.keep(crash())
        crashes.started(emptyList())
        crashes.skip()
        box.get() shouldBe null
        box.keep(crash(log = "java.lang.Error: y\n\tat runiyomi.trash.Trash.restore(Trash.kt:9)", at = 2000))
        crashes.started(emptyList())
        crashes.toAsk.value shouldBe null
        // Another one is another question
        box.keep(crash(log = "java.lang.Error: y\n\tat runiyomi.pages.PageOrders.get(PageOrders.kt:9)", at = 3000))
        crashes.started(emptyList())
        crashes.toAsk.value shouldNotBe null
    }

    @Test
    fun `The same one is asked about once a day at most after it was sent`() = runTest {
        val day = 86_400_000L
        box.keep(crash(at = day))
        crashes.started(emptyList(), now = day)
        crashes.send(crashes.toAsk.value!!, "", now = day)
        box.keep(crash(at = day + 1))
        crashes.started(emptyList(), now = day + 1)
        crashes.toAsk.value shouldBe null
        box.keep(crash(at = 3 * day))
        crashes.started(emptyList(), now = 3 * day)
        crashes.toAsk.value shouldNotBe null
    }

    @Test
    fun `Always sends by itself, and tries again the next time if it can't`() = runTest {
        crashes.sending.set(CrashSending.ALWAYS)
        box.keep(crash())
        trouble = IOException()
        crashes.started(emptyList())
        crashes.toAsk.value shouldBe null
        box.get() shouldNotBe null
        trouble = null
        crashes.started(emptyList())
        sent shouldHaveSize 1
        box.get() shouldBe null
    }

    @Test
    fun `What the website will never take isn't tried forever`() = runTest {
        crashes.sending.set(CrashSending.ALWAYS)
        box.keep(crash())
        trouble = AccountRefusal("wrong", 400, null)
        crashes.started(emptyList())
        box.get() shouldBe null
    }

    @Test
    fun `Never neither asks nor sends nor keeps`() = runTest {
        crashes.sending.set(CrashSending.NEVER)
        box.keep(crash())
        crashes.started(emptyList())
        crashes.toAsk.value shouldBe null
        box.get() shouldBe null
        sent.shouldBeEmpty()
    }

    // ---- What Android knows about the last time ----

    private fun exit(what: CrashKind, at: Long = 5000, process: Int = 7, log: String = "what Android says") = Exit(what, at, process, log)

    @Test
    fun `Android's own word is used when the app couldn't write anything`() = runTest {
        crashes.started(listOf(exit(CrashKind.MEMORY)))
        crashes.toAsk.value?.what shouldBe CrashKind.MEMORY
        crashes.toAsk.value?.log shouldBe "what Android says"
    }

    @Test
    fun `The same end is only asked about once`() = runTest {
        crashes.started(listOf(exit(CrashKind.MEMORY)))
        crashes.skip()
        crashes.started(listOf(exit(CrashKind.MEMORY)))
        crashes.toAsk.value shouldBe null
    }

    @Test
    fun `A freeze that ended with closing the app is one thing, with both logs`() = runTest {
        box.keep(crash(what = CrashKind.FREEZE, log = "main\n\tat runiyomi.trash.Trash.restore(Trash.kt:5)"))
        crashes.started(listOf(exit(CrashKind.FREEZE, log = "Input dispatching timed out")))
        val one = crashes.toAsk.value!!
        one.log shouldStartWith "main\n\tat runiyomi"
        one.log shouldEndWith "Input dispatching timed out"
        one.about["version"] shouldBe "1.0.0"
    }

    @Test
    fun `What the app wrote down itself stays when Android knows of the same end`() = runTest {
        box.keep(crash())
        crashes.started(listOf(exit(CrashKind.NATIVE)))
        crashes.toAsk.value shouldBe crash()
    }

    @Test
    fun `The newest end wins`() = runTest {
        box.keep(crash(at = 1000, process = 3))
        crashes.started(listOf(exit(CrashKind.NATIVE, at = 9000, process = 8), exit(CrashKind.MEMORY, at = 2000, process = 5)))
        crashes.toAsk.value?.what shouldBe CrashKind.NATIVE
    }

    // ---- The log ----

    @Test
    fun `Android's trace of a freeze is cut down to the screen's thread and who is in its way`() {
        val trace = """
            ----- pid 123 at 2027-01-02 -----
            Cmd line: website.rubiks.runiyomi
            Build fingerprint: 'x'

            DALVIK THREADS (40):
            "Signal Catcher" daemon prio=10 tid=5 Runnable
              at nothing

            "main" prio=5 tid=1 Blocked
              | group="main" sCount=1
              at runiyomi.pages.PageOrders.get(PageOrders.kt:30)
              - waiting to lock <0x1> held by thread 17

            "worker-3" prio=5 tid=17 Native
              at runiyomi.pages.PageOrders.save(PageOrders.kt:90)

            "other" prio=5 tid=18 Waiting
              at java.lang.Object.wait(Native method)
        """.trimIndent()
        val short = mainOf(trace)
        short shouldStartWith "\"main\" prio=5 tid=1 Blocked"
        short shouldContain "PageOrders.save"
        short shouldNotContain "Signal Catcher"
        short shouldNotContain "\"other\""
        mainOf("") shouldBe ""
    }

    @Test
    fun `A long log keeps its start and its end`() {
        val long = "start" + "x".repeat(50_000) + "end"
        long.shortened().length shouldBe Crash.LOG
        long.shortened() shouldStartWith "start"
        long.shortened() shouldEndWith "end"
        "short".shortened() shouldBe "short"
    }

    @Test
    fun `The steps say how long before they were, the newest last, and only the last ones`() {
        val steps = Steps()
        repeat(100) { steps.add("step $it", now = it * 1000L) }
        val lines = steps.before(now = 100_000).lines()
        lines shouldHaveSize Steps.KEPT
        lines.last() shouldBe "1 s: step 99"
        lines.first() shouldBe "${Steps.KEPT} s: step ${100 - Steps.KEPT}"
    }
}

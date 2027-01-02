package runiyomi.problem

import android.content.Context
import android.os.Process
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.ui.UiPreferences
import java.io.File
import java.io.IOException
import java.util.UUID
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
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import logcat.LogPriority
import runiyomi.account.AccountRefusal
import runiyomi.account.Website
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR

/** What to do with a crash the next time the app is opened. */
enum class CrashSending(val title: StringResource) {
    ASK(MR.strings.crash_sending_ask),
    ALWAYS(MR.strings.crash_sending_always),
    NEVER(MR.strings.crash_sending_never),
}

@Serializable
data class CrashToSend(
    val mark: String,
    val sender: String,
    val what: String,
    val text: String,
    val about: Map<String, String>,
    val steps: String,
    val log: String,
)

/** The app crashed or froze. This keeps what is known about it, and asks the next time whether to send it. */
@SingleIn(AppScope::class)
class Crashes internal constructor(
    store: PreferenceStore,
    private val box: CrashBox,
    json: Json,
    private val sender: () -> String,
    private val send: suspend (CrashToSend) -> Unit,
    private val about: () -> Map<String, String> = { emptyMap() },
    private val exits: (since: Long) -> List<Exit> = { emptyList() },
) {
    @Inject
    constructor(context: Context, store: PreferenceStore, json: Json, website: Website, problems: Problems, preferences: UiPreferences) : this(
        store = store,
        box = CrashBox(File(context.filesDir, "crash"), json),
        json = json,
        sender = problems::sender,
        send = { website.text("POST", "/api/crash", "", website.body(it)) },
        about = { PhoneFacts.read(context, preferences) },
        exits = { Exit.read(context, it) },
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var isStarted = false

    val sending: Preference<CrashSending> = store.getEnum("pref_send_crashes", CrashSending.ASK)

    /** When the app ended the last time that was looked at. */
    private val seenEnd = store.getLong(Preference.appStateKey("crash_seen_end"), 0)

    /** Until when not to ask about the same one again. */
    private val known: Preference<Map<String, Long>> = MapSerializer(String.serializer(), Long.serializer()).let { serializer ->
        store.getObjectFromString(
            key = Preference.appStateKey("crash_known"),
            defaultValue = emptyMap(),
            serializer = { json.encodeToString(serializer, it) },
            deserializer = { runCatching { json.decodeFromString(serializer, it) }.getOrDefault(emptyMap()) },
        )
    }

    private val mutableToAsk = MutableStateFlow<Crash?>(null)

    /** One that waits for an answer: send it or not. */
    val toAsk: StateFlow<Crash?> = mutableToAsk.asStateFlow()

    /** Right when it happens. Must be quick, and must not make it worse. */
    fun crashed(thread: Thread, error: Throwable) = keep(CrashKind.CRASH, error.stackTraceToString(), mapOf("thread" to thread.name))

    internal fun froze(freeze: Watchdog.Freeze) {
        val log = freeze.stacks.withIndex().joinToString("\n\n") { (at, stack) ->
            when {
                at == 0 -> stack
                stack == freeze.stacks[at - 1] -> "After ${Watchdog.LOOKS[at] / 1000} s: the same"
                else -> "After ${Watchdog.LOOKS[at] / 1000} s:\n\n$stack"
            }
        }
        keep(CrashKind.FREEZE, log, mapOf("took" to if (freeze.isOver) "${freeze.seconds} s" else "${freeze.seconds} s or longer"))
        // The app goes on, so it can be asked about as soon as its first page is there
        if (freeze.isOver) scope.launch { started(emptyList()) }
    }

    private fun keep(what: CrashKind, log: String, more: Map<String, String>) {
        try {
            val now = System.currentTimeMillis()
            box.keep(Crash(UUID.randomUUID().toString(), what, now, log.shortened(), about() + more, Steps.app.before(now), Process.myPid()))
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e)
        }
    }

    /** Call when the app's first page opens. */
    fun opened() {
        if (isStarted) return
        isStarted = true
        scope.launch { started(exits(seenEnd.get())) }
    }

    internal suspend fun started(ends: List<Exit>, now: Long = System.currentTimeMillis()) = lock.withLock {
        val end = ends.filter { it.at > seenEnd.get() }.maxByOrNull { it.at }
        val own = box.get()
        val crash = if (end == null) own else join(own, end)
        if (crash != null && crash != own) box.keep(crash)
        // Only now that it's kept, as the app can be closed any time
        if (end != null) seenEnd.set(end.at)
        mutableToAsk.value = null
        when {
            crash == null -> Unit
            sending.get() == CrashSending.NEVER || (known.get()[crash.spot] ?: 0) > now -> box.empty()
            sending.get() == CrashSending.ASK -> mutableToAsk.value = crash
            else -> try {
                deliver(crash, "", now)
            } catch (e: IOException) {
                logcat(LogPriority.INFO, e)
            }
        }
    }

    /** One time that the app ended can be known to Android and to the app itself. */
    private fun join(own: Crash?, end: Exit): Crash {
        val isSame = own != null && own.process == end.process
        if (!isSame && own != null && own.at > end.at) return own
        if (!isSame) return Crash(UUID.randomUUID().toString(), end.what, end.at, end.log.shortened(), about() + end.about, process = end.process)
        if (own!!.what == CrashKind.CRASH) return own
        if (own.what == end.what) return own.copy(log = "${own.log.shortened(Crash.LOG * 2 / 3)}\n\n${end.log.shortened(Crash.LOG / 4)}".trim())
        // It froze for a while, and something else ended it
        return own.copy(what = end.what, at = end.at, log = "${end.log}\n\n${own.log}".shortened())
    }

    /** The one that is kept, for the page that opens right after a crash. */
    fun last(): Crash? = box.get()

    /** Throws when it didn't arrive, and then it's still there. */
    suspend fun send(crash: Crash, text: String, now: Long = System.currentTimeMillis()) = lock.withLock { deliver(crash, text, now) }

    private suspend fun deliver(crash: Crash, text: String, now: Long) {
        try {
            send(CrashToSend(crash.mark, sender(), crash.what.name.lowercase(), text.trim().take(LONGEST), crash.about, crash.steps, crash.log))
        } catch (e: AccountRefusal) {
            // It will never take this one
            if (e.status != 400 && e.status != 413) throw e
            logcat(LogPriority.WARN, e)
        }
        over(crash, now + DAY)
    }

    /** Doesn't send it, and doesn't ask about the same one again in this version. */
    fun skip() {
        over(mutableToAsk.value ?: return, Long.MAX_VALUE)
    }

    /** Asks again when the app is opened the next time. */
    fun later() {
        mutableToAsk.value = null
    }

    /** Someone saw it and went on without saying anything. */
    fun passedBy() {
        // That was said before
        if (sending.get() != CrashSending.ALWAYS) forget()
    }

    private fun forget() {
        box.empty()
        mutableToAsk.value = null
    }

    private fun over(crash: Crash, until: Long) {
        known.set((known.get() - crash.spot + (crash.spot to until)).entries.toList().takeLast(KNOWN).associate { it.toPair() })
        forget()
    }

    companion object {
        const val LONGEST = 1000
        private const val KNOWN = 50
        private const val DAY = 86_400_000L
    }
}

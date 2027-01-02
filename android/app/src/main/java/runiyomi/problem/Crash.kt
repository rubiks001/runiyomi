package runiyomi.problem

import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat

/** As in site/crashes.js. */
enum class CrashKind {
    /** An error that nobody caught. */
    CRASH,

    /** The screen stopped answering. */
    FREEZE,

    /** An error below the app, such as in the video player. */
    NATIVE,

    /** Android needed the memory while the app was being used. */
    MEMORY,
}

/**
 * What is known about one time that the app crashed or froze.
 *
 * @param mark a random number, so that it can't arrive twice.
 * @param log where in the code it happened.
 * @param about the phone and the app at that time.
 * @param steps what was opened before.
 * @param process the number Android gave the app that time.
 */
@Serializable
data class Crash(
    val mark: String,
    val what: CrashKind,
    val at: Long,
    val log: String,
    val about: Map<String, String> = emptyMap(),
    val steps: String = "",
    val process: Int = 0,
) {
    /** What makes two of them the same for whoever is asked about them: the kind of error and the first place of our own. */
    val spot: String get() {
        val error = log.lineSequence().first().substringBefore(':').takeIf { what == CrashKind.CRASH }.orEmpty()
        return listOf(about["version"].orEmpty(), what.name, error, OURS.find(log)?.groupValues?.get(1).orEmpty()).joinToString(" ")
    }

    companion object {
        /** As many letters as the website takes. */
        const val LOG = 16_000

        /** Lines of an error that are in the app's own code. */
        val OURS = Regex("""\bat ((?:runiyomi|eu\.kanade|tachiyomi|mihon)\.[^\s(]+)\(""")
    }
}

/** What happened is at the start of an error, and why it did often at its end. */
internal fun String.shortened(most: Int = Crash.LOG): String {
    if (length <= most) return this
    val cut = "\n…\n"
    val end = most / 3
    return take(most - end - cut.length) + cut + takeLast(end)
}

/** Keeps the last crash until the app is opened again. Written at the worst of moments, so it does as little as it can. */
class CrashBox(private val folder: File, private val json: Json) {
    private val file get() = File(folder, "crash.json")

    @Synchronized
    fun keep(crash: Crash) {
        folder.mkdirs()
        // Under another name until it's complete
        val new = File(folder, "crash.new")
        new.writeText(json.encodeToString(Crash.serializer(), crash))
        if (!new.renameTo(file)) throw IOException("Can't replace ${file.name}")
    }

    @Synchronized
    fun get(): Crash? = try {
        if (file.exists()) json.decodeFromString(Crash.serializer(), file.readText()) else null
    } catch (e: IOException) {
        logcat(LogPriority.WARN, e)
        null
    } catch (e: SerializationException) {
        logcat(LogPriority.WARN, e)
        empty()
        null
    }

    @Synchronized
    fun empty() {
        file.delete()
    }
}

/** The last things that were opened, without what they're called: only which pages of the app they were. */
class Steps {
    private val all = ArrayDeque<Pair<Long, String>>()

    @Synchronized
    fun add(step: String, now: Long = System.currentTimeMillis()) {
        if (all.lastOrNull()?.second == step) return
        all.addLast(now to step)
        if (all.size > KEPT) all.removeFirst()
    }

    @Synchronized
    fun before(now: Long): String = all.joinToString("\n") { (at, step) -> "${(now - at) / 1000} s: $step" }

    companion object {
        const val KEPT = 30

        /** Those of the whole app. It's there before anything else is, as anything can crash. */
        val app = Steps()
    }
}

/** Of Android's long trace of a freeze only the screen's thread, those it waits for, and those that do something of the app. */
internal fun mainOf(trace: String): String {
    val threads = trace.split(Regex("""\n\s*\n""")).map { it.trim() }.filter { it.startsWith('"') }
    val main = threads.find { it.startsWith("\"main\"") } ?: return ""
    val holders = Regex("""held by thread (\d+)""").findAll(main).map { it.groupValues[1] }.toSet()
    val others = threads.filter { thread ->
        val head = thread.lineSequence().first()
        thread !== main && (Regex("""tid=(\d+)""").find(head)?.groupValues?.get(1) in holders || (Crash.OURS.containsMatchIn(thread) && !head.endsWith("Waiting")))
    }
    return (listOf(main) + others.take(6)).joinToString("\n\n")
}

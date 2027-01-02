package runiyomi.problem

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import androidx.core.content.getSystemService
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.tachiyomi.BuildConfig
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.concurrent.thread
import logcat.LogPriority
import runiyomi.account.websiteLanguage
import tachiyomi.core.common.util.system.logcat

/** What helps to understand a crash, as in site/crashes.js. Nothing that says who someone is or what they read. */
internal object PhoneFacts {

    /** The page of the app that is open. */
    @Volatile var screen = ""
        private set

    /** How far someone is in the reader and what kind of pages it has, never of what. */
    @Volatile var reading = ""

    private val startedAt = SystemClock.elapsedRealtime()

    fun open(context: Context, name: String) {
        if (name == screen) return
        screen = name
        Steps.app.add(name)
        // Android gives it back after it closed the app without a word
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { context.getSystemService<ActivityManager>()?.setProcessStateSummary("${BuildConfig.VERSION_NAME} $name".take(120).toByteArray()) }
        }
    }

    fun read(context: Context, preferences: UiPreferences): Map<String, String> {
        // Each by itself: a phone that is out of memory or space may not tell
        fun fact(read: () -> String?) = runCatching(read).getOrNull().orEmpty()
        return mapOf(
            "version" to BuildConfig.VERSION_NAME,
            "code" to "${BuildConfig.VERSION_CODE}",
            "android" to "${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})",
            "phone" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "chip" to fact { Build.SUPPORTED_ABIS.first() },
            "lang" to fact { websiteLanguage() },
            "layout" to fact { preferences.appLayout.get().name },
            "memory" to fact { Runtime.getRuntime().run { "${(totalMemory() - freeMemory()) / MB} of ${maxMemory() / MB} MB" } },
            "ram" to fact {
                val info = ActivityManager.MemoryInfo().also { context.getSystemService<ActivityManager>()!!.getMemoryInfo(it) }
                "${gigabytes(info.availMem)} of ${gigabytes(info.totalMem)} GB" + if (info.lowMemory) ", running low" else ""
            },
            "space" to fact { "${gigabytes(StatFs(context.filesDir.path).availableBytes)} GB" },
            "screen" to screen,
            "reading" to reading,
            "up" to fact { ((SystemClock.elapsedRealtime() - startedAt) / 1000).let { if (it < 120) "$it s" else "${it / 60} min" } },
        ).filterValues { it.isNotEmpty() }
    }

    private const val MB = 1 shl 20
    private fun gigabytes(bytes: Long) = String.format(Locale.ROOT, "%.1f", bytes / 1e9)
}

/** Writes down which of the app's windows was opened. The pages within them say so themselves. */
internal object OpenPages : Application.ActivityLifecycleCallbacks {
    override fun onActivityResumed(activity: Activity) = PhoneFacts.open(activity, activity.javaClass.simpleName)
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

/** How the app ended, as far as Android says. */
data class Exit(val what: CrashKind, val at: Long, val process: Int, val log: String, val about: Map<String, String> = emptyMap()) {
    companion object {
        /** The bad ones after [since]. Errors that nobody caught aren't among them, as the app writes those down itself. */
        fun read(context: Context, since: Long): List<Exit> {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
            return try {
                // An older version may have left some
                val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
                context.getSystemService<ActivityManager>()!!.getHistoricalProcessExitReasons(null, 0, 8)
                    .filter { it.timestamp > maxOf(since, installed) && it.processName == context.packageName }
                    .mapNotNull { info ->
                        val what = when (info.reason) {
                            ApplicationExitInfo.REASON_ANR -> CrashKind.FREEZE
                            ApplicationExitInfo.REASON_CRASH_NATIVE -> CrashKind.NATIVE
                            // In the background that's what Android is meant to do
                            ApplicationExitInfo.REASON_LOW_MEMORY -> CrashKind.MEMORY.takeIf { info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE }
                            else -> null
                        } ?: return@mapNotNull null
                        val summary = info.processStateSummary?.decodeToString().orEmpty().split(' ')
                        val about = buildMap {
                            summary.getOrNull(0)?.takeIf { it.isNotEmpty() }?.let { put("version", it) }
                            summary.getOrNull(1)?.let { put("screen", it) }
                            if (info.pss > 0) put("memory", "${info.pss / 1024} MB in all")
                        }
                        Exit(what, info.timestamp, info.pid, listOf(info.description.orEmpty(), trace(info, what)).filter { it.isNotBlank() }.joinToString("\n\n").ifEmpty { "Closed by Android" }, about)
                    }
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e)
                emptyList()
            }
        }

        private fun trace(info: ApplicationExitInfo, what: CrashKind): String = try {
            val bytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) info.traceInputStream?.use { it.readBytes().run { copyOf(minOf(size, MOST)) } } else null
            when {
                bytes == null -> ""
                what == CrashKind.FREEZE -> mainOf(bytes.decodeToString())
                // Not made for reading, but the names in it are
                else -> Regex("""[\x20-\x7e]{6,}""").findAll(bytes.toString(Charsets.ISO_8859_1)).map { it.value }
                    .filter { "signal" in it || "SIG" in it || ".so" in it || "bort" in it }.distinct().take(40).joinToString("\n")
            }
        } catch (e: IOException) {
            logcat(LogPriority.INFO, e)
            ""
        }

        private const val MOST = 2_000_000
    }
}

/** Looks at the screen's thread for as long as the app is being used. */
internal class FreezeGuard(onFreeze: (Watchdog.Freeze) -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    private val watchdog = Watchdog(
        ask = { main.post(it) },
        look = ::stacks,
        onFreeze = onFreeze,
        onSlow = if (BuildConfig.DEBUG) { stack -> logcat(LogPriority.WARN) { "The screen was slow:\n$stack" } } else null,
    )

    @Volatile private var runner: Thread? = null

    fun start() {
        if (runner != null) return
        runner = thread(name = "FreezeGuard", isDaemon = true) {
            try {
                while (runner === Thread.currentThread()) {
                    // Stands still while the phone sleeps
                    watchdog.check(SystemClock.uptimeMillis())
                    Thread.sleep(Watchdog.PERIOD)
                }
            } catch (_: InterruptedException) {
                // The app left the screen
            }
        }
    }

    fun stop() {
        val old = runner ?: return
        runner = null
        old.interrupt()
        watchdog.rest()
    }

    private fun stacks(): String {
        val all = Thread.getAllStackTraces()
        val screen = Looper.getMainLooper().thread
        fun describe(thread: Thread, lines: Array<StackTraceElement>) = (listOf("${thread.name}, ${thread.state}") + lines.take(60).map { "\tat $it" }).joinToString("\n")
        val others = all.filter { (thread, lines) ->
            thread !== screen && thread !== Thread.currentThread() && thread.state != Thread.State.WAITING && thread.state != Thread.State.TIMED_WAITING && lines.any { Crash.OURS.containsMatchIn("at $it") }
        }
        return (listOf(describe(screen, all[screen] ?: screen.stackTrace)) + others.entries.take(6).map { (thread, lines) -> describe(thread, lines) }).joinToString("\n\n")
    }
}

/** The page that opens after a crash has a process of its own. */
internal val Context.isMainProcess: Boolean
    get() {
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            runCatching { File("/proc/self/cmdline").readText().trimEnd('\u0000') }.getOrDefault(packageName)
        }
        return name == packageName
    }

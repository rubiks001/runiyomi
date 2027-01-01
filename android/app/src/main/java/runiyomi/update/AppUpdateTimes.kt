package runiyomi.update

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** When to look for a new version of the app: whenever someone opens it, and now and then while it stays open. */
@Inject
@SingleIn(AppScope::class)
class AppUpdateTimes {
    private var lastLook: Duration? = null
    private var failures = 0
    private var isDue = true
    private var lastShown: Pair<String, Duration>? = null

    /** Call when the app comes to the front. */
    fun opened(now: Duration) {
        val last = lastLook ?: return
        if (failures > 0 || now - last >= AWAY) isDue = true
    }

    fun untilNextLook(now: Duration): Duration {
        val last = lastLook
        if (isDue || last == null) return Duration.ZERO
        // Without internet soon again, and then less and less often
        val pause = if (failures == 0) WHILE_OPEN else (1.minutes * (1 shl (failures - 1).coerceAtMost(10))).coerceAtMost(WHILE_OPEN)
        return (last + pause - now).coerceAtLeast(Duration.ZERO)
    }

    fun looked(now: Duration, worked: Boolean) {
        lastLook = now
        isDue = false
        failures = if (worked) 0 else failures + 1
    }

    /** Someone who said "Not now" isn't asked each time they come back. */
    fun mayShow(version: String, now: Duration): Boolean =
        lastShown.let { it == null || it.first != version || now - it.second >= WHILE_OPEN }

    fun shown(version: String, now: Duration) {
        lastShown = version to now
    }

    private companion object {
        /** Coming back sooner is only switching between apps. */
        val AWAY = 10.minutes
        val WHILE_OPEN = 6.hours
    }
}

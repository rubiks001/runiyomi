package runiyomi.problem

/**
 * Notices when the app's screen stops answering, and writes down where it's stuck while it is. Android may close the app any moment then.
 *
 * @param ask runs what it's given on the screen's thread, which is how that shows that it still answers.
 * @param look what all threads are doing now.
 * @param onSlow for those who build the app: a wait that is too short to be a freeze, but can be felt.
 */
internal class Watchdog(
    private val ask: (answer: () -> Unit) -> Unit,
    private val look: () -> String,
    private val onFreeze: (Freeze) -> Unit,
    private val onSlow: ((String) -> Unit)? = null,
) {
    /** @param isOver whether the screen answers again. If not, this may be the last that is heard of it. */
    data class Freeze(val seconds: Long, val stacks: List<String>, val isOver: Boolean)

    @Volatile private var question = 0

    @Volatile private var answered = 0

    private var askedAt = 0L
    private var lastCheck = 0L
    private var wasSlow = false
    private val stacks = mutableListOf<String>()

    /** Call every [PERIOD] while the app is on the screen, with a clock that can't be set. */
    @Synchronized
    fun check(now: Long) {
        // The whole app was put to sleep, and this with it
        val slept = lastCheck != 0L && now - lastCheck > 3 * PERIOD
        lastCheck = now
        if (slept) start(now)
        val waited = now - askedAt
        if (answered == question) {
            if (stacks.isNotEmpty() && waited >= FREEZE) onFreeze(Freeze(waited / 1000, stacks.toList(), isOver = true))
            start(now)
            val mine = ++question
            ask { if (question == mine) answered = mine }
            return
        }
        if (onSlow != null && !wasSlow && waited >= SLOW) {
            wasSlow = true
            onSlow(look())
        }
        if (stacks.size < LOOKS.size && waited >= LOOKS[stacks.size]) {
            stacks += look()
            if (waited >= FREEZE) onFreeze(Freeze(waited / 1000, stacks.toList(), isOver = false))
        }
    }

    /** Call when the app leaves the screen. */
    @Synchronized
    fun rest() {
        answered = ++question
        lastCheck = 0
        stacks.clear()
    }

    private fun start(now: Long) {
        askedAt = now
        wasSlow = false
        stacks.clear()
    }

    companion object {
        /** In milliseconds, like the others. */
        const val PERIOD = 500L

        /** When Android starts to ask whether to close the app. */
        const val FREEZE = 5000L
        private const val SLOW = 1000L

        /** After how long to look where it's stuck. Several times, to tell one long wait from many short ones. */
        val LOOKS = listOf(2000L, 5000L, 10_000L, 20_000L)
    }
}

package runiyomi.translate

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/** How long a page can wait: the one being read not at all, and the next ones less than those before it. */
fun nearness(page: Int, current: Int): Int = if (page >= current) (page - current) * 2 else (current - page) * 2 + 1

/** Lets one at a time through, as translating a page takes all that a phone has. The lowest rank goes first, by what it is at that moment. */
class Turns {
    private class Waiter(val rank: () -> Int) {
        val go = CompletableDeferred<Unit>()
    }

    private val waiting = mutableListOf<Waiter>()
    private var isBusy = false

    suspend fun <T> take(rank: () -> Int, work: suspend () -> T): T {
        val waiter = synchronized(waiting) {
            if (isBusy) Waiter(rank).also(waiting::add) else null.also { isBusy = true }
        }
        if (waiter != null) {
            try {
                waiter.go.await()
            } catch (e: CancellationException) {
                // It may have been its turn just now
                if (synchronized(waiting) { !waiting.remove(waiter) }) next()
                throw e
            }
        }
        return try {
            work()
        } finally {
            next()
        }
    }

    private fun next() = synchronized(waiting) {
        val first = waiting.minByOrNull { it.rank() }
        if (first == null) {
            isBusy = false
        } else {
            waiting.remove(first)
            first.go.complete(Unit)
        }
    }
}

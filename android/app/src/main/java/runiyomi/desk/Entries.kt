package runiyomi.desk

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import runiyomi.account.AccountRefusal
import java.io.IOException

/** The activity comes in parts, the newest first. */
internal class Entries(private val scope: CoroutineScope, private val website: AdminWebsite, private val tell: (String) -> Unit) {
    var entries by mutableStateOf(emptyList<Entry>())
        private set
    var hasMore by mutableStateOf(false)
        private set
    var isBusy by mutableStateOf(false)
        private set
    private var wanted = Wanted()
    private var job: Job? = null
    private var turn = 0

    fun show(what: Wanted) {
        // Only what was asked for last counts
        job?.cancel()
        wanted = what
        load { add(website.log(what), isFirst = true) }
    }

    fun more() {
        if (!isBusy) load { older() }
    }

    /** Loads what is left, for a report. */
    fun all(onDone: (List<Entry>) -> Unit) {
        if (isBusy) return
        load {
            while (hasMore) older()
            onDone(entries)
        }
    }

    private suspend fun older() = add(website.log(wanted, before = entries.lastOrNull()?.id), isFirst = false)

    private fun add(log: Log, isFirst: Boolean) {
        entries = if (isFirst) log.entries else entries + log.entries
        hasMore = log.more && log.entries.isNotEmpty()
    }

    private fun load(block: suspend () -> Unit) {
        val mine = ++turn
        isBusy = true
        job = scope.launch {
            try {
                block()
            } catch (e: AccountRefusal) {
                tell(adminError(e.reason))
            } catch (_: IOException) {
                tell(adminError("offline"))
            } catch (_: SerializationException) {
                tell(adminError("broken"))
            } finally {
                if (mine == turn) isBusy = false
            }
        }
    }
}

package runiyomi.account

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.util.system.logcat
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Who is signed in, and when the library is synced. */
@Inject
@SingleIn(AppScope::class)
class AccountSync(
    private val context: Context,
    private val sync: LibrarySync,
    private val website: AccountWebsite,
    private val preferences: AccountPreferences,
    private val syncedFile: SyncedFile,
    private val loader: SyncedMangaLoader,
    @AppCoroutineScope private val scope: CoroutineScope,
) {
    private val mutableIsWorking = MutableStateFlow(false)
    val isWorking: StateFlow<Boolean> = mutableIsWorking.asStateFlow()

    private val mutableQuestion = MutableStateFlow<SyncResult.Ask?>(null)

    /** Set while the next sync needs someone to decide. */
    val question: StateFlow<SyncResult.Ask?> = mutableQuestion.asStateFlow()

    val isSignedIn: Flow<Boolean> = preferences.token.changes().map { it.isNotEmpty() }.distinctUntilChanged()

    private val now get() = Clock.System.now().toEpochMilliseconds()
    private val syncsNow get() = preferences.token.get().isNotEmpty() && preferences.syncsByItself.get()

    /** Call when the app is opened, to get what other phones changed. */
    fun opened() {
        // The clock can also have been set back
        if (syncsNow && now - preferences.lastTry.get() !in 0..BETWEEN_OPENINGS) syncNow()
    }

    /** Call when the app is left, to save what was done. */
    fun left() {
        if (!syncsNow || question.value != null) return
        val next = maxOf(preferences.lastTry.get() + BETWEEN_SAVES, preferences.nextSave.get())
        AccountSyncWorker.start(context, (next - now).coerceIn(0, LONGEST_WAIT))
    }

    /** Goes on when the screen that asked for it is left. */
    fun syncNow(answer: SyncAnswer? = null) {
        scope.launch { sync(answer) }
    }

    /** Call when the page that shows the question is opened: the app may have been closed before anyone answered. */
    fun askAgain() {
        if (preferences.problem.get() == ASKING && question.value == null && !isWorking.value) syncNow()
    }

    suspend fun sync(answer: SyncAnswer? = null): SyncResult = withContext(Dispatchers.IO) {
        mutableIsWorking.value = true
        preferences.lastTry.set(now)
        try {
            var result = sync.sync(answer)
            note(result)
            if (result is SyncResult.Done && loader.load() > 0) {
                // Where someone stopped can only be put in place once the chapters are there
                result = sync.sync()
                note(result)
            }
            result
        } finally {
            mutableIsWorking.value = false
        }
    }

    private fun note(result: SyncResult) {
        mutableQuestion.value = result as? SyncResult.Ask
        preferences.problem.set((result as? SyncResult.Failed)?.reason ?: if (result is SyncResult.Ask) ASKING else "")
        when (result) {
            is SyncResult.Done -> {
                preferences.lastSync.set(now)
                val wait = result.waitSeconds?.seconds?.inWholeMilliseconds
                preferences.nextSave.set(if (wait == null) 0 else now + wait)
            }
            is SyncResult.Failed -> if (result.reason == SIGNED_OUT) {
                forget()
                preferences.wasSignedOut.set(true)
            }
            is SyncResult.Ask -> Unit
        }
    }

    /** What the phone knows of the last sync is kept, so that signing in to the same account again goes on where it was. */
    fun signedIn(token: String, door: String) {
        preferences.token.set(token)
        preferences.goneAt.delete()
        preferences.door.set(door)
        preferences.wasSignedOut.set(false)
        preferences.lastSync.set(0)
        syncNow()
    }

    /** How many local manga the account has whose files aren't on this phone. */
    suspend fun waiting(): Int = withContext(Dispatchers.IO) { syncedFile.get()?.synced?.waiting?.size ?: 0 }

    suspend fun signOut() {
        try {
            website.signOut()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            // The website forgets it by itself after a while
            logcat(LogPriority.WARN, e)
        }
        forget()
    }

    /**
     * What the phone knows of the last sync stays, so that an account that comes back goes on where it was.
     *
     * @return until when it can come back, or null if it's gone.
     */
    suspend fun delete(): Long? {
        val goneAt = website.delete()
        forget()
        preferences.goneAt.set(goneAt ?: 0)
        return goneAt
    }

    private fun forget() {
        AccountSyncWorker.stop(context)
        mutableQuestion.value = null
        listOf(preferences.token, preferences.door, preferences.email, preferences.problem, preferences.googleSecret).forEach { it.delete() }
        listOf(preferences.lastSync, preferences.lastTry, preferences.nextSave).forEach { it.delete() }
    }

    companion object {
        const val SIGNED_OUT = "signed-out"

        /** Someone has to decide before it goes on. */
        const val ASKING = "ask"
        private val BETWEEN_OPENINGS = 15.minutes.inWholeMilliseconds
        private val BETWEEN_SAVES = 1.hours.inWholeMilliseconds

        /** The website never asks for more than until the next day. */
        private val LONGEST_WAIT = 24.hours.inWholeMilliseconds
    }
}

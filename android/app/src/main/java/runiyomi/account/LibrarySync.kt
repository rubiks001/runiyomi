package runiyomi.account

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.IOException

/** What the website answers with a reason for. [waitSeconds] is when it makes sense to try again, if it does at all. */
class AccountRefusal(val reason: String, val status: Int, val waitSeconds: Long? = null) : IOException("$status: $reason")

/** What an account has saved. [which] stays the same for as long as the account exists. */
sealed interface Loaded {
    val which: String

    data class Nothing(override val which: String) : Loaded
    data class Same(override val which: String) : Loaded
    class Save(override val which: String, val version: Int, val file: ByteArray) : Loaded
}

/** The part of the website that keeps the library. Refusals are [AccountRefusal], other failures any [IOException]. */
interface AccountServer {
    /** @param have the version that is known already and doesn't have to be sent again. */
    suspend fun load(have: Int?): Loaded

    suspend fun loadOlder(): ByteArray?

    /** @param on the version that this is made from. Refused with "changed" if there is a newer one. Returns the new version. */
    suspend fun save(on: Int, file: ByteArray): Int
}

/** The library on this phone. */
interface LibraryStore {
    suspend fun read(known: Library): PhoneLibrary

    /** All together or not at all. [before] is what was read, so only what differs has to be written. */
    suspend fun apply(library: Library, before: PhoneLibrary)

    /** Makes a normal backup on this phone. */
    suspend fun backUp()
}

enum class AskWhy {
    /** This phone and the account have different libraries and never met before. */
    FIRST,

    /** Most of what was there at the last sync is gone from this phone. */
    MUCH_GONE,
}

enum class SyncAnswer { TOGETHER, PHONE, SAVED, OLDER }

sealed interface SyncResult {
    /** @param isSaved false if the phone has changes that can only be saved in [waitSeconds]. */
    data class Done(val isSaved: Boolean, val waitSeconds: Long? = null) : SyncResult

    /** Nothing was changed yet. Goes on with a [SyncAnswer]. */
    data class Ask(val why: AskWhy, val onPhone: Int, val saved: Int) : SyncResult

    /** @param reason what the website said, or "offline", "broken", "newer", "backup" or "large". */
    data class Failed(val reason: String) : SyncResult
}

/** Brings this phone and the account together, without either losing what was done on the other. */
@Inject
@SingleIn(AppScope::class)
class LibrarySync(
    private val server: AccountServer,
    private val store: LibraryStore,
    private val syncedFile: SyncedFile,
) {
    private val lock = Mutex()

    suspend fun sync(answer: SyncAnswer? = null): SyncResult = lock.withLock {
        try {
            repeat(TRIES) { tryToSync(answer)?.let { return it } }
            SyncResult.Done(isSaved = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AccountRefusal) {
            SyncResult.Failed(e.reason)
        } catch (e: NewerLibraryException) {
            SyncResult.Failed("newer")
        } catch (e: LibraryFormatException) {
            logcat(LogPriority.ERROR, e)
            SyncResult.Failed("broken")
        } catch (e: IOException) {
            SyncResult.Failed("offline")
        } catch (e: Exception) {
            // It happens in the background, so it must never close the app. Nothing is lost, the next sync does it again
            logcat(LogPriority.ERROR, e)
            SyncResult.Failed("broken")
        }
    }

    /** @return null if another phone saved at the same moment, which has to be taken along. */
    private suspend fun tryToSync(answer: SyncAnswer?): SyncResult? {
        var known = syncedFile.get()
        var loaded = server.load(known?.version)
        if (known != null && loaded.which != known.which) {
            known = null
            loaded = server.load(null)
        }
        val version = when (loaded) {
            is Loaded.Nothing -> 0
            is Loaded.Same -> known!!.version
            is Loaded.Save -> loaded.version
        }
        val saved = when (loaded) {
            is Loaded.Nothing -> null
            is Loaded.Same -> known!!.synced.library
            is Loaded.Save -> Library.unpack(loaded.file)
        }
        // An account that went back in time didn't remove anything, so the phone keeps all it has
        var synced = known?.takeIf { version >= it.version }?.synced
        val phone = store.read(synced?.library ?: Library())

        val first = when (answer) {
            SyncAnswer.PHONE -> FirstSync.PHONE
            SyncAnswer.SAVED -> FirstSync.SAVED
            else -> FirstSync.TOGETHER
        }
        val wanted = if (answer == SyncAnswer.OLDER) {
            Library.unpack(server.loadOlder() ?: throw AccountRefusal("no-older", 404)).tidy()
        } else {
            val why = reasonToAsk(synced, phone.library, saved)
            if (why != null) {
                if (answer == null) return SyncResult.Ask(why, phone.library.manga.size, saved?.manga?.size ?: 0)
                // Only the phone's own wish can take most of it away
                if (answer != SyncAnswer.PHONE) synced = null
            }
            mergeLibraries(synced, phone, saved ?: Library(), if (saved == null) FirstSync.PHONE else first)
        }

        val after = if (wanted == phone.library) {
            Synced(saved ?: Library(), emptySet(), emptyMap())
        } else {
            val isNew = synced == null || answer != null || losesMuch(phone.library, wanted)
            if (isNew && phone.library.manga.isNotEmpty() && !backUp()) return SyncResult.Failed("backup")
            store.apply(wanted, phone)
            Synced.after(saved ?: Library(), wanted, store.read(wanted))
        }
        // What the account has, until it has the rest too
        if (saved != null) syncedFile.set(KnownSave(loaded.which, version, after))
        if (wanted == saved) return SyncResult.Done(isSaved = true)

        val file = wanted.packed()
        if (file.size > LARGEST) return SyncResult.Failed("large")
        return try {
            val newVersion = server.save(version, file)
            syncedFile.set(KnownSave(loaded.which, newVersion, Synced(wanted, after.waiting, after.missing)))
            SyncResult.Done(isSaved = true)
        } catch (e: AccountRefusal) {
            when {
                e.reason == "changed" -> null
                e.waitSeconds != null -> SyncResult.Done(isSaved = false, waitSeconds = e.waitSeconds)
                else -> throw e
            }
        }
    }

    private fun reasonToAsk(synced: Synced?, phone: Library, saved: Library?): AskWhy? {
        if (saved == null) return null
        if (synced != null) {
            val shown = synced.library.run { copy(manga = manga - synced.waiting) }
            return AskWhy.MUCH_GONE.takeIf { losesMuch(shown, phone) }
        }
        // If one has all of the other there is nothing to decide, putting them together loses nothing
        val bothHaveMore = phone.manga.keys.any { it !in saved.manga } && saved.manga.keys.any { it !in phone.manga }
        return AskWhy.FIRST.takeIf { bothHaveMore }
    }

    private suspend fun backUp(): Boolean = try {
        store.backUp()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.ERROR, e)
        false
    }

    private companion object {
        const val TRIES = 3

        /** What the website accepts: more than 5,000 manga. */
        const val LARGEST = 256 * 1024
    }
}

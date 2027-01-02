package runiyomi.works

import android.content.Context
import android.net.Uri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import mihon.core.metro.AppCoroutineScope
import runiyomi.account.AccountRefusal
import runiyomi.notify.LongJobs
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration.Companion.milliseconds

/**
 * A chapter on its way to the website.
 *
 * @param doing what it's busy with, or null.
 * @param isBegun whether a part of it has arrived, so that it can go on from there.
 * @param problem why it didn't work.
 * @param sent how the chapter with this number ended: open or waiting.
 */
data class Draft(
    val pages: List<File> = emptyList(),
    val doing: Doing? = null,
    val isBegun: Boolean = false,
    val problem: WorkProblem? = null,
    val sent: Pair<Double, String>? = null,
) {
    val size get() = pages.sumOf { it.length() }

    /** @param n how many are done, of [all]. */
    data class Doing(val isSending: Boolean, val n: Int, val all: Int)
}

/** Makes the pages of new chapters and sends them. It goes on while the author does something else in the app, or in another one. */
@SingleIn(AppScope::class)
class ChapterSender internal constructor(
    private val folder: File,
    private val website: WorksWebsite,
    private val works: MyWorks,
    private val maker: PageMaker,
    private val longJobs: LongJobs,
    private val scope: CoroutineScope,
) {
    @Inject
    constructor(context: Context, website: WorksWebsite, works: MyWorks, maker: PageMaker, longJobs: LongJobs, @AppCoroutineScope scope: CoroutineScope) :
        this(File(context.cacheDir, "chapters"), website, works, maker, longJobs, scope)

    /** What is on the website already of a chapter that isn't finished. */
    private class Begun(val id: Int, val number: Double, val name: String, val left: ConcurrentLinkedQueue<Pair<Int, File>>)

    private val drafts = ConcurrentHashMap<Int, MutableStateFlow<Draft>>()
    private val begun = ConcurrentHashMap<Int, Begun>()
    private val jobs = ConcurrentHashMap<Int, Job>()

    /** One chapter after the other, as both phone and connection are busy enough with one. */
    private val turn = Mutex()

    /** Takes away what is left from when the app was closed. */
    private val cleaning = scope.launch { folder.deleteRecursively() }

    private fun of(series: Int) = drafts.getOrPut(series) { MutableStateFlow(Draft()) }

    fun draft(series: Int): StateFlow<Draft> = of(series).asStateFlow()

    /** Makes pages from what someone chose, instead of those that were there. */
    fun choose(series: Work, chosen: List<Uri>) = work(series, isSending = false) {
        drop(series.id)
        clear(series.id)
        val limits = works.all.value?.limits ?: Works.Limits()
        // Also what is left when making pages was stopped
        val place = File(folder, "${series.id}").apply { deleteRecursively() }
        place.mkdirs()
        val pages = maker.make(chosen, place, limits) { n, all -> tell(series, Draft.Doing(isSending = false, n, all)) }
        of(series.id).update { it.copy(pages = pages) }
    }

    fun remove(series: Work, page: File) {
        if (of(series.id).value.doing != null) return
        drop(series.id)
        of(series.id).update { it.copy(pages = it.pages - page, isBegun = false, problem = null) }
        page.delete()
    }

    fun stop(series: Int) {
        jobs[series]?.cancel()
    }

    /** To be called once an author has seen that it's sent. */
    fun seen(series: Int) = of(series).update { it.copy(sent = null) }

    /** Takes everything off the phone, for when somebody else may sign in. */
    fun forgetAll() {
        jobs.values.forEach(Job::cancel)
        begun.clear()
        drafts.values.forEach { it.value = Draft() }
        scope.launch { turn.withLock { folder.deleteRecursively() } }
    }

    fun send(series: Work, number: Double?, name: String) = work(series, isSending = true) {
        val pages = of(series.id).value.pages
        if (pages.isEmpty() || number == null) throw WorkProblem("wrong")
        if (!series.hasCover) throw WorkProblem("cover")
        val known = begun[series.id]
        if (known != null && (known.number != number || known.name != name)) drop(series.id)
        val chapter = begun[series.id] ?: begin(series, number, name, pages)
        val tell = { tell(series, Draft.Doing(isSending = true, pages.size - chapter.left.size, pages.size)) }
        tell()
        try {
            coroutineScope {
                List(AT_ONCE) {
                    async {
                        while (true) {
                            val page = chapter.left.poll() ?: break
                            try {
                                sendPage(chapter.id, page)
                            } catch (e: Exception) {
                                // It's still to be sent
                                chapter.left.add(page)
                                throw e
                            }
                            tell()
                        }
                    }
                }.awaitAll()
            }
            val state = website.finish(chapter.id)
            begun.remove(series.id)
            clear(series.id)
            of(series.id).update { it.copy(sent = number to state) }
        } catch (e: AccountRefusal) {
            if (e.reason !in GONE) throw e
            // The website threw it away in the meantime, so it starts over
            begun.remove(series.id)
            of(series.id).update { it.copy(isBegun = false) }
            reload()
            throw WorkProblem("stopped")
        } catch (_: IOException) {
            throw WorkProblem("stopped")
        }
        reload()
    }

    /** How it is on the website now. Without a connection that can wait. */
    private suspend fun reload() {
        runCatching { works.load() }.onFailure { if (it is CancellationException) throw it }
    }

    private suspend fun begin(series: Work, number: Double, name: String, pages: List<File>): Begun {
        // One that was broken off earlier makes room for this one
        (works.all.value?.series?.find { it.id == series.id } ?: series).chapters.find { it.state == "up" && it.number == number }?.let { website.removeChapter(it.id) }
        val id = website.begin(series.id, number, name, pages.map(File::length))
        return Begun(id, number, name, ConcurrentLinkedQueue(pages.mapIndexed { i, page -> i + 1 to page })).also { new ->
            begun[series.id] = new
            of(series.id).update { it.copy(isBegun = true) }
        }
    }

    /** Tries again when the connection is bad. What the website refuses stays refused. */
    private suspend fun sendPage(chapter: Int, page: Pair<Int, File>) {
        for (n in 1..TRIES) {
            try {
                return website.sendPage(chapter, page.first, page.second)
            } catch (e: AccountRefusal) {
                if (e.reason !in PASSING) throw e
                if (n == TRIES) throw WorkProblem("stopped")
            } catch (e: IOException) {
                if (n == TRIES) throw e
            }
            delay((1500 * n * n).milliseconds)
        }
    }

    /** What is on the website already is of no use any more. */
    private fun drop(series: Int) {
        val old = begun.remove(series) ?: return
        scope.launch {
            try {
                website.removeChapter(old.id)
            } catch (_: IOException) {
                // It goes away by itself after a day
            } catch (_: AccountRefusal) {
            }
        }
    }

    private fun clear(series: Int) {
        of(series).value.pages.forEach(File::delete)
        of(series).update { it.copy(pages = emptyList(), isBegun = false) }
    }

    private fun tell(series: Work, doing: Draft.Doing) {
        of(series.id).update { it.copy(doing = doing) }
        if (doing.isSending) longJobs.show(LongJobs.Kind.SENDING, LongJobs.Job(doing.n.toFloat() / doing.all, series.title) { stop(series.id) })
    }

    private fun work(series: Work, isSending: Boolean, block: suspend () -> Unit) {
        val draft = of(series.id)
        if (draft.value.doing != null) return
        draft.update { it.copy(doing = Draft.Doing(isSending, 0, 0), problem = null, sent = null) }
        jobs[series.id] = scope.launch {
            var problem: WorkProblem? = null
            try {
                cleaning.join()
                turn.withLock { block() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: WorkProblem) {
                problem = e
            } catch (e: AccountRefusal) {
                problem = WorkProblem(e.reason)
            } catch (_: IOException) {
                problem = WorkProblem("offline")
            } catch (_: SerializationException) {
                problem = WorkProblem("broken")
            } finally {
                if (isSending) longJobs.finish(LongJobs.Kind.SENDING)
                draft.update { it.copy(doing = null, problem = problem) }
            }
        }
    }

    private companion object {
        const val AT_ONCE = 3
        const val TRIES = 4
        val PASSING = setOf("broken", "quick")
        val GONE = setOf("missing", "changed", "unknown")
    }
}

package runiyomi.account

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import mihon.domain.source.interactor.UpdateMangaFromRemote
import runiyomi.notify.LongJobs
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.source.service.SourceManager
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** An account only keeps names, so covers, descriptions and chapters of manga from another phone come from their sources. */
@Inject
@SingleIn(AppScope::class)
class SyncedMangaLoader(
    private val mangaRepository: MangaRepository,
    private val sourceManager: SourceManager,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val longJobs: LongJobs,
) {
    /** Those that didn't work aren't tried over and over. Opening one loads it as well. */
    private val tried = HashSet<Long>()

    /** @return how many could be loaded. */
    suspend fun load(): Int = coroutineScope {
        val waiting = mangaRepository.getFavorites()
            .filter { !it.initialized && it.id !in tried && sourceManager.get(it.source) != null }
        if (waiting.isEmpty()) return@coroutineScope 0
        tried += waiting.map { it.id }

        val isStopped = AtomicBoolean(false)
        val done = AtomicInteger(0)
        val loaded = AtomicInteger(0)
        val sources = Semaphore(5)
        longJobs.show(KIND, LongJobs.Job(0f, waiting.first().title) { isStopped.set(true) })
        try {
            waiting.groupBy { it.source }.values.map { ofSource ->
                async {
                    sources.withPermit {
                        for (manga in ofSource) {
                            ensureActive()
                            if (isStopped.get()) break
                            longJobs.show(KIND, LongJobs.Job(done.get().toFloat() / waiting.size, manga.title) { isStopped.set(true) })
                            val result = updateMangaFromRemote(manga, fetchDetails = true, fetchChapters = true)
                            if (result.isSuccess) loaded.incrementAndGet()
                            done.incrementAndGet()
                        }
                    }
                }
            }.awaitAll()
        } finally {
            longJobs.finish(KIND)
        }
        loaded.get()
    }

    private companion object {
        val KIND = LongJobs.Kind.SYNCED
    }
}

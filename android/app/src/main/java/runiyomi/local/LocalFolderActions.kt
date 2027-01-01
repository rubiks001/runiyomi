package runiyomi.local

import android.content.Context
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetMangaByUrlAndSourceId
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.image.LocalCoverManager
import tachiyomi.source.local.io.LocalMangaFolder

/** What can be done with whole folders outside of the library, where they may not have been opened yet. */
@Inject
class LocalFolderActions(
    private val context: Context,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val getManga: GetMangaByUrlAndSourceId,
    private val networkToLocalManga: NetworkToLocalManga,
    private val coverManager: LocalCoverManager,
    private val manageLocalManga: ManageLocalManga,
) {

    /** The manga of the [folder]. The first time it may not have been read and have no cover yet. */
    suspend fun mangaOf(folder: LocalMangaFolder): Manga {
        getManga.await(folder.url, LocalSource.ID)?.takeIf { it.thumbnailUrl != null }?.let { return it }
        val cover = coverManager.findAddress(folder)
        val found = Manga.create().copy(
            url = folder.url,
            title = folder.title,
            source = LocalSource.ID,
            thumbnailUrl = cover,
        )
        return networkToLocalManga(found).let { if (it.thumbnailUrl == null) it.copy(thumbnailUrl = cover) else it }
    }

    /**
     * Deletes the real folders, or puts them in the trash. Only call this once the user has confirmed it.
     * Goes on if the screen is closed.
     */
    fun delete(find: suspend () -> List<Manga>) = appScope.launch(Dispatchers.IO) {
        val succeeded = try {
            manageLocalManga.deleteManga(find())
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to delete local folders" }
            false
        }
        if (!succeeded) withContext(Dispatchers.Main) { context.toast(MR.strings.local_delete_failed) }
    }
}

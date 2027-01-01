package runiyomi.account

import android.content.Context
import androidx.core.net.toUri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import eu.kanade.tachiyomi.data.backup.create.BackupCreator
import eu.kanade.tachiyomi.data.backup.create.BackupOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import mihon.domain.extension.model.ExtensionStore
import mihon.domain.extension.repository.ExtensionStoreRepository
import runiyomi.combine.CombinedManga
import runiyomi.combine.MangaKey
import runiyomi.combine.key
import runiyomi.extension.RemovedStores
import tachiyomi.domain.category.interactor.CreateCategoryWithName
import tachiyomi.domain.category.interactor.DeleteCategory
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.history.model.History
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.history.repository.HistoryRepository
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.source.repository.StubSourceRepository
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.source.local.io.LocalSourceFileSystem
import tachiyomi.source.local.isLocal
import java.io.File
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Instant

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<LibraryStore>())
class PhoneLibraryStore(
    private val context: Context,
    private val transactions: Transactions,
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val historyRepository: HistoryRepository,
    private val categoryRepository: CategoryRepository,
    private val createCategory: CreateCategoryWithName,
    private val deleteCategory: DeleteCategory,
    private val combinedManga: CombinedManga,
    private val storeRepository: ExtensionStoreRepository,
    private val removedStores: RemovedStores,
    private val sourceManager: SourceManager,
    private val stubSourceRepository: StubSourceRepository,
    private val storageManager: StorageManager,
    private val backupCreatorFactory: BackupCreator.Factory,
    private val fileSystem: LocalSourceFileSystem,
) : LibraryStore {

    override suspend fun read(known: Library): PhoneLibrary = withContext(Dispatchers.IO) {
        val favorites = mangaRepository.getFavorites()
        val present = HashMap<MangaKey, ChapterSet>()
        val manga = LinkedHashMap<MangaKey, SavedManga>()
        // A few at a time, as the chapters of a whole library can take more memory than there is
        favorites.chunked(BATCH).forEach { batch ->
            val ids = batch.map { it.id }
            val chapters = chapterRepository.getChaptersByMangaIds(ids)
            val categories = categoryRepository.getCategoriesByMangaIds(ids)
            val history = historyRepository.getHistoryByMangaIds(ids)
            batch.forEach { item ->
                val keys = ChapterKeys(chapters[item.id].orEmpty())
                present[item.key] = keys.present(known.manga[item.key])
                val read = keys.read(known.manga[item.key])
                manga[item.key] = SavedManga(
                    title = item.title,
                    categories = categories[item.id].orEmpty().filterNot(Category::isSystemCategory).mapTo(LinkedHashSet()) { it.name },
                    read = read,
                    last = lastRead(chapters[item.id].orEmpty(), history[item.id].orEmpty(), keys, known.manga[item.key])?.clean(read),
                    added = item.favoriteAt?.takeIf { it > Manga.UNKNOWN_FAVORITE_AT }?.epochSeconds ?: 0,
                )
            }
        }
        val library = Library(
            categories = userCategories().map { it.name },
            manga = manga,
            groups = combinedManga.groups.value,
            stores = storeRepository.getAll().map(::save),
            sources = manga.keys.mapTo(HashSet()) { it.source }.mapNotNull { id ->
                val source = sourceManager.getOrStub(id)
                // Without its extension a source only has its number for a name
                if (source.name.isBlank() || source.name == id.toString()) null else id to SavedSource(source.name, source.lang)
            }.toMap(),
        )
        PhoneLibrary(library.tidy(), present)
    }

    private fun lastRead(chapters: List<Chapter>, history: List<History>, keys: ChapterKeys, known: SavedManga?): LastRead? {
        val newest = history.filter { it.readAt != null }.maxByOrNull { it.readAt!! } ?: return null
        val chapter = chapters.find { it.id == newest.chapterId } ?: return null
        return LastRead(keys.keyOf(chapter, known), chapter.lastPageRead, newest.readAt!!.epochSeconds)
    }

    private suspend fun userCategories() = categoryRepository.getAll().filterNot(Category::isSystemCategory)

    override suspend fun apply(library: Library, before: PhoneLibrary) = withContext(Dispatchers.IO) {
        val old = before.library
        transactions.run {
            applyCategories(library, old)
            val categories = userCategories().associate { it.name to it.id }
            val favorites = mangaRepository.getFavorites().associateBy { it.key }

            val removed = old.manga.keys.filter { it !in library.manga }.mapNotNull { favorites[it] }
            mangaRepository.updateAll(removed.map { MangaUpdate(it.id) { favoriteAt = null } })

            library.manga.entries.filter { (key, saved) -> old.manga[key] != saved }.chunked(BATCH).forEach { batch ->
                val rows = batch.mapNotNull { (key, saved) -> (favorites[key] ?: add(key, saved))?.let { it to saved } }
                val ids = rows.map { it.first.id }
                val chapters = chapterRepository.getChaptersByMangaIds(ids)
                val history = historyRepository.getHistoryByMangaIds(ids)
                rows.forEach { (manga, saved) ->
                    if (old.manga[manga.key]?.categories != saved.categories) {
                        mangaRepository.setMangaCategories(manga.id, saved.categories.mapNotNull { categories[it] })
                    }
                    applyProgress(chapters[manga.id].orEmpty(), history[manga.id].orEmpty(), saved)
                }
            }
        }
        // These aren't in the database
        if (library.groups != old.groups) combinedManga.replaceAll(library.groups)
        applyStores(library, old)
        library.sources.forEach { (id, source) ->
            if (sourceManager.get(id) == null) stubSourceRepository.upsertStubSource(id, source.language, source.name)
        }
    }

    private suspend fun applyCategories(library: Library, old: Library) {
        if (library.categories == old.categories) return
        userCategories().filter { it.name !in library.categories }.forEach { deleteCategory.await(it.id) }
        val there = userCategories().mapTo(HashSet()) { it.name }
        library.categories.filter { it !in there }.forEach { createCategory.await(it) }
        val ids = userCategories().associate { it.name to it.id }
        categoryRepository.updateAllOrders(library.categories.mapNotNull { ids[it] })
    }

    /** @return null for a local manga whose files aren't on this phone. */
    private suspend fun add(key: MangaKey, saved: SavedManga): Manga? {
        val added = if (saved.added > 0) Instant.fromEpochSeconds(saved.added) else Clock.System.now()
        val known = mangaRepository.getMangaByUrlAndSourceId(key.url, key.source)
        if (known != null) {
            mangaRepository.update(MangaUpdate(known.id) { favoriteAt = added })
            return known
        }
        val manga = Manga.create().copy(source = key.source, url = key.url, title = saved.title, favoriteAt = added)
        // The app may not have looked into the local folders yet, such as on a new phone that got a copy of them
        return if (manga.isLocal() && fileSystem.getMangaDirectory(key.url) == null) null else mangaRepository.insertNetworkManga(listOf(manga)).single()
    }

    private suspend fun applyProgress(chapters: List<Chapter>, history: List<History>, saved: SavedManga) {
        val keys = ChapterKeys(chapters)
        val changes = keys.changes(saved.read)
        val last = saved.last
        val lastChapter = last?.let { keys.find(it.chapter) }
        val updates = changes.map { (id, isRead) -> ChapterUpdate(id) { read = isRead } }.toMutableList()
        if (last != null && lastChapter != null && !keys.isRead(lastChapter, saved.read) && lastChapter.lastPageRead != last.page) {
            updates += ChapterUpdate(lastChapter.id) { lastPageRead = last.page }
        }
        if (updates.isNotEmpty()) chapterRepository.updateAll(updates)

        if (last != null && lastChapter == null) return
        history.filter { it.readAt != null && it.readAt!!.epochSeconds > (last?.at ?: 0) }.forEach { historyRepository.resetHistory(it.id) }
        if (last != null && lastChapter != null && history.none { it.chapterId == lastChapter.id && it.readAt?.epochSeconds == last.at }) {
            historyRepository.upsertHistory(HistoryUpdate(lastChapter.id, Instant.fromEpochSeconds(last.at), 0))
        }
    }

    private suspend fun applyStores(library: Library, old: Library) {
        val there = old.stores.associateBy { it.indexUrl }
        val wanted = library.stores.associateBy { it.indexUrl }
        there.keys.filter { it !in wanted }.forEach { removedStores.remove(it) }
        wanted.values.filter { there[it.indexUrl] != it }.forEach { store ->
            storeRepository.upsert(
                ExtensionStore(
                    indexUrl = store.indexUrl,
                    name = store.name,
                    badgeLabel = store.badgeLabel,
                    signingKey = store.signingKey,
                    contact = ExtensionStore.Contact(store.website, store.discord),
                    isLegacy = store.isLegacy,
                    extensionListUrl = store.extensionListUrl,
                ),
            )
        }
    }

    private fun save(store: ExtensionStore) = SavedStore(
        indexUrl = store.indexUrl,
        name = store.name,
        badgeLabel = store.badgeLabel,
        signingKey = store.signingKey,
        website = store.contact.website,
        discord = store.contact.discord,
        isLegacy = store.isLegacy,
        extensionListUrl = store.extensionListUrl,
    )

    /** Next to the automatic ones, or inside the app if no folder was chosen for those. */
    override suspend fun backUp() {
        withContext(Dispatchers.IO) {
            val folder = storageManager.getAutomaticBackupsDirectory()
            if (folder != null) {
                backupCreatorFactory.create(isAutoBackup = true).backup(folder.uri, BackupOptions())
            } else {
                val file = File(context.filesDir, "account/before-sync.tachibk")
                file.parentFile?.mkdirs()
                if (!file.exists() && !file.createNewFile()) throw IOException("Can't make ${file.name}")
                backupCreatorFactory.create(isAutoBackup = false).backup(file.toUri(), BackupOptions())
            }
        }
    }

    private companion object {
        const val BATCH = 200
    }
}

package runiyomi.extension

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import mihon.core.metro.AppCoroutineScope
import mihon.domain.extension.model.ExtensionStore
import mihon.domain.extension.repository.ExtensionStoreRepository
import tachiyomi.core.common.preference.getAndSet
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.source.repository.StubSourceRepository
import tachiyomi.domain.source.service.SourceManager

/**
 * An extension store the user removed.
 *
 * @param sources what the user had from it, to know which manga lost their extension with it.
 */
@Serializable
data class RemovedStore(
    val indexUrl: String,
    val name: String,
    val badgeLabel: String,
    val signingKey: String,
    val website: String,
    val discord: String? = null,
    val isLegacy: Boolean = false,
    val extensionListUrl: String? = null,
    val sources: Set<Long> = emptySet(),
) {
    fun toStore() = ExtensionStore(
        indexUrl = indexUrl,
        name = name,
        badgeLabel = badgeLabel,
        signingKey = signingKey,
        contact = ExtensionStore.Contact(website, discord),
        isLegacy = isLegacy,
        extensionListUrl = extensionListUrl,
    )

    companion object {
        fun from(store: ExtensionStore, sources: Set<Long>) = RemovedStore(
            indexUrl = store.indexUrl,
            name = store.name,
            badgeLabel = store.badgeLabel,
            signingKey = store.signingKey,
            website = store.contact.website,
            discord = store.contact.discord,
            isLegacy = store.isLegacy,
            extensionListUrl = store.extensionListUrl,
            sources = sources,
        )

        fun serialize(stores: List<RemovedStore>): String = json.encodeToString(stores)

        /** What a newer version of the app wrote may not be readable, which only costs the special display. */
        fun deserialize(text: String): List<RemovedStore> =
            runCatching { json.decodeFromString<List<RemovedStore>>(text) }.getOrDefault(emptyList())

        private val json = Json { ignoreUnknownKeys = true }
    }
}

/**
 * Remembers the extension stores the user removed. Their extensions stop working, and without this the app could only
 * say that a source is missing, not why or how to get it back.
 */
@Inject
@SingleIn(AppScope::class)
class RemovedStores(
    private val repository: ExtensionStoreRepository,
    private val preferences: SourcePreferences,
    private val extensionManager: ExtensionManager,
    private val stubSourceRepository: StubSourceRepository,
    private val mangaRepository: MangaRepository,
    sourceManager: SourceManager,
    @AppCoroutineScope private val scope: CoroutineScope,
) {

    /** Those that didn't come back, under whichever address. */
    val stores: Flow<List<RemovedStore>> = combine(
        preferences.removedStores.changes(),
        repository.getAllAsFlow(),
    ) { removed, current -> withoutCurrent(removed, current) }
        .distinctUntilChanged()

    private val lost: Flow<Map<Long, RemovedStore>> = combine(stores, sourceManager.sources) { removed, sources ->
        lostSources(removed, sources.mapTo(HashSet()) { it.id })
    }
        .distinctUntilChanged()

    /** The sources that don't work anymore because their store was removed. Empty until the extensions are loaded. */
    val lostSources: StateFlow<Map<Long, RemovedStore>> = lost.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** Like [lostSources], but waits for the extensions. */
    suspend fun awaitLostSources(): Map<Long, RemovedStore> = lost.first()

    /** Removes the store at this address and remembers what the user had from it. */
    suspend fun remove(indexUrl: String) {
        val store = repository.getAll().find { it.indexUrl == indexUrl }
        if (store != null) {
            val removed = RemovedStore.from(store, sourcesOf(store))
            preferences.removedStores.getAndSet { remember(it, removed) }
        }
        repository.remove(indexUrl)
    }

    /** Its extensions work again as soon as it's there, the connection is only for what's new in it. */
    fun bringBack(store: RemovedStore): Job = scope.launch {
        repository.upsert(store.toStore())
        preferences.removedStores.getAndSet { all -> all.filterNot { it.signingKey == store.signingKey } }
        extensionManager.findAvailableExtensions()
    }

    /** A store lists far more sources than anyone uses, so only those the user knows are kept. */
    private suspend fun sourcesOf(store: ExtensionStore): Set<Long> {
        val installed = extensionManager.loadedExtensionsFlow.first()
            .filter { store.signingKey in it.signatures }
            .flatMap { extension -> extension.sources.map { it.id } }
        val listed = extensionManager.availableExtensionsFlow.first()
            .filter { it.store.signingKey == store.signingKey }
            .flatMapTo(HashSet()) { extension -> extension.sources.map { it.id } }
        val known = stubSourceRepository.subscribeAll().first().map { it.id } +
            mangaRepository.getFavorites().map { it.source }
        return installed.toSet() + known.filter { it in listed }
    }

    companion object {
        internal fun withoutCurrent(removed: List<RemovedStore>, current: List<ExtensionStore>): List<RemovedStore> {
            val keys = current.mapTo(HashSet()) { it.signingKey }
            return removed.filterNot { it.signingKey in keys }
        }

        internal fun lostSources(removed: List<RemovedStore>, working: Set<Long>): Map<Long, RemovedStore> =
            removed.flatMap { store -> store.sources.filterNot { it in working }.map { it to store } }.toMap()

        /** The same store removed again may find fewer sources, as its extensions don't have to be there anymore. */
        internal fun remember(all: List<RemovedStore>, store: RemovedStore): List<RemovedStore> {
            val before = all.filter { it.signingKey == store.signingKey }
            return all - before.toSet() + store.copy(sources = before.flatMapTo(store.sources.toMutableSet()) { it.sources })
        }
    }
}

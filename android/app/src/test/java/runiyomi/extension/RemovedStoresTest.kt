package runiyomi.extension

import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.source.Source
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import mihon.domain.extension.model.ExtensionStore
import mihon.domain.extension.repository.ExtensionStoreRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.StubSource

class RemovedStoresTest {

    private val store = ExtensionStore(
        indexUrl = "https://example.org/index.pb",
        name = "Example",
        badgeLabel = "EX",
        signingKey = "ab12",
        contact = ExtensionStore.Contact(website = "https://example.org", discord = null),
        isLegacy = false,
        extensionListUrl = null,
    )
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    private val stores = MutableStateFlow(listOf(store))
    private val repository = mockk<ExtensionStoreRepository> {
        coEvery { getAll() } answers { stores.value }
        every { getAllAsFlow() } returns stores
        coEvery { remove(any()) } answers { stores.value = stores.value.filterNot { it.indexUrl == firstArg() } }
        coEvery { upsert(any()) } answers { stores.value += firstArg<ExtensionStore>() }
    }
    private val saved = MutableStateFlow("[]")
    private val preferences = mockk<SourcePreferences> {
        every { removedStores } returns mockk<Preference<List<RemovedStore>>> {
            every { get() } answers { RemovedStore.deserialize(saved.value) }
            every { set(any()) } answers { saved.value = RemovedStore.serialize(firstArg()) }
            every { changes() } returns saved.map(RemovedStore::deserialize)
        }
    }

    private val installed = mockk<Extension.Loaded> {
        every { signatures } returns listOf(this@RemovedStoresTest.store.signingKey)
        every { sources } returns listOf(source(1))
    }
    private val loaded = MutableStateFlow(listOf(installed))
    private val listed = mockk<Extension.Available> {
        every { store } returns this@RemovedStoresTest.store
        every { sources } returns (1L..4L).map { Extension.Available.Source(it, "en", "Source $it", "") }
    }
    private val extensionManager = mockk<ExtensionManager> {
        every { loadedExtensionsFlow } returns loaded
        every { availableExtensionsFlow } returns MutableStateFlow(listOf(listed))
        coEvery { findAvailableExtensions() } returns Unit
    }
    private val working = MutableStateFlow(listOf(source(1), source(9)))
    private val removed = RemovedStores(
        repository = repository,
        preferences = preferences,
        extensionManager = extensionManager,
        // 2 was installed once, 3 is only in the library, nobody knows 4, and 9 is from elsewhere
        stubSourceRepository = mockk {
            every { subscribeAll() } returns MutableStateFlow(listOf(1L, 2L, 9L).map { StubSource(it, "en", "$it") })
        },
        mangaRepository = mockk {
            coEvery { getFavorites() } returns listOf(Manga.create().copy(source = 3), Manga.create().copy(source = 9))
        },
        sourceManager = mockk { every { sources } returns working },
        scope = scope,
    )

    @AfterEach
    fun stop() = scope.cancel()

    @Test
    fun `knows which sources were lost with a store, and only those`(): Unit = runBlocking {
        removed.awaitLostSources().shouldBeEmpty()
        removed.remove(store.indexUrl)
        stores.value.shouldBeEmpty()
        // The extension stops working a moment later
        removed.awaitLostSources().keys shouldBe setOf(2L, 3L)
        working.value = listOf(source(9))
        removed.awaitLostSources().keys shouldBe setOf(1L, 2L, 3L)
        removed.awaitLostSources().getValue(1).name shouldBe "Example"
    }

    @Test
    fun `an extension that was trusted works without its store`(): Unit = runBlocking {
        removed.remove(store.indexUrl)
        removed.awaitLostSources().containsKey(1) shouldBe false
    }

    @Test
    fun `brings the store back as it was`(): Unit = runBlocking {
        removed.remove(store.indexUrl)
        removed.bringBack(removed.stores.first().single()).join()
        stores.value.shouldContainExactly(store)
        removed.stores.first().shouldBeEmpty()
        removed.awaitLostSources().shouldBeEmpty()
    }

    @Test
    fun `is over once the store is added again by hand, also from another address`(): Unit = runBlocking {
        removed.remove(store.indexUrl)
        stores.value = listOf(store.copy(indexUrl = "https://example.org/index.pb"))
        removed.stores.first().shouldBeEmpty()
    }

    @Test
    fun `keeps what was known when the store is removed a second time`() {
        val first = RemovedStore.from(store, setOf(1, 2))
        val other = RemovedStore.from(store.copy(signingKey = "other"), setOf(5))
        RemovedStores.remember(listOf(first, other), first.copy(sources = setOf(3)))
            .shouldContainExactly(other, first.copy(sources = setOf(3, 1, 2)))
    }

    @Test
    fun `an unreadable note doesn't stop the app`() {
        RemovedStore.deserialize("{broken").shouldBeEmpty()
    }

    private fun source(sourceId: Long) = mockk<Source> { every { id } returns sourceId }
}

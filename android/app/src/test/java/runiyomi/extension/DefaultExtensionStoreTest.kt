package runiyomi.extension

import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.source.service.SourcePreferences
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import mihon.domain.extension.model.ContentWarning
import mihon.domain.extension.model.ExtensionStore
import mihon.domain.extension.repository.ExtensionStoreRepository
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference

class DefaultExtensionStoreTest {

    private val stores = mutableListOf<ExtensionStore>()
    private val repository = mockk<ExtensionStoreRepository> {
        coEvery { getAll() } answers { stores.toList() }
        coEvery { upsert(any()) } answers { stores += firstArg<ExtensionStore>() }
    }
    private var wasAdded = false
    private val preferences = mockk<BasePreferences> {
        every { addedDefaultStore } returns mockk {
            every { get() } answers { wasAdded }
            every { set(any()) } answers { wasAdded = firstArg() }
        }
    }
    private val default = DefaultExtensionStore(repository, preferences)

    @Test
    fun `is there from the start and stays away once removed`(): Unit = runBlocking {
        default.addOnce()
        stores shouldBe listOf(DefaultExtensionStore.STORE)
        stores.clear()
        default.addOnce()
        stores.shouldBeEmpty()
    }

    @Test
    fun `isn't added next to the same store under another address`(): Unit = runBlocking {
        val same = DefaultExtensionStore.STORE.copy(indexUrl = "https://example.org/index.pb")
        stores += same
        default.addOnce()
        stores shouldBe listOf(same)
    }

    @Test
    fun `has the address that pasting its link leads to`() {
        ExtensionStoreLinks.candidates("https://github.com/keiyoushi/extensions/raw/repo/index.pb") shouldContain
            DefaultExtensionStore.STORE.indexUrl
    }

    @Test
    fun `only new users start without 18+ extensions`() {
        fun warnings(lastVersionCode: Int, isSet: Boolean): Preference<Set<ContentWarning>> {
            val preference = mockk<Preference<Set<ContentWarning>>>(relaxed = true) { every { isSet() } returns isSet }
            DefaultExtensionStore.keepContentWarnings(
                lastVersionCode,
                mockk<SourcePreferences> { every { enabledContentWarnings } returns preference },
            )
            return preference
        }
        val new = warnings(0, isSet = false)
        val chosen = warnings(53, isSet = true)
        val existing = warnings(53, isSet = false)
        verify(exactly = 0) { new.set(any()) }
        verify(exactly = 0) { chosen.set(any()) }
        verify(exactly = 1) { existing.set(ContentWarning.entries.toSet()) }
    }
}

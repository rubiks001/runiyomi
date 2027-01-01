package runiyomi.extension

import eu.kanade.domain.source.service.SourcePreferences
import io.kotest.matchers.collections.shouldBeEmpty
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import mihon.domain.extension.model.ContentWarning
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import java.io.File

class ContentWarningsTest {

    @Test
    fun `only new users start without 18+ extensions`() {
        fun warnings(lastVersionCode: Int, isSet: Boolean): Preference<Set<ContentWarning>> {
            val preference = mockk<Preference<Set<ContentWarning>>>(relaxed = true) { every { isSet() } returns isSet }
            ContentWarnings.keep(lastVersionCode, mockk<SourcePreferences> { every { enabledContentWarnings } returns preference })
            return preference
        }
        val new = warnings(0, isSet = false)
        val chosen = warnings(53, isSet = true)
        val existing = warnings(53, isSet = false)
        verify(exactly = 0) { new.set(any()) }
        verify(exactly = 0) { chosen.set(any()) }
        verify(exactly = 1) { existing.set(ContentWarning.entries.toSet()) }
    }

    @Test
    fun `no extension store comes with the app`() {
        // The address of a store always ends with the name of its list
        val address = Regex("""https?://[^"\s]+/(index\.min\.json|index\.json|index\.pb|repo\.json)"""")
        File("src/main").walk().filter { it.extension in listOf("kt", "json", "xml") }
            .filter { address.containsMatchIn(it.readText()) }.map { it.name }.toList().shouldBeEmpty()
    }
}

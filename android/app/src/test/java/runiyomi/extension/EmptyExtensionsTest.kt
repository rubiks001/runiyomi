package runiyomi.extension

import eu.kanade.tachiyomi.ui.browse.extension.ExtensionsViewModel.State
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.i18n.MR

class EmptyExtensionsTest {

    @Test
    fun `an empty list says why it is empty`() {
        State(hasStore = false).emptyText shouldBe MR.strings.extensionStoresScreen_emptyLabel
        State(hasStore = true).emptyText shouldBe MR.strings.empty_screen
        State(hasStore = false, searchQuery = "a").emptyText shouldBe MR.strings.no_results_found
    }
}

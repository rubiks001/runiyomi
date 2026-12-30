package runiyomi.extension

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ExtensionStoreLinksTest {

    private val raw = "https://raw.githubusercontent.com/someone/extensions/repo"
    private fun first(link: String) = ExtensionStoreLinks.candidates(link).first()

    @Test
    fun `a GitHub page leads to its published index`() {
        val expected = listOf("$raw/index.pb", "$raw/index.min.json")
        listOf(
            "https://github.com/someone/extensions",
            "https://github.com/someone/extensions/",
            "github.com/someone/extensions",
            " https://github.com/someone/extensions.git ",
            "https://github.com/someone/extensions/tree/repo",
            "https://github.com/someone/extensions/issues",
        ).forEach { ExtensionStoreLinks.candidates(it) shouldContainExactly expected }
        first("https://github.com/someone/extensions/blob/main/index.pb") shouldBe
            "https://raw.githubusercontent.com/someone/extensions/main/index.pb"
    }

    @Test
    fun `an old index link falls back to the new index`() {
        ExtensionStoreLinks.candidates("$raw/index.min.json") shouldContainExactly
            listOf("$raw/index.min.json", "$raw/index.pb")
        ExtensionStoreLinks.candidates("$raw/repo.json") shouldContainExactly listOf("$raw/repo.json", "$raw/index.pb")
    }

    @Test
    fun `an exact link is used as it is`() {
        ExtensionStoreLinks.candidates("$raw/index.pb") shouldContainExactly listOf("$raw/index.pb")
        ExtensionStoreLinks.candidates("https://example.org/a/store.json?x=1") shouldContainExactly
            listOf("https://example.org/a/store.json?x=1")
    }

    @Test
    fun `a folder and an add link both work`() {
        first(raw) shouldBe "$raw/index.pb"
        first("$raw/") shouldBe "$raw/index.pb"
        first("tachiyomi://add-repo?url=$raw/index.min.json") shouldBe "$raw/index.min.json"
    }

    @Test
    fun `text that isn't a link gives nothing to try`() {
        listOf("", "  ", "keiyoushi", "https://github.com/", "https://github.com/someone", "x://add-repo").forEach {
            ExtensionStoreLinks.candidates(it) shouldBe emptyList()
        }
    }
}

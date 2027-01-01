package runiyomi.rubiks

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import java.io.File

/** What the app says about donations and the other things by Rubiks. */
class RubiksPageTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val assets = File("src/main/assets/more")

    @Test
    fun `Every language has its own copy inside the app, with a picture for each`() {
        val files = assets.listFiles { file -> file.extension == "json" }!!
        files.map { it.nameWithoutExtension }.toSet() shouldBe setOf("ar", "de", "en", "es", "fr", "id", "ja", "ko", "pt", "ru", "zh")
        for (file in files) {
            val page = json.decodeFromString<RubiksPage>(file.readText())
            page.checked() shouldBe page
            page.tools.shouldNotBeEmpty()
            page.games.shouldNotBeEmpty()
            page.parts.size shouldBe 2
            page.apps.filterNot { File(assets, "${it.id}.webp").exists() }.shouldBeEmpty()
        }
    }

    @Test
    fun `Only safe links are shown`() {
        val page = RubiksPage(
            contact = "javascript:alert(1)",
            ways = listOf(RubiksLink("a", "A", "http://example.com"), RubiksLink("b", "B", "https://example.com"), RubiksLink("c", "C", "")),
            apps = listOf(RubiksLink("d", "D", "intent://x", kind = "tool"), RubiksLink("e", "E", "https://example.com", kind = "game")),
        ).checked()
        page.contact shouldBe ""
        page.ways.map { it.id } shouldBe listOf("b")
        page.tools.shouldBeEmpty()
        page.games.map { it.id } shouldBe listOf("e")
    }

    @Test
    fun `Donations are only offered where there is a way to give`() {
        RubiksPage().takesDonations shouldBe false
        RubiksPage(ways = listOf(RubiksLink("b", "B", "https://example.com"))).takesDonations shouldBe true
    }
}

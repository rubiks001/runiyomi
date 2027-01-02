package runiyomi.rubiks

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeEmpty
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
            page.parts.size shouldBe 3
            page.empty.shouldNotBeEmpty()
            page.failed.shouldNotBeEmpty()
            page.apps.filterNot { File(assets, "${it.id}.webp").exists() }.shouldBeEmpty()
        }
    }

    @Test
    fun `Only safe links are shown`() {
        val page = RubiksPage(
            contact = "javascript:alert(1)",
            apps = listOf(RubiksLink("d", "D", "intent://x", kind = "tool"), RubiksLink("e", "E", "https://example.com", kind = "game")),
        ).checked()
        page.contact shouldBe ""
        page.tools.shouldBeEmpty()
        page.games.map { it.id } shouldBe listOf("e")
    }

    @Test
    fun `The ways to donate come as the website chose them, and only with safe links`() {
        val sent = """{"note":"Hi","ways":[{"brand":"paypal","name":"PayPal","link":"https://paypal.me/a","text":"Buy me a coffee"},{"brand":"x","name":"X","link":"http://x.example/a","text":"X"}],"later":1}"""
        val donations = json.decodeFromString<Donations>(sent).checked()
        donations.note shouldBe "Hi"
        donations.ways shouldBe listOf(Donations.Way("PayPal", "https://paypal.me/a", "Buy me a coffee"))
        json.decodeFromString<Donations>("""{"note":"","ways":[]}""") shouldBe Donations()
    }
}

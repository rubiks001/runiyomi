package runiyomi.rubiks

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test

/** The links to the website's answers, see site/faq/order.json. */
class QuestionsTest {

    @Test
    fun `A question is named after the mark, as in its page`() {
        questionsAddress(id = "broken", language = "de") shouldBe "https://runiyomi.rubiks.website/faq/?lang=de#broken"
        questionsAddress(language = "en") shouldBe "https://runiyomi.rubiks.website/faq/?lang=en"
    }

    @Test
    fun `Every question the app leads to is on the page`() {
        val order = Json.parseToJsonElement(File("../../site/faq/order.json").readText()).jsonObject.getValue("groups").jsonArray
        val there = order.flatMap { group -> group.jsonArray[1].jsonArray.map { it.jsonPrimitive.content } }.toSet()
        val asked = File("src/main/java").walk().filter { it.extension == "kt" }
            .flatMap { file -> Regex("""questionsAddress\([^)]*id = "(\w+)"""").findAll(file.readText()).map { it.groupValues[1] } }.toSet()
        asked.shouldNotBeEmpty()
        (asked - there).shouldBeEmpty()
    }
}

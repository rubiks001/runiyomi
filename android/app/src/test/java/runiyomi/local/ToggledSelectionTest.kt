package runiyomi.local

import eu.kanade.tachiyomi.ui.browse.source.browse.toggled
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ToggledSelectionTest {

    private val all = listOf("a", "b", "c", "d", "e")

    private fun Set<String>.tap(url: String) = toggled(this, url, isRange = false) { all }
    private fun Set<String>.hold(url: String) = toggled(this, url, isRange = true) { all }

    @Test
    fun `a tap adds one and takes it away again`() {
        setOf("a").tap("c") shouldBe setOf("a", "c")
        setOf("a", "c").tap("a") shouldBe setOf("c")
    }

    @Test
    fun `holding the first one selects only that one`() {
        emptySet<String>().hold("d") shouldBe setOf("d")
    }

    @Test
    fun `holding another one selects all in between, in both directions`() {
        setOf("b").hold("d") shouldBe setOf("b", "c", "d")
        setOf("d").hold("b") shouldBe setOf("b", "c", "d")
        // From the one that was selected last
        setOf("a").tap("d").hold("e") shouldBe setOf("a", "d", "e")
        setOf("e").hold("c").hold("a") shouldBe setOf("a", "b", "c", "d", "e")
    }

    @Test
    fun `one that isn't listed any more doesn't make a range`() {
        setOf("gone").hold("b") shouldBe setOf("gone", "b")
        setOf("a").hold("new") shouldBe setOf("a", "new")
    }
}

package runiyomi.extension

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import org.junit.jupiter.api.Test
import java.io.File

/** Android has to ask before every extension that the normal installer adds or updates. */
class InstallsAskTest {

    private fun filesWith(text: String) =
        File("src/main").walk().filter { it.extension in listOf("kt", "xml") }
            .filter { text in it.readText() }.map { it.name }.toList()

    @Test
    fun `the app can't ask for updates without a question`() {
        filesWith("UPDATE_PACKAGES_WITHOUT_USER_ACTION").shouldBeEmpty()
        filesWith("USER_ACTION_NOT_REQUIRED").shouldBeEmpty()
    }

    @Test
    fun `the installer tells Android to ask`() {
        filesWith("setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)").shouldNotBeEmpty()
    }
}

package website.rubiks.runiyomi

import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.app.Application
import android.graphics.Bitmap
import android.os.Environment
import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowEnvironment
import kotlin.test.*

/** Robolectric has no storage volumes, so it can't answer this one question itself. */
@Implements(Environment::class)
class FileAccess : ShadowEnvironment() {
    companion object {
        var allowed = false

        @JvmStatic @Implementation
        fun isExternalStorageManager(): Boolean = allowed
    }
}

@RunWith(RobolectricTestRunner::class)
class PhoneTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    private fun tap(text: String) {
        shows(text)
        screen.onAllNodesWithText(text).onFirst().performClick()
    }

    private fun shows(text: String) = try {
        screen.waitUntil(10_000) { screen.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: ComposeTimeoutException) {
        val visible = screen.onAllNodes(SemanticsMatcher("has text") { SemanticsProperties.Text in it.config })
            .fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString() }
        throw AssertionError("\"$text\" never appeared. On screen: $visible", e)
    }

    @Test @Config(sdk = [28], qualifiers = "w360dp-h760dp")
    fun worksOnOlderAndroid() {
        shadowOf(app).grantPermissions(READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE)
        choosesAFolderReadsAndDeletesAPage()
    }

    @Test @Config(sdk = [35], shadows = [FileAccess::class], qualifiers = "w360dp-h760dp")
    fun worksOnNewerAndroid() {
        FileAccess.allowed = true
        choosesAFolderReadsAndDeletesAPage()
    }

    private fun choosesAFolderReadsAndDeletesAPage() {
        val chapter = Environment.getExternalStorageDirectory().resolve("Download/Manga/Blue Sky/Chapter 1").apply { mkdirs() }
        for (n in 1..3) chapter.resolve("$n.png").outputStream().use {
            Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            tap("Choose folder"); tap("Phone storage"); tap("Download"); tap("Manga"); tap("Use this folder")
            tap("Blue Sky"); tap("Chapter 1"); shows("1 / 3")
            tap("More"); tap("Delete page")
            screen.onNodeWithText("removes the real file", substring = true).assertExists()
            assertTrue(chapter.resolve("1.png").exists())
            tap("Move to trash"); shows("1 / 2")
            assertFalse(chapter.resolve("1.png").exists())
            screen.onNode(hasStateDescription("Zoom 100%")).performTouchInput { click(centerLeft + androidx.compose.ui.geometry.Offset(20f, 0f)) }
            shows("2 / 2")

            activity.recreate()
            shows("2 / 2")
            activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            shows("Blue Sky")
            activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            shows("Library")
            tap("More"); tap("Trash"); tap("Restore"); shows("The trash is empty.")
            assertTrue(chapter.resolve("1.png").exists())
        }
    }

    @Test @Config(sdk = [35], shadows = [FileAccess::class], qualifiers = "w360dp-h760dp")
    fun asksForFileAccessBeforeAnythingElse() {
        FileAccess.allowed = false
        ActivityScenario.launch(MainActivity::class.java).use {
            tap("Allow file access")
            screen.waitForIdle()
            assertEquals(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, shadowOf(app).nextStartedActivity.action)
        }
    }

    @Test @Config(sdk = [35], shadows = [FileAccess::class], qualifiers = "w360dp-h760dp")
    fun videosStartSilentAndABrokenOneDoesNotCrash() {
        FileAccess.allowed = true
        val show = Environment.getExternalStorageDirectory().resolve("Download/Shows/My Show").apply { mkdirs() }
        show.resolve("Ep 1.mp4").writeText("not a video"); show.resolve("Ep 2.mp4").writeText("not a video")
        ActivityScenario.launch(MainActivity::class.java).use {
            tap("Choose folder"); tap("Phone storage"); tap("Download"); tap("Shows"); tap("Use this folder")
            tap("My Show"); shows("Ep 2"); tap("Ep 1")
            shows("Turn sound on"); tap("Turn sound on"); shows("Turn sound off")
            shows("Ep 1.mp4 can't be played")
        }
    }
}

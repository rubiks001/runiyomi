package website.rubiks.runiyomi.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toOkioPath
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class AppTest {
    private val base = Files.createTempDirectory("runiyomi-app").toRealPath().toFile()
    private val chapter = base.resolve("Manga/Blue Sky/Chapter 1")

    @BeforeTest fun createLibrary() {
        for ((manga, color) in listOf("Blue Sky" to Color(70, 120, 200), "Red Moon" to Color(190, 70, 70))) {
            val folder = base.resolve("Manga/$manga/Chapter 1").apply { mkdirs() }
            for (n in 1..3) {
                val image = BufferedImage(400, 580, BufferedImage.TYPE_INT_RGB)
                image.createGraphics().apply {
                    this.color = color; fillRect(0, 0, 400, 580); this.color = Color.WHITE
                    font = font.deriveFont(120f); drawString("$n", 160, 320); dispose()
                }
                ImageIO.write(image, "png", folder.resolve("$n.png"))
            }
        }
    }

    @AfterTest fun cleanUp() { base.deleteRecursively() }

    private fun ComposeUiTest.start(): AppState {
        val platform = DesktopPlatform(base.resolve("settings.properties"), base.resolve("Saved").toOkioPath())
        platform.saveSetting("folder", base.resolve("Manga").path)
        val state = AppState(platform, CoroutineScope(Dispatchers.Main))
        setContent { App(state) }
        shows("Blue Sky")
        return state
    }

    private fun ComposeUiTest.shows(text: String) = waitUntil("\"$text\" is shown", 10_000) {
        onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun ComposeUiTest.tap(text: String) { shows(text); onAllNodesWithText(text).onFirst().performClick() }

    private fun ComposeUiTest.screenshot(name: String) {
        val folder = System.getProperty("runiyomi.screenshots")?.let(::File) ?: return
        folder.mkdirs()
        ImageIO.write(onAllNodes(isRoot()).onLast().captureToImage().toAwtImage(), "png", folder.resolve("$name.png"))
    }

    @Test fun deletesAPageOnlyAfterTheWarningAndRestoresIt() = runDesktopComposeUiTest(1100, 760) {
        val state = start()
        tap("Blue Sky"); tap("Chapter 1"); shows("1 / 3")
        tap("Delete page")
        onNodeWithText("removes the real file", substring = true).assertExists()
        screenshot("warning")
        tap("Cancel")
        waitForIdle()
        assertTrue(chapter.resolve("1.png").exists())

        tap("Delete page"); tap("Move to trash"); shows("1 / 2")
        assertFalse(chapter.resolve("1.png").exists())
        tap("Back"); tap("Back"); tap("Trash"); tap("Restore")
        waitUntil("page is restored", 10_000) { chapter.resolve("1.png").exists() && state.trash.isEmpty() }
    }

    @Test fun savesViewsAndDeletesASavedPage() = runDesktopComposeUiTest(1100, 760) {
        start()
        tap("Blue Sky"); tap("Chapter 1"); tap("Save page"); shows("Page saved")
        val saved = base.resolve("Saved/Blue Sky/Chapter 1 - 1.png")
        assertTrue(saved.exists())
        tap("Back"); tap("Back"); tap("Saved pages"); tap("Delete"); tap("Delete permanently")
        waitUntil("saved page is deleted", 10_000) { !saved.exists() }
        assertTrue(chapter.resolve("1.png").exists())
    }

    @Test fun everyReadingModeOpensAndIsRemembered() = runDesktopComposeUiTest(1100, 760) {
        val state = start()
        waitForIdle(); Thread.sleep(500); waitForIdle(); screenshot("library")
        tap("Blue Sky"); tap("Chapter 1"); shows("1 / 3")
        for (mode in ReadingMode.entries) {
            tap("Reading mode"); onNodeWithText(mode.label, substring = true).performClick()
            waitForIdle()
            assertEquals(mode, state.mode(state.manga.first { it.title == "Blue Sky" }.path))
            onNodeWithText(" / 3", substring = true).assertExists()
            if (mode == ReadingMode.JOINED) { Thread.sleep(500); waitForIdle(); screenshot("joined") }
        }
        assertEquals(ReadingMode.RIGHT_TO_LEFT, state.mode(state.manga.first { it.title == "Red Moon" }.path))
    }

    @Test fun deletesAWholeMangaPermanently() = runDesktopComposeUiTest(1100, 760) {
        start()
        onAllNodesWithText("Edit").onFirst().performClick()
        tap("Delete")
        onAllNodes(isToggleable()).onFirst().performClick()
        onNodeWithText("It can't be undone", substring = true).assertExists()
        onAllNodesWithText("Delete permanently").onLast().performClick()
        waitUntil("manga is deleted", 10_000) { !base.resolve("Manga/Blue Sky").exists() }
        assertTrue(base.resolve("Manga/Red Moon/Chapter 1/1.png").exists())
    }

    @Test fun remembersThePageAndKeepsItAfterARename() = runDesktopComposeUiTest(1100, 760) {
        val state = start()
        tap("Blue Sky"); tap("Chapter 1"); shows("1 / 3")
        onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        shows("2 / 3"); tap("Back"); shows("Page 2 of 3")
        state.rename(chapter.toOkioPath(), "Chapter One"); shows("Chapter One"); shows("Page 2 of 3")
        tap("Continue reading"); shows("2 / 3")
        onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        shows("3 / 3"); tap("Back"); shows("Read")
        tap("Chapter One"); shows("1 / 3")
    }

    @Test fun pinchAndDoubleTapZoomInBothReaders() = runDesktopComposeUiTest(1100, 760) {
        start()
        tap("Blue Sky"); tap("Chapter 1"); shows("1 / 3")
        for (label in listOf("Right to left", "Continuous, pages joined")) {
            tap("Reading mode"); onNodeWithText(label).performClick(); waitForIdle()
            val reader = onNode(SemanticsMatcher("reader") { it.config.getOrNull(SemanticsProperties.StateDescription)?.startsWith("Zoom") == true })
            fun zoom() = reader.fetchSemanticsNode().config[SemanticsProperties.StateDescription].filter(Char::isDigit).toInt()
            assertEquals(100, zoom())
            reader.performTouchInput { pinch(center - Offset(40f, 0f), center - Offset(120f, 0f), center + Offset(40f, 0f), center + Offset(120f, 0f)) }
            waitForIdle()
            assertTrue(zoom() in 250..310, "$label zoomed to ${zoom()}%")
            reader.performTouchInput { swipe(center, center + Offset(-60f, 0f)) }
            waitForIdle()
            onNodeWithText("1 / 3").assertExists()
            reader.performTouchInput { doubleClick() }; waitForIdle()
            assertEquals(100, zoom())
            reader.performTouchInput { doubleClick() }; waitForIdle()
            assertEquals(250, zoom())
            reader.performTouchInput { doubleClick() }; waitForIdle()
        }
    }
}

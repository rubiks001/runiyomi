package website.rubiks.runiyomi

import okio.Path.Companion.toPath
import website.rubiks.runiyomi.library.ReadingProgress
import website.rubiks.runiyomi.library.openDesktopDatabase
import java.nio.file.Files
import kotlin.test.*

class ReadingProgressTest {
    private val folder = Files.createTempDirectory("runiyomi-progress").toFile()
    private val file = folder.resolve("library.db")

    @AfterTest fun cleanUp() { folder.deleteRecursively() }

    @Test fun survivesRestartAndRename() {
        ReadingProgress(openDesktopDatabase(file)).apply {
            save("/m/One/Ch 1".toPath(), 4, 20, 1)
            save("/m/One/Ch 1".toPath(), 6, 20, 2)
            save("/m/One/Ch 2".toPath(), 9, 10, 3)
            save("/m/One 2/Ch 1".toPath(), 1, 5, 4)
        }
        ReadingProgress(openDesktopDatabase(file)).apply {
            assertEquals(6, of("/m/One/Ch 1".toPath())?.page)
            assertEquals(setOf("/m/One/Ch 1", "/m/One/Ch 2"), inManga("/m/One".toPath()).keys)
            assertTrue(of("/m/One/Ch 2".toPath())!!.finished)
            move("/m/One".toPath(), "/m/Uno".toPath())
            assertEquals(setOf("/m/Uno/Ch 1", "/m/Uno/Ch 2"), inManga("/m/Uno".toPath()).keys)
            assertEquals(emptyMap(), inManga("/m/One".toPath()))
            assertEquals(1, of("/m/One 2/Ch 1".toPath())?.page)
        }
    }
}

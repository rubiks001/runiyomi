package website.rubiks.runiyomi

import okio.FileSystem
import okio.Path.Companion.toOkioPath
import website.rubiks.runiyomi.local.LocalLibrary
import java.nio.file.Files
import kotlin.test.*
import kotlin.time.measureTime

class ScanSpeedTest {
    private val folder = Files.createTempDirectory("runiyomi-scan").toRealPath()

    @AfterTest fun cleanUp() { folder.toFile().deleteRecursively() }

    @Test fun scansOneThousandManga() {
        for (m in 1..1000) for (c in 1..5) {
            val chapter = Files.createDirectories(folder.resolve("Manga $m/Chapter $c"))
            for (p in 1..5) Files.createFile(chapter.resolve("$p.jpg"))
        }
        val library = LocalLibrary(FileSystem.SYSTEM, folder.toOkioPath()) { 0 }
        assertEquals(1000, library.scan().manga.size)
        val times = List(3) { measureTime { library.scan() } }
        println("SPEED scan of 1,000 manga, 5,000 chapters, 25,000 pages: $times")
    }
}

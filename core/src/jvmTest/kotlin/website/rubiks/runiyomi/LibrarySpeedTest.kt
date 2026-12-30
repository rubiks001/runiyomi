package website.rubiks.runiyomi

import website.rubiks.runiyomi.library.openDesktopDatabase
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.*
import kotlin.time.measureTime

class LibrarySpeedTest {
    private val folder = Files.createTempDirectory("runiyomi-db").toFile()

    @AfterTest fun cleanUp() { folder.deleteRecursively() }

    @Test fun staysFastWithTenThousandManga() {
        val file = folder.resolve("library.db")
        val db = openDesktopDatabase(file)
        val q = db.libraryQueries
        val fill = measureTime {
            db.transaction {
                for (m in 1..10_000) {
                    val title = "manga ${m.toString().padStart(5, '0')}"
                    q.insertManga(0, "m$m", title, title, null)
                    val id = q.lastInsertedId().executeAsOne()
                    for (c in 1..50) q.insertChapter(id, "c$c", "Chapter $c", c.toLong())
                }
            }
        }
        var title = ""; var id = 0L; var seen = 0
        val pageTimes = mutableListOf<Double>()
        while (true) {
            val start = System.nanoTime()
            val page = q.libraryPage(title, id, 60).executeAsList()
            pageTimes += (System.nanoTime() - start) / 1e6
            if (page.isEmpty()) break
            seen += page.size; title = page.last().sort_title; id = page.last().id
        }
        assertEquals(10_000, seen)

        val chapter = q.chaptersOf(1).executeAsList().first()
        val mark = measureTime { q.setRead(true, chapter.id) }
        assertEquals(49, q.mangaById(1).executeAsOne().unread_count)
        q.setRead(true, chapter.id)
        assertEquals(49, q.mangaById(1).executeAsOne().unread_count)
        q.deleteChapter(chapter.id)
        q.mangaById(1).executeAsOne().let { assertEquals(49L to 49L, it.chapter_count to it.unread_count) }
        q.deleteManga(2)
        assertEquals(0, q.chaptersOf(2).executeAsList().size)

        val counted = measureTime {
            DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { c ->
                c.createStatement().executeQuery(
                    "SELECT m.id, m.title, count(c.id), sum(c.read = 0) FROM manga m JOIN chapter c ON c.manga_id = m.id GROUP BY m.id ORDER BY m.sort_title",
                ).use { while (it.next()) it.getString(2) }
            }
        }
        val median = pageTimes.sorted()[pageTimes.size / 2]
        println("SPEED fill=$fill pageMedian=${median}ms pageMax=${pageTimes.max()}ms markRead=$mark countEverything=$counted")
        assertTrue(median < 16, "A library page should load within one frame, took ${median}ms")
    }
}

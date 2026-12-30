package website.rubiks.runiyomi

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import website.rubiks.runiyomi.db.RuniyomiDatabase
import website.rubiks.runiyomi.library.LocalIndex
import website.rubiks.runiyomi.library.openDesktopDatabase
import website.rubiks.runiyomi.local.LocalLibrary
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.*
import kotlin.time.measureTime

class LocalIndexTest {
    private val base = Files.createTempDirectory("runiyomi-index").toRealPath().toOkioPath()
    private val root = base / "Manga"
    private val listed = mutableListOf<Path>()
    private val fs = object : ForwardingFileSystem(FileSystem.SYSTEM) {
        override fun list(dir: Path) = super.list(dir).also { listed += dir }
    }
    /** Ten seconds ahead, so files made by the test already count as settled. */
    private val clock = { System.currentTimeMillis() + 10_000 }
    private val library = LocalLibrary(fs, root, clock)
    private val database by lazy { openDesktopDatabase((base / "library.db").toFile()) }
    private val index by lazy { LocalIndex(database, library, clock) }

    @AfterTest fun cleanUp() = FileSystem.SYSTEM.deleteRecursively(base)

    private fun file(path: String) = (root / path).also { fs.createDirectories(it.parent!!); fs.write(it) { writeByte(1) } }
    private fun titles() = index.manga().map { it.title }

    @Test fun matchesAFullScanAndSortsNaturally() {
        file("Vol 10/Ch 1/1.jpg"); file("Vol 2/Ch 2/1.jpg"); file("Vol 2/Ch 10.cbz"); file("Zip.zip"); file("Show/Ep 1.mp4"); file("loose.png")
        assertEquals(emptyList(), index.sync())
        assertEquals(listOf("Manga", "Show", "Vol 2", "Vol 10", "Zip"), titles())
        for (manga in library.scan().manga) assertEquals(manga, index.get(manga.path))
        assertEquals(2, index.manga().first { it.title == "Vol 2" }.chapterCount)
    }

    @Test fun readsOnlyWhatChanged() {
        file("A/Ch 1/1.jpg"); file("B/Ch 1/1.jpg"); file("C/Ch 1/1.jpg")
        index.sync(); listed.clear()
        index.sync()
        assertEquals(listOf(root), listed.toList(), "An unchanged library should only list the top folder")

        file("B/Ch 2/1.jpg"); fs.deleteRecursively(root / "C"); file("D/1.jpg"); listed.clear()
        index.sync()
        assertEquals(listOf("A", "B", "D"), titles())
        assertEquals(2, index.get(root / "B")!!.chapters.size)
        assertTrue(listed.none { it.toString().startsWith("${root / "A"}") }, "A didn't change but was read again")
    }

    @Test fun keepsTheLibraryWhenTheFolderIsMissing() {
        file("A/1.jpg"); index.sync()
        fs.atomicMove(root, base / "Away")
        assertEquals(1, index.sync().size)
        assertEquals(listOf("A"), titles())
    }

    @Test fun aFolderChangedJustNowIsCheckedAgain() {
        file("A/Ch 1/1.jpg")
        val live = LocalIndex(database, library, System::currentTimeMillis)
        live.sync(); listed.clear(); live.sync()
        assertTrue(root / "A" in listed)
    }

    @Test fun stoppingEarlyKeepsWhatIsDoneAndCarriesOn() {
        repeat(120) { file("M $it/1.jpg") }
        var groups = 0
        index.sync(active = { groups < 1 }) { groups++ }
        assertEquals(50, titles().size)
        index.sync()
        assertEquals(120, titles().size)
    }

    @Test fun upgradesTheFirstDatabaseWithoutLosingReadingPositions() {
        val old = base / "old.db"
        DriverManager.getConnection("jdbc:sqlite:$old").use { c ->
            c.createStatement().use {
                it.executeUpdate("CREATE TABLE manga (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, source INTEGER NOT NULL, url TEXT NOT NULL, title TEXT NOT NULL, sort_title TEXT NOT NULL, cover TEXT, favorite INTEGER NOT NULL DEFAULT 1, reading_mode TEXT, chapter_count INTEGER NOT NULL DEFAULT 0, unread_count INTEGER NOT NULL DEFAULT 0, UNIQUE (source, url))")
                it.executeUpdate("CREATE TABLE chapter (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, manga_id INTEGER NOT NULL REFERENCES manga(id) ON DELETE CASCADE, url TEXT NOT NULL, name TEXT NOT NULL, position INTEGER NOT NULL, read INTEGER NOT NULL DEFAULT 0, last_page INTEGER NOT NULL DEFAULT 0, UNIQUE (manga_id, url))")
                it.executeUpdate("CREATE TABLE progress (path TEXT NOT NULL PRIMARY KEY, page INTEGER NOT NULL, pages INTEGER NOT NULL, updated_at INTEGER NOT NULL)")
                it.executeUpdate("INSERT INTO progress VALUES ('/m/A', 4, 9, 1)")
                it.executeUpdate("PRAGMA user_version = 1")
            }
        }
        val upgraded = openDesktopDatabase(old.toFile())
        assertEquals(4, upgraded.progressQueries.one("/m/A").executeAsOne().page)
        file("A/1.jpg")
        LocalIndex(upgraded, library, clock).apply { sync(); assertEquals(1, manga().size) }
    }

    @Test fun largeLibraryOpensAtOnce() {
        for (m in 1..1000) for (c in 1..5) {
            val chapter = Files.createDirectories((root / "Manga $m/Chapter $c").toNioPath())
            for (p in 1..5) Files.createFile(chapter.resolve("$p.jpg"))
        }
        val first = measureTime { index.sync() }
        val load = List(5) { measureTime { assertEquals(1000, index.manga().size) } }.min()
        val again = List(3) { measureTime { index.sync() } }.min()
        val one = List(3) { measureTime { index.refresh(library.affectedBy(root / "Manga 7/Chapter 1/1.jpg")) } }.min()
        println("SPEED index of 1,000 manga: first=$first load=$load unchangedRescan=$again afterOneDelete=$one")
        assertTrue(load.inWholeMilliseconds < 100, "Loading the library took $load")
    }
}

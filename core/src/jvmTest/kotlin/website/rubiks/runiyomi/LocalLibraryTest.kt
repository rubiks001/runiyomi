package website.rubiks.runiyomi

import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toOkioPath
import website.rubiks.runiyomi.local.LocalLibrary
import website.rubiks.runiyomi.local.SavedPages
import java.nio.file.Files
import kotlin.test.*

class LocalLibraryTest {
    private val fs = FileSystem.SYSTEM
    private val base = Files.createTempDirectory("runiyomi").toRealPath().toOkioPath()
    private val root = base / "Manga"
    private val library = LocalLibrary(fs, root) { 1000 }

    @AfterTest fun cleanUp() = fs.deleteRecursively(base)

    private fun file(path: String, bytes: ByteArray = byteArrayOf(1)): Path = (root / path).also {
        fs.createDirectories(it.parent!!)
        fs.write(it) { write(bytes) }
    }

    @Test fun readsMixedLayouts() {
        file("Folders/cover.jpg"); file("Folders/Ch 10/1.png"); file("Folders/Ch 2/1.JPG")
        file("Loose/10.webp"); file("Loose/2.png"); file("Loose/notes.txt")
        file("Volumes/Vol 1/Ch 1/1.jpg")
        file("Mixed/Ch 1/1.jpg"); file("Mixed/Ch 2.cbz")
        file("Single.cbz"); file("Empty/readme.txt")
        file("NoExtension/1", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0))
        val manga = library.scan().also { assertEquals(emptyList(), it.problems) }.manga.associateBy { it.title }

        assertEquals(setOf("Folders", "Loose", "Volumes", "Mixed", "Single", "NoExtension"), manga.keys)
        assertEquals(listOf("Ch 2", "Ch 10"), manga.getValue("Folders").chapters.map { it.name })
        assertEquals("cover.jpg", manga.getValue("Folders").cover?.name)
        assertEquals(listOf("2.png", "10.webp"), library.pages(manga.getValue("Loose").chapters.single()).map { it.name })
        assertEquals(listOf("Vol 1 / Ch 1"), manga.getValue("Volumes").chapters.map { it.name })
        assertEquals(listOf("Ch 1", "Ch 2"), manga.getValue("Mixed").chapters.map { it.name })
    }

    @Test fun deletesAndRestoresPagesChaptersAndManga() {
        val page = file("A/Ch 1/1.jpg", byteArrayOf(7, 8)); file("A/Ch 1/2.jpg")
        for (target in listOf(page, root / "A/Ch 1", root / "A")) {
            val entry = library.moveToTrash(target)
            assertFalse(fs.exists(target))
            assertEquals(listOf(target), library.trashEntries().map { it.originalPath })
            library.restore(entry)
            assertContentEquals(byteArrayOf(7, 8), fs.read(page) { readByteArray() })
            assertEquals(emptyList(), library.trashEntries())
        }
        library.deletePermanently(page)
        assertFalse(fs.exists(page))
        assertTrue(fs.exists(root / "A/Ch 1/2.jpg"))
    }

    @Test fun restoreNeverOverwrites() {
        val page = file("A/1.jpg", byteArrayOf(1))
        val entry = library.moveToTrash(page)
        file("A/1.jpg", byteArrayOf(2))
        assertFailsWith<IOException> { library.restore(entry) }
        assertContentEquals(byteArrayOf(2), fs.read(page) { readByteArray() })
        assertEquals(1, library.trashEntries().size)
    }

    @Test fun refusesToTouchAnythingOutsideTheLibrary() {
        file("A/1.jpg")
        val outside = base / "private.jpg"
        fs.write(outside) { writeUtf8("keep") }
        fs.createSymlink(root / "link", base)
        for (bad in listOf(root, base, outside, root / ".." / "private.jpg", root / "link" / "private.jpg")) {
            assertFailsWith<IllegalArgumentException>("$bad") { library.moveToTrash(bad) }
            assertFailsWith<IllegalArgumentException>("$bad") { library.deletePermanently(bad) }
        }
        assertEquals("keep", fs.read(outside) { readUtf8() })
        assertEquals(listOf("A"), library.scan().manga.map { it.title })
    }

    @Test fun renamesSafely() {
        file("Old/1.jpg"); file("Taken/1.jpg")
        assertFailsWith<IOException> { library.rename(root / "Old", "Taken") }
        assertFailsWith<IllegalArgumentException> { library.rename(root / "Old", "../Escape") }
        assertTrue(fs.exists(library.rename(root / "Old", "New") / "1.jpg"))
    }

    @Test fun opensZipChaptersInReadingOrder() {
        val archive = file("A/Ch 1.cbz")
        java.util.zip.ZipOutputStream(archive.toFile().outputStream()).use { zip ->
            for (name in listOf("p10.jpg", "p2.jpg", "info.xml", "__MACOSX/p1.jpg")) {
                zip.putNextEntry(java.util.zip.ZipEntry(name)); zip.write(name.toByteArray()); zip.closeEntry()
            }
        }
        file("A/Ch 2.cbr")
        val (first, second) = library.scan().manga.single().chapters
        val open = library.open(first)
        assertEquals(listOf("p2.jpg", "p10.jpg"), open.pages.map { it.name })
        assertEquals("p2.jpg", open.files.read(open.pages.first()) { readUtf8() })
        assertFailsWith<IOException> { library.open(second) }
    }

    @Test fun savesListsAndDeletesPages() {
        val page = file("A/Ch 1/1.jpg", byteArrayOf(5))
        val saved = SavedPages(fs, base / "Saved")
        assertEquals(emptyList(), saved.all())
        val one = saved.save(fs, page, "A: part/2", "Ch 1")
        val two = saved.save(fs, page, "A: part/2", "Ch 1")
        assertNotEquals(one, two)
        assertEquals(setOf(one, two), saved.all().map { it.path }.toSet())
        saved.delete(one)
        assertEquals(listOf(two), saved.all().map { it.path })
        assertTrue(fs.exists(page))
    }

    private fun zip(path: String, vararg names: String) = java.util.zip.ZipOutputStream(file(path).toFile().outputStream()).use { zip ->
        for (name in names) { zip.putNextEntry(java.util.zip.ZipEntry(name)); zip.write(name.toByteArray()); zip.closeEntry() }
    }

    @Test fun splitsAZippedSeriesIntoChapters() {
        zip("Series.zip", "Series/Ch 10/1.jpg", "Series/Ch 2/2.jpg", "Series/Ch 2/1.gif", "Series/info.txt")
        zip("Single.zip", "1.jpg", "2.jpg")
        val (series, single) = library.scan().manga.map(library::expand)
        assertEquals(listOf("Series / Ch 2", "Series / Ch 10"), series.chapters.map { it.name })
        assertEquals(2, series.chapters.map { it.id }.toSet().size)
        val open = library.open(series.chapters.first())
        assertEquals(listOf("1.gif", "2.jpg"), open.pages.map { it.name })
        assertEquals("Series/Ch 2/1.gif", open.files.read(open.pages.first()) { readUtf8() })
        assertEquals(2, library.open(single.chapters.single()).pages.size)
    }

    @Test fun treatsVideosAsEpisodesOrPages() {
        file("Show/cover.jpg"); file("Show/Ep 10.mkv"); file("Show/Ep 2.mp4")
        file("Mixed/1.jpg"); file("Mixed/2.mp4"); file("Mixed/3.gif")
        zip("Zipped.zip", "Ep 1.mp4", "Ep 2.mp4")
        val manga = library.scan().manga.map(library::expand).associateBy { it.title }
        assertEquals(listOf("Ep 2", "Ep 10"), manga.getValue("Show").chapters.map { it.name })
        assertEquals("cover.jpg", manga.getValue("Show").cover?.name)
        assertEquals(listOf("1.jpg", "2.mp4", "3.gif"), library.open(manga.getValue("Mixed").chapters.single()).pages.map { it.name })
        val episode = manga.getValue("Zipped").chapters.last()
        assertEquals("Ep 2.mp4", library.open(episode).let { it.files.read(it.pages.single()) { readUtf8() } })
    }
}

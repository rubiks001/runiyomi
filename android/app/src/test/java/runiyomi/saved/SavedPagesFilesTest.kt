package runiyomi.saved

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.io.OutputStream

/** Runs against real files, as mistakes here would delete the user's images. */
class SavedPagesFilesTest {

    @TempDir
    lateinit var directory: File

    private lateinit var root: File
    private lateinit var files: PictureFolderFiles
    private val changed = mutableListOf<String>()

    private fun allFiles() = directory.walk().filter { it.isFile }.map { it.relativeTo(directory).path }.toSet()

    private fun find(name: String) = files.list().single { it.name == name }

    @BeforeEach
    fun setup() {
        root = directory.resolve("Runiyomi")
        listOf(
            "Runiyomi/Naruto #1 50%/Page 1.png",
            "Runiyomi/Naruto #1 50%/Page 2.png",
            "Runiyomi/Loose.jpg",
            "Runiyomi/notes.txt",
            "Camera/holiday.jpg",
        ).forEach { path ->
            directory.resolve(path).apply { parentFile!!.mkdirs() }.writeText(path)
        }
        files = PictureFolderFiles(root, mockk()) { changed += it.name }
    }

    @Test
    fun `lists only the images in the app's folder`() {
        files.list().map { it.folder to it.name }.toSet() shouldBe setOf(
            "Naruto #1 50%" to "Page 1.png",
            "Naruto #1 50%" to "Page 2.png",
            "" to "Loose.jpg",
        )
        files.read(find("Page 1.png")).use { it.reader().readText() } shouldBe "Runiyomi/Naruto #1 50%/Page 1.png"
    }

    @Test
    fun `a missing folder is just empty`() {
        PictureFolderFiles(directory.resolve("none"), mockk()) {}.list() shouldBe emptyList()
    }

    @Test
    fun `deletes only the given image, and the folder once it is empty`() {
        files.delete(find("Page 1.png"))
        allFiles() shouldBe setOf(
            "Runiyomi/Naruto #1 50%/Page 2.png",
            "Runiyomi/Loose.jpg",
            "Runiyomi/notes.txt",
            "Camera/holiday.jpg",
        )
        files.delete(find("Page 2.png"))
        root.resolve("Naruto #1 50%").exists() shouldBe false
        files.delete(find("Loose.jpg"))
        root.exists() shouldBe true
        changed shouldBe listOf("Page 1.png", "Page 2.png", "Loose.jpg")
    }

    @Test
    fun `deleting an image that is already gone is fine`() {
        val page = find("Loose.jpg")
        files.delete(page)
        files.delete(page)
    }

    @Test
    fun `renames but never over another image`() {
        shouldThrow<IOException> { files.rename(find("Page 1.png"), "Page 2.png") }
        root.resolve("Naruto #1 50%/Page 2.png").readText() shouldBe "Runiyomi/Naruto #1 50%/Page 2.png"

        files.rename(find("Page 1.png"), "Best page.png")
        find("Best page.png").folder shouldBe "Naruto #1 50%"
        files.list().none { it.name == "Page 1.png" } shouldBe true
    }

    @Test
    fun `refuses anything outside the app's folder`() {
        val outside = directory.resolve("Camera/holiday.jpg")
        val sneaky = root.resolve("../Camera/holiday.jpg")
        listOf(outside, sneaky).forEach { file ->
            val page = SavedPage(file.toURI().toString(), file.name, "", 1, 1)
            shouldThrow<IllegalArgumentException> { files.delete(page) }
            shouldThrow<IllegalArgumentException> { files.overwrite(page) }
            shouldThrow<IllegalArgumentException> { files.rename(page, "a.jpg") }
        }
        outside.exists() shouldBe true
    }

    @Test
    fun `replacing puts the original back when writing fails`() {
        val target = directory.resolve("target").apply { writeText("original") }
        val original = directory.resolve("backup").apply { writeText("original") }
        val edited = directory.resolve("edited").apply { writeText("new") }

        replaceSafely(edited, original) { target.outputStream() }
        target.readText() shouldBe "new"

        target.writeText("original")
        var attempts = 0
        shouldThrow<IOException> {
            replaceSafely(edited, original) {
                if (attempts++ == 0) FullDisk(target.outputStream()) else target.outputStream()
            }
        }
        target.readText() shouldBe "original"
    }

    private class FullDisk(private val output: OutputStream) : OutputStream() {
        override fun write(b: Int) {
            output.write(b)
            throw IOException("No space left")
        }

        override fun close() = output.close()
    }
}

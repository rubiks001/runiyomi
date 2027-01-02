package runiyomi.local

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.URLEncoder

class FileAddressTest {

    @TempDir
    lateinit var folder: File

    private fun cover(name: String) = File(folder, name).apply {
        mkdirs()
        resolve("cover.jpg").writeText("x")
    }.resolve("cover.jpg")

    @Test
    fun `a name with spaces and other letters is found`() {
        listOf("Give My Regards", "Pepper&Carrot", "ペッパー＆キャロット", "1+1 = 2", "100% #1?").forEach { name ->
            // What Android makes of a file's address
            val file = cover(name)
            val address = URLEncoder.encode(file.path, "UTF-8").replace("+", "%20").replace("%2F", "/")
            assertEquals(file, fileAt("file://$address"), name)
        }
    }

    @Test
    fun `an address that was kept as it is still works`() {
        listOf("Give My Regards", "50%20 off", "1+1").forEach { name ->
            val file = cover(name)
            assertEquals(file, fileAt(file.path), name)
            assertEquals(file, fileAt("file://${file.path}"), name)
        }
    }

    @Test
    fun `a plus stays one, and a broken address is no crash`() {
        val file = cover("1+1")
        assertEquals(file, fileAt("file://${file.path}"))
        assertEquals(File("/gone/100%/x.jpg"), fileAt("file:///gone/100%/x.jpg"))
    }
}

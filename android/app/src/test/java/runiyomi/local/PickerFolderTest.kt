package runiyomi.local

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.io.File

class PickerFolderTest {

    @Test
    fun `folders are named like Android's picker names them`() {
        val storage = File("/storage/emulated/0")
        PickerFolder.id(File(storage, "Documents/Runiyomi 2"), storage) shouldBe "primary:Documents/Runiyomi 2"
    }
}

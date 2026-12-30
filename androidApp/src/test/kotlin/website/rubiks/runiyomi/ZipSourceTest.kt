package website.rubiks.runiyomi

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import okio.openZip
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.*
import kotlin.random.Random
import kotlin.test.assertContentEquals

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ZipSourceTest {
    @Test fun readsTheRightBytesFromAnyPoint() {
        val video = Random(1).nextBytes(300_000)
        val file = File.createTempFile("runiyomi", ".zip")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("Show/packed.mp4")); zip.write(video); zip.closeEntry()
                val stored = ZipEntry("Show/stored.mp4").apply {
                    method = ZipEntry.STORED; size = video.size.toLong(); crc = CRC32().apply { update(video) }.value
                }
                zip.putNextEntry(stored); zip.write(video); zip.closeEntry()
            }
            val source = ZipSource(FileSystem.SYSTEM.openZip(file.toOkioPath()))
            for (name in listOf("packed", "stored")) for ((from, length) in listOf(0 to -1, 123_456 to -1, 200_000 to 5_000)) {
                val uri = Uri.Builder().scheme("zip").path("/Show/$name.mp4").build()
                source.open(DataSpec(uri, from.toLong(), if (length < 0) C.LENGTH_UNSET.toLong() else length.toLong()))
                val read = DataSourceUtil.readToEnd(source)
                source.close()
                assertContentEquals(video.copyOfRange(from, if (length < 0) video.size else from + length), read, "$name from $from")
            }
        } finally {
            file.delete()
        }
    }
}

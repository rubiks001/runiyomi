package runiyomi.local

import com.hippo.unifile.UniFile
import mihon.core.archive.ArchiveEntry
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Does with Java what the app does with a library that needs a phone. Every archive has to be a ZIP file inside. */
class ZipFiles : ArchiveAccess {

    /** Stops with an error after this many files. */
    var failsAfter = Int.MAX_VALUE

    /** Writes the wrong thing without saying so. */
    var isDamaging = false

    override fun forEachFile(archive: UniFile, onFile: (ArchiveEntry, InputStream) -> Unit) {
        ZipInputStream(archive.openInputStream()).use { zip ->
            val content = object : FilterInputStream(zip) {
                override fun close() = Unit
            }
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) onFile(ArchiveEntry(entry.name, isFile = true), content)
            }
        }
    }

    override fun getEpubPages(epub: UniFile): List<String> {
        val names = mutableListOf<String>()
        forEachFile(epub) { entry, _ -> if (entry.name.endsWith(".png")) names += entry.name }
        return names
    }

    override fun write(file: UniFile): ArchiveAccess.Writer = object : ArchiveAccess.Writer {
        private val zip = ZipOutputStream(file.openOutputStream())
        private var count = 0

        override fun write(name: String, size: Long?, modifiedAt: Long?, input: InputStream) {
            if (count++ >= failsAfter) throw IOException("No space left on device")
            zip.putNextEntry(ZipEntry(name))
            val bytes = input.readBytes()
            if (isDamaging) bytes[0]++
            zip.write(bytes)
            zip.closeEntry()
        }

        override fun close() = zip.close()
    }

    companion object {
        fun write(file: File, vararg files: Pair<String, String>) {
            file.parentFile!!.mkdirs()
            ZipOutputStream(file.outputStream()).use { zip ->
                files.forEach { (name, content) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(content.toByteArray())
                }
            }
        }

        fun read(file: File): Map<String, String> = ZipInputStream(file.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() }
        }
    }
}

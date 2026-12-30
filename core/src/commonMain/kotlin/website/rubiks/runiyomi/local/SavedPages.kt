package website.rubiks.runiyomi.local

import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use

data class SavedPage(val path: Path, val manga: String)

/** Pages the user saved while reading, kept as ordinary image files in one folder per manga. */
class SavedPages(private val fs: FileSystem, private val root: Path) {
    private val library = LocalLibrary(fs, root) { 0 }

    fun save(source: FileSystem, page: Path, manga: String, chapter: String): Path {
        val folder = root / clean(manga)
        fs.createDirectories(folder)
        val stem = clean("$chapter - ${page.name.substringBeforeLast('.')}")
        val extension = page.name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        var target = folder / "$stem$extension"
        var number = 2
        while (fs.exists(target)) target = folder / "$stem (${number++})$extension"
        source.source(page).buffer().use { input -> fs.write(target, mustCreate = true) { writeAll(input) } }
        return target
    }

    fun all(): List<SavedPage> = fs.listOrNull(root).orEmpty()
        .filter { !it.name.startsWith(".") && fs.metadataOrNull(it)?.isDirectory == true }
        .sortedWith(compareBy(NaturalOrder) { it.name })
        .flatMap { folder ->
            fs.list(folder).filterNot { it.name.startsWith(".") }
                .sortedWith(compareBy(NaturalOrder) { it.name })
                .map { SavedPage(it, folder.name) }
        }

    fun delete(path: Path) = library.deletePermanently(path)

    private fun clean(name: String) = name.map { if (it in "/\\:*?\"<>|" || it < ' ') '_' else it }
        .joinToString("").trim().trimStart('.').take(120).ifEmpty { "Untitled" }
}

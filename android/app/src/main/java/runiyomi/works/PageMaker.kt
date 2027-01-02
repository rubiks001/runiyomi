package runiyomi.works

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import mihon.core.archive.ArchiveReader
import tachiyomi.decoder.ImageDecoder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Why something can't be sent. The reasons are those of the website, and a few of the phone's own. @param of which file it's about. */
class WorkProblem(val reason: String, val of: String = "") : Exception(reason)

/** One picture that someone chose. */
class PageSource(val name: String, val open: () -> InputStream)

/** @param widest in pixels. @param whole whether a tall picture stays one. */
data class PageSize(val widest: Int, val quality: Int, val whole: Boolean = false)

/** How a page is made, and how it's made when the chapter is too large that way. The same as on the website. */
val PAGE_SIZES = listOf(PageSize(1440, 85), PageSize(1080, 70))
private val COVER_SIZES = listOf(PageSize(800, 85, whole = true), PageSize(800, 60, whole = true))

/** A taller page becomes several, as phones can't open endless ones. */
private const val TALLEST = 4000

/** A part of a picture that becomes a page, and how large it is then. */
data class Piece(val from: Int, val take: Int, val width: Int, val height: Int)

fun pieces(width: Int, height: Int, size: PageSize): List<Piece> {
    val scale = min(1.0, size.widest.toDouble() / width)
    val parts = if (size.whole) 1 else ceil(height * scale / TALLEST).toInt().coerceAtLeast(1)
    return List(parts) { at ->
        val from = (height.toLong() * at / parts).toInt()
        val take = (height.toLong() * (at + 1) / parts).toInt() - from
        Piece(from, take, max(1, (width * scale).roundToInt()), max(1, (take * scale).roundToInt()).let { if (size.whole) it else min(TALLEST, it) })
    }
}

private val PICTURE = Regex("""(?i)\.(jpe?g|png|webp|avif|gif|bmp|heic|heif|jxl)$""")

/** Whether a file with this path is a page. Macs add hidden ones that only look like it. */
fun isPage(path: String): Boolean = path.substringAfterLast('/').let { PICTURE.containsMatchIn(it) && !it.startsWith(".") } && !path.startsWith("__MACOSX/")

/**
 * Makes every page small enough. If they don't fit together, all of them are made again, and smaller.
 *
 * @param shrink makes the pages of one picture, usually one. They go into the folder that is given to it.
 * @param onPage is told which picture is next, from 0, and how many there are.
 */
suspend fun makePages(
    sources: List<PageSource>,
    limits: Works.Limits,
    shrink: (PageSource, PageSize) -> List<File>,
    onPage: (n: Int, all: Int) -> Unit,
): List<File> {
    if (sources.isEmpty()) throw WorkProblem("zip")
    if (sources.size > limits.pages) throw WorkProblem("pages")
    for (size in PAGE_SIZES) {
        val made = mutableListOf<File>()
        sources.forEachIndexed { n, source ->
            coroutineContext.ensureActive()
            onPage(n, sources.size)
            made += try {
                shrink(source, size)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                throw WorkProblem("picture", source.name)
            }
            if (made.size > limits.pages) throw WorkProblem("pages")
        }
        if (made.all { it.length() <= limits.page } && made.sumOf { it.length() } <= limits.chapter) return made
        made.forEach(File::delete)
    }
    throw WorkProblem("large")
}

interface PageMaker {
    /** Turns what someone chose into pages in [folder], in order. That's pictures, or one archive of them. */
    suspend fun make(chosen: List<Uri>, folder: File, limits: Works.Limits, onPage: (n: Int, all: Int) -> Unit): List<File>

    suspend fun cover(chosen: Uri, limits: Works.Limits): ByteArray
}

/** Works on real pictures and files, so it needs a phone. Drawing them again also drops what a camera wrote into them, such as the place. */
@Inject
@ContributesBinding(AppScope::class)
class PhonePageMaker(private val context: Context) : PageMaker {

    override suspend fun make(chosen: List<Uri>, folder: File, limits: Works.Limits, onPage: (n: Int, all: Int) -> Unit): List<File> = withContext(Dispatchers.IO) {
        val raw = File(folder, "raw").apply { deleteRecursively() }
        raw.mkdirs()
        try {
            var made = 0
            val shrink = { source: PageSource, size: PageSize ->
                draw(source.open, size).map { page -> File(folder, "${made++}-${System.nanoTime()}.page").apply { writeBytes(page) } }
            }
            makePages(sources(chosen, raw, limits), limits, shrink, onPage)
        } finally {
            raw.deleteRecursively()
        }
    }

    override suspend fun cover(chosen: Uri, limits: Works.Limits): ByteArray = withContext(Dispatchers.IO) {
        val name = nameOf(chosen)
        for (size in COVER_SIZES) {
            val made = try {
                draw({ open(chosen) }, size).single()
            } catch (_: Exception) {
                throw WorkProblem("picture", name)
            }
            if (made.size <= limits.cover) return@withContext made
        }
        throw WorkProblem("picture", name)
    }

    private fun open(uri: Uri): InputStream = context.contentResolver.openInputStream(uri) ?: throw IOException("Nothing to open")

    private fun nameOf(uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()

    private fun sources(chosen: List<Uri>, raw: File, limits: Works.Limits): List<PageSource> {
        val named = chosen.map { it to nameOf(it) }
        val pictures = named.filter { (uri, name) -> isPage(name) || context.contentResolver.getType(uri).orEmpty().startsWith("image/") }
        if (pictures.isNotEmpty()) return pictures.sortedWith { a, b -> a.second.compareToCaseInsensitiveNaturalOrder(b.second) }.map { (uri, name) -> PageSource(name) { open(uri) } }
        return unpack(chosen.singleOrNull() ?: throw WorkProblem("zip"), raw, limits)
    }

    /** All pictures in an archive, in the order of their names. */
    private fun unpack(archive: Uri, raw: File, limits: Works.Limits): List<PageSource> {
        val found = mutableListOf<Pair<String, File>>()
        try {
            // It may come from a place on the internet, which archives can't be read from
            val copy = File(raw, "archive")
            open(archive).use { from -> copy.outputStream().use(from::copyTo) }
            var room = MOST_UNPACKED
            ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY).use(::ArchiveReader).use { reader ->
                reader.forEachFile { entry, content ->
                    if (!isPage(entry.name)) return@forEachFile
                    if (found.size == limits.pages) throw WorkProblem("pages")
                    val file = File(raw, "${found.size}")
                    // A small file can hide a huge one
                    room -= file.outputStream().use { to -> content.copyAtMost(to, min(room, LARGEST_PICTURE)) }
                    found += entry.name to file
                }
            }
            copy.delete()
        } catch (e: WorkProblem) {
            throw e
        } catch (_: Exception) {
            throw WorkProblem("zip")
        }
        return found.sortedWith { a, b -> a.first.compareToCaseInsensitiveNaturalOrder(b.first) }.map { (path, file) -> PageSource(path.substringAfterLast('/')) { file.inputStream() } }
    }

    private fun draw(open: () -> InputStream, size: PageSize): List<ByteArray> {
        val turned = turn(open)
        val decoder = open().use { ImageDecoder.newInstance(it) }?.takeIf { it.width > 0 && it.height > 0 } ?: throw IOException("Can't read this picture")
        try {
            if (turned != null) {
                val sample = sample(min(decoder.width, decoder.height), size.widest)
                val whole = decoder.decode(sampleSize = sample) ?: throw IOException("Can't read this picture")
                val upright = Bitmap.createBitmap(whole, 0, 0, whole.width, whole.height, turned, true)
                if (upright !== whole) whole.recycle()
                return try {
                    pieces(upright.width, upright.height, size).map { draw(upright, Rect(0, it.from, upright.width, it.from + it.take), it, size) }
                } finally {
                    upright.recycle()
                }
            }
            return pieces(decoder.width, decoder.height, size).map { piece ->
                val part = decoder.decode(Rect(0, piece.from, decoder.width, piece.from + piece.take), sample(decoder.width, piece.width)) ?: throw IOException("Can't read this picture")
                try {
                    draw(part, Rect(0, 0, part.width, part.height), piece, size)
                } finally {
                    part.recycle()
                }
            }
        } finally {
            decoder.recycle()
        }
    }

    private fun draw(from: Bitmap, part: Rect, piece: Piece, size: PageSize): ByteArray {
        val page = Bitmap.createBitmap(piece.width, piece.height, Bitmap.Config.ARGB_8888)
        try {
            Canvas(page).run {
                // What is see-through would be black for some
                drawColor(Color.WHITE)
                drawBitmap(from, part, Rect(0, 0, piece.width, piece.height), Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG))
            }
            return ByteArrayOutputStream().also { page.compress(WEBP, size.quality, it) }.toByteArray()
        } finally {
            page.recycle()
        }
    }

    /** Opens a picture smaller at once if it's much too large, which takes far less memory. */
    private fun sample(width: Int, wanted: Int) = Integer.highestOneBit(max(1, width / wanted))

    /** How a camera says that the picture was taken sideways. */
    private fun turn(open: () -> InputStream): Matrix? {
        val how = runCatching { open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) } }.getOrNull()
        return Matrix().apply {
            when (how) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
                else -> return null
            }
        }
    }

    private companion object {
        const val LARGEST_PICTURE = 60_000_000L
        const val MOST_UNPACKED = 600_000_000L

        @Suppress("DEPRECATION")
        val WEBP = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
    }
}

/** @return how much there was. Fails if that's more than [most]. */
internal fun InputStream.copyAtMost(to: java.io.OutputStream, most: Long): Long {
    val part = ByteArray(DEFAULT_BUFFER_SIZE)
    var all = 0L
    while (true) {
        val n = read(part)
        if (n < 0) return all
        all += n
        if (all > most) throw IOException("Too large")
        to.write(part, 0, n)
    }
}

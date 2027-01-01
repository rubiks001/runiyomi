package runiyomi.account

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import kotlinx.serialization.protobuf.ProtoPacked
import runiyomi.combine.CombinedGroup
import runiyomi.combine.MangaKey
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * What an account keeps of a library: names, order and progress. Never files, pages, covers or settings.
 *
 * @param categories in their order.
 * @param sources what the sources of the manga are called, so that a phone without the extension can say which one it needs.
 */
data class Library(
    val categories: List<String> = emptyList(),
    val manga: Map<MangaKey, SavedManga> = emptyMap(),
    val groups: List<CombinedGroup> = emptyList(),
    val stores: List<SavedStore> = emptyList(),
    val sources: Map<Long, SavedSource> = emptyMap(),
) {
    companion object
}

/**
 * @param categories by name, as their numbers differ from phone to phone.
 * @param added when it was added to the library, in seconds since 1970. 0 if that isn't known.
 */
data class SavedManga(
    val title: String,
    val categories: Set<String> = emptySet(),
    val read: ChapterSet = ChapterSet.EMPTY,
    val last: LastRead? = null,
    val added: Long = 0,
)

/**
 * The chapter that was opened last.
 *
 * @param page where someone stopped, counted from 0. Always 0 in a chapter that was finished.
 * @param at in seconds since 1970.
 */
@Serializable
data class LastRead(
    @ProtoNumber(1) val chapter: Long = 0,
    @ProtoNumber(2) val page: Int = 0,
    @ProtoNumber(3) val at: Long = 0,
) {
    fun clean(read: ChapterSet) = if (chapter in read && page != 0) copy(page = 0) else this
}

@Serializable
data class SavedSource(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val language: String = "",
)

/** An extension store with all it takes to use it. */
@Serializable
data class SavedStore(
    @ProtoNumber(1) val indexUrl: String = "",
    @ProtoNumber(2) val name: String = "",
    @ProtoNumber(3) val badgeLabel: String = "",
    @ProtoNumber(4) val signingKey: String = "",
    @ProtoNumber(5) val website: String = "",
    @ProtoNumber(6) val discord: String? = null,
    @ProtoNumber(7) val isLegacy: Boolean = false,
    @ProtoNumber(8) val extensionListUrl: String? = null,
)

/** The file isn't a library, or only a part of one. */
open class LibraryFormatException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Saved by a newer version of the app, which this one could only damage. */
class NewerLibraryException : LibraryFormatException("Saved by a newer version")

// ---- The file ----

/** Raised when an older version of the app can't read what is written anymore. */
private const val FORMAT = 1

/** Far more than a library can take, and little enough for any phone. */
private const val LARGEST_UNPACKED = 24 shl 20

@Serializable
private class Packed(
    @ProtoNumber(1) val format: Int = 0,
    @ProtoNumber(2) val categories: List<String> = emptyList(),
    @ProtoNumber(3) val sources: List<PackedSource> = emptyList(),
    @ProtoNumber(4) val manga: List<PackedManga> = emptyList(),
    @ProtoNumber(5) val groups: List<PackedGroup> = emptyList(),
    @ProtoNumber(6) val stores: List<SavedStore> = emptyList(),
)

@Serializable
private class PackedSource(
    @ProtoNumber(1) val id: Long = 0,
    @ProtoNumber(2) val known: SavedSource? = null,
)

/**
 * The source, the categories and the members of a group are given as positions in the lists above.
 *
 * @param runs chapters with whole numbers, as how many numbers are left out and how many follow after the next one.
 * @param parts chapters such as 10.5, in thousandths, each as the distance from the one before.
 * @param others chapters without a number, each as the distance from the one before.
 */
@Serializable
private class PackedManga(
    @ProtoNumber(1) val source: Int = 0,
    @ProtoNumber(2) val url: String = "",
    @ProtoNumber(3) val title: String = "",
    @ProtoNumber(4) @ProtoPacked val categories: List<Int> = emptyList(),
    @ProtoNumber(5) @ProtoPacked val runs: List<Long> = emptyList(),
    @ProtoNumber(6) @ProtoPacked val parts: List<Long> = emptyList(),
    @ProtoNumber(7) @ProtoPacked val others: List<Long> = emptyList(),
    @ProtoNumber(8) val last: LastRead? = null,
    @ProtoNumber(9) val added: Long = 0,
)

@Serializable
private class PackedGroup(
    @ProtoNumber(1) @ProtoPacked val members: List<Int> = emptyList(),
    @ProtoNumber(2) val main: Int = 0,
)

@OptIn(ExperimentalSerializationApi::class)
private val protobuf = ProtoBuf

/** The same library always gives the same file. */
fun Library.packed(format: Int = FORMAT): ByteArray {
    val ids = manga.keys.mapTo(sources.keys.toMutableSet()) { it.source }.sorted()
    val sourceAt = ids.withIndex().associate { it.value to it.index }
    val categoryAt = categories.withIndex().associate { it.value to it.index }
    val keys = manga.keys.sortedWith(compareBy({ it.source }, { it.url }))
    val mangaAt = keys.withIndex().associate { it.value to it.index }
    val packed = Packed(
        format = format,
        categories = categories,
        sources = ids.map { PackedSource(it, sources[it]) },
        manga = keys.map { key ->
            val saved = manga.getValue(key)
            val (others, numbered) = saved.read.toList().partition { it < 0 }
            val (whole, parts) = numbered.partition { it % 1000 == 0L }
            PackedManga(
                source = sourceAt.getValue(key.source),
                url = key.url,
                title = saved.title,
                categories = saved.categories.mapNotNull { categoryAt[it] }.sorted(),
                runs = runs(whole.map { it / 1000 }),
                parts = distances(parts),
                others = distances(others.map { -it }.reversed()),
                last = saved.last,
                added = saved.added,
            )
        },
        groups = groups.map { group ->
            PackedGroup(group.members.mapNotNull { mangaAt[it] }, group.members.indexOf(group.main))
        },
        stores = stores,
    )
    return ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(protobuf.encodeToByteArray(packed)) } }.toByteArray()
}

fun Library.Companion.unpack(file: ByteArray): Library {
    val packed = try {
        protobuf.decodeFromByteArray<Packed>(unzip(file))
    } catch (e: LibraryFormatException) {
        throw e
    } catch (e: IOException) {
        throw LibraryFormatException("Not a whole library", e)
    } catch (e: SerializationException) {
        throw LibraryFormatException("Not a library", e)
    } catch (e: IllegalArgumentException) {
        throw LibraryFormatException("Not a library", e)
    } catch (e: IndexOutOfBoundsException) {
        throw LibraryFormatException("Not a library", e)
    }
    if (packed.format > FORMAT) throw NewerLibraryException()
    if (packed.format < 1) throw LibraryFormatException("Not a library")
    return try {
        packed.open()
    } catch (e: IndexOutOfBoundsException) {
        throw LibraryFormatException("Points to something that isn't there", e)
    }
}

private fun Packed.open(): Library {
    val keys = manga.map { MangaKey(sources[it.source].id, it.url) }
    return Library(
        categories = categories,
        manga = manga.withIndex().associate { (at, saved) ->
            keys[at] to SavedManga(
                title = saved.title,
                categories = saved.categories.mapTo(LinkedHashSet()) { categories[it] },
                read = chapterSet(*openRuns(saved.runs) + openDistances(saved.parts) + openDistances(saved.others).map { -it }.toLongArray()),
                last = saved.last,
                added = saved.added,
            )
        },
        groups = groups.map { group -> CombinedGroup(group.members.map { keys[it] }, keys[group.members[group.main]]) },
        stores = stores,
        sources = sources.mapNotNull { source -> source.known?.let { source.id to it } }.toMap(),
    )
}

private fun unzip(file: ByteArray): ByteArray {
    val out = ByteArrayOutputStream(file.size * 4)
    GZIPInputStream(file.inputStream()).use { zip ->
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = zip.read(buffer)
            if (count < 0) break
            out.write(buffer, 0, count)
            if (out.size() > LARGEST_UNPACKED) throw LibraryFormatException("Too large")
        }
    }
    return out.toByteArray()
}

private fun runs(numbers: List<Long>): List<Long> = buildList {
    var next = 0L
    var at = 0
    while (at < numbers.size) {
        var end = at
        while (end + 1 < numbers.size && numbers[end + 1] == numbers[end] + 1) end++
        add(numbers[at] - next)
        add((end - at).toLong())
        next = numbers[end] + 1
        at = end + 1
    }
}

/** More chapters than any manga has. A broken file could otherwise ask for billions of them. */
private const val MOST_CHAPTERS = 100_000

private fun openRuns(runs: List<Long>): LongArray {
    var next = 0L
    val numbers = ArrayList<Long>()
    for ((gap, more) in runs.chunked(2) { it[0] to it[1] }) {
        if (more < 0 || numbers.size + more > MOST_CHAPTERS) throw LibraryFormatException("Too many chapters")
        for (n in 0..more) numbers += (next + gap + n) * 1000
        next += gap + more + 1
    }
    return numbers.toLongArray()
}

private fun distances(sorted: List<Long>) = sorted.mapIndexed { at, value -> if (at == 0) value else value - sorted[at - 1] }

private fun openDistances(distances: List<Long>): LongArray {
    var last = 0L
    return LongArray(distances.size) { at -> (last + distances[at]).also { last = it } }
}

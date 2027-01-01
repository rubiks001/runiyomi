package runiyomi.account

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import kotlinx.serialization.protobuf.ProtoPacked
import logcat.LogPriority
import runiyomi.combine.MangaKey
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException

class KnownSave(val which: String, val version: Int, val synced: Synced)

/** Remembers on this phone how the last sync ended. Without it nothing is lost, but the next sync can't tell what was removed. */
class SyncedFile(private val file: File) {

    private var current: KnownSave? = null
    private var isLoaded = false

    @Synchronized
    fun get(): KnownSave? {
        if (!isLoaded) {
            current = load()
            isLoaded = true
        }
        return current
    }

    @Synchronized
    fun set(save: KnownSave?) {
        current = save
        isLoaded = true
        try {
            if (save == null) {
                file.delete()
                return
            }
            file.parentFile?.mkdirs()
            val partial = File(file.path + ".part")
            partial.writeBytes(save.packed())
            if (!partial.renameTo(file)) throw IOException("Can't replace ${file.name}")
        } catch (e: IOException) {
            // An old note would take what this sync brought for something that was done on the phone
            file.delete()
            logcat(LogPriority.ERROR, e)
        }
    }

    /** What was read of a manga in the account but wasn't on this phone yet, for when its chapters arrive. */
    fun missing(key: MangaKey): ChapterSet? = get()?.synced?.run { missing[key]?.intersect(library.manga[key]?.read ?: ChapterSet.EMPTY) }

    private fun load(): KnownSave? = try {
        if (file.exists()) open(file.readBytes()) else null
    } catch (e: IOException) {
        logcat(LogPriority.ERROR, e)
        null
    } catch (e: SerializationException) {
        logcat(LogPriority.ERROR, e)
        null
    } catch (e: IllegalArgumentException) {
        logcat(LogPriority.ERROR, e)
        null
    }

    private companion object {
        @OptIn(ExperimentalSerializationApi::class)
        val protobuf = ProtoBuf

        fun KnownSave.packed() = protobuf.encodeToByteArray(
            Note(
                which = which,
                version = version,
                library = synced.library.packed(),
                waiting = synced.waiting.map { NoteManga(it.source, it.url) },
                missing = synced.missing.map { (key, chapters) -> NoteManga(key.source, key.url, chapters.toList()) },
            ),
        )

        fun open(bytes: ByteArray): KnownSave {
            val note = protobuf.decodeFromByteArray<Note>(bytes)
            return KnownSave(
                which = note.which,
                version = note.version,
                synced = Synced(
                    library = Library.unpack(note.library),
                    waiting = note.waiting.mapTo(HashSet()) { MangaKey(it.source, it.url) },
                    missing = note.missing.associate { MangaKey(it.source, it.url) to chapterSet(*it.chapters.toLongArray()) },
                ),
            )
        }
    }
}

@Serializable
private class Note(
    @ProtoNumber(1) val which: String = "",
    @ProtoNumber(2) val version: Int = 0,
    @ProtoNumber(3) val library: ByteArray = ByteArray(0),
    @ProtoNumber(4) val waiting: List<NoteManga> = emptyList(),
    @ProtoNumber(5) val missing: List<NoteManga> = emptyList(),
)

@Serializable
private class NoteManga(
    @ProtoNumber(1) val source: Long = 0,
    @ProtoNumber(2) val url: String = "",
    @ProtoNumber(3) @ProtoPacked val chapters: List<Long> = emptyList(),
)

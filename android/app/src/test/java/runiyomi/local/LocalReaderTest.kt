package runiyomi.local

import android.content.Context
import android.net.Uri
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.model.SManga
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import runiyomi.notify.LongJobs
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.LocalFile
import tachiyomi.source.local.io.LocalMangaFolder
import tachiyomi.source.local.io.LocalSourceFileSystem
import java.io.File
import java.util.Collections

class LocalReaderTest {

    @TempDir
    lateinit var files: File

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val storageChanges = MutableSharedFlow<Unit>()

    /** The date of each folder. */
    private val dates = Collections.synchronizedMap(mutableMapOf("b" to 10L, "C" to 10L, "a" to 10L))
    private val read = Collections.synchronizedList(mutableListOf<String>())
    private val jobs = mockk<LongJobs>(relaxed = true)
    private var whileReading: suspend (String) -> Unit = {}

    @AfterEach
    fun close() = scope.cancel()

    private fun folders() = dates.map { (name, date) ->
        val uri = mockk<Uri> { every { this@mockk.toString() } returns "uri:$name" }
        val file = mockk<UniFile> { every { lastModified() } answers { dates[name] ?: 0L } }
        LocalMangaFolder(name, LocalFile(name, uri, true, date, 0) { file })
    }

    private suspend fun reader(): LocalReader {
        val reader = LocalReader(
            context = mockk<Context> { every { filesDir } returns files },
            fileSystem = mockk<LocalSourceFileSystem> { every { getMangaFolders(any()) } answers { folders() } },
            source = mockk<LocalSource>(relaxed = true) {
                coEvery { getMangaUpdate(any(), any(), any(), any()) } coAnswers {
                    val url = firstArg<SManga>().url
                    read += url
                    whileReading(url)
                    mockk()
                }
            },
            getManga = mockk { coEvery { await(any(), any()) } returns null },
            updateManga = mockk(),
            preferences = mockk {
                every { localFolders } returns mockk { every { changes() } returns flowOf(emptySet()) }
                every { showPhoneVideos } returns mockk { every { changes() } returns flowOf(false) }
            },
            jobs = jobs,
            storageManager = mockk<StorageManager> { every { changes } returns storageChanges },
            scope = scope,
        )
        withTimeout(5000) { storageChanges.subscriptionCount.first { it > 0 } }
        return reader
    }

    /** Choosing a folder starts it. */
    private suspend fun readAll() {
        read.clear()
        storageChanges.emit(Unit)
        withTimeout(5000) {
            var before = -1
            while (before != read.size) {
                before = read.size
                delay(200)
            }
        }
    }

    @Test
    fun `reads in the order of the list`(): Unit = runBlocking {
        reader()
        readAll()
        read.toList() shouldBe listOf("a", "b", "C")
    }

    @Test
    fun `tells the notifications how far it is`(): Unit = runBlocking {
        reader()
        readAll()
        listOf("a", "b", "C").forEachIndexed { i, name ->
            verify { jobs.show(LongJobs.Kind.READING, match { it.name == name && it.part == i / 3f && it.stop != null }) }
        }
        verify { jobs.finish(LongJobs.Kind.READING) }
    }

    @Test
    fun `reads the rest the next time after it was stopped`(): Unit = runBlocking {
        val reader = reader()
        whileReading = { if (it == "a") reader.stop() }
        readAll()
        read.toList() shouldBe listOf("a")
        readAll()
        read.toList() shouldBe listOf("b", "C")
    }

    @Test
    fun `saving a cover in a folder is no reason to read it again`(): Unit = runBlocking {
        whileReading = { dates[it] = 20L }
        reader()
        readAll()
        read.size shouldBe 3
        readAll()
        read.shouldBeEmpty()
    }

    @Test
    fun `reads only what changed since the last time`(): Unit = runBlocking {
        reader()
        readAll()
        dates["b"] = 30L
        readAll()
        read.toList() shouldBe listOf("b")
    }

    @Test
    fun `starts over when other folders are chosen meanwhile`(): Unit = runBlocking {
        whileReading = {
            if (it == "a" && "z" !in dates) {
                dates.clear()
                dates["z"] = 10L
                storageChanges.emit(Unit)
                delay(100)
            }
        }
        dates.clear()
        dates.putAll(mapOf("a" to 10L, "b" to 10L))
        val reader = reader()
        readAll()
        read.toList() shouldBe listOf("a", "z")
        reader.progress.value shouldBe null
    }
}

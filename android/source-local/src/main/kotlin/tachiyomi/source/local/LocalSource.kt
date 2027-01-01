package tachiyomi.source.local

import android.content.Context
import android.graphics.Bitmap
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.UnmeteredSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import eu.kanade.tachiyomi.util.storage.DiskUtil
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import logcat.LogPriority
import mihon.core.archive.archiveReader
import mihon.core.archive.epubReader
import nl.adaptivity.xmlutil.core.AndroidXmlReader
import nl.adaptivity.xmlutil.serialization.XML
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.storage.extension
import tachiyomi.core.common.storage.openEmptiedOutputStream
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.VideoUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.core.metadata.comicinfo.COMIC_INFO_FILE
import tachiyomi.core.metadata.comicinfo.ComicInfo
import tachiyomi.core.metadata.comicinfo.copyFromComicInfo
import tachiyomi.core.metadata.comicinfo.getComicInfo
import tachiyomi.core.metadata.tachiyomi.MangaDetails
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.Source as DomainSource
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.i18n.MR
import tachiyomi.source.local.filter.AddedFilter
import tachiyomi.source.local.filter.ContentFilter
import tachiyomi.source.local.filter.CoverFilter
import tachiyomi.source.local.filter.FolderFilter
import tachiyomi.source.local.filter.LocalFilters
import tachiyomi.source.local.filter.OrderBy
import tachiyomi.source.local.filter.RememberOrder
import tachiyomi.source.local.image.LocalCoverManager
import tachiyomi.source.local.image.VideoFrame
import tachiyomi.source.local.io.Archive
import tachiyomi.source.local.io.ChapterOrders
import tachiyomi.source.local.io.FileSwap
import tachiyomi.source.local.io.Format
import tachiyomi.source.local.io.LocalAddedDates
import tachiyomi.source.local.io.LocalContents
import tachiyomi.source.local.io.LocalFile
import tachiyomi.source.local.io.LocalFolderIndex
import tachiyomi.source.local.io.LocalMangaFolder
import tachiyomi.source.local.io.LocalMangaUrl
import tachiyomi.source.local.io.LocalSourceFileSystem
import tachiyomi.source.local.io.arrangeBy
import tachiyomi.source.local.io.localChapterNumber
import tachiyomi.source.local.metadata.fillMetadata
import uy.kohesive.injekt.injectLazy

@Inject
@SingleIn(AppScope::class)
class LocalSource(
    private val context: Context,
    private val fileSystem: LocalSourceFileSystem,
    private val coverManager: LocalCoverManager,
    private val preferences: StoragePreferences,
) : Source, UnmeteredSource {

    @Volatile
    private var lastSnapshot: Snapshot? = null

    private val addedDates by lazy { LocalAddedDates(File(context.filesDir, "local-added.txt")) }
    private val contentsIndex by lazy {
        // Didn't know about episodes yet
        File(context.filesDir, "local-contents.jsonl").delete()
        LocalFolderIndex(File(context.filesDir, "local-contents-2.jsonl"))
    }
    private val chapterIndex by lazy { LocalFolderIndex(File(context.filesDir, "local-chapters.jsonl")) }

    /** The orders the user gave to the chapters of some manga. */
    val chapterOrders by lazy { ChapterOrders(File(context.filesDir, "chapter-orders.json")) }

    private val json: Json by injectLazy()
    private val xml: XML by injectLazy()

    @Suppress("PrivatePropertyName")
    private val LatestFilters = FilterList(OrderBy.Latest(context))

    override val name: String = context.stringResource(MR.strings.local_source)

    override val id: Long = ID

    override val lang: String = "other"

    override fun toString() = name

    override val supportsLatest: Boolean = true

    // Browse related
    override suspend fun getPopularManga(page: Int) = getSearchManga(page, "", FilterList(createOrder()))

    override suspend fun getLatestUpdates(page: Int) = getSearchManga(page, "", LatestFilters)

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage = withContext(
        Dispatchers.IO,
    ) {
        val deletedBefore = deletedManga.value
        // Reading on needs the same list again, while the first page also finds what changed since then
        val snapshot = (if (page > 1) lastSnapshot else null) ?: Snapshot().also { lastSnapshot = it }
        if (page == 1) {
            filters.firstInstanceOrNull<RememberOrder>()?.let {
                saveOrder(filters, it.state)
                preferences.localFilters.set(LocalFilters.save(filters))
            }
        }

        val mangaDirs = snapshot.find(query, filters, isLatest = filters === LatestFilters)
        // A manga that was put in the folder since then can have the name of a deleted one
        if (page == 1 && deletedBefore.isNotEmpty()) {
            mangaDirs.forEach { if (it.url in deletedBefore) setDeleted(it.url, false) }
        }

        // A page at a time, so the first ones show without waiting for the covers of all the others
        val mangas = mangaDirs.drop((page - 1) * PAGE_SIZE).take(PAGE_SIZE)
            .map { folder ->
                async {
                    SManga.create().apply {
                        title = folder.title
                        url = folder.url
                        thumbnail_url = coverManager.findAddress(folder)
                    }
                }
            }
            .awaitAll()

        MangasPage(mangas, mangaDirs.size > page * PAGE_SIZE)
    }

    /**
     * All that [getPopularManga], [getLatestUpdates] or, with a [query] or [filters], [getSearchManga] find page by page.
     * In the same order, and as it was when the first page was read.
     */
    suspend fun findAll(isLatest: Boolean, query: String, filters: FilterList?): List<LocalMangaFolder> =
        withContext(Dispatchers.IO) {
            val used = filters ?: if (isLatest) LatestFilters else FilterList(createOrder())
            (lastSnapshot ?: Snapshot()).find(query, used, isLatest)
        }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = supervisorScope {
        val asyncManga = if (fetchDetails) async { getMangaDetails(manga) } else null
        val asyncChapters = if (fetchChapters) async { getChapterList(manga) } else null
        SMangaUpdate(asyncManga?.await() ?: manga, asyncChapters?.await() ?: chapters)
    }

    // Manga details related
    private suspend fun getMangaDetails(manga: SManga): SManga = withContext(Dispatchers.IO) {
        coverManager.find(manga.url)?.let {
            manga.thumbnail_url = it.uri.toString()
        }

        // Augment manga details based on metadata files
        try {
            val mangaDir = fileSystem.getMangaDirectory(manga.url) ?: error("${manga.url} is not a valid directory")
            val ownDir = fileSystem.getOwnDirectory(manga.url)?.let { it.mkdirs(); UniFile.fromFile(it) }
            val isLooseFiles = LocalMangaUrl.isLooseFiles(manga.url)
            val mangaDirFiles = if (isLooseFiles) emptyList() else mangaDir.listFiles().orEmpty().toList()
            val ownFiles = ownDir?.listFiles().orEmpty()

            val comicInfoFile = (mangaDirFiles + ownFiles)
                .firstOrNull { it.name == COMIC_INFO_FILE }
            val noXmlFile = (mangaDirFiles + ownFiles)
                .firstOrNull { it.name == ".noxml" }
            val legacyJsonDetailsFile = mangaDirFiles
                .firstOrNull { it.extension == "json" }

            when {
                // Top level ComicInfo.xml
                comicInfoFile != null -> {
                    noXmlFile?.delete()
                    setMangaDetailsFromComicInfoFile(comicInfoFile.openInputStream(), manga)
                }

                // Old custom JSON format
                // TODO: remove support for this entirely after a while
                legacyJsonDetailsFile != null -> {
                    json.decodeFromStream<MangaDetails>(legacyJsonDetailsFile.openInputStream()).run {
                        title?.let { manga.title = it }
                        author?.let { manga.author = it }
                        artist?.let { manga.artist = it }
                        description?.let { manga.description = it }
                        genre?.let { manga.genre = it.joinToString() }
                        status?.let { manga.status = it }
                    }
                    // Replace with ComicInfo.xml file, but only in the folder that is there for Runiyomi
                    val comicInfo = manga.getComicInfo()
                    mangaDir.takeIf { ownDir == null }
                        ?.createFile(COMIC_INFO_FILE)
                        ?.openEmptiedOutputStream()
                        ?.use {
                            val comicInfoString = xml.encodeToString(ComicInfo.serializer(), comicInfo)
                            it.write(comicInfoString.toByteArray())
                            legacyJsonDetailsFile.delete()
                        }
                }

                // Copy ComicInfo.xml from chapter archive to top level if found
                noXmlFile == null && !isLooseFiles -> {
                    val target = ownDir ?: mangaDir
                    val chapterArchives = mangaDirFiles.filter(Archive::isSupported)

                    val copiedFile = copyComicInfoFileFromChapters(chapterArchives, target)
                    if (copiedFile != null) {
                        setMangaDetailsFromComicInfoFile(copiedFile.openInputStream(), manga)
                    } else {
                        // Avoid re-scanning
                        target.createFile(".noxml")
                    }
                }
            }
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e) { "Error setting manga details from local metadata for ${manga.title}" }
        }

        return@withContext manga
    }

    private fun <T> getComicInfoForChapter(chapter: UniFile, isDirectory: Boolean, block: (InputStream) -> T): T? {
        return if (isDirectory) {
            chapter.findFile(COMIC_INFO_FILE)?.openInputStream()?.use(block)
        } else {
            chapter.archiveReader(context).use { reader ->
                reader.getInputStream(COMIC_INFO_FILE)?.use(block)
            }
        }
    }

    private fun copyComicInfoFileFromChapters(chapterArchives: List<UniFile>, folder: UniFile): UniFile? {
        for (chapter in chapterArchives) {
            val file = getComicInfoForChapter(chapter, isDirectory = false) f@{ stream ->
                return@f copyComicInfoFile(stream, folder)
            }
            if (file != null) return file
        }
        return null
    }

    private fun copyComicInfoFile(comicInfoFileStream: InputStream, folder: UniFile): UniFile? {
        return folder.createFile(COMIC_INFO_FILE)?.apply {
            openEmptiedOutputStream().use { outputStream ->
                comicInfoFileStream.use { it.copyTo(outputStream) }
            }
        }
    }

    private fun parseComicInfo(stream: InputStream): ComicInfo {
        return AndroidXmlReader(stream, StandardCharsets.UTF_8.name()).use {
            xml.decodeFromReader<ComicInfo>(it)
        }
    }

    private fun setMangaDetailsFromComicInfoFile(stream: InputStream, manga: SManga) {
        manga.copyFromComicInfo(parseComicInfo(stream))
    }

    private fun setChapterDetailsFromComicInfoFile(stream: InputStream, chapter: SChapter) {
        val comicInfo = parseComicInfo(stream)

        comicInfo.title?.let { chapter.name = it.value }
        comicInfo.number?.value?.toFloatOrNull()?.let { chapter.chapter_number = it }
        comicInfo.translator?.let { chapter.scanlator = it.value }

        // only bother with partial dates if the year is not null, abandon date parsing otherwise
        val year = comicInfo.year?.value?.takeIf { it > 0 }?.toString()?.padStart(4, '0') ?: return
        val month = (comicInfo.month?.value?.coerceIn(1, 12) ?: 1).toString().padStart(2, '0')
        val day = (comicInfo.day?.value?.coerceIn(1, 31) ?: 1).toString().padStart(2, '0')

        val dateInstant = try {
            LocalDate.parse("$year-$month-$day").atStartOfDayIn(TimeZone.currentSystemDefault())
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            null
        }
        dateInstant?.let { chapter.date_upload = it.toEpochMilliseconds() }
    }

    // Chapters
    private suspend fun getChapterList(manga: SManga): List<SChapter> = withContext(Dispatchers.IO) {
        // Fails rather than listing no chapters, which would clear the reading progress of a manga
        // whose folder or memory card is only out of reach for now
        val mangaDir = fileSystem.getMangaDirectory(manga.url)
            ?: throw Exception(context.stringResource(MR.strings.local_folder_not_found))
        val mangaFiles = fileSystem.ownFiles(manga.url, FileSwap.list(mangaDir, context))
        val loosePages = getLoosePages(mangaFiles)
        val episodes = mangaFiles.filter { !it.isDirectory && VideoUtil.isVideo(it.name) } - loosePages.toSet()

        val files = mangaFiles
            // Only keep supported formats
            .filterNot { it.isHidden }
            .filter { it.isDirectory || Archive.isSupported(it) || it.extension.equals("epub", true) || it in episodes }
            .map { chapterFile ->
                val chapter = SChapter.create().apply {
                    url = "${manga.url}/${chapterFile.name}"
                    name = if (chapterFile.isDirectory) chapterFile.name else chapterFile.nameWithoutExtension
                    date_upload = chapterFile.lastModified
                    chapter_number = localChapterNumber(manga.title, name).toFloat()
                }
                chapterFile to chapter
            }

        // These also fill in the manga's details, so they have to be read in order
        val (epubs, others) = files.partition { (file, _) -> !file.isDirectory && file.extension.equals("epub", true) }
        epubs.forEach { (file, chapter) ->
            readMetadata(file) { file.open().epubReader(context).use { epub -> epub.fillMetadata(manga, chapter) } }
        }
        val readers = Dispatchers.IO.limitedParallelism(4)
        others.filterNot { (file, _) -> file in episodes }
            .map { (file, chapter) -> async(readers) { readMetadata(file) { readComicInfo(file, chapter) } } }
            .awaitAll()

        val chapters = files.map { (_, chapter) -> chapter }
            .sortedWith { c1, c2 ->
                c2.name.compareToCaseInsensitiveNaturalOrder(c1.name)
            }
            .plus(listOfNotNull(getLoosePagesChapter(manga, loosePages)))
            .let { usual ->
                val order = chapterOrders.get(manga.url) ?: return@let usual
                // The newest comes first here, but the user's order starts with the first chapter
                arrangeBy(order, usual.reversed()) { it.url.substringAfter('/') }.reversed()
            }

        // Copy the cover from the first chapter found if not available. The address can also be missing for a manga
        // that has a cover, such as after restoring a backup.
        if (manga.thumbnail_url.isNullOrBlank()) {
            val cover = coverManager.find(manga.url)
            if (cover != null) {
                manga.thumbnail_url = cover.uri.toString()
            } else {
                // The first one may be broken, or a kind of video the phone can't read
                chapters.asReversed().take(5).firstNotNullOfOrNull { chapter -> addCover(chapter, manga) }
            }
        }

        chapters
    }

    private fun LocalFile.open(): UniFile = file ?: error("$name is gone")

    private inline fun readMetadata(file: LocalFile, read: () -> Unit) {
        try {
            read()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to read metadata for ${file.name}" }
        }
    }

    /** Most chapters have no details of their own, which is remembered to not search all of them every time. */
    private fun readComicInfo(file: LocalFile, chapter: SChapter) {
        var searched = false
        fun search(): Boolean {
            searched = true
            return getComicInfoForChapter(file.open(), file.isDirectory) { stream ->
                setChapterDetailsFromComicInfoFile(stream, chapter)
            } != null
        }
        val key = if (file.isDirectory) file.uri.toString() else "${file.uri} ${file.size}"
        val hasDetails = chapterIndex.get(key, file.lastModified) { if (search()) "details" else null } != null
        if (hasDetails && !searched) search()
    }

    // File management. These change the real files in the storage folder.

    /** Deletes the manga's folder with everything in it. */
    suspend fun deleteManga(mangaUrl: String): Boolean = withContext(Dispatchers.IO) {
        // Its folder is one of the user's, with other things in it
        if (LocalMangaUrl.isLooseFiles(mangaUrl)) return@withContext false
        fileSystem.getMangaDirectory(mangaUrl)?.delete() == true
    }

    /** Deletes the chapter's file or folder. A chapter that is already gone counts as deleted. */
    suspend fun deleteChapter(chapterUrl: String): Boolean = withContext(Dispatchers.IO) {
        val (mangaUrl, chapterName) = LocalMangaUrl.splitChapter(chapterUrl) ?: return@withContext false
        // Without its folder there's no telling a deleted chapter from storage that can't be reached
        val mangaDir = fileSystem.getMangaDirectory(mangaUrl) ?: return@withContext false
        if (chapterName == LocalMangaUrl.LOOSE_PAGES) {
            return@withContext getChapterFiles(chapterUrl, fileSystem.listManga(mangaUrl, mangaDir))
                .map { it.file?.delete() == true }
                .all { it }
        }
        val file = fileSystem.getChapterFile(chapterUrl) ?: return@withContext true
        file.delete()
    }

    /**
     * What a chapter consists of. For images without a chapter folder that's only them, as the other chapters
     * are in the same folder.
     *
     * @param files everything in the manga's folder.
     */
    fun getChapterFiles(chapterUrl: String, files: List<LocalFile>): List<LocalFile> {
        val (_, chapterName) = LocalMangaUrl.splitChapter(chapterUrl) ?: return emptyList()
        if (chapterName == LocalMangaUrl.LOOSE_PAGES) return getLoosePages(files)
        return files.filter { it.name == chapterName }
    }

    /** Whether the chapter is a single file, such as an archive. */
    fun isFile(chapterUrl: String): Boolean = fileSystem.getChapterFile(chapterUrl)?.isDirectory == false

    /** Whether there's still something of the chapter. */
    fun exists(chapterUrl: String): Boolean {
        val (mangaUrl) = LocalMangaUrl.splitChapter(chapterUrl) ?: return false
        return getChapterFiles(chapterUrl, fileSystem.getFilesInMangaDirectory(mangaUrl)).isNotEmpty()
    }

    /** Deletes the image or video from the chapter's folder. */
    suspend fun deletePage(chapterUrl: String, name: String): Boolean = withContext(Dispatchers.IO) {
        if (!LocalMangaUrl.isPlainFileName(name)) return@withContext false
        val folder = fileSystem.getChapterFile(chapterUrl)?.takeIf { it.isDirectory } ?: return@withContext false
        folder.findFile(name)?.delete() == true
    }

    /** Whether the manga is a series of videos to watch, or has some next to its chapters. */
    fun hasEpisodes(mangaUrl: String): Boolean {
        val folder = fileSystem.getMangaDirectory(mangaUrl) ?: return false
        val contents = LocalContents.read(fileSystem.listManga(mangaUrl, folder), contentsIndex) {
            it.file?.let(fileSystem::list).orEmpty()
        }
        return contents.hasEpisodes
    }

    /** The manga deleted since the app started, so that a list that is still open can leave them out. */
    val deletedManga: StateFlow<Set<String>>
        field = MutableStateFlow<Set<String>>(emptySet())

    fun setDeleted(mangaUrl: String, isDeleted: Boolean) {
        deletedManga.update { if (isDeleted) it + mangaUrl else it - mangaUrl }
    }

    /**
     * Renames the chapter's file or folder, keeping its extension.
     *
     * @return the chapter's new url, or null if it couldn't be renamed.
     */
    suspend fun renameChapter(chapterUrl: String, newName: String): String? = withContext(Dispatchers.IO) {
        val (mangaUrl, oldFileName) = LocalMangaUrl.splitChapter(chapterUrl) ?: return@withContext null
        if (oldFileName == LocalMangaUrl.LOOSE_PAGES) return@withContext null
        val file = fileSystem.getChapterFile(chapterUrl) ?: return@withContext null
        val extension = if (file.isDirectory) "" else file.extension?.let { ".$it" }.orEmpty()
        val newFileName = DiskUtil.buildValidFilename(newName) + extension
        if (newFileName == oldFileName) return@withContext chapterUrl
        // Only a change of upper and lower case may match an existing file, which is then this one
        val exists = fileSystem.getChapterFile("$mangaUrl/$newFileName") != null
        if (exists && !newFileName.equals(oldFileName, ignoreCase = true)) return@withContext null
        if (!file.renameTo(newFileName)) return@withContext null
        "$mangaUrl/$newFileName"
    }

    /** Saves the details to the manga's ComicInfo.xml, which they are read from. */
    suspend fun saveMangaDetails(manga: SManga): Boolean = withContext(Dispatchers.IO) {
        val mangaDir = when {
            !LocalMangaUrl.isLooseFiles(manga.url) -> fileSystem.getMangaDirectory(manga.url)
            else -> fileSystem.getOwnDirectory(manga.url)?.let { it.mkdirs(); UniFile.fromFile(it) }
        } ?: return@withContext false
        val file = mangaDir.findFile(COMIC_INFO_FILE)
        val previous = try {
            file?.openInputStream()?.use(::parseComicInfo)
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Replacing unreadable $COMIC_INFO_FILE of ${manga.url}" }
            null
        }
        val edited = manga.getComicInfo()
        val comicInfo = edited.copy(
            title = previous?.title,
            number = previous?.number,
            web = previous?.web,
            translator = previous?.translator,
            year = previous?.year,
            month = previous?.month,
            day = previous?.day,
            source = previous?.source,
        )
        // Encoded before the file is opened, so a failure can't leave it empty
        val bytes = xml.encodeToString(ComicInfo.serializer(), comicInfo).toByteArray()
        val target = file ?: mangaDir.createFile(COMIC_INFO_FILE) ?: return@withContext false
        target.openEmptiedOutputStream().use { it.write(bytes) }
        mangaDir.findFile(".noxml")?.delete()
        true
    }

    /** Images put directly in the manga's folder, without a chapter folder, are read as one chapter. */
    private fun getLoosePagesChapter(manga: SManga, pages: List<LocalFile>): SChapter? {
        if (pages.isEmpty()) return null
        return SChapter.create().apply {
            url = "${manga.url}/${LocalMangaUrl.LOOSE_PAGES}"
            name = context.stringResource(MR.strings.local_loose_pages)
            date_upload = pages.maxOf { it.lastModified }
        }
    }

    /**
     * The images directly in the manga's folder, and the videos between them. Videos without any
     * image next to them are episodes instead, and each one is a chapter.
     */
    private fun getLoosePages(files: List<LocalFile>): List<LocalFile> {
        val images = files.filter(::isLooseImage)
        if (images.isEmpty()) return emptyList()
        return images + files.filter { !it.isDirectory && !it.isHidden && VideoUtil.isVideo(it.name) }
    }

    private fun isLooseImage(file: LocalFile): Boolean {
        return !file.isDirectory &&
            !file.isHidden &&
            !file.nameWithoutExtension.equals("cover", ignoreCase = true) &&
            !VideoUtil.isVideo(file.name) &&
            // Known by their names, so there's no need to open every chapter
            !Archive.isSupported(file) &&
            !file.extension.equals("epub", ignoreCase = true) &&
            ImageUtil.isImage(file.name) { file.open().openInputStream() }
    }

    // Filters
    /** The filters as the user left them. */
    override fun getFilterList(): FilterList =
        createFilterList().also { LocalFilters.restore(preferences.localFilters.get(), it) }

    /** From now on, all local manga show again. */
    fun resetFilters() = preferences.localFilters.set("")

    /** Whether local manga open filtered. */
    fun hasSavedFilters(): Boolean = LocalFilters.describe(getFilterList()).isNotEmpty()

    private fun createFilterList(): FilterList {
        val folders = fileSystem.getFolderNames(mainName = context.stringResource(MR.strings.local_folders_main))
        return FilterList(
            listOfNotNull(
                createOrder(),
                RememberOrder(context, preferences.localOrder.get().isNotEmpty()),
                AddedFilter(context),
                ContentFilter(context),
                CoverFilter(context),
                FolderFilter(context, folders).takeIf { folders.size > 1 },
            ),
        )
    }

    private fun createOrder() = OrderBy.Popular(context, OrderBy.restore(preferences.localOrder.get()))

    private fun saveOrder(filters: FilterList, isRemembered: Boolean) {
        val order = filters.firstInstanceOrNull<OrderBy>()?.state
        preferences.localOrder.set(if (isRemembered) OrderBy.save(order) else "")
    }

    private fun readContents(manga: LocalMangaFolder): LocalContents {
        val files = manga.directory.file?.let { fileSystem.listManga(manga.url, it) }.orEmpty()
        return LocalContents.read(files, contentsIndex, ::listFolder)
    }

    private fun listFolder(folder: LocalFile) = folder.file?.let(fileSystem::list).orEmpty()

    /** How large the manga is with everything in its folder. Takes longer the first time. */
    suspend fun sizeOf(manga: LocalMangaFolder): Long = withContext(Dispatchers.IO) { readContents(manga).size }

    /** How large each chapter or video is, by its url. */
    suspend fun getChapterSizes(mangaUrl: String): Map<String, Long> = withContext(Dispatchers.IO) {
        val files = fileSystem.getFilesInMangaDirectory(mangaUrl).filterNot { it.isHidden }
        val (archives, loose) = files.filterNot { it.isDirectory }
            .partition { Archive.isSupported(it) || it.extension.equals("epub", ignoreCase = true) }
        val readers = Dispatchers.IO.limitedParallelism(8)
        val folders = files.filter { it.isDirectory }
            .map { async(readers) { it.name to LocalContents.sizeOf(it, contentsIndex, ::listFolder) } }
            .awaitAll()
        buildMap {
            (archives + loose).forEach { put("$mangaUrl/${it.name}", it.size) }
            folders.forEach { (name, size) -> put("$mangaUrl/$name", size) }
            put("$mangaUrl/${LocalMangaUrl.LOOSE_PAGES}", loose.sumOf { it.size })
        }
    }

    /** All manga as they were when the first page was opened, so that none is repeated or missed in the next ones. */
    private inner class Snapshot {
        private val folders = fileSystem.getMangaFolders()
        private val added = addedDates.update(folders, System.currentTimeMillis())
        private val contents = ConcurrentHashMap<String, LocalContents>()
        private val covers = ConcurrentHashMap<String, Boolean>()

        suspend fun find(query: String, filters: FilterList, isLatest: Boolean): List<LocalMangaFolder> {
            val now = System.currentTimeMillis()
            val changedSince = if (isLatest) now - LATEST_THRESHOLD else 0
            val addedSince = filters.firstInstanceOrNull<AddedFilter>()?.selected?.since(now)
            val folderFilter = filters.firstInstanceOrNull<FolderFilter>()
            var found = folders.filter {
                it.directory.lastModified >= changedSince &&
                    (query.isBlank() || it.title.contains(query, ignoreCase = true)) &&
                    (addedSince == null || added.getValue(it.url) >= addedSince) &&
                    (folderFilter == null || folderFilter.matches(LocalMangaUrl.parse(it.url)?.first))
            }

            filters.firstInstanceOrNull<CoverFilter>()?.selected?.exists?.let { exists ->
                found.readAll(covers) { coverManager.findAddress(it) != null }
                found = found.filter { covers[it.url] == exists }
            }

            val content = filters.firstInstanceOrNull<ContentFilter>()?.selected ?: ContentFilter.Content.ANY
            val order = filters.firstInstanceOrNull<OrderBy>()?.state ?: OrderBy.DEFAULT
            if (content != ContentFilter.Content.ANY || order.index == OrderBy.SIZE) {
                found.readAll(contents, ::readContents)
                found = found.filter { contents[it.url]?.matches(content) != false }
            }

            val byTitle = compareBy(String.CASE_INSENSITIVE_ORDER) { manga: LocalMangaFolder -> manga.title }
            val comparator: Comparator<LocalMangaFolder> = when (order.index) {
                OrderBy.CHANGED -> compareBy { it.directory.lastModified }
                OrderBy.ADDED -> compareBy { added.getValue(it.url) }
                OrderBy.SIZE -> compareBy { contents[it.url]?.size ?: 0 }
                else -> byTitle
            }
            // Those that are equal stay in the order of their titles either way
            return found.sortedWith((if (order.ascending) comparator else comparator.reversed()).then(byTitle))
        }

        /** Looks at several manga at once, as each has to wait for the storage. */
        private suspend fun <T : Any> List<LocalMangaFolder>.readAll(
            known: MutableMap<String, T>,
            read: (LocalMangaFolder) -> T,
        ) = coroutineScope {
            val readers = Dispatchers.IO.limitedParallelism(8)
            filter { it.url !in known }.map { manga -> async(readers) { known[manga.url] = read(manga) } }.awaitAll()
        }

        private fun LocalContents.matches(content: ContentFilter.Content) = when (content) {
            ContentFilter.Content.ANY -> true
            ContentFilter.Content.FOLDERS -> hasFolders
            ContentFilter.Content.ARCHIVES -> hasArchives
            ContentFilter.Content.VIDEOS -> hasVideos
            ContentFilter.Content.LOOSE_PAGES -> hasLoosePages
        }
    }

    // Unused stuff
    override suspend fun getPageList(chapter: SChapter): List<Page> = throw UnsupportedOperationException("Unused")

    fun getFormat(chapter: SChapter): Format {
        try {
            return fileSystem.getChapterFile(chapter.url)
                ?.let(Format.Companion::valueOf)
                ?: throw Exception(context.stringResource(MR.strings.chapter_not_found))
        } catch (e: Format.UnknownFormatException) {
            throw Exception(context.stringResource(MR.strings.local_invalid_format))
        } catch (e: Exception) {
            throw e
        }
    }

    private fun addCover(chapter: SChapter, manga: SManga): UniFile? {
        return try {
            when (val format = getFormat(chapter)) {
                is Format.Directory -> {
                    val entry = format.file.listFiles()
                        ?.sortedWith { f1, f2 ->
                            f1.name.orEmpty().compareToCaseInsensitiveNaturalOrder(
                                f2.name.orEmpty(),
                            )
                        }
                        ?.find {
                            !it.isDirectory && !VideoUtil.isVideo(it.name) &&
                                ImageUtil.isImage(it.name) { it.openInputStream() }
                        }

                    if (entry != null) {
                        coverManager.add(manga, entry.openInputStream())
                    } else {
                        format.file.listFiles().orEmpty()
                            .filter { !it.isDirectory && VideoUtil.isVideo(it.name) }
                            .minWithOrNull { f1, f2 ->
                                f1.name.orEmpty().compareToCaseInsensitiveNaturalOrder(f2.name.orEmpty())
                            }
                            ?.let(::getVideoFrame)
                            ?.let { coverManager.add(manga, it) }
                    }
                }
                is Format.Archive -> {
                    format.file.archiveReader(context).use { reader ->
                        val entry = reader.useEntries { entries ->
                            entries
                                .sortedWith { f1, f2 -> f1.name.compareToCaseInsensitiveNaturalOrder(f2.name) }
                                .find {
                                    it.isFile && !VideoUtil.isVideo(it.name) &&
                                        ImageUtil.isImage(it.name) { reader.getInputStream(it.name)!! }
                                }
                        }

                        entry?.let { coverManager.add(manga, reader.getInputStream(it.name)!!) }
                    }
                }
                is Format.Epub -> {
                    format.file.epubReader(context).use { epub ->
                        val entry = epub.getImagesFromPages().firstOrNull()

                        entry?.let { coverManager.add(manga, epub.getInputStream(it)!!) }
                    }
                }
                is Format.Video -> getVideoFrame(format.file)?.let { coverManager.add(manga, it) }
            }
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e) { "Error adding a cover for ${manga.title}" }
            null
        }
    }

    /** An image from the start of the video, for when there's nothing else to use as the cover. */
    private fun getVideoFrame(file: UniFile): InputStream? {
        val frame = VideoFrame.read(context, file.uri).image ?: return null
        val output = ByteArrayOutputStream()
        frame.compress(Bitmap.CompressFormat.JPEG, 90, output)
        return output.toByteArray().inputStream()
    }

    companion object {
        const val ID = 0L
        const val HELP_URL = "https://mihon.app/docs/guides/local-source/"

        private const val PAGE_SIZE = 60

        private val LATEST_THRESHOLD = 7.days.inWholeMilliseconds
    }
}

fun Manga.isLocal(): Boolean = source == LocalSource.ID

fun Source.isLocal(): Boolean = id == LocalSource.ID

fun DomainSource.isLocal(): Boolean = id == LocalSource.ID

private inline fun <reified T> FilterList.firstInstanceOrNull(): T? = firstOrNull { it is T } as T?

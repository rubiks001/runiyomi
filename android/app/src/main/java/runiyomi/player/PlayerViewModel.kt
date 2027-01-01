package runiyomi.player

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import eu.kanade.domain.source.interactor.GetIncognitoState
import eu.kanade.domain.track.interactor.TrackChapter
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import runiyomi.local.ManageLocalManga
import runiyomi.stats.ReadingLog
import runiyomi.trash.Trash
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.service.getChapterSort
import tachiyomi.domain.history.interactor.UpsertHistory
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.io.PhoneVideos
import tachiyomi.source.local.isLocal
import java.util.Locale
import kotlin.time.Clock

/**
 * Plays the episodes of a series, or a single clip from a chapter.
 *
 * It holds the player itself, so that turning the phone or making the window small doesn't interrupt the video.
 */
@OptIn(UnstableApi::class)
@AssistedInject
class PlayerViewModel(
    @Assisted private val savedState: SavedStateHandle,
    @AppCoroutineScope private val appScope: CoroutineScope,
    context: Context,
    val preferences: PlayerPreferences,
    private val readerPreferences: ReaderPreferences,
    private val episodes: Episodes,
    private val positions: EpisodePositions,
    private val getManga: GetManga,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val updateChapter: UpdateChapter,
    private val upsertHistory: UpsertHistory,
    private val readingLog: ReadingLog,
    private val getIncognitoState: GetIncognitoState,
    private val trackPreferences: TrackPreferences,
    private val trackChapter: TrackChapter,
    private val libraryPreferences: LibraryPreferences,
    private val manageLocalManga: ManageLocalManga,
    private val phoneVideos: PhoneVideos,
    private val trash: Trash,
) : ViewModel(), Player.Listener {

    @AssistedFactory
    @ViewModelAssistedFactoryKey(PlayerViewModel::class)
    @ContributesIntoMap(AppScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): PlayerViewModel {
            return create(extras.createSavedStateHandle())
        }

        fun create(@Assisted savedState: SavedStateHandle): PlayerViewModel
    }

    /** What to open. A clip isn't part of the list of episodes and has no progress of its own. */
    sealed interface Request {
        data class Chapter(val mangaId: Long, val chapterId: Long) : Request
        data class Clip(
            val uri: Uri,
            val title: String,
            val position: Long,
            /** What the file is called. Null if there's only a copy of it that the app made to play it. */
            val fileName: String?,
            val canRemove: Boolean,
        ) : Request
    }

    /** What happened to the video's file, or has to happen outside of the player. */
    sealed interface Event {
        /** Android deletes the video itself and wants to ask the user. Needs [onAndroidAnswered]. */
        data class AskAndroid(val request: IntentSender) : Event

        /** The chapter that is being read has the clip, so the reader has to delete it. */
        data class RemoveClip(val toTrash: Boolean) : Event
        data class Removed(val toTrash: Boolean, val isOnPhone: Boolean, val isLast: Boolean) : Event
        data object RemovingFailed : Event
    }

    /** A soundtrack or subtitles that can be picked. */
    class Track(
        internal val group: TrackGroup,
        internal val index: Int,
        internal val language: String?,
        /** Null if the video doesn't say anything about it. */
        val name: String?,
        val isSelected: Boolean,
        val isSupported: Boolean,
    )

    sealed interface SleepTimer {
        data object EndOfEpisode : SleepTimer
        data class At(val minutes: Int, val elapsedRealtime: Long) : SleepTimer
    }

    data class State(
        val manga: Manga? = null,
        val title: String = "",
        val current: Episode? = null,
        val isClip: Boolean = false,
        val isBookmarked: Boolean = false,
        val episodes: List<Episode> = emptyList(),
        val isLoading: Boolean = true,
        /** Whether it plays, or will as soon as it's loaded. */
        val isPlaying: Boolean = false,
        val isEnded: Boolean = false,
        val hasFailed: Boolean = false,
        val duration: Long = 0,
        /** Width divided by height, null until it's known. */
        val ratio: Float? = null,
        val isMuted: Boolean = true,
        val speed: Int = 100,
        val isHoldingSpeed: Boolean = false,
        val isRepeating: Boolean = false,
        val soundTracks: List<Track> = emptyList(),
        val subtitleTracks: List<Track> = emptyList(),
        val isSoundUnsupported: Boolean = false,
        val sleepTimer: SleepTimer? = null,
        /** Seconds until the next episode starts by itself. */
        val nextIn: Int? = null,
        /** Set if this isn't something to watch after all, so the reader has to open it. */
        val chapterToRead: Request.Chapter? = null,
        val couldNotOpen: Boolean = false,
        /** Whether the video's real file can be deleted. */
        val canRemove: Boolean = false,
        /** Whether Android found the video, so it goes to the phone's own trash instead of Runiyomi's. */
        val isOnPhone: Boolean = false,
    ) {
        private val position = episodes.indexOfFirst { it.key == current?.key }
        val previous = if (position > 0) episodes[position - 1] else null
        val next = if (position >= 0) episodes.getOrNull(position + 1) else null
    }

    val state: StateFlow<State>
        field = MutableStateFlow(State(speed = preferences.speed.get(), isMuted = !preferences.startsWithSound()))

    /** In milliseconds. On its own as it changes all the time. */
    val position: StateFlow<Long>
        field = MutableStateFlow(0L)

    val player: ExoPlayer = ExoPlayer
        .Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setHandleAudioBecomingNoisy(true)
        .build()

    private val context = context.applicationContext

    private val eventChannel = Channel<Event>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    private var removal: Job? = null

    /** What Android is asking the user about. */
    private var askedAbout: Pair<Episode, Boolean>? = null

    private var request: Request? = null
    private var isIncognito = false

    /** With the progress made since they were loaded. */
    private val chapters = mutableMapOf<Long, Chapter>()

    private var openJob: Job? = null
    private var ticker: Job? = null
    private var countdown: Job? = null
    private var lastSave = 0L
    private var lastTick = 0L
    private var playedMillis = 0L
    private var isWithoutSubtitleFiles = false

    // Serializes the progress writes, which outlive the player, so they are applied in order
    private val progressWrites = Mutex()

    init {
        player.addListener(this)
        applySound()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !preferences.showSubtitles.get())
            .setPreferredTextLanguage(preferences.subtitleLanguage.get().ifEmpty { null })
            .setPreferredAudioLanguage(preferences.soundLanguage.get().ifEmpty { null })
            .setSelectUndeterminedTextLanguage(true)
            .build()
        player.setPlaybackSpeed(preferences.speed.get() / 100f)
        requestFrom(savedState)?.let(::open)
        // Something was put back
        trash.taken.drop(1)
            .onEach { if (removal?.isActive != true) state.value.current?.let { loadEpisodes(it.chapterId) } }
            .launchIn(viewModelScope)
    }

    // region Opening

    private fun requestFrom(saved: SavedStateHandle): Request? {
        val clip = saved.get<String>(EXTRA_CLIP)
        if (clip != null) {
            return Request.Clip(
                uri = clip.toUri(),
                title = saved.get<String>(EXTRA_TITLE).orEmpty(),
                position = saved.get<Long>(EXTRA_POSITION) ?: 0L,
                fileName = saved.get<String>(EXTRA_FILE_NAME),
                canRemove = saved.get<Boolean>(EXTRA_CAN_REMOVE) == true,
            )
        }
        val mangaId = saved.get<Long>(EXTRA_MANGA) ?: return null
        return Request.Chapter(mangaId, saved.get<Long>(EXTRA_CHAPTER) ?: return null)
    }

    /** Called when something else is opened while the player is still there, e.g. as a small window. */
    fun openAgain(intent: Intent) {
        val extras = intent.extras ?: return

        @Suppress("DEPRECATION")
        val saved = SavedStateHandle(extras.keySet().associateWith { extras.get(it) })
        val request = requestFrom(saved) ?: return
        if (request == this.request && !state.value.hasFailed) return
        listOf(
            EXTRA_CLIP,
            EXTRA_TITLE,
            EXTRA_POSITION,
            EXTRA_FILE_NAME,
            EXTRA_CAN_REMOVE,
            EXTRA_MANGA,
            EXTRA_CHAPTER,
            EXTRA_FILE,
        ).forEach { key ->
            savedState[key] = saved.get<Any>(key)
        }
        open(request)
    }

    private fun open(request: Request) {
        leaveEpisode()
        this.request = request
        openJob?.cancel()
        chapters.clear()
        state.update {
            State(speed = it.speed, isMuted = it.isMuted, sleepTimer = it.sleepTimer)
        }
        openJob = viewModelScope.launch {
            try {
                when (request) {
                    is Request.Clip -> openClip(request)
                    is Request.Chapter -> openChapter(request)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                state.update { it.copy(couldNotOpen = true) }
            }
        }
    }

    private fun openClip(clip: Request.Clip) {
        state.update { it.copy(isClip = true, title = clip.title, canRemove = clip.canRemove) }
        play(Episode(-1, "", "", clip.fileName.orEmpty(), clip.uri, emptyList()), clip.position)
    }

    private suspend fun openChapter(request: Request.Chapter) {
        val manga = getManga.await(request.mangaId) ?: error("There's no manga ${request.mangaId}")
        val all = getChaptersByMangaId.await(manga.id)
        val chapter = all.find { it.id == request.chapterId } ?: error("There's no chapter ${request.chapterId}")
        val found = if (manga.isLocal()) episodes.ofChapter(chapter) else emptyList()
        if (found.isEmpty()) {
            // The file may only be out of reach, which the reader explains
            state.update { it.copy(chapterToRead = request) }
            return
        }
        isIncognito = getIncognitoState.await(manga.source)
        all.associateByTo(chapters) { it.id }
        val isOnPhone = episodes.isOnPhone(manga.url)
        state.update {
            it.copy(
                manga = manga,
                title = manga.title,
                episodes = found,
                // Before Android 11 there's no good way to ask for it
                canRemove = !isOnPhone || Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
                isOnPhone = isOnPhone,
            )
        }

        // What was playing when Android closed the app, or where the user left off
        val current = found.find { it.fileName == savedState.get<String>(EXTRA_FILE) }
            ?: found.find { it.fileName == positions.get(chapter.url)?.fileName }
            ?: found.getOrNull(chapter.lastPageRead).takeIf { found.size > 1 && !chapter.read }
            ?: found.first()
        play(current)

        // The video doesn't have to wait for the other episodes
        val list = episodes.ofAll(manga.url, getChaptersToWatch(manga, all, chapter))
        state.update { it.copy(episodes = list) }
    }

    /** Follows the same settings as the reader for what comes next. */
    private fun getChaptersToWatch(manga: Manga, all: List<Chapter>, opened: Chapter): List<Chapter> {
        val skipRead = readerPreferences.skipRead.get()
        val skipFiltered = readerPreferences.skipFiltered.get()
        fun isSkipped(chapter: Chapter) = (skipRead && chapter.read) ||
            (
                skipFiltered && (
                    (manga.unreadFilterRaw == Manga.CHAPTER_SHOW_READ && !chapter.read) ||
                        (manga.unreadFilterRaw == Manga.CHAPTER_SHOW_UNREAD && chapter.read) ||
                        (manga.bookmarkedFilterRaw == Manga.CHAPTER_SHOW_BOOKMARKED && !chapter.bookmark) ||
                        (manga.bookmarkedFilterRaw == Manga.CHAPTER_SHOW_NOT_BOOKMARKED && chapter.bookmark)
                    )
                )
        return all.filter {
            it.id == opened.id || !isSkipped(it)
        }.sortedWith(getChapterSort(manga, sortDescending = false))
    }

    private fun getStart(episode: Episode): Long {
        val chapter = chapters[episode.chapterId] ?: return 0
        if (episode.isWholeChapter) return chapter.lastPageRead * 1000L
        return positions.get(chapter.url)?.takeIf { it.fileName == episode.fileName }?.let { it.seconds * 1000L } ?: 0
    }

    // endregion

    // region Playing

    private fun play(episode: Episode, start: Long = getStart(episode)) {
        stopCountdown()
        isWithoutSubtitleFiles = false
        if (!state.value.isClip) {
            savedState[EXTRA_CHAPTER] = episode.chapterId
            savedState[EXTRA_FILE] = episode.fileName
            request = (request as? Request.Chapter)?.copy(chapterId = episode.chapterId)
        }
        position.value = start
        state.update {
            it.copy(
                current = episode,
                isBookmarked = chapters[episode.chapterId]?.bookmark == true,
                isEnded = false,
                hasFailed = false,
                duration = 0,
                soundTracks = emptyList(),
                subtitleTracks = emptyList(),
                isSoundUnsupported = false,
            )
        }
        load(episode, start)
        player.playWhenReady = true
    }

    private fun load(episode: Episode, start: Long) {
        val subtitles = if (isWithoutSubtitleFiles) emptyList() else episode.subtitles
        val item = MediaItem.Builder()
            .setUri(episode.uri)
            .setSubtitleConfigurations(
                subtitles.mapIndexed { index, file ->
                    MediaItem.SubtitleConfiguration.Builder(file.uri)
                        .setMimeType(file.mimeType)
                        .setLanguage(file.language)
                        .setLabel(file.label)
                        // The user put it there to see it
                        .setSelectionFlags(if (index == 0) C.SELECTION_FLAG_DEFAULT else 0)
                        .build()
                },
            )
            .build()
        player.setMediaItem(item, start)
        player.prepare()
    }

    fun switchTo(episode: Episode) {
        if (episode.key == state.value.current?.key && !state.value.hasFailed) return
        leaveEpisode()
        play(episode)
    }

    fun playNext() {
        state.value.next?.let(::switchTo)
    }

    fun playPrevious() {
        state.value.previous?.let(::switchTo)
    }

    fun togglePlaying() = if (state.value.isPlaying) pause() else resume()

    fun resume() {
        stopCountdown()
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        player.play()
    }

    fun pause() {
        player.pause()
        saveProgress()
    }

    fun retry() {
        val episode = state.value.current ?: return request?.let(::open) ?: Unit
        play(episode, position.value)
    }

    /** @param millis where to go. Past the end is the end. */
    fun seekTo(millis: Long) {
        stopCountdown()
        val end = state.value.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = millis.coerceIn(0, end)
        player.seekTo(target)
        position.value = target
    }

    fun seekBy(millis: Long) = seekTo(position.value + millis)

    fun setSpeed(percent: Int) {
        preferences.speed.set(percent)
        state.update { it.copy(speed = percent) }
        if (!state.value.isHoldingSpeed) player.setPlaybackSpeed(percent / 100f)
    }

    /** Plays faster for as long as a finger is on the screen. */
    fun holdSpeed(isHolding: Boolean) {
        if (state.value.isHoldingSpeed == isHolding) return
        state.update { it.copy(isHoldingSpeed = isHolding) }
        player.setPlaybackSpeed((if (isHolding) preferences.holdSpeed.get() else state.value.speed) / 100f)
    }

    fun toggleRepeating() {
        val isRepeating = !state.value.isRepeating
        state.update { it.copy(isRepeating = isRepeating) }
        applyRepeating()
    }

    private fun applyRepeating() {
        val isShortClip = state.value.isClip &&
            readerPreferences.videoRepeatShort.get() &&
            player.duration in 1..SHORT_CLIP_MILLIS
        val repeats = state.value.isRepeating || isShortClip
        player.repeatMode = if (repeats) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    fun setSleepTimer(timer: SleepTimer?) = state.update { it.copy(sleepTimer = timer) }

    fun setSleepMinutes(minutes: Int) {
        setSleepTimer(SleepTimer.At(minutes, SystemClock.elapsedRealtime() + minutes * 60_000L))
    }

    private fun startCountdown() {
        countdown?.cancel()
        countdown = viewModelScope.launch {
            for (seconds in NEXT_SECONDS downTo 1) {
                state.update { it.copy(nextIn = seconds) }
                delay(1000)
            }
            playNext()
        }
    }

    fun stopCountdown() {
        countdown?.cancel()
        countdown = null
        state.update { if (it.nextIn == null) it else it.copy(nextIn = null) }
    }

    // endregion

    // region Sound and subtitles

    fun setMuted(isMuted: Boolean) {
        if (state.value.isMuted == isMuted) return
        state.update { it.copy(isMuted = isMuted) }
        preferences.isSoundOn.set(!isMuted)
        applySound()
    }

    private fun applySound() {
        val isMuted = state.value.isMuted
        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        // A silent video shouldn't stop the music the user is listening to
        player.setAudioAttributes(attributes, !isMuted)
        player.volume = if (isMuted) 0f else 1f
    }

    /** @param track null for no subtitles. */
    fun selectSubtitles(track: Track?) {
        preferences.showSubtitles.set(track != null)
        track?.language?.let(preferences.subtitleLanguage::set)
        select(C.TRACK_TYPE_TEXT, track)
    }

    fun selectSound(track: Track) {
        track.language?.let(preferences.soundLanguage::set)
        select(C.TRACK_TYPE_AUDIO, track)
    }

    private fun select(type: Int, track: Track?) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(type, track == null)
            .clearOverridesOfType(type)
            .setPreferredTextLanguage(preferences.subtitleLanguage.get().ifEmpty { null })
            .setPreferredAudioLanguage(preferences.soundLanguage.get().ifEmpty { null })
            .apply { if (track != null) addOverride(TrackSelectionOverride(track.group, track.index)) }
            .build()
    }

    private fun Tracks.ofType(type: Int): List<Track> {
        return groups.filter { it.type == type }.flatMap { group ->
            List(group.length) { index ->
                val format = group.getTrackFormat(index)
                Track(
                    group = group.mediaTrackGroup,
                    index = index,
                    language = format.language?.takeIf { it != C.LANGUAGE_UNDETERMINED },
                    name = format.describe(),
                    isSelected = group.isTrackSelected(index),
                    isSupported = group.isTrackSupported(index),
                )
            }
        }
    }

    private fun Format.describe(): String? {
        val language = language?.takeIf { it != C.LANGUAGE_UNDETERMINED }
            ?.let { Locale.forLanguageTag(it).displayName }
        val label = label?.takeIf {
            !it.equals(language, ignoreCase = true) &&
                !it.equals(this.language, ignoreCase = true)
        }
        return listOfNotNull(language, label).joinToString(" · ").ifEmpty { null }
    }

    // endregion

    // region What the player tells

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = showPlaying()

    private fun showPlaying() {
        val isPlaying = player.playWhenReady &&
            player.playbackState != Player.STATE_ENDED &&
            player.playbackState != Player.STATE_IDLE
        state.update { it.copy(isPlaying = isPlaying) }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        ticker?.cancel()
        if (!isPlaying) return
        lastTick = SystemClock.elapsedRealtime()
        ticker = viewModelScope.launch {
            while (true) {
                tick()
                delay(TICK_MILLIS)
            }
        }
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        playedMillis += now - lastTick
        lastTick = now
        position.value = player.currentPosition
        if (now - lastSave > SAVE_MILLIS) saveProgress()
        val timer = state.value.sleepTimer
        if (timer is SleepTimer.At && now >= timer.elapsedRealtime) {
            setSleepTimer(null)
            pause()
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        showPlaying()
        when (playbackState) {
            Player.STATE_BUFFERING -> state.update { it.copy(isLoading = true, isEnded = false) }
            Player.STATE_READY -> {
                state.update {
                    it.copy(
                        isLoading = false,
                        isEnded = false,
                        duration =
                        player.duration.takeIf { d -> d != C.TIME_UNSET } ?: 0,
                    )
                }
                applyRepeating()
            }
            Player.STATE_ENDED -> onEnded()
            Player.STATE_IDLE -> state.update { it.copy(isLoading = false) }
        }
    }

    private fun onEnded() {
        state.update { it.copy(isLoading = false, isEnded = true) }
        position.value = state.value.duration
        saveProgress(hasEnded = true)
        if (state.value.sleepTimer == SleepTimer.EndOfEpisode) {
            setSleepTimer(null)
        } else if (preferences.autoNext.get() && state.value.next != null) {
            startCountdown()
        }
    }

    override fun onVideoSizeChanged(videoSize: VideoSize) {
        if (videoSize.width == 0 || videoSize.height == 0) return
        state.update { it.copy(ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height) }
    }

    override fun onTracksChanged(tracks: Tracks) {
        if (tracks.isEmpty) return
        state.update {
            it.copy(
                soundTracks = tracks.ofType(C.TRACK_TYPE_AUDIO),
                subtitleTracks = tracks.ofType(C.TRACK_TYPE_TEXT).filter(Track::isSupported),
                isSoundUnsupported = !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO),
                // Otherwise there'd be sound with a black screen
                hasFailed = !tracks.isTypeSupported(C.TRACK_TYPE_VIDEO),
            )
        }
        if (state.value.hasFailed) player.pause()
    }

    override fun onPlayerError(error: PlaybackException) {
        logcat(LogPriority.ERROR, error)
        val episode = state.value.current
        if (episode != null && episode.subtitles.isNotEmpty() && !isWithoutSubtitleFiles) {
            // A broken subtitle file shouldn't keep the video from playing
            isWithoutSubtitleFiles = true
            load(episode, position.value)
            return
        }
        state.update { it.copy(hasFailed = true, isLoading = false) }
    }

    // endregion

    // region Progress

    private fun saveProgress(hasEnded: Boolean = false) {
        lastSave = SystemClock.elapsedRealtime()
        val episode = state.value.current ?: return
        val chapter = chapters[episode.chapterId] ?: return
        val duration = state.value.duration
        if (isIncognito || state.value.hasFailed || duration <= 0) return

        val seconds = (position.value / 1000).toInt()
        val progress = getProgress(
            episode = episode,
            seconds = seconds,
            isWatched = hasEnded || isWatched(position.value, duration, preferences.watchedAt.get()),
            following = state.value.next?.takeIf { it.chapterId == episode.chapterId }?.fileName,
        )
        if (!episode.isWholeChapter) positions.set(chapter.url, progress.position)
        val updated = chapter.copy(lastPageRead = progress.lastPageRead, read = chapter.read || progress.isChapterRead)
        if (updated == chapter) return
        chapters[chapter.id] = updated
        write {
            updateChapter.await(
                ChapterUpdate(updated.id) {
                    read = updated.read
                    lastPageRead = updated.lastPageRead
                },
            )
            if (updated.read && !chapter.read) onChapterRead(updated)
        }
    }

    private suspend fun onChapterRead(chapter: Chapter) {
        val isMarkingDuplicates = LibraryPreferences.MARK_DUPLICATE_CHAPTER_READ_EXISTING in
            libraryPreferences.markDuplicateReadChapterAsRead.get()
        if (isMarkingDuplicates && chapter.isRecognizedNumber) {
            val duplicates = getChaptersByMangaId.await(chapter.mangaId)
                .filter { !it.read && it.chapterNumber == chapter.chapterNumber }
            updateChapter.awaitAll(duplicates.map { ChapterUpdate(it.id) { read = true } })
        }
        // Not part of the writes, as it waits for the network
        if (trackPreferences.autoUpdateTrack.get()) {
            appScope.launch { trackChapter.await(context, chapter.mangaId, chapter.chapterNumber) }
        }
    }

    /** Finishes even if the player is closed. */
    private fun write(block: suspend () -> Unit) {
        appScope.launch(Dispatchers.Main.immediate) {
            progressWrites.withLock {
                try {
                    withContext(Dispatchers.IO) { block() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e)
                }
            }
        }
    }

    /** Saves the progress and the time spent, as the user goes elsewhere. */
    private fun leaveEpisode() {
        if (state.value.current == null) return
        if (!state.value.isEnded) saveProgress()
        val chapterId = state.value.current?.chapterId ?: return
        val played = playedMillis
        playedMillis = 0
        if (played == 0L || isIncognito || state.value.isClip) return
        val now = Clock.System.now()
        val mangaId = chapters[chapterId]?.mangaId
        write {
            upsertHistory.await(HistoryUpdate(chapterId, now, played))
            if (mangaId != null) readingLog.add(mangaId, chapterId, now, played)
        }
    }

    fun onLeft() {
        stopCountdown()
        player.pause()
        leaveEpisode()
    }

    fun toggleBookmark() {
        val chapter = state.value.current?.let { chapters[it.chapterId] } ?: return
        val updated = chapter.copy(bookmark = !chapter.bookmark)
        chapters[chapter.id] = updated
        state.update { it.copy(isBookmarked = updated.bookmark) }
        write { updateChapter.await(ChapterUpdate(updated.id) { bookmark = updated.bookmark }) }
    }

    // endregion

    // region The file itself

    suspend fun readDetails(): VideoDetails? {
        val episode = state.value.current ?: return null
        val file = VideoDetails.read(context, episode.uri)
        val size = player.videoSize
        // A clip may play from a copy with a name and place that say nothing to the user
        val isCopy = state.value.isClip && file.name != episode.fileName
        val name = if (isCopy) episode.fileName.ifEmpty { null } else file.name ?: episode.fileName
        return file.copy(
            name = name,
            modified = if (isCopy) 0 else file.modified,
            folder = if (isCopy) null else file.folder,
            seconds = state.value.duration / 1000,
            width = size.width,
            height = size.height,
            type = describeType(name, player.videoFormat?.sampleMimeType),
        )
    }

    /**
     * Deletes the real file of what is playing, and goes on with the next one.
     * Only call this once the user has chosen it, and for good only once they have confirmed it too.
     */
    fun remove(toTrash: Boolean) {
        val episode = state.value.current ?: return
        if (!state.value.canRemove || removal?.isActive == true) return
        pause()
        stopCountdown()
        removal = viewModelScope.launch {
            when {
                state.value.isClip -> eventChannel.send(Event.RemoveClip(toTrash))
                state.value.isOnPhone -> {
                    val request = withContext(Dispatchers.IO) {
                        phoneVideos.requestRemoval(episode.uri.path.orEmpty(), toTrash)
                    }
                    askedAbout = (episode to toTrash).takeIf { request != null }
                    eventChannel.send(if (request != null) Event.AskAndroid(request) else Event.RemovingFailed)
                }
                else -> takeAway(episode, toTrash) { manga, chapter ->
                    if (episodes.isWholeChapter(episode)) {
                        manageLocalManga.deleteChapters(manga, listOf(chapter), toTrash) == 0
                    } else {
                        manageLocalManga.deletePages(manga, chapter.url, listOf(episode.fileName), toTrash)
                    }
                }
            }
        }
    }

    /** @param isRemoved whether the user agreed, in which case the file is gone already. */
    fun onAndroidAnswered(isRemoved: Boolean) {
        val (episode, toTrash) = askedAbout ?: return
        askedAbout = null
        if (!isRemoved) return
        removal = viewModelScope.launch {
            takeAway(episode, toTrash) { _, chapter ->
                manageLocalManga.forgetChapters(listOf(chapter))
                true
            }
        }
    }

    private suspend fun takeAway(episode: Episode, toTrash: Boolean, remove: suspend (Manga, Chapter) -> Boolean) {
        val manga = state.value.manga ?: return
        val chapter = chapters[episode.chapterId] ?: return
        val following = state.value.next ?: state.value.previous
        val stoppedAt = position.value
        leaveEpisode()
        player.stop()
        player.clearMediaItems()
        // Finishes even if the player is closed, and after the progress was saved, as the trash keeps that too
        val isRemoved = appScope.async {
            progressWrites.withLock {
                try {
                    withContext(Dispatchers.IO) { remove(manga, chapter) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e)
                    false
                }
            }
        }.await()
        if (!isRemoved) {
            eventChannel.send(Event.RemovingFailed)
            play(episode, stoppedAt)
            player.pause()
            return
        }
        if (following != null) loadEpisodes(following.chapterId)
        val next = state.value.episodes.find { it.key == following?.key && it.key != episode.key }
        eventChannel.send(Event.Removed(toTrash, state.value.isOnPhone, isLast = next == null))
        if (next != null) play(next) else state.update { it.copy(current = null) }
    }

    /** Finds the episodes again after some came or went. */
    private suspend fun loadEpisodes(chapterId: Long) {
        val manga = state.value.manga ?: return
        val all = getChaptersByMangaId.await(manga.id)
        val opened = all.find { it.id == chapterId } ?: return
        all.forEach { if (it.id !in chapters) chapters[it.id] = it }
        val list = episodes.ofAll(manga.url, getChaptersToWatch(manga, all, opened))
        state.update { it.copy(episodes = list) }
    }

    // endregion

    override fun onCleared() {
        leaveEpisode()
        player.removeListener(this)
        player.release()
    }

    companion object {
        const val EXTRA_MANGA = "manga"
        const val EXTRA_CHAPTER = "chapter"
        const val EXTRA_CLIP = "clip"
        const val EXTRA_TITLE = "title"
        const val EXTRA_POSITION = "position"
        const val EXTRA_FILE_NAME = "file_name"
        const val EXTRA_CAN_REMOVE = "can_remove"
        private const val EXTRA_FILE = "file"

        private const val TICK_MILLIS = 250L
        private const val SAVE_MILLIS = 5_000L
        private const val SHORT_CLIP_MILLIS = 60_000L
        private const val NEXT_SECONDS = 5
    }
}

/** @param watchedAt how much has to be seen, in percent. At 100 only the end itself counts. */
internal fun isWatched(position: Long, duration: Long, watchedAt: Int): Boolean {
    return watchedAt < 100 && duration > 0 && position * 100 >= duration * watchedAt
}

/** What to remember about a chapter. */
internal data class Progress(
    val lastPageRead: Int,
    val isChapterRead: Boolean,
    val position: EpisodePositions.Position?,
)

/**
 * A video that is a chapter of its own keeps its position in seconds. A watched one starts over the next time.
 *
 * @param following the file after this one in the same folder.
 */
internal fun getProgress(episode: Episode, seconds: Int, isWatched: Boolean, following: String?): Progress {
    if (episode.isWholeChapter) {
        return Progress(if (isWatched) 0 else seconds, isWatched, null)
    }
    return when {
        !isWatched -> Progress(episode.index, false, EpisodePositions.Position(episode.fileName, seconds))
        following != null -> Progress(episode.index + 1, false, EpisodePositions.Position(following, 0))
        else -> Progress(0, episode.isLastOfChapter, null)
    }
}

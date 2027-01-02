package runiyomi.translate

import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import okio.Buffer
import runiyomi.pages.PagePair
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat

/** Translation in one open reader: whether it's on, what is being translated, and what's in the way. */
class ReaderTranslation(
    private val translator: PageTranslator,
    private val addon: TranslateAddon,
    private val preferences: TranslatePreferences,
    private val mangaId: Long,
    private val scope: CoroutineScope,
) {
    private val mutableIsOn = MutableStateFlow(preferences.isOn(mangaId))
    val isOn: StateFlow<Boolean> = mutableIsOn.asStateFlow()

    private val mutableProblem = MutableStateFlow<TranslateProblem?>(null)

    /** What keeps pages from being translated until something is done about it, or what went wrong with this one. */
    val problem: StateFlow<TranslateProblem?> = mutableProblem.asStateFlow()

    private val current = MutableStateFlow<ReaderPage?>(null)
    private val waiting = MutableStateFlow(emptySet<ReaderPage>())

    /** Whether the page being read is still on its way. */
    val isWorking: StateFlow<Boolean> = combine(isOn, current, waiting, problem) { on, page, pages, trouble -> on && trouble == null && page?.parts().orEmpty().any { it in pages } }
        .stateIn(scope, SharingStarted.WhileSubscribed(), false)

    private var aheadJob: Job? = null
    private var turning: Job? = null

    /** Whether there's nothing left to choose or to download before it can start. */
    val isSetUp get() = addon.isInstalled && preferences.target.get().isNotEmpty()

    init {
        scope.launch {
            if (isOn.value) addon.refresh()
            // A language that was missing may have arrived, here or in the settings
            addon.state.collect { state ->
                val missing = (problem.value as? TranslateProblem.Pack)?.languages ?: return@collect
                if (state != null && state.ready.containsAll(missing)) retry()
            }
        }
    }

    fun turn(on: Boolean) {
        mutableProblem.value = null
        preferences.remember(mangaId, on)
        // The last tap counts, and starting the add-on can take a while
        turning?.cancel()
        turning = scope.launch {
            if (on) addon.refresh()
            mutableIsOn.value = on
            current.value?.let(::onPage)
        }
    }

    fun retry() {
        mutableProblem.value = null
        current.value?.let(::onPage)
    }

    /** Another language or another translator, so what's showing has to be done again. */
    fun restart() {
        if (!isOn.value) return
        mutableIsOn.value = false
        turn(true)
    }

    /** Call when another page is being read. Gets the next ones ready. */
    fun onPage(page: ReaderPage) {
        if (current.value != page) {
            current.value = page
            // That was about the page before
            mutableProblem.update { it?.takeIf(TranslateProblem::stopsAll) }
        }
        aheadJob?.cancel()
        if (!isOn.value) return
        aheadJob = scope.launch {
            val pages = page.chapter.pages.orEmpty()
            for (next in pages.drop(pages.indexOf(page.parts().last()) + 1).take(preferences.ahead.get())) {
                if (next.video != null) continue
                val loader = next.chapter.pageLoader ?: return@launch
                launch { early { withContext(Dispatchers.IO) { loader.loadPage(next) } } }
                launch {
                    early {
                        next.statusFlow.first { it == Page.State.Ready }
                        val image = open(next) ?: return@early
                        if (!ImageUtil.isAnimatedAndSupported(image)) translate(next, image)
                    }
                }
            }
        }
    }

    /** Does [work] for a page that nobody looks at yet. If that fails, for example as its download was deleted, the page says so itself once it's reached. */
    private suspend fun early(work: suspend () -> Unit) = try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e)
    }

    private suspend fun open(page: ReaderPage): Buffer? = withContext(Dispatchers.IO) { page.stream?.invoke()?.use { Buffer().readFrom(it) } }

    private fun rank(page: ReaderPage): Int {
        val now = current.value ?: return page.index
        return nearness(page.index, now.index) + if (page.chapter === now.chapter) 0 else OTHER_CHAPTER
    }

    /** Shows [pages], and shows them again when their translation is there. See [followTranslation]. */
    suspend fun show(pages: List<ReaderPage>, open: suspend () -> List<Buffer>, onError: (Throwable) -> Unit, show: suspend (List<Buffer>) -> Unit) {
        try {
            followTranslation(
                isOn = isOn,
                open = open,
                // Moving pictures stay as they are
                kept = { image -> if (ImageUtil.isAnimatedAndSupported(image)) image else find(image) },
                translate = { image, n -> translate(pages[n], image) },
                show = show,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            onError(e)
        }
    }

    private suspend fun find(image: Buffer): Buffer? = translator.find(image)?.over(image)

    /** Null if it can't be translated. */
    private suspend fun translate(page: ReaderPage, image: Buffer): Buffer? = words(page, image)?.over(image)

    /** The same with its words. Waits while something else has to be done first. */
    private suspend fun words(page: ReaderPage, image: Buffer): TranslatedPage? {
        waiting.update { it + page }
        try {
            while (true) {
                problem.first { it?.stopsAll != true }
                try {
                    val done = translator.translate(image) { rank(page) }
                    // It may have failed before
                    if (page in current.value?.parts().orEmpty()) mutableProblem.update { it?.takeIf(TranslateProblem::stopsAll) }
                    return done
                } catch (e: TranslateProblem) {
                    if (e.stopsAll) {
                        mutableProblem.value = e
                    } else {
                        if (page in current.value?.parts().orEmpty()) mutableProblem.value = e
                        return null
                    }
                }
            }
        } finally {
            waiting.update { it - page }
        }
    }

    /** What a page says, for reading and copying it. Throws the [TranslateProblem] if there is one. */
    suspend fun read(page: ReaderPage): List<Word> {
        addon.state.value ?: addon.refresh()
        val image = try {
            open(page)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e)
            throw TranslateProblem.Other(e.toString())
        } ?: return emptyList()
        return translator.translate(image) { -1 }.words
    }

    /** Both, when two pages are next to each other. */
    private fun ReaderPage.parts() = (this as? PagePair)?.pages ?: listOf(this)

    private companion object {
        const val OTHER_CHAPTER = 1000
    }
}

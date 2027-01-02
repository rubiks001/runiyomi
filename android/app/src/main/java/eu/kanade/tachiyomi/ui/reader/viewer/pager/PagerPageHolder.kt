package eu.kanade.tachiyomi.ui.reader.viewer.pager

import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.view.MotionEvent
import androidx.core.view.isVisible
import eu.kanade.presentation.util.formattedMessage
import eu.kanade.tachiyomi.databinding.ReaderErrorBinding
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.InsertPage
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderPageImageView
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderProgressIndicator
import eu.kanade.tachiyomi.ui.webview.WebViewActivity
import eu.kanade.tachiyomi.widget.ViewPagerAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import logcat.LogPriority
import okio.Buffer
import okio.BufferedSource
import runiyomi.pages.JoinLayout
import runiyomi.pages.PageJoiner
import runiyomi.pages.PagePair
import runiyomi.video.VideoPreview
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR

/**
 * View of the ViewPager that contains a page of a chapter.
 */
@SuppressLint("ViewConstructor")
class PagerPageHolder(
    readerThemedContext: Context,
    val viewer: PagerViewer,
    val page: ReaderPage,
) : ReaderPageImageView(readerThemedContext), ViewPagerAdapter.PositionableView {

    /**
     * Item that identifies this view. Needed by the adapter to not recreate views.
     */
    override val item
        get() = page

    /**
     * Loading progress bar to indicate the current progress.
     */
    private var progressIndicator: ReaderProgressIndicator? = null // = ReaderProgressIndicator(readerThemedContext)

    /**
     * Error layout to show when the image fails to load.
     */
    private var errorLayout: ReaderErrorBinding? = null

    /**
     * The pages to show next to each other, or only the [page].
     */
    private val pages = (page as? PagePair)?.pages ?: listOf(page)

    /**
     * Where the image of the left page ends, from 0 to 1.
     */
    private var middle = 0.5f

    private val scope = MainScope()

    /**
     * Job for loading the page and processing changes to the page's status.
     */
    private var loadJob: Job? = null

    init {
        loadJob = scope.launch { loadPageAndProcessStatus() }
    }

    /**
     * Called when this view is detached from the window. Unsubscribes any active subscription.
     */
    @SuppressLint("ClickableViewAccessibility")
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        // The finger may still have been on a video's controls
        viewer.pager.setGestureDetectorEnabled(true)
        loadJob?.cancel()
        loadJob = null
    }

    private fun initProgressIndicator() {
        if (progressIndicator == null) {
            progressIndicator = ReaderProgressIndicator(context)
            addView(progressIndicator)
        }
    }

    /**
     * Loads the page and processes changes to the page's status.
     *
     * Returns immediately if the page has no PageLoader.
     * Otherwise, this function does not return. It will continue to process status changes until
     * the Job is cancelled.
     */
    private suspend fun loadPageAndProcessStatus() {
        val loader = page.chapter.pageLoader ?: return

        supervisorScope {
            pages.forEach {
                launch(Dispatchers.IO) {
                    loader.loadPage(it)
                }
            }
            val statusFlow = pages.singleOrNull()?.statusFlow
                ?: combine(pages.map { it.statusFlow }, ::getSharedStatus).distinctUntilChanged()
            statusFlow.collectLatest { state ->
                when (state) {
                    Page.State.Queue -> setQueued()
                    Page.State.LoadPage -> setLoading()
                    Page.State.DownloadImage -> {
                        setDownloading()
                        combine(pages.map { it.progressFlow }) { it.average().toInt() }.collectLatest { value ->
                            progressIndicator?.setProgress(value)
                        }
                    }
                    Page.State.Ready -> setImage()
                    is Page.State.Error -> setError(state.error)
                }
            }
        }
    }

    /**
     * Both pages of a pair have to be ready before it can be shown, while one that fails is enough for an error.
     */
    private fun getSharedStatus(states: Array<Page.State>): Page.State {
        return states.firstOrNull { it is Page.State.Error }
            ?: states.firstOrNull { it == Page.State.DownloadImage }
            ?: states.firstOrNull { it != Page.State.Ready }
            ?: Page.State.Ready
    }

    /**
     * Called when the page is queued.
     */
    private fun setQueued() {
        initProgressIndicator()
        progressIndicator?.show()
        removeErrorLayout()
    }

    /**
     * Called when the page is loading.
     */
    private fun setLoading() {
        initProgressIndicator()
        progressIndicator?.show()
        removeErrorLayout()
    }

    /**
     * Called when the page is downloading.
     */
    private fun setDownloading() {
        initProgressIndicator()
        progressIndicator?.show()
        removeErrorLayout()
    }

    /**
     * Called when the page is ready.
     */
    private suspend fun setImage() {
        progressIndicator?.setProgress(0)

        page.video?.let { video ->
            try {
                val (uri, preview) = withContext(Dispatchers.IO) {
                    val uri = video.open()
                    uri to (video.preview ?: VideoPreview.read(context, uri).also { video.preview = it })
                }
                setVideo(video, uri, preview, viewer.readerPreferences.videoConfig(), viewer.activity::openClip) { isTouched ->
                    viewer.pager.setGestureDetectorEnabled(!isTouched)
                }
                removeErrorLayout()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                setError(e)
            }
            return
        }

        val streamFns = pages.map { it.stream ?: return }
        viewer.activity.viewModel.translation.show(
            pages = pages,
            open = { withContext(Dispatchers.IO) { streamFns.map { open -> open().use { Buffer().readFrom(it) } } } },
            onError = ::setError,
            show = ::setImage,
        )
    }

    private suspend fun setImage(buffers: List<Buffer>) {
        try {
            val buffer = withContext(Dispatchers.IO) {
                if (buffers.size > 1) joinPair(buffers) else buffers.single()
            } ?: return
            // Splitting, merging and sampling the background decode the image, which is CPU work
            val (source, isAnimated, background) = withContext(Dispatchers.Default) {
                // Splitting or rotating a moving image would leave only its first frame
                val isAnimated = ImageUtil.isAnimatedAndSupported(buffer)
                val source = if (isAnimated) buffer else process(item, buffer)
                val background = if (!isAnimated && viewer.config.automaticBackground) {
                    ImageUtil.chooseBackground(context, source.peek().inputStream())
                } else {
                    null
                }
                Triple(source, isAnimated, background)
            }
            withContext(Dispatchers.Main) {
                setImage(
                    source,
                    isAnimated,
                    Config(
                        zoomDuration = viewer.config.doubleTapAnimDuration,
                        minimumScaleType = viewer.config.imageScaleType,
                        cropBorders = viewer.config.imageCropBorders,
                        zoomStartPosition = viewer.config.imageZoomType,
                        landscapeZoom = viewer.config.landscapeZoom && page !is PagePair,
                    ),
                )
                if (!isAnimated) {
                    pageBackground = background
                }
                removeErrorLayout()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e)
            withContext(Dispatchers.Main) {
                setError(e)
            }
        }
    }

    /**
     * Returns the image of the pair, or null if its pages can't be next to each other, in which case this view is
     * replaced.
     */
    private suspend fun joinPair(images: List<Buffer>): Buffer? {
        val widePages = pages.zip(images)
            .filter { (_, image) -> ImageUtil.isWideImage(image) || ImageUtil.isAnimatedAndSupported(image) }
            .map { (page, _) -> page }
        if (widePages.isNotEmpty()) {
            withContext(Dispatchers.Main) { viewer.onWidePagesFound(widePages) }
            return null
        }
        val layout = if (viewer is R2LPagerViewer) JoinLayout.RIGHT_FIRST else JoinLayout.LEFT_FIRST
        val joined = PageJoiner.join(
            pages = images.map { image -> { image.peek().inputStream() } },
            layout = layout,
            cropBorders = viewer.config.imageCropBorders,
        )
        middle = joined.plan.places.minOf { it.right }.toFloat() / joined.plan.width
        return joined.image
    }

    /**
     * Returns the page of the pair that was touched, or the only page there is.
     */
    fun getPageAt(event: MotionEvent): ReaderPage {
        if (page !is PagePair) return page
        val isLeft = (getImagePosition(event.x) ?: (event.x / width)) < middle
        return if (isLeft == viewer is R2LPagerViewer) page.second else page.first
    }

    private fun process(page: ReaderPage, imageSource: BufferedSource): BufferedSource {
        // Wide pages already are two pages next to each other
        if (viewer.showsPairs) {
            return imageSource
        }

        if (viewer.config.dualPageRotateToFit) {
            return rotateDualPage(imageSource)
        }

        if (!viewer.config.dualPageSplit) {
            return imageSource
        }

        if (page is InsertPage) {
            return splitInHalf(imageSource)
        }

        val isDoublePage = ImageUtil.isWideImage(imageSource)
        if (!isDoublePage) {
            return imageSource
        }

        onPageSplit(page)

        return splitInHalf(imageSource)
    }

    private fun rotateDualPage(imageSource: BufferedSource): BufferedSource {
        val isDoublePage = ImageUtil.isWideImage(imageSource)
        return if (isDoublePage) {
            val rotation = if (viewer.config.dualPageRotateToFitInvert) -90f else 90f
            ImageUtil.rotateImage(imageSource, rotation)
        } else {
            imageSource
        }
    }

    private fun splitInHalf(imageSource: BufferedSource): BufferedSource {
        var side = when {
            viewer is L2RPagerViewer && page is InsertPage -> ImageUtil.Side.RIGHT
            viewer !is L2RPagerViewer && page is InsertPage -> ImageUtil.Side.LEFT
            viewer is L2RPagerViewer && page !is InsertPage -> ImageUtil.Side.LEFT
            viewer !is L2RPagerViewer && page !is InsertPage -> ImageUtil.Side.RIGHT
            else -> error("We should choose a side!")
        }

        if (viewer.config.dualPageInvert) {
            side = when (side) {
                ImageUtil.Side.RIGHT -> ImageUtil.Side.LEFT
                ImageUtil.Side.LEFT -> ImageUtil.Side.RIGHT
            }
        }

        return ImageUtil.splitInHalf(imageSource, side)
    }

    private fun onPageSplit(page: ReaderPage) {
        val newPage = InsertPage(page)
        viewer.onPageSplit(page, newPage)
    }

    /**
     * Called when the page has an error.
     */
    private fun setError(error: Throwable?) {
        progressIndicator?.hide()
        showErrorLayout(error)
    }

    override fun onImageLoaded() {
        super.onImageLoaded()
        progressIndicator?.hide()
    }

    /**
     * Called when an image fails to decode.
     */
    override fun onImageLoadError(error: Throwable?) {
        super.onImageLoadError(error)
        setError(error)
    }

    /**
     * Called when an image is zoomed in/out.
     */
    override fun onScaleChanged(newScale: Float) {
        super.onScaleChanged(newScale)
        viewer.activity.hideMenu()
    }

    private fun showErrorLayout(error: Throwable?): ReaderErrorBinding {
        if (errorLayout == null) {
            errorLayout = ReaderErrorBinding.inflate(LayoutInflater.from(context), this, true)
            errorLayout?.actionRetry?.viewer = viewer
            errorLayout?.actionRetry?.setOnClickListener {
                pages.filter { it.status is Page.State.Error }.ifEmpty { pages }
                    .forEach { page.chapter.pageLoader?.retryPage(it) }
            }
        }

        val imageUrl = page.imageUrl
        errorLayout?.actionOpenInWebView?.isVisible = imageUrl != null
        if (imageUrl != null) {
            if (imageUrl.startsWith("http", true)) {
                errorLayout?.actionOpenInWebView?.viewer = viewer
                errorLayout?.actionOpenInWebView?.setOnClickListener {
                    val sourceId = viewer.activity.viewModel.getOwner(page.chapter.chapter).second.id

                    val intent = WebViewActivity.newIntent(context, imageUrl, sourceId)
                    context.startActivity(intent)
                }
            }
        }

        errorLayout?.errorMessage?.text = with(context) { error?.formattedMessage }
            ?: context.stringResource(MR.strings.decode_image_error)

        errorLayout?.root?.isVisible = true
        return errorLayout!!
    }

    /**
     * Removes the decode error layout from the holder, if found.
     */
    private fun removeErrorLayout() {
        errorLayout?.root?.isVisible = false
        errorLayout = null
    }
}

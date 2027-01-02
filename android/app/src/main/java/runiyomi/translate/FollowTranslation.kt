package runiyomi.translate

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import okio.Buffer

/**
 * Shows a page, and shows it again when its translation is there or when translation is turned on or off. Returns only
 * when it's cancelled.
 *
 * @param open reads the page's images, which are several when pages are next to each other.
 * @param kept the translation if there already is one. An image that stays as it is comes back as itself.
 * @param translate waits for the translation of an image and gets its place among those of the page. Null when it stays as it is.
 * @param show may use up the images it gets.
 */
suspend fun followTranslation(
    isOn: Flow<Boolean>,
    open: suspend () -> List<Buffer>,
    kept: suspend (Buffer) -> Buffer?,
    translate: suspend (Buffer, Int) -> Buffer?,
    show: suspend (List<Buffer>) -> Unit,
) {
    var showsOriginal = false
    isOn.collectLatest { on ->
        if (!on) {
            if (!showsOriginal) show(open())
            showsOriginal = true
            return@collectLatest
        }
        val images = open()
        val ready = images.map { kept(it) }
        if (null !in ready) {
            val same = images.zip(ready).all { (a, b) -> a === b }
            if (!same || !showsOriginal) {
                showsOriginal = false
                show(ready.map { it!!.copy() })
            }
            showsOriginal = same
            return@collectLatest
        }
        if (!showsOriginal) show(images.map { it.copy() })
        showsOriginal = true
        val translated = coroutineScope {
            images.zip(ready).mapIndexed { n, (image, done) -> async { done ?: translate(image, n) } }.awaitAll()
        }
        if (translated.zip(images).all { (new, old) -> new == null || new === old }) return@collectLatest
        showsOriginal = false
        show(images.zip(translated) { old, new -> (new ?: old).copy() })
    }
}

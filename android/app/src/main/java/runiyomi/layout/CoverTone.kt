package runiyomi.layout

import android.util.LruCache
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.domain.manga.model.Manga
import kotlin.math.abs

/** The colour a cover is remembered by, from which a page's colours are made. */
internal data class CoverTone(val hue: Float, val saturation: Float) {
    fun color(maxSaturation: Float, lightness: Float) =
        Color.hsl(hue, saturation.coerceAtMost(maxSaturation), lightness)
}

/** Null for covers without a colour, such as black and white pages. */
internal fun findTone(pixels: IntArray): CoverTone? {
    val weights = FloatArray(HUES)
    val hues = FloatArray(HUES)
    val saturations = FloatArray(HUES)
    var colorful = 0
    pixels.forEach { pixel ->
        val r = (pixel shr 16 and 0xFF) / 255f
        val g = (pixel shr 8 and 0xFF) / 255f
        val b = (pixel and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val range = max - min
        if (max < 0.15f || range / max < 0.2f) return@forEach
        colorful++
        val hue = 60f * when (max) {
            r -> ((g - b) / range + 6f) % 6f
            g -> (b - r) / range + 2f
            else -> (r - g) / range + 4f
        }
        val lightness = (max + min) / 2
        val saturation = range / (1f - abs(2 * lightness - 1f)).coerceAtLeast(0.01f)
        val bin = (hue / 360f * HUES).toInt().coerceIn(0, HUES - 1)
        val weight = range
        weights[bin] += weight
        hues[bin] += hue * weight
        saturations[bin] += saturation.coerceAtMost(1f) * weight
    }
    // A few coloured dots don't make a cover colourful
    if (pixels.isEmpty() || colorful < pixels.size * 0.06f) return null
    val best = weights.indices.maxBy { weights[it] }
    return CoverTone(hues[best] / weights[best], saturations[best] / weights[best])
}

private const val HUES = 18

private val tones = LruCache<String, List<CoverTone>>(200)

/** Null until the cover is loaded, or if it has no colour. */
@Composable
internal fun rememberCoverTone(manga: Manga): CoverTone? =
    rememberCoverTone(manga, "${manga.id};${manga.thumbnailUrl};${manga.coverLastModified}")

/** @param cover anything the image loader makes a cover of. */
@Composable
internal fun rememberCoverTone(cover: Any, key: String): CoverTone? {
    val context = LocalContext.current
    val tone by produceState(tones[key]?.firstOrNull(), key) {
        tones[key]?.let {
            value = it.firstOrNull()
            return@produceState
        }
        val request = ImageRequest.Builder(context).data(cover).size(64).allowHardware(false).build()
        val image = (context.imageLoader.execute(request) as? SuccessResult)?.image ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val bitmap = image.toBitmap(48, 64)
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            findTone(pixels)
        }
        tones.put(key, listOfNotNull(value))
    }
    return tone
}

/** The app's colours with those of the cover in [tone]. */
private fun ColorScheme.tinted(tone: CoverTone): ColorScheme {
    val isDark = background.luminance() < 0.5f
    val page = if (isDark) tone.color(0.55f, 0.15f) else tone.color(0.7f, 0.91f)
    val raised = if (isDark) tone.color(0.45f, 0.22f) else tone.color(0.6f, 0.85f)
    val text = if (isDark) Color.White else Color(0xFF111111)
    val accent = if (isDark) tone.color(0.9f, 0.78f) else tone.color(0.9f, 0.26f)
    return copy(
        primary = accent,
        onPrimary = page,
        primaryContainer = text,
        onPrimaryContainer = page,
        secondary = accent,
        onSecondary = page,
        secondaryContainer = raised,
        onSecondaryContainer = text,
        background = page,
        onBackground = text,
        surface = page,
        onSurface = text,
        surfaceVariant = raised,
        onSurfaceVariant = text.copy(alpha = 0.75f),
        surfaceTint = accent,
        outline = text.copy(alpha = 0.5f),
        outlineVariant = text.copy(alpha = 0.18f),
        surfaceContainerLowest = raised,
        surfaceContainerLow = raised,
        surfaceContainer = raised,
        surfaceContainerHigh = raised,
        surfaceContainerHighest = raised,
    )
}

/** Colours a page like the cover of [manga]. */
@Composable
internal fun CoverTheme(manga: Manga, content: @Composable () -> Unit) {
    val tone = rememberCoverTone(manga)
    val colors = MaterialTheme.colorScheme
    MaterialTheme(
        colorScheme = remember(colors, tone) { if (tone != null) colors.tinted(tone) else colors },
        content = content,
    )
}

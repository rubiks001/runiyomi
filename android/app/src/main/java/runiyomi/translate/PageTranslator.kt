package runiyomi.translate

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer
import java.io.File
import java.io.IOException

/** Translates pages with the add-on, one after the other, and keeps them. */
@Inject
@SingleIn(AppScope::class)
class PageTranslator(
    context: Context,
    private val addon: TranslateAddon,
    private val preferences: TranslatePreferences,
) {
    private val turns = Turns()
    private val cache = context.cacheDir
    private val pages = TranslatedPages(File(cache, "translated"), limit = 200L * 1024 * 1024)

    private fun key(image: Buffer): String {
        val state = addon.state.value
        val by = if (usesAi) state?.model else "free ${state?.version} ${state?.readsComics}"
        return pageKey(image, source, preferences.target.get(), by.orEmpty())
    }

    /** Without a key the phone goes on translating for free. */
    private val usesAi get() = preferences.withAi.get() && addon.state.value?.hasKey == true

    private val source get() = preferences.source.get().takeIf { it != TranslatePreferences.DETECT }

    suspend fun find(image: Buffer): TranslatedPage? = withContext(Dispatchers.IO) { pages.find(key(image)) }

    suspend fun translate(image: Buffer, rank: () -> Int): TranslatedPage = find(image) ?: turns.take(rank) {
        withContext(Dispatchers.IO) {
            val key = key(image)
            // It may have been translated while this was waiting
            pages.find(key) ?: run {
                try {
                    val (picture, words) = addon.translate(image, source, preferences.target.get(), usesAi)
                    pages.keep(key, picture, words)
                } catch (e: IOException) {
                    throw TranslateProblem.of(e, room = cache.usableSpace)
                }
            }
        }
    }

    suspend fun size(): Long = withContext(Dispatchers.IO) { pages.size }
    suspend fun clear() = withContext(Dispatchers.IO) { pages.clear() }
}

/** The translated image, or the [original] when nothing on it changes, or when Android has just cleared the cache. */
fun TranslatedPage.over(original: Buffer): Buffer = try {
    picture?.let { Buffer().write(it.readBytes()) } ?: original
} catch (_: IOException) {
    original
}

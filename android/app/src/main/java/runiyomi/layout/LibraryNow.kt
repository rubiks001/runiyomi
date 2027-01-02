package runiyomi.layout

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.library.components.LibrarySection
import eu.kanade.presentation.library.components.sectionIndexAt
import eu.kanade.tachiyomi.ui.library.LibraryItem
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/**
 * For layouts that have a place of their own for what is being read, instead of a [KeepReadingPanel].
 *
 * @param reading where the user stopped, for everything that was opened.
 * @param showsReading whether the user wants to see it at the top, which isn't the case during a search.
 * @param newChapters since Updates was last opened, or 0 if the user doesn't want to see how many.
 */
internal class LibraryNow(
    val reading: Map<Long, KeepReading> = emptyMap(),
    val showsReading: Boolean = false,
    val newChapters: Int = 0,
    val onContinue: (LibraryManga) -> Unit = {},
    val onShowNew: () -> Unit = {},
) {
    /** What gets the most room in a category: what was read last, or else something to begin with. */
    fun featuredIn(items: List<LibraryItem>): Int? {
        if (!showsReading) return null
        return lastReadIn(items) ?: items.indices.firstOrNull { items[it].unreadCount > 0 }
    }
}

internal val LocalLibraryNow = staticCompositionLocalOf { LibraryNow() }

internal fun lastReadIn(items: List<LibraryItem>): Int? =
    readingIn(items, LibraryItem::libraryManga).firstOrNull()?.let { last -> items.indexOfFirst { it.id == last.id } }

/** The chapter and the page the user stopped at. */
@Composable
internal fun LibraryItem.whereStopped(now: LibraryNow): String {
    if (!libraryManga.isBegun) return stringResource(MR.strings.spotlight_not_started)
    return now.reading[id]?.progress?.joinToString(" • ").orEmpty()
}

@Composable
internal fun LibraryItem.continueLabel(): String = stringResource(
    when {
        libraryManga.isBegun -> MR.strings.layout_continue
        hasEpisodes -> MR.strings.layout_start_watching
        else -> MR.strings.layout_start_reading
    },
)

/** The letters of the topmost category that is sorted by title, for lists in which several titles share a row. */
@Composable
internal fun BoxScope.RowLetters(
    sections: List<LibrarySection>,
    letters: List<List<LetterMark>>,
    rows: List<SectionRows>,
    leadingItems: Int,
    headerSize: Int,
    state: LazyListState,
    contentPadding: PaddingValues,
) {
    val sizes = remember(sections, rows, headerSize) {
        sections.mapIndexed { index, section -> section.category.id to headerSize + rows[index].count }.toMap()
    }
    val active by remember(sections, letters, leadingItems, sizes) {
        derivedStateOf {
            val visible = state.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) return@derivedStateOf -1
            val size = { section: LibrarySection -> sizes[section.category.id] ?: 0 }
            val first = sections.sectionIndexAt(visible.first().index - leadingItems, size)
            val last = sections.sectionIndexAt(visible.last().index - leadingItems, size)
            (first..last).firstOrNull { letters.getOrNull(it)?.isNotEmpty() == true } ?: -1
        }
    }
    if (active !in sections.indices) return
    val start = leadingItems + headerSize + (0 until active).sumOf { headerSize + rows[it].count }
    AlphabetBar(
        marks = letters[active],
        currentIndex = { rows[active].firstIn(state.firstVisibleItemIndex - start) },
        isScrolling = { state.isScrollInProgress },
        onLetter = { state.requestScrollToItem(start + rows[active].rowOf(it.index)) },
        modifier = Modifier.align(Alignment.CenterEnd).padding(contentPadding).padding(vertical = 12.dp),
    )
}

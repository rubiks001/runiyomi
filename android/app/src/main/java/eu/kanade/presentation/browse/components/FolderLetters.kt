package eu.kanade.presentation.browse.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import runiyomi.layout.AlphabetBar
import runiyomi.layout.AlphabetBarRoom
import runiyomi.layout.LetterMark
import runiyomi.layout.findLetters
import runiyomi.layout.showsLetters
import tachiyomi.domain.manga.model.Manga
import tachiyomi.presentation.core.util.plus
import tachiyomi.source.local.io.LocalMangaFolder
import kotlin.time.Duration.Companion.seconds

/**
 * Puts letters next to the local folders if they are sorted by title. They are shown a page at a time, so a letter
 * further down first has the pages up to it read.
 *
 * @param folders all of them in the order of [mangaList]. Empty for other sources, which only tell what's on a page.
 */
@Composable
internal fun WithFolderLetters(
    mangaList: LazyPagingItems<StateFlow<Manga>>,
    folders: List<LocalMangaFolder>,
    contentPadding: PaddingValues,
    firstVisibleItemIndex: () -> Int,
    isScrolling: () -> Boolean,
    onScrollTo: (Int) -> Unit,
    leadingItems: Int = 0,
    content: @Composable (contentPadding: PaddingValues, hasLetters: Boolean) -> Unit,
) {
    val showLetters = showsLetters()
    val letters = remember(folders, showLetters) {
        if (showLetters) findLetters(folders.map { it.title }) else emptyList()
    }

    val places = remember(folders) { folders.withIndex().associate { (index, folder) -> folder.url to index } }
    var target by remember(folders) { mutableStateOf<LetterMark?>(null) }
    LaunchedEffect(target) {
        val place = target?.index ?: return@LaunchedEffect
        while (true) {
            // Some of them can be hidden, then the next one will do
            val index = mangaList.itemSnapshotList.indexOfFirst { it != null && (places[it.value.url] ?: -1) >= place }
            if (index != -1) {
                onScrollTo(leadingItems + index)
                break
            }
            val count = mangaList.itemCount
            if (count == 0) break
            // Being there is what makes the next page load
            onScrollTo(leadingItems + count - 1)
            mangaList[count - 1]
            val hasMore = withTimeoutOrNull(10.seconds) {
                snapshotFlow { mangaList.itemCount to mangaList.loadState.append }
                    .first { (now, append) -> now > count || append is LoadState.Error || append.endOfPaginationReached }
            }
            if (hasMore == null || mangaList.itemCount <= count) break
        }
        target = null
    }

    Box {
        val hasLetters = letters.isNotEmpty()
        content(if (hasLetters) contentPadding + PaddingValues(end = AlphabetBarRoom) else contentPadding, hasLetters)
        if (!hasLetters) return@Box
        AlphabetBar(
            marks = letters,
            currentIndex = {
                val index = (firstVisibleItemIndex() - leadingItems).coerceAtLeast(0)
                val manga = if (index < mangaList.itemCount) mangaList.peek(index) else null
                manga?.let { places[it.value.url] } ?: 0
            },
            isScrolling = isScrolling,
            onLetter = { target = it },
            modifier = Modifier.align(Alignment.CenterEnd).padding(contentPadding).padding(vertical = 12.dp),
        )
    }
}

/** As many columns as without letters, so that they don't make the covers jump to other places. */
internal fun GridCells.withRoomForLetters(hasLetters: Boolean): GridCells {
    if (!hasLetters) return this
    val usual = this
    return object : GridCells {
        override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
            val columns = with(usual) { calculateCrossAxisCellSizes(availableSize + AlphabetBarRoom.roundToPx(), spacing) }.size
            return with(GridCells.Fixed(columns)) { calculateCrossAxisCellSizes(availableSize, spacing) }
        }
    }
}

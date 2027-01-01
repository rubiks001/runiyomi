package eu.kanade.presentation.browse.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import eu.kanade.presentation.library.components.CommonMangaItemDefaults
import eu.kanade.presentation.library.components.MangaStaggeredGridItem
import kotlinx.coroutines.flow.StateFlow
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.presentation.core.components.StaggeredGridFastScroller
import tachiyomi.presentation.core.util.plus
import tachiyomi.source.local.io.LocalMangaFolder

@Composable
fun BrowseSourceStaggeredGrid(
    mangaList: LazyPagingItems<StateFlow<Manga>>,
    columns: GridCells,
    contentPadding: PaddingValues,
    onMangaClick: (Manga) -> Unit,
    onMangaLongClick: (Manga) -> Unit,
    folders: List<LocalMangaFolder> = emptyList(),
    selection: Set<String> = emptySet(),
) {
    val state = rememberLazyStaggeredGridState()
    WithFolderLetters(
        mangaList = mangaList,
        folders = folders,
        contentPadding = contentPadding,
        firstVisibleItemIndex = { state.firstVisibleItemIndex },
        isScrolling = { state.isScrollInProgress },
        onScrollTo = { state.requestScrollToItem(it) },
    ) { contentPadding, hasLetters ->
        StaggeredGridFastScroller(
            state = state,
            thumbAllowed = { !hasLetters },
            topContentPadding = contentPadding.calculateTopPadding(),
            bottomContentPadding = contentPadding.calculateBottomPadding(),
        ) {
            LazyVerticalStaggeredGrid(
                state = state,
                columns = columns.withRoomForLetters(hasLetters).toStaggered(),
                contentPadding = contentPadding + PaddingValues(8.dp),
                verticalItemSpacing = CommonMangaItemDefaults.GridVerticalSpacer,
                horizontalArrangement = Arrangement.spacedBy(CommonMangaItemDefaults.GridHorizontalSpacer),
            ) {
                if (mangaList.loadState.prepend is LoadState.Loading) {
                    item(span = StaggeredGridItemSpan.FullLine) { BrowseSourceLoadingItem() }
                }

                items(count = mangaList.itemCount) { index ->
                    val manga by mangaList[index]?.collectAsState() ?: return@items
                    MangaStaggeredGridItem(
                        isSelected = manga.url in selection,
                        title = manga.title,
                        coverData = MangaCover(
                            mangaId = manga.id,
                            sourceId = manga.source,
                            isMangaFavorite = manga.favorite,
                            url = manga.thumbnailUrl,
                            lastModified = manga.coverLastModified,
                        ),
                        coverAlpha = if (manga.favorite) CommonMangaItemDefaults.BrowseFavoriteCoverAlpha else 1f,
                        coverBadgeStart = { InLibraryBadge(enabled = manga.favorite) },
                        onClick = { onMangaClick(manga) },
                        onLongClick = { onMangaLongClick(manga) },
                    )
                }

                if (mangaList.loadState.refresh is LoadState.Loading || mangaList.loadState.append is LoadState.Loading) {
                    item(span = StaggeredGridItemSpan.FullLine) { BrowseSourceLoadingItem() }
                }
            }
        }
    }
}

/** Uses the same column widths as the regular grid. */
private fun GridCells.toStaggered(): StaggeredGridCells = object : StaggeredGridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): IntArray {
        return with(this@toStaggered) { calculateCrossAxisCellSizes(availableSize, spacing) }.toIntArray()
    }
}

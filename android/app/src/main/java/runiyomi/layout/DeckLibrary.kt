package runiyomi.layout

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import eu.kanade.presentation.category.visualName
import eu.kanade.presentation.library.components.LibrarySection
import eu.kanade.presentation.manga.components.MangaCover
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** One cover at a time, with the small ones below to get around faster. */
@Composable
internal fun DeckLibrary(
    sections: List<LibrarySection>,
    contentPadding: PaddingValues,
    selection: Set<Long>,
    onClick: (Category, LibraryManga) -> Unit,
    onLongClick: (Category, LibraryManga) -> Unit,
    onContinue: (LibraryManga) -> Unit,
    onCategoryVisible: (Category) -> Unit,
) {
    val books = sections.flatMap { section -> section.items.map { section to it } }
    val pagerState = rememberPagerState { books.size }
    val scope = rememberCoroutineScope()
    val showLetters = showsLetters()
    val current = books.getOrNull(pagerState.currentPage) ?: books.last()
    val category = current.first.category
    LaunchedEffect(category.id) { onCategoryVisible(category) }

    BoxWithConstraints(Modifier.fillMaxSize().padding(contentPadding)) {
        val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        // Nothing to scroll, but it lets the page be pulled down to update the library
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).height(maxHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (sections.size > 1) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(sections) { section ->
                        FilterChip(
                            selected = section.category.id == category.id,
                            enabled = section.items.isNotEmpty(),
                            onClick = {
                                val page = books.indexOfFirst { it.first.category.id == section.category.id }
                                if (page != -1) scope.launch { pagerState.animateScrollToPage(page) }
                            },
                            label = { Text("${section.category.visualName} ${section.items.size}") },
                        )
                    }
                }
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val height = maxHeight - 24.dp
                val width = min(maxWidth * 0.74f, height * MangaCover.Book.ratio)
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = (maxWidth - width) / 2),
                    pageSpacing = 4.dp,
                    beyondViewportPageCount = 1,
                ) { page ->
                    val (section, item) = books.getOrNull(page) ?: return@HorizontalPager
                    val isSelected = item.id in selection
                    val shape = MaterialTheme.shapes.large
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                val distance = (pagerState.currentPage - page + pagerState.currentPageOffsetFraction)
                                    .absoluteValue.coerceAtMost(1f)
                                scaleX = 1f - 0.14f * distance
                                scaleY = 1f - 0.14f * distance
                                alpha = 1f - 0.4f * distance
                            }
                            .width(width)
                            .shadow(10.dp, shape)
                            .background(MaterialTheme.colorScheme.surfaceVariant, shape)
                            .combinedClickable(
                                onClick = { onClick(section.category, item.libraryManga) },
                                onLongClick = { onLongClick(section.category, item.libraryManga) },
                            ),
                    ) {
                        MangaCover.Book(
                            data = item.coverData(),
                            shape = shape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (isSelected) SELECTED_COVER_ALPHA else 1f),
                        )
                        if (isSelected) {
                            Box(Modifier.matchParentSize().border(6.dp, MaterialTheme.colorScheme.primary, shape))
                        }
                        OtherBadges(item, Modifier.align(Alignment.TopStart).padding(16.dp))
                        UnreadCircle(item, Modifier.align(Alignment.TopEnd).padding(16.dp))
                    }
                }
                val letters = remember(current.first, showLetters) {
                    if (showLetters) findLetters(current.first.items.map { it.libraryManga.manga.title }) else emptyList()
                }
                if (letters.isNotEmpty()) {
                    // The first one of this category
                    val start = sections.takeWhile { it !== current.first }.sumOf { it.items.size }
                    AlphabetBar(
                        marks = letters,
                        currentIndex = { pagerState.currentPage - start },
                        isScrolling = { pagerState.isScrollInProgress },
                        onLetter = { pagerState.requestScrollToPage(start + it.index) },
                        modifier = Modifier.padding(vertical = 8.dp),
                        isOnCovers = true,
                    )
                }
            }

            val item = current.second
            val manga = item.libraryManga
            Text(
                text = manga.manga.title,
                modifier = Modifier.padding(horizontal = 24.dp),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(MR.strings.library_read_progress, manga.readCount, manga.totalChapters),
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                onClick = { onContinue(manga) },
                enabled = item.unreadCount > 0 && selection.isEmpty(),
                modifier = Modifier.height(48.dp),
            ) {
                Icon(MaterialSymbols.RoundedFilled.PlayArrow, contentDescription = null)
                Text(
                    text = stringResource(
                        when {
                            manga.hasStarted -> MR.strings.layout_continue
                            item.hasEpisodes -> MR.strings.layout_start_watching
                            else -> MR.strings.layout_start_reading
                        },
                    ),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            if (!isLandscape && books.size > 1) {
                val stripState = rememberLazyListState()
                LaunchedEffect(pagerState.currentPage) {
                    stripState.animateScrollToItem((pagerState.currentPage - 2).coerceAtLeast(0))
                }
                LazyRow(
                    state = stripState,
                    modifier = Modifier.padding(vertical = 12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(books) { index, (_, item) ->
                        val isCurrent = index == pagerState.currentPage
                        val shape = MaterialTheme.shapes.extraSmall
                        MangaCover.Book(
                            data = item.coverData(),
                            contentDescription = item.libraryManga.manga.title,
                            modifier = Modifier
                                .height(66.dp)
                                .clip(shape)
                                .clickable { scope.launch { pagerState.animateScrollToPage(index) } }
                                .then(
                                    if (isCurrent) {
                                        Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape)
                                    } else {
                                        Modifier.alpha(0.6f)
                                    },
                                ),
                        )
                    }
                }
            } else {
                Box(Modifier.height(12.dp))
            }
        }
    }
}

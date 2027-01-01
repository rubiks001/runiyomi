package runiyomi.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.library.LibraryItem
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** Below the name of a category: what was opened in it, each one tap away from where the user stopped. Holding opens its page. */
@Composable
internal fun ContinueRow(
    items: List<LibraryItem>,
    reading: Map<Long, KeepReading>,
    enabled: Boolean,
    onOpen: (LibraryManga) -> Unit,
    onContinue: (LibraryManga) -> Unit,
) {
    val row = rememberLazyListState()
    WhenFirstChanges(items.firstOrNull()?.id) { row.scrollToItem(0) }
    LazyRow(
        state = row,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        contentPadding = PaddingValues(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items, key = { it.id }) { item ->
            ContinueCard(
                item = item,
                reading = reading[item.id],
                // A bit of the next one is seen, so it's clear that there are more
                modifier = if (items.size == 1) Modifier.fillParentMaxWidth() else Modifier.width(264.dp),
                enabled = enabled,
                onOpen = { onOpen(item.libraryManga) },
                onContinue = { onContinue(item.libraryManga) },
            )
        }
    }
}

/**
 * Lists and pagers stay with the item they are at when others come before it. The one that was opened last comes first though, and it
 * would be out of sight then.
 */
@Composable
internal fun WhenFirstChanges(id: Long?, backToStart: suspend () -> Unit) {
    // Kept while something is being read, as that's when it changes
    var first by rememberSaveable { mutableStateOf(id) }
    LaunchedEffect(id) {
        if (id == first) return@LaunchedEffect
        backToStart()
        first = id
    }
}

@Composable
private fun ContinueCard(
    item: LibraryItem,
    reading: KeepReading?,
    enabled: Boolean,
    onOpen: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(colors.card)
            .combinedClickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = stringResource(MR.strings.layout_continue),
                onLongClick = onOpen,
                onClick = onContinue,
            )
            .heightIn(min = 76.dp)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover.Book(data = item.coverData(), modifier = Modifier.width(40.dp), shape = MaterialTheme.shapes.extraSmall)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.libraryManga.manga.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                // Comes a moment later, and nothing should move then. The name can be cut off, the page shouldn’t be
                text = reading?.progress?.reversed()?.joinToString(" • ").orEmpty(),
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.size(36.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(MaterialSymbols.RoundedFilled.PlayArrow, null, Modifier.size(22.dp), colors.onPrimaryContainer)
        }
    }
}

package runiyomi.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.presentation.components.relativeDateText
import eu.kanade.presentation.manga.components.ChapterDownloadAction
import eu.kanade.presentation.manga.components.ChapterDownloadIndicator
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.updates.UpdatesItem
import kotlinx.datetime.LocalDate
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.rounded.KeyboardArrowUp
import mihon.icons.materialsymbols.roundedfilled.Bookmark
import runiyomi.extension.lostSource
import runiyomi.player.chapterProgress
import runiyomi.player.isEpisodeUrl
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.ListGroupHeader
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.selectedBackground

internal sealed interface UpdateEntry<out T> {
    val key: String

    data class Day(val date: LocalDate) : UpdateEntry<Nothing> {
        override val key = "day-$date"
    }

    /** Several new chapters of one manga on the same day. */
    data class Group<T>(override val key: String, val items: List<T>, val isOpen: Boolean) : UpdateEntry<T>

    data class Chapter<T>(override val key: String, val item: T, val isInGroup: Boolean) : UpdateEntry<T>
}

/** @param openKeys the groups whose chapters are shown. */
internal fun <T> foldUpdates(
    items: List<T>,
    fold: Boolean,
    openKeys: Collection<String>,
    date: (T) -> LocalDate,
    mangaId: (T) -> Long,
    chapterId: (T) -> Long,
): List<UpdateEntry<T>> = buildList {
    // Dates come in order, the chapters of a manga don't have to be next to each other
    items.groupBy(date).forEach { (day, ofDay) ->
        add(UpdateEntry.Day(day))
        val groups = if (fold) ofDay.groupBy(mangaId).values else ofDay.map(::listOf)
        groups.forEach { group ->
            val chapter = { item: T, isInGroup: Boolean ->
                UpdateEntry.Chapter("chapter-${mangaId(item)}-${chapterId(item)}", item, isInGroup)
            }
            if (group.size == 1) {
                add(chapter(group.single(), false))
                return@forEach
            }
            val key = "group-$day-${mangaId(group.first())}"
            val isOpen = key in openKeys
            add(UpdateEntry.Group(key, group, isOpen))
            if (isOpen) group.mapTo(this) { chapter(it, true) }
        }
    }
}

internal fun LazyListScope.layoutUpdates(
    layout: AppLayout,
    entries: List<UpdateEntry<UpdatesItem>>,
    selectionMode: Boolean,
    onToggleGroup: (String) -> Unit,
    onUpdateSelected: (UpdatesItem, Boolean, Boolean) -> Unit,
    onClickCover: (UpdatesItem) -> Unit,
    onClickUpdate: (UpdatesItem) -> Unit,
    onDownloadChapter: (List<UpdatesItem>, ChapterDownloadAction) -> Unit,
) {
    itemsIndexed(
        items = entries,
        key = { _, entry -> entry.key },
        contentType = { _, entry -> entry::class },
    ) { index, entry ->
        val isLast = entries.getOrNull(index + 1).let { it !is UpdateEntry.Chapter || !it.isInGroup }
        val modifier = Modifier.animateItem()
        when (entry) {
            is UpdateEntry.Day -> DayHeader(layout, relativeDateText(entry.date), modifier)
            is UpdateEntry.Group -> {
                val selected = entry.items.all { it.selected }
                val select = {
                    entry.items.filter { it.selected == selected }.forEach { onUpdateSelected(it, !selected, false) }
                }
                UpdateRow(
                    layout = layout,
                    item = entry.items.first(),
                    title = entry.items.first().update.mangaTitle,
                    subtitle = pluralStringResource(
                        if (entry.items.all { isEpisodeUrl(it.update.chapterUrl) }) {
                            MR.plurals.layout_new_episodes
                        } else {
                            MR.plurals.notification_chapters_generic
                        },
                        entry.items.size,
                        entry.items.size,
                    ),
                    isRead = entry.items.all { it.update.read },
                    isSelected = selected,
                    isInGroup = false,
                    isLast = isLast,
                    clickLabel = stringResource(
                        if (entry.isOpen) MR.strings.layout_collapse else MR.strings.layout_expand,
                    ),
                    onClick = { if (selectionMode) select() else onToggleGroup(entry.key) },
                    onLongClick = select,
                    onClickCover = { onClickCover(entry.items.first()) }.takeIf { !selectionMode },
                    modifier = modifier,
                ) { GroupCount(entry.items.size, entry.isOpen) }
            }
            is UpdateEntry.Chapter -> {
                val item = entry.item
                val progress = item.update.lastPageRead.takeIf { !item.update.read && it > 0L }
                    ?.let { chapterProgress(item.update.chapterUrl, it) }
                UpdateRow(
                    layout = layout,
                    item = item,
                    title = if (entry.isInGroup) null else item.update.mangaTitle,
                    subtitle = listOfNotNull(item.update.chapterName, progress).joinToString(" • "),
                    isRead = item.update.read,
                    isSelected = item.selected,
                    isInGroup = entry.isInGroup,
                    isLast = isLast,
                    clickLabel = null,
                    onClick = {
                        if (selectionMode) onUpdateSelected(item, !item.selected, false) else onClickUpdate(item)
                    },
                    onLongClick = { onUpdateSelected(item, !item.selected, true) },
                    onClickCover = { onClickCover(item) }.takeIf { !selectionMode },
                    modifier = modifier,
                ) {
                    ChapterDownloadIndicator(
                        enabled = !selectionMode,
                        downloadStateProvider = item.downloadStateProvider,
                        downloadProgressProvider = item.downloadProgressProvider,
                        onClick = { onDownloadChapter(listOf(item), it) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun DayHeader(layout: AppLayout, text: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    when (layout) {
        AppLayout.CLASSIC -> ListGroupHeader(text, modifier)
        AppLayout.PANELS -> Text(
            text = text,
            modifier = modifier
                .padding(vertical = 8.dp)
                .background(colors.ink, SlantedEnd)
                .padding(start = 16.dp, end = 28.dp, top = 6.dp, bottom = 6.dp),
            color = colors.onInk,
            style = MaterialTheme.typography.titleMedium,
        )
        AppLayout.INDEX -> Row(
            modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, color = colors.primary, style = MaterialTheme.typography.titleSmall)
            HorizontalDivider(Modifier.weight(1f, fill = false))
        }
        AppLayout.GLASS -> {
            val isDark = colors.background.luminance() < 0.5f
            Text(
                text = text,
                modifier = modifier
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
                    .floating(CircleShape, isDark) { 0.2f }
                    .background(colors.card, CircleShape)
                    .background(glassSheen(isDark), CircleShape)
                    .border(1.dp, glassEdge(isDark), CircleShape)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                style = MaterialTheme.typography.titleSmall,
            )
        }
        AppLayout.MOSAIC -> Text(
            text = text,
            modifier = modifier
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 6.dp)
                .background(colors.ink, ChipShape)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            color = colors.onInk,
            style = MaterialTheme.typography.titleSmall,
        )
        AppLayout.MAGAZINE -> Text(
            text = text,
            modifier = modifier
                .padding(start = 16.dp, end = 16.dp, top = 18.dp)
                .topRule(headRule)
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 6.dp),
            style = MaterialTheme.typography.headlineSmall,
        )
        else -> Text(
            text = text,
            modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
            style = MaterialTheme.typography.titleLarge,
        )
    }
}

@Composable
private fun GroupCount(count: Int, isOpen: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .background(
                colors.secondaryContainer,
                when (LocalAppLayout.current) {
                    AppLayout.PANELS, AppLayout.MAGAZINE -> RoundedCornerShape(0.dp)
                    AppLayout.BOOKCASE, AppLayout.MOSAIC -> MaterialTheme.shapes.small
                    else -> CircleShape
                },
            )
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(count.toString(), color = colors.onSecondaryContainer, style = MaterialTheme.typography.labelLarge)
        Icon(
            imageVector = if (isOpen) {
                MaterialSymbols.Rounded.KeyboardArrowUp
            } else {
                MaterialSymbols.Rounded.KeyboardArrowDown
            },
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = colors.onSecondaryContainer,
        )
    }
}

/** @param title null for the chapters of a manga that is already named above. */
@Composable
private fun UpdateRow(
    layout: AppLayout,
    item: UpdatesItem,
    title: String?,
    subtitle: String,
    isRead: Boolean,
    isSelected: Boolean,
    isInGroup: Boolean,
    isLast: Boolean,
    clickLabel: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onClickCover: (() -> Unit)?,
    modifier: Modifier,
    trailing: @Composable () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val clickable = Modifier.combinedClickable(
        onClickLabel = clickLabel,
        onClick = onClick,
        onLongClick = {
            onLongClick()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        },
    )

    if (layout == AppLayout.POSTER && !isInGroup) {
        CoverTile(item, title.orEmpty(), subtitle, isSelected, modifier, clickable, trailing)
        return
    }

    val isCard = layout.usesCards
    val frame = when {
        isCard -> {
            val top = if (isInGroup) 0.dp else 18.dp
            val bottom = if (isLast) 18.dp else 0.dp
            Modifier
                .padding(horizontal = if (layout == AppLayout.MOSAIC) 12.dp else 16.dp)
                .padding(bottom = if (isLast) 10.dp else 0.dp)
                .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                .background(MaterialTheme.colorScheme.run { if (layout == AppLayout.MOSAIC) tile else card })
        }
        layout == AppLayout.PANELS && isLast -> Modifier.listRow(layout, isFirst = false, isLast = true)
        // The chapters of one manga belong together
        (layout == AppLayout.BOOKCASE || layout == AppLayout.MAGAZINE) && isLast -> Modifier.listRow(layout, isFirst = false, isLast = false)
        layout == AppLayout.INDEX -> Modifier.listRow(layout, isFirst = false, isLast = false)
        else -> Modifier
    }
    val coverWidth = when (layout) {
        AppLayout.CLASSIC, AppLayout.INDEX -> 34.dp
        else -> 52.dp
    }
    val alpha = if (isRead) 0.45f else 1f
    Row(
        modifier = modifier
            .then(frame)
            .fillMaxWidth()
            .selectedBackground(isSelected)
            .then(clickable)
            .heightIn(min = 52.dp)
            .padding(start = if (isCard) 12.dp else 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isInGroup) {
            Box(Modifier.width(coverWidth))
        } else {
            MangaCover.Book(
                data = item.update.coverData,
                modifier = Modifier.padding(vertical = 5.dp).width(coverWidth),
                onClick = onClickCover,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (title != null) {
                Text(
                    text = title,
                    color = LocalContentColor.current.copy(alpha = alpha),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (item.update.bookmark && clickLabel == null) {
                    Icon(
                        imageVector = MaterialSymbols.RoundedFilled.Bookmark,
                        contentDescription = stringResource(MR.strings.action_filter_bookmarked),
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = subtitle,
                    color = LocalContentColor.current.copy(alpha = if (title != null) alpha * 0.75f else alpha),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

@Composable
private fun CoverTile(
    item: UpdatesItem,
    title: String,
    subtitle: String,
    isSelected: Boolean,
    modifier: Modifier,
    clickable: Modifier,
    trailing: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(PanelInk)
            .then(clickable),
    ) {
        AsyncImage(
            model = item.update.coverData,
            contentDescription = null,
            modifier = Modifier.matchParentSize().lostSource(item.update.coverData, hasSign = false),
            alignment = BiasAlignment(0f, -0.4f),
            contentScale = ContentScale.Crop,
        )
        Box(
            Modifier.matchParentSize()
                .background(Brush.horizontalGradient(listOf(Color(0xE6111111), Color(0x80111111)))),
        )
        if (isSelected) {
            Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)))
        }
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 116.dp)
                    .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                WithIconColor(Color.White, trailing)
            }
        }
    }
}

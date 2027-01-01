package runiyomi.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.presentation.library.components.CombinedBadge
import eu.kanade.presentation.library.components.ContinueReadingButton
import eu.kanade.presentation.library.components.DownloadsBadge
import eu.kanade.presentation.library.components.GridItemSelectable
import eu.kanade.presentation.library.components.LanguageBadge
import eu.kanade.presentation.library.components.rememberCoverRatio
import eu.kanade.presentation.manga.components.CoverPlaceholderColor
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.rememberResourceBitmapPainter
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.library.LibraryItem
import runiyomi.extension.lostSource
import tachiyomi.domain.manga.model.MangaCover as MangaCoverModel
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.BadgeGroup
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.selectedBackground

internal const val SELECTED_COVER_ALPHA = 0.76f

/** Null if the user doesn't want to see it. */
private val LibraryItem.unreadLabel: String?
    @Composable get() = when {
        !badges.showsUnread || libraryManga.totalChapters == 0L -> null
        unreadCount > 0 -> stringResource(MR.strings.layout_new, unreadCount.toInt())
        else -> stringResource(MR.strings.layout_read)
    }

/** All badges except for what is unread, which every layout shows in its own way. */
@Composable
internal fun OtherBadges(item: LibraryItem, modifier: Modifier = Modifier) {
    BadgeGroup(modifier = modifier) {
        DownloadsBadge(count = item.badges.downloadCount)
        CombinedBadge(isCombined = item.badges.isCombined)
        LanguageBadge(isLocal = item.badges.isLocal, sourceLanguage = item.badges.sourceLanguage)
    }
}

/** A cover in a thick frame, with the title below it. */
@Composable
internal fun PanelCell(
    item: LibraryItem,
    coverData: MangaCoverModel,
    showTitle: Boolean,
    ownRatio: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onContinue: (() -> Unit)?,
) {
    val ratio = rememberCoverRatio(coverData)
    GridItemSelectable(isSelected = isSelected, onClick = onClick, onLongClick = onLongClick) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (ownRatio) ratio.value else MangaCover.Book.ratio)
                    .background(MaterialTheme.colorScheme.background)
                    .border(panelLine, lineColor),
            ) {
                AsyncImage(
                    model = coverData,
                    placeholder = ColorPainter(CoverPlaceholderColor),
                    error = rememberResourceBitmapPainter(id = R.drawable.cover_error),
                    contentDescription = null,
                    onSuccess = ratio::onSuccess,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .padding(panelLine)
                        .fillMaxSize()
                        .alpha(if (isSelected) SELECTED_COVER_ALPHA else 1f)
                        .lostSource(coverData),
                )
                OtherBadges(item, Modifier.padding(6.dp).align(Alignment.TopEnd))
                item.unreadLabel?.let { label ->
                    val isNew = item.unreadCount > 0
                    Text(
                        text = label,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(bottom = 10.dp)
                            .clip(SlantedEnd)
                            .background(if (isNew) MaterialTheme.colorScheme.primaryContainer else lineColor)
                            .padding(start = 8.dp, end = 13.dp, top = 3.dp, bottom = 3.dp),
                        color = if (isNew) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.background
                        },
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
                if (onContinue != null) {
                    ContinueReadingButton(
                        size = 32.dp,
                        iconSize = 20.dp,
                        onClick = onContinue,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                    )
                }
            }
            if (showTitle) {
                Text(
                    text = item.libraryManga.manga.title,
                    modifier = Modifier.padding(top = 5.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.titleSmall,
                    minLines = if (ownRatio) 1 else 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A big cover in its own shape, with the title on it. */
@Composable
internal fun PosterCell(
    item: LibraryItem,
    coverData: MangaCoverModel,
    showTitle: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onContinue: (() -> Unit)?,
) {
    val ratio = rememberCoverRatio(coverData)
    GridItemSelectable(isSelected = isSelected, onClick = onClick, onLongClick = onLongClick) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio.value)
                .clip(MaterialTheme.shapes.medium),
        ) {
            AsyncImage(
                model = coverData,
                placeholder = ColorPainter(CoverPlaceholderColor),
                error = rememberResourceBitmapPainter(id = R.drawable.cover_error),
                contentDescription = null,
                onSuccess = ratio::onSuccess,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (isSelected) SELECTED_COVER_ALPHA else 1f)
                    .lostSource(coverData),
            )
            OtherBadges(item, Modifier.padding(10.dp).align(Alignment.TopEnd))
            val label = item.unreadLabel
            if (showTitle || label != null || onContinue != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(CoverShade)
                        .padding(start = 12.dp, end = 10.dp, top = 44.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(Modifier.weight(1f)) {
                        if (showTitle) {
                            Text(
                                text = item.libraryManga.manga.title,
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (label != null) {
                            Text(label, color = Color.White, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                    }
                    if (onContinue != null) {
                        ContinueReadingButton(size = 36.dp, iconSize = 22.dp, onClick = onContinue)
                    }
                }
            }
        }
    }
}

internal val CoverShade = Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3111111), Color(0xF2111111)))

/** The title and how far the user got. The cover is only there to recognise it. */
@Composable
internal fun IndexCell(
    item: LibraryItem,
    coverData: MangaCoverModel,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onContinue: (() -> Unit)?,
) {
    val manga = item.libraryManga
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectedBackground(isSelected)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = manga.manga.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (manga.totalChapters > 0) {
                LinearProgressIndicator(
                    progress = { manga.readCount.toFloat() / manga.totalChapters },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(MR.strings.library_read_progress, manga.readCount, manga.totalChapters),
                    color = LocalContentColor.current.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall,
                )
                OtherBadges(item)
            }
        }
        if (item.badges.unreadCount > 0) {
            Text(
                text = item.badges.unreadCount.toString(),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.headlineSmall,
            )
        }
        if (onContinue != null) ContinueReadingButton(size = 36.dp, iconSize = 22.dp, onClick = onContinue)
        MangaCover.Book(data = coverData, modifier = Modifier.width(46.dp))
    }
}

/** A round count on a cover. */
@Composable
internal fun UnreadCircle(item: LibraryItem, modifier: Modifier = Modifier) {
    if (item.badges.unreadCount <= 0) return
    Text(
        text = item.badges.unreadCount.toString(),
        modifier = modifier
            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
            .widthIn(min = 24.dp)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
    )
}

internal fun LibraryItem.coverData() = libraryManga.manga.let {
    MangaCoverModel(
        mangaId = it.id,
        sourceId = it.source,
        isMangaFavorite = it.favorite,
        url = it.thumbnailUrl,
        lastModified = it.coverLastModified,
    )
}

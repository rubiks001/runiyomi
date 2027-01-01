package eu.kanade.presentation.manga.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.util.toDurationString
import runiyomi.reading.rounded
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.SECONDARY_ALPHA
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.time.Duration

@Composable
fun ChapterHeader(
    enabled: Boolean,
    chapterCount: Int?,
    areEpisodes: Boolean,
    missingChapterCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    timeLeft: Duration? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
    ) {
        Text(
            text = if (chapterCount == null) {
                stringResource(MR.strings.chapters)
            } else {
                pluralStringResource(
                    if (areEpisodes) MR.plurals.player_num_episodes else MR.plurals.manga_num_chapters,
                    count = chapterCount,
                    chapterCount,
                )
            },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )

        if (timeLeft != null) {
            Text(
                text = stringResource(
                    if (areEpisodes) MR.strings.time_left_to_watch else MR.strings.time_left_to_read,
                    timeLeft.rounded().toDurationString(LocalContext.current, fallback = ""),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        MissingChaptersWarning(missingChapterCount, areEpisodes)
    }
}

@Composable
private fun MissingChaptersWarning(count: Int, areEpisodes: Boolean) {
    if (count == 0) {
        return
    }

    Text(
        text = pluralStringResource(
            if (areEpisodes) MR.plurals.player_missing_episodes else MR.plurals.missing_chapters,
            count = count,
            count,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error.copy(alpha = SECONDARY_ALPHA),
    )
}

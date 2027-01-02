package runiyomi.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.presentation.manga.components.CoverPlaceholderColor
import eu.kanade.presentation.util.rememberResourceBitmapPainter
import eu.kanade.tachiyomi.R
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import runiyomi.extension.lostSource
import runiyomi.player.chapterProgress
import runiyomi.player.isEpisode
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** The chapter the user would go on with. */
data class KeepReading(val manga: Manga, val chapter: Chapter)

internal val KeepReading.progress: List<String>
    @Composable get() = listOfNotNull(
        chapter.name,
        chapter.lastPageRead.takeIf { it > 0 }?.let { chapterProgress(chapter.url, it) },
    )

/** At the top of the library, one tap away from the page the user stopped at. */
@Composable
fun KeepReadingPanel(item: KeepReading, enabled: Boolean, onOpen: () -> Unit, onContinue: () -> Unit) {
    val click = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onOpen)
    val button = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onContinue)
    when (LocalAppLayout.current) {
        AppLayout.PANELS -> SlantedPanel(item, click, button)
        else -> Card(item, click, button)
    }
}

@Composable
private fun SlantedPanel(item: KeepReading, click: Modifier, button: Modifier) {
    val shape = RisingBottom()
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp, vertical = 8.dp)
            .fillMaxWidth()
            .height(196.dp.forText())
            .clip(shape)
            .then(click)
            .border(panelLine, lineColor, shape),
    ) {
        Cover(item.manga, Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.56f).fillMaxHeight())
        Column(
            modifier = Modifier
                .fillMaxWidth(0.6f)
                .fillMaxHeight()
                .background(PanelInk, SlantedEnd)
                .padding(start = 18.dp, top = 16.dp, end = 44.dp, bottom = 26.dp),
        ) {
            Text(
                text = stringResource(if (item.chapter.isEpisode) MR.strings.keep_watching else MR.strings.keep_reading),
                color = Color(0xFFCDB8FF),
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                text = item.manga.title,
                modifier = Modifier.padding(top = 4.dp),
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                // The name is cut off here if it's long, the page shouldn't be
                text = item.progress.reversed().joinToString(" • "),
                modifier = Modifier.padding(top = 4.dp).weight(1f),
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            ContinueLabel(
                shape = SlantedEnd,
                container = MaterialTheme.colorScheme.primaryContainer,
                content = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = button,
            )
        }
    }
}

@Composable
private fun Card(item: KeepReading, click: Modifier, button: Modifier) {
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp, vertical = 8.dp)
            .fillMaxWidth()
            .heightIn(min = 152.dp)
            .clip(MaterialTheme.shapes.large)
            .then(click),
    ) {
        Cover(item.manga, Modifier.matchParentSize())
        Column(
            modifier = Modifier
                .background(Brush.horizontalGradient(listOf(Color(0xE6111111), Color(0x66111111))))
                .fillMaxWidth()
                .heightIn(min = 152.dp)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = item.manga.title,
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.progress.joinToString(" • "),
                modifier = Modifier.padding(bottom = 10.dp),
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ContinueLabel(
                shape = MaterialTheme.shapes.medium,
                container = Color.White,
                content = Color(0xFF111111),
                modifier = button,
            )
        }
    }
}

@Composable
private fun Cover(manga: Manga, modifier: Modifier) {
    AsyncImage(
        model = manga,
        placeholder = ColorPainter(CoverPlaceholderColor),
        error = rememberResourceBitmapPainter(id = R.drawable.cover_error),
        contentDescription = null,
        modifier = modifier.lostSource(manga),
        // Faces are rather in the upper part of a cover
        alignment = BiasAlignment(0f, -0.4f),
        contentScale = ContentScale.Crop,
    )
}

@Composable
private fun ContinueLabel(shape: Shape, container: Color, content: Color, modifier: Modifier) {
    Row(
        modifier = Modifier
            .clip(shape)
            .background(container)
            .then(modifier)
            .heightIn(min = 44.dp)
            .padding(start = 12.dp, end = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MaterialSymbols.RoundedFilled.PlayArrow, null, Modifier.size(20.dp), content)
        Text(
            text = stringResource(MR.strings.layout_continue),
            color = content,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

internal val PanelInk = Color(0xFF111111)

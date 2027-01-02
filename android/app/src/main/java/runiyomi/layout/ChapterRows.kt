package runiyomi.layout

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.util.formatChapterNumber
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import runiyomi.player.isEpisode
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** Lines between rows, or a card around all of them. */
@Composable
internal fun Modifier.listRow(layout: AppLayout, isFirst: Boolean, isLast: Boolean): Modifier {
    val colors = MaterialTheme.colorScheme
    return when (layout) {
        AppLayout.CLASSIC -> this
        AppLayout.PANELS -> bottomLine(lineColor, 2.dp)
        // Every row stands on a thin board
        AppLayout.BOOKCASE -> bottomLine(colors.secondaryContainer, 3.dp)
        AppLayout.MOSAIC -> padding(horizontal = 12.dp, vertical = 3.dp).clip(MaterialTheme.shapes.small).background(colors.tile)
        AppLayout.MAGAZINE -> if (isLast) this else bottomLine(lineColor, 1.dp, 16.dp)
        AppLayout.POSTER, AppLayout.INDEX -> if (isLast) this else bottomLine(colors.outlineVariant, 1.dp, 16.dp)
        AppLayout.SPOTLIGHT, AppLayout.SHELF, AppLayout.DECK, AppLayout.GLASS -> {
            val radius = 20.dp
            val shape = RoundedCornerShape(
                topStart = if (isFirst) radius else 0.dp,
                topEnd = if (isFirst) radius else 0.dp,
                bottomStart = if (isLast) radius else 0.dp,
                bottomEnd = if (isLast) radius else 0.dp,
            )
            padding(horizontal = 16.dp).clip(shape).background(colors.card)
                .then(if (isLast) Modifier else Modifier.bottomLine(colors.outlineVariant, 1.dp))
        }
    }
}

private fun Modifier.bottomLine(color: Color, width: Dp, inset: Dp = 0.dp) =
    drawWithContent {
        drawContent()
        val y = size.height - width.toPx() / 2
        drawLine(color, Offset(inset.toPx(), y), Offset(size.width - inset.toPx(), y), width.toPx())
    }

/** The chapter's number in front of its name, for layouts that make it big. */
internal val AppLayout.showsChapterNumbers get() = this == AppLayout.PANELS || this == AppLayout.INDEX || this == AppLayout.MAGAZINE

/**
 * The name without the number, which is already shown next to it: "Ep.03 The Price" becomes "The Price".
 *
 * Stays the same if nothing would be left.
 */
internal fun withoutNumber(name: String, number: Double): String {
    val match = numberPrefix.find(name) ?: return name
    if (match.groupValues[1].toDoubleOrNull() != number) return name
    return name.substring(match.range.last + 1).trimStart(' ', '-', '–', '—', ':', '.', ',', '|', '_').ifBlank { name }
}

private val numberPrefix = Regex(
    """^\s*(?:(?:chapter|chap|ch|episode|ep|kapitel|chapitre|cap[ií]tulo|cap|#)[\s._-]*)?0*(\d+(?:\.\d+)?)(?![\d\w])""",
    RegexOption.IGNORE_CASE,
)

/** At the bottom of a manga's page, across the whole width so either thumb reaches it. */
@Composable
internal fun ContinueBar(
    layout: AppLayout,
    backdrop: Backdrop,
    chapter: Chapter?,
    hasStarted: Boolean,
    onClick: () -> Unit,
) {
    val isGlass = layout == AppLayout.GLASS
    val colors = MaterialTheme.colorScheme
    val line = lineColor
    val shape = when (layout) {
        AppLayout.CLASSIC, AppLayout.PANELS -> SlantedEnd
        AppLayout.SHELF, AppLayout.DECK -> RoundedCornerShape(20.dp)
        AppLayout.SPOTLIGHT, AppLayout.POSTER, AppLayout.GLASS -> CircleShape
        AppLayout.INDEX -> MaterialTheme.shapes.small
        AppLayout.BOOKCASE, AppLayout.MOSAIC, AppLayout.MAGAZINE -> MaterialTheme.shapes.medium
    }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressed =
        animateFloatAsState(if (isPressed) 1f else 0f, spring(0.5f, Spring.StiffnessMediumLow), label = "pressed")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isGlass) Color.Transparent else colors.background)
            .drawWithContent {
                drawContent()
                if (layout == AppLayout.PANELS) drawRect(line, size = size.copy(height = panelLine.toPx()))
            }
            .windowInsetsPadding(
                WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            )
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = if (layout ==
                    AppLayout.PANELS
                ) {
                    14.dp
                } else {
                    8.dp
                },
                bottom = if (isGlass) 16.dp else 10.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .then(
                    if (isGlass) {
                        // Goes down to the page under the finger and jumps back up
                        Modifier
                            .graphicsLayer {
                                scaleX = 1f - 0.03f * pressed.value
                                scaleY = 1f - 0.05f * pressed.value
                                translationY = 4.dp.toPx() * pressed.value
                            }
                            .floating(shape, colors.background.luminance() < 0.5f) { 1f - 0.8f * pressed.value }
                            .glass(backdrop, shape, colors.primaryContainer.copy(alpha = 0.72f), colors.background)
                    } else {
                        Modifier.background(colors.primaryContainer, shape)
                    },
                )
                .clip(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = onClick,
                )
                .heightIn(min = 54.dp)
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val number = chapter?.chapterNumber?.takeIf { it >= 0 }
            Icon(
                imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = colors.onPrimaryContainer,
            )
            Text(
                text = when {
                    !hasStarted && chapter?.isEpisode == true -> stringResource(MR.strings.layout_start_watching)
                    !hasStarted -> stringResource(MR.strings.layout_start_reading)
                    number == null -> stringResource(MR.strings.layout_continue)
                    else -> stringResource(
                        MR.strings.layout_continue_number,
                        stringResource(
                            if (chapter.isEpisode) {
                                MR.strings.player_episode_number
                            } else {
                                MR.strings.display_mode_chapter
                            },
                            formatChapterNumber(number),
                        ),
                    )
                },
                color = colors.onPrimaryContainer,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

package runiyomi.layout

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import mihon.app.di.appGraph
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

/** Every layout as a small drawing of the library. */
@Composable
internal fun LayoutPicker(value: AppLayout, onItemClick: (AppLayout) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ratings = remember { context.appGraph.layoutRatings }
    val best by ratings.bestName.collectAsState()
    LaunchedEffect(ratings) { ratings.refreshBest() }

    LazyRow(
        modifier = modifier.selectableGroup(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(AppLayout.entries) { layout ->
            Column(
                modifier = Modifier
                    .width(124.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .selectable(
                        selected = layout == value,
                        role = Role.RadioButton,
                        onClick = { onItemClick(layout) },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LayoutPreview(layout, isSelected = layout == value)
                Text(stringResource(layout.titleRes), style = MaterialTheme.typography.titleSmall)
                if (layout.name == best) HighestRated()
                Text(
                    text = stringResource(layout.summaryRes),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    minLines = 3,
                )
            }
        }
    }
}

@Composable
private fun HighestRated() {
    Text(
        text = stringResource(MR.strings.layout_highest_rated),
        modifier = Modifier
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            .padding(horizontal = 10.dp, vertical = 2.dp),
        color = MaterialTheme.colorScheme.onPrimary,
        style = MaterialTheme.typography.labelSmall,
    )
}

@Composable
private fun LayoutPreview(layout: AppLayout, isSelected: Boolean) {
    val colors = layout.adjust(MaterialTheme.colorScheme)
    val shape = RoundedCornerShape(14.dp)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.62f)
            .border(3.dp, if (isSelected) MaterialTheme.colorScheme.primary else DividerDefaults.color, shape)
            .padding(3.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(colors.background),
    ) {
        // Drawn on 100 by 161
        scale(size.width / 100f, Offset.Zero) { drawLibrary(layout, colors) }
    }
}

private fun DrawScope.drawLibrary(layout: AppLayout, colors: ColorScheme) {
    val text = colors.onBackground
    val covers = listOf(
        colors.secondaryContainer,
        colors.primary,
        colors.outline,
        colors.primary.copy(alpha = 0.55f),
        colors.outlineVariant,
        colors.secondaryContainer,
    )
    fun box(color: Color, x: Float, y: Float, w: Float, h: Float, r: Float = 0f) =
        drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r))

    fun slant(color: Color, x: Float, y: Float, w: Float, h: Float, by: Float) = drawPath(
        Path().apply {
            moveTo(x, y)
            lineTo(x + w, y)
            lineTo(x + w - by, y + h)
            lineTo(x, y + h)
            close()
        },
        color,
    )

    fun dots(y: Float, color: Color, chosen: Color?) = repeat(5) {
        drawCircle(if (it == 0 && chosen != null) chosen else color, 3f, Offset(14f + it * 18f, y))
    }

    val ink = Color(0xFF111111)
    when (layout) {
        AppLayout.SPOTLIGHT -> {
            val isDark = colors.background.luminance() < 0.5f
            val back = if (isDark) Color(0xFF2E2442) else Color(0xFFEFE8FE)
            box(text, 8f, 9f, 36f, 6f, 2f)
            box(back, 6f, 20f, 88f, 62f, 7f)
            repeat(3) { drawCircle(colors.primary, 25f - it * 4f, Offset(28f, 51f), alpha = 0.12f) }
            box(colors.primaryContainer, 16f, 33f, 24f, 36f, 2f)
            box(text, 50f, 38f, 36f, 5f, 2f)
            box(text.copy(alpha = 0.5f), 50f, 47f, 27f, 3f, 1.5f)
            box(if (isDark) Color.White else colors.primary, 50f, 57f, 30f, 11f, 5.5f)
            box(text, 8f, 90f, 28f, 4f, 2f)
            repeat(4) { box(covers[(it + 1) % 6], 8f + it * 26f, 98f, 22f, 32f, 3f) }
            box(colors.surfaceContainer, 6f, 138f, 68f, 17f, 7f)
            box(colors.primary.copy(alpha = 0.25f), 8f, 140f, 15f, 13f, 5f)
            repeat(5) {
                drawCircle(if (it == 0) colors.primary else colors.outline, 2.5f, Offset(15.5f + it * 12.5f, 146.5f))
            }
            drawCircle(colors.primary, 8.5f, Offset(86f, 146.5f))
            drawCircle(covers[2], 7f, Offset(86f, 146.5f))
        }
        AppLayout.CLASSIC -> {
            box(text, 8f, 9f, 36f, 6f, 2f)
            repeat(6) { box(covers[it], 8f + it % 3 * 29f, 24f + it / 3 * 48f, 26f, 40f, 3f) }
            box(colors.surfaceContainer, 0f, 141f, 100f, 20f)
            dots(151f, colors.outline, colors.primary)
        }
        AppLayout.PANELS -> {
            box(text, 8f, 9f, 44f, 8f)
            box(colors.secondaryContainer, 8f, 24f, 84f, 40f)
            slant(ink, 8f, 24f, 54f, 40f, 14f)
            slant(colors.primaryContainer, 13f, 48f, 28f, 10f, 3f)
            drawRect(text, Offset(8f, 24f), Size(84f, 40f), style = Stroke(2f))
            repeat(3) {
                val x = 9f + it * 29f
                box(covers[it + 1], x, 74f, 24f, 38f)
                drawRect(text, Offset(x, 74f), Size(24f, 38f), style = Stroke(2f))
                slant(colors.primaryContainer, x, 100f, 14f, 6f, 2f)
                box(text, x, 117f, 20f, 3f)
            }
            box(text, 0f, 139f, 100f, 2f)
            slant(colors.ink, 4f, 143f, 22f, 16f, 4f)
            dots(151f, colors.outline, colors.onInk)
        }
        AppLayout.SHELF -> {
            box(colors.card, 8f, 7f, 58f, 11f, 5.5f)
            box(colors.primary, 8f, 24f, 84f, 28f, 6f)
            box(Color.White, 13f, 40f, 22f, 8f, 3f)
            repeat(2) { row ->
                val y = 60f + row * 40f
                repeat(4) { box(covers[(it + row * 2 + 1) % 6], 9f + it * 25f, y, 21f, 31f, 2f) }
                box(colors.secondaryContainer, 6f, y + 31f, 88f, 3f, 1.5f)
            }
            box(colors.card, 6f, 141f, 88f, 16f, 6f)
            dots(149f, colors.outline, colors.primary)
        }
        AppLayout.POSTER -> {
            listOf(
                listOf(7f, 7f, 62f),
                listOf(52f, 7f, 48f),
                listOf(7f, 72f, 46f),
                listOf(52f, 58f, 60f),
            ).forEachIndexed { index, (x, y, h) ->
                box(covers[index + 1], x, y, 41f, h, 5f)
                box(Color.White, x + 5f, y + h - 9f, 22f, 4f, 2f)
            }
            box(colors.background, 0f, 120f, 100f, 41f)
            box(colors.surfaceContainer, 7f, 123f, 60f, 13f, 6.5f)
            drawCircle(colors.surfaceContainer, 6.5f, Offset(76f, 129.5f))
            drawCircle(colors.surfaceContainer, 6.5f, Offset(91f, 129.5f))
            box(colors.surfaceContainer, 7f, 140f, 86f, 16f, 8f)
            box(colors.primaryContainer, 9f, 142f, 28f, 12f, 6f)
            repeat(4) { drawCircle(colors.outline, 2.6f, Offset(46f + it * 13f, 148f)) }
        }
        AppLayout.INDEX -> {
            box(text, 8f, 9f, 40f, 8f, 1f)
            repeat(5) {
                val y = 26f + it * 23f
                box(text, 8f, y, 46f - it * 4f, 5f, 1f)
                box(colors.secondaryContainer, 8f, y + 9f, 56f, 2.5f, 1f)
                box(colors.primary, 8f, y + 9f, 44f - it * 8f, 2.5f, 1f)
                box(covers[it], 80f, y - 1f, 12f, 17f, 1f)
                box(colors.outlineVariant, 8f, y + 18.5f, 84f, 0.8f)
            }
            box(colors.outlineVariant, 0f, 143f, 100f, 1f)
            box(colors.primary, 5f, 143f, 16f, 3f)
            repeat(5) { box(if (it == 0) text else colors.outline, 6f + it * 18.5f, 151f, 14f, 3f, 1f) }
        }
        AppLayout.DECK -> {
            box(text, 8f, 9f, 36f, 7f, 2f)
            box(covers[2].copy(alpha = 0.6f), -12f, 34f, 26f, 58f, 5f)
            box(covers[4], 86f, 34f, 26f, 58f, 5f)
            box(colors.primary, 21f, 26f, 58f, 76f, 7f)
            box(text, 26f, 107f, 48f, 5f, 2f)
            box(colors.primary, 33f, 115f, 34f, 9f, 4.5f)
            repeat(7) { box(covers[(it + 1) % 6], 9f + it * 12f, 129f, 9f, 13f, 2f) }
            dots(150f, colors.outline, colors.primary)
        }
        AppLayout.GLASS -> {
            box(text, 8f, 9f, 36f, 7f, 2f)
            repeat(6) { box(covers[(it + 1) % 6], 8f + it % 2 * 41f, 24f + it / 2 * 48f, 37f, 44f, 6f) }
            repeat(9) { drawCircle(if (it == 2) colors.primary else colors.outline, 1.6f, Offset(94f, 34f + it * 9f)) }
            repeat(5) {
                box(
                    Color.Black.copy(alpha = 0.07f),
                    4.5f + it,
                    136.5f + it,
                    91f - it * 2,
                    21f - it * 2,
                    10.5f - it,
                )
            }
            box(colors.card, 6f, 136f, 88f, 18f, 9f)
            drawRoundRect(
                Color.White.copy(alpha = 0.8f),
                Offset(6f, 136f),
                Size(88f, 18f),
                CornerRadius(9f),
                style = Stroke(1f),
            )
            box(colors.primaryContainer.copy(alpha = 0.9f), 8f, 138f, 20f, 14f, 7f)
            repeat(5) {
                drawCircle(
                    if (it ==
                        0
                    ) {
                        colors.onPrimaryContainer
                    } else {
                        colors.outline
                    },
                    2.8f,
                    Offset(18f + it * 16f, 145f),
                )
            }
        }
        AppLayout.BOOKCASE -> {
            box(text, 8f, 9f, 36f, 7f, 2f)
            val cloth = listOf(Color(0xFFB0532B), Color(0xFF145E70), Color(0xFF8A8468), Color(0xFF8E2F2C), Color(0xFF2F4E3B), Color(0xFF5A3B96))
            repeat(3) { row ->
                val y = 60f + row * 41f
                val front = if (row == 1) 36f else 8f
                box(covers[row + 1], front, y - 33f, 23f, 33f, 1f)
                if (row < 2) drawCircle(colors.primaryContainer, 4.5f, Offset(front + 17f, y - 6f))
                var x = if (row == 1) 8f else 34f
                for (book in 0 until listOf(4, 5, 2)[row]) {
                    if (row == 1 && x in 30f..40f) x = 62f
                    val width = 8f + (book + row) % 3 * 2.5f
                    val height = 31f - (book * 2 + row) % 4 * 2.5f
                    box(cloth[(book + row * 2) % 6], x, y - height, width, height, 1f)
                    box(Color.White.copy(alpha = 0.8f), x + width / 2 - 1f, y - height + 5f, 2f, height * 0.5f, 1f)
                    x += width + 1.5f
                }
                box(colors.secondaryContainer, 0f, y, 100f, 3f)
            }
            box(colors.outlineVariant, 0f, 147f, 100f, 0.8f)
            box(colors.primary, 20f, 147f, 4f, 6f)
            dots(154f, colors.outline, colors.primary)
        }
        AppLayout.MOSAIC -> {
            box(text, 8f, 9f, 36f, 7f, 2f)
            box(colors.ink, 6f, 21f, 26f, 9f, 4f)
            box(colors.tile, 35f, 21f, 24f, 9f, 4f)
            box(colors.tile, 62f, 21f, 20f, 9f, 4f)
            box(covers[2], 6f, 34f, 57f, 54f, 6f)
            drawCircle(colors.primaryContainer, 6.5f, Offset(53f, 78f))
            box(Color.White, 11f, 74f, 30f, 4f, 2f)
            box(colors.primaryContainer, 66f, 34f, 28f, 21f, 6f)
            box(colors.onPrimaryContainer, 71f, 39f, 4f, 8f, 1f)
            box(colors.onPrimaryContainer, 77f, 39f, 4f, 8f, 1f)
            box(covers[3], 66f, 58f, 28f, 30f, 6f)
            box(covers[4], 6f, 91f, 42f, 20f, 6f)
            box(covers[1], 6f, 114f, 26f, 21f, 6f)
            box(covers[5], 35f, 114f, 13f, 21f, 4f)
            box(covers[2], 51f, 91f, 43f, 44f, 6f)
            box(colors.ink, 6f, 140f, 30f, 15f, 5f)
            repeat(4) {
                box(colors.tile, 39f + it * 14f, 140f, 12f, 15f, 4f)
                drawCircle(colors.outline, 2.4f, Offset(45f + it * 14f, 147.5f))
            }
        }
        AppLayout.MAGAZINE -> {
            box(text, 7f, 7f, 52f, 11f, 1f)
            box(text, 0f, 22f, 100f, 2.5f)
            box(colors.outline, 7f, 28f, 30f, 2.5f)
            box(colors.primary, 70f, 28f, 23f, 2.5f)
            box(covers[2], 0f, 34f, 100f, 42f)
            box(colors.primaryContainer, 72f, 38f, 24f, 9f)
            box(colors.background, 0f, 64f, 78f, 12f)
            box(text, 7f, 67f, 60f, 5f, 1f)
            box(text, 7f, 75f, 42f, 5f, 1f)
            repeat(3) {
                val y = 88f + it * 18f
                box(text, 7f, y, 86f, 0.8f)
                box(if (it < 2) colors.primary else colors.outlineVariant, 7f, y + 5f, 5f, 8f, 1f)
                box(if (it < 2) colors.primary else colors.outlineVariant, 13.5f, y + 5f, 5f, 8f, 1f)
                box(text, 25f, y + 5f, 38f - it * 5f, 3.5f, 1f)
                box(colors.outline, 25f, y + 10.5f, 24f, 2f, 1f)
                box(covers[it + 1], 84f, y + 3f, 9f, 12.5f)
            }
            box(text, 0f, 143f, 100f, 2.5f)
            repeat(5) { box(if (it == 0) text else colors.outline, 6f + it * 18.5f, 150f, 14f, 3f, 1f) }
            box(colors.primary, 6f, 155f, 14f, 2f)
        }
    }
}

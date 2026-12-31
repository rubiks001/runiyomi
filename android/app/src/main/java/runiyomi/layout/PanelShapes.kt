package runiyomi.layout

import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** A panel whose end leans over, by a part of its height. */
internal val SlantedEnd: Shape = slanted(start = false)

/** A panel that leans over on both sides. */
internal val Slanted: Shape = slanted(start = true)

private const val SLANT = 0.24f

private fun slanted(start: Boolean) = GenericShape { size, direction ->
    val slant = (size.height * SLANT).coerceAtMost(size.width / 3)
    if (direction == LayoutDirection.Ltr) {
        moveTo(if (start) slant else 0f, 0f)
        lineTo(size.width, 0f)
        lineTo(size.width - slant, size.height)
        lineTo(0f, size.height)
    } else {
        moveTo(0f, 0f)
        lineTo(size.width - if (start) slant else 0f, 0f)
        lineTo(size.width, size.height)
        lineTo(slant, size.height)
    }
    close()
}

/** A panel whose bottom line runs up by [rise]. */
internal class RisingBottom(private val rise: Dp = 14.dp) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ) = Outline.Generic(
        Path().apply {
            val risen = size.height - with(density) { rise.toPx() }
            val isLtr = layoutDirection == LayoutDirection.Ltr
            lineTo(size.width, 0f)
            lineTo(size.width, if (isLtr) risen else size.height)
            lineTo(0f, if (isLtr) size.height else risen)
            close()
        },
    )
}

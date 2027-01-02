package runiyomi.layout

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

/** The height of something with text in it. It grows with the size of the letters, or the last line would be cut off. */
@Composable
internal fun Dp.forText(): Dp = this * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)

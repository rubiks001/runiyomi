package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Colors for the Runiyomi theme, by job as in the brand guidelines 1.0: black, white and purple.
 * Keep presentation-core's colors_runiyomi.xml the same.
 */
internal object RuniyomiColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFFA47BFF),
        onPrimary = Color(0xFF111111),
        primaryContainer = Color(0xFF7C3AED),
        onPrimaryContainer = Color(0xFFFFFFFF),
        inversePrimary = Color(0xFF7C3AED),
        secondary = Color(0xFFA47BFF), // Unread badge
        onSecondary = Color(0xFF111111), // Unread badge text
        secondaryContainer = Color(0xFF4C1D95), // Selected tab
        onSecondaryContainer = Color(0xFFFFFFFF),
        tertiary = Color(0xFFCDB8FF), // Downloaded badge
        onTertiary = Color(0xFF111111), // Downloaded badge text
        tertiaryContainer = Color(0xFF2A2236),
        onTertiaryContainer = Color(0xFFFFFFFF),
        background = Color(0xFF1B1523),
        onBackground = Color(0xFFFFFFFF),
        surface = Color(0xFF1B1523),
        onSurface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFF2A2236), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFFB9B0C8),
        surfaceTint = Color(0xFFA47BFF),
        inverseSurface = Color(0xFFF1EDFB),
        inverseOnSurface = Color(0xFF111111),
        error = Color(0xFFCDB8FF), // Problems are told in words, never by a red colour
        onError = Color(0xFF111111),
        errorContainer = Color(0xFF2A2236),
        onErrorContainer = Color(0xFFFFFFFF),
        outline = Color(0xFF857A99),
        outlineVariant = Color(0xFF3B3346),
        surfaceContainerLowest = Color(0xFF17121E),
        surfaceContainerLow = Color(0xFF221B2C),
        surfaceContainer = Color(0xFF2A2236), // Raised areas
        surfaceContainerHigh = Color(0xFF2A2236),
        surfaceContainerHighest = Color(0xFF352B44),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF7C3AED),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF7C3AED),
        onPrimaryContainer = Color(0xFFFFFFFF),
        inversePrimary = Color(0xFFA47BFF),
        secondary = Color(0xFF7C3AED), // Unread badge
        onSecondary = Color(0xFFFFFFFF), // Unread badge text
        secondaryContainer = Color(0xFFCDB8FF), // Selected tab
        onSecondaryContainer = Color(0xFF111111),
        tertiary = Color(0xFF4C1D95), // Downloaded badge
        onTertiary = Color(0xFFFFFFFF), // Downloaded badge text
        tertiaryContainer = Color(0xFFF1EDFB),
        onTertiaryContainer = Color(0xFF111111),
        background = Color(0xFFFFFFFF),
        onBackground = Color(0xFF111111),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF111111),
        surfaceVariant = Color(0xFFF1EDFB), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFF57505F),
        surfaceTint = Color(0xFF7C3AED),
        inverseSurface = Color(0xFF1B1523),
        inverseOnSurface = Color(0xFFFFFFFF),
        error = Color(0xFF4C1D95), // Problems are told in words, never by a red colour
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFF1EDFB),
        onErrorContainer = Color(0xFF111111),
        outline = Color(0xFF857A99),
        outlineVariant = Color(0xFFDDD3F2),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF8F6FD),
        surfaceContainer = Color(0xFFF1EDFB), // Raised areas
        surfaceContainerHigh = Color(0xFFF1EDFB),
        surfaceContainerHighest = Color(0xFFEAE3F9),
    )
}

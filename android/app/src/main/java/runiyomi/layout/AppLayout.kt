package runiyomi.layout

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import tachiyomi.i18n.MR

/**
 * How the library, the page of a manga, Updates and the bar at the bottom are arranged.
 *
 * Only the looks differ. What can be tapped, held and swiped is the same in all of them.
 */
enum class AppLayout(val titleRes: StringResource, val summaryRes: StringResource) {
    CLASSIC(MR.strings.layout_classic, MR.strings.layout_classic_summary),
    PANELS(MR.strings.layout_panels, MR.strings.layout_panels_summary),
    SHELF(MR.strings.layout_shelf, MR.strings.layout_shelf_summary),
    POSTER(MR.strings.layout_poster, MR.strings.layout_poster_summary),
    INDEX(MR.strings.layout_index, MR.strings.layout_index_summary),
    DECK(MR.strings.layout_deck, MR.strings.layout_deck_summary),
    GLASS(MR.strings.layout_glass, MR.strings.layout_glass_summary),
    ;

    val isClassic get() = this == CLASSIC

    /** Has all categories on one page, whatever is set for the tabs. */
    val showsAllCategories get() = this == SHELF || this == DECK

    /** Has one arrangement for the library, so there is no display mode to choose. */
    val ignoresDisplayMode get() = this == INDEX || this == DECK

    /** Has the library's search and buttons at the bottom, within reach of the thumb. */
    val hasBarAtBottom get() = this == POSTER

    /** Has a search field that is always there, instead of a button for it. */
    val hasSearchField get() = this == SHELF || this == POSTER

    val showsKeepReading get() = this == PANELS || this == SHELF || this == INDEX || this == GLASS

    val showsAlphabet get() = this == INDEX || this == GLASS

    /** The list of chapters is on a card. */
    val usesCards get() = this == SHELF || this == DECK || this == GLASS

    /** Null for Material's own. */
    internal val shapes: Shapes? get() = when (this) {
        CLASSIC -> null
        PANELS -> shapes(0.dp, 0.dp, 0.dp, 0.dp, 0.dp)
        SHELF -> shapes(8.dp, 12.dp, 18.dp, 24.dp, 32.dp)
        POSTER -> shapes(14.dp, 18.dp, 20.dp, 24.dp, 32.dp)
        INDEX -> shapes(2.dp, 4.dp, 4.dp, 8.dp, 12.dp)
        DECK -> shapes(16.dp, 20.dp, 24.dp, 28.dp, 36.dp)
        GLASS -> shapes(12.dp, 18.dp, 22.dp, 28.dp, 36.dp)
    }

    /** Lets the cards of the shelves stand out by day. At night they already do. */
    internal fun adjust(colors: ColorScheme): ColorScheme {
        if (this != SHELF || colors.background.luminance() < 0.5f) return colors
        return colors.copy(
            background = colors.surfaceContainer,
            surface = colors.surfaceContainer,
            surfaceContainerLow = colors.surfaceContainerLowest,
            surfaceContainer = colors.surfaceContainerLowest,
            surfaceContainerHigh = colors.surfaceContainerLowest,
        )
    }
}

/** For things that some layouts have and others don't, unless the user says so. */
enum class ByLayout(val titleRes: StringResource) {
    AS_LAYOUT(MR.strings.by_layout),
    ALWAYS(MR.strings.lock_always),
    NEVER(MR.strings.lock_never),
    ;

    fun resolve(inLayout: Boolean) = when (this) {
        AS_LAYOUT -> inLayout
        ALWAYS -> true
        NEVER -> false
    }
}

val LocalAppLayout: ProvidableCompositionLocal<AppLayout> = staticCompositionLocalOf { AppLayout.CLASSIC }

private fun shapes(extraSmall: Dp, small: Dp, medium: Dp, large: Dp, extraLarge: Dp) = Shapes(
    extraSmall = RoundedCornerShape(extraSmall),
    small = RoundedCornerShape(small),
    medium = RoundedCornerShape(medium),
    large = RoundedCornerShape(large),
    extraLarge = RoundedCornerShape(extraLarge),
)

/** Raised above the page, by day as well as at night. */
internal val ColorScheme.card: Color
    get() = if (background.luminance() < 0.5f) surfaceContainer else surfaceContainerLowest

/** Behind the chosen tab, dates and captions, like a black panel in a manga. */
internal val ColorScheme.ink: Color
    get() = if (background.luminance() < 0.5f) primaryContainer else Color(0xFF111111)

internal val ColorScheme.onInk: Color
    get() = if (background.luminance() < 0.5f) onPrimaryContainer else Color.White

internal val panelLine = 3.dp

internal val lineColor: Color
    @Composable get() = MaterialTheme.colorScheme.onBackground

/** Colours the icons in [content] that would otherwise be as dim as on the page. Changes nothing without a [color]. */
@Composable
internal fun WithIconColor(color: Color?, content: @Composable () -> Unit) {
    if (color == null) return content()
    MaterialTheme(MaterialTheme.colorScheme.copy(onSurfaceVariant = color), content = content)
}

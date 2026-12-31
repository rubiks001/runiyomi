package runiyomi.theme

import dev.icerock.moko.resources.StringResource
import tachiyomi.i18n.MR

/** What shows when the app starts. */
enum class OpeningMode(val titleRes: StringResource) {
    SHORT(MR.strings.opening_short),
    LONG(MR.strings.opening_long),
    NONE(MR.strings.opening_none),
}

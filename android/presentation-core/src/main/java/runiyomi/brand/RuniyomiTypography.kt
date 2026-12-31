package runiyomi.brand

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import tachiyomi.presentation.core.R

/** One file with every weight. Letters it doesn't have, such as Cyrillic or Japanese, come from the phone's own font. */
@OptIn(ExperimentalTextApi::class)
val Archivo = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).map {
        Font(
            resId = R.font.archivo,
            weight = it,
            variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)),
        )
    },
)

/** Only has the letters of "MADE BY RUBIKS". */
internal val RubiksMono = FontFamily(Font(R.font.jetbrains_mono_rubiks, FontWeight.Medium))

/** Material's sizes with the brand's font: headlines extra bold and tight, titles and buttons bold, text medium. */
val RuniyomiTypography: Typography = Typography().run {
    copy(
        displayLarge = displayLarge.headline(),
        displayMedium = displayMedium.headline(),
        displaySmall = displaySmall.headline(),
        headlineLarge = headlineLarge.headline(),
        headlineMedium = headlineMedium.headline(),
        headlineSmall = headlineSmall.headline(),
        titleLarge = titleLarge.inBrand(FontWeight.Bold),
        titleMedium = titleMedium.inBrand(FontWeight.Bold),
        titleSmall = titleSmall.inBrand(FontWeight.Bold),
        bodyLarge = bodyLarge.inBrand(FontWeight.Medium),
        bodyMedium = bodyMedium.inBrand(FontWeight.Medium),
        bodySmall = bodySmall.inBrand(FontWeight.Medium),
        labelLarge = labelLarge.inBrand(FontWeight.Bold),
        labelMedium = labelMedium.inBrand(FontWeight.Bold),
        labelSmall = labelSmall.inBrand(FontWeight.Bold),
    )
}

private fun TextStyle.headline() = copy(
    fontFamily = Archivo,
    fontWeight = FontWeight.ExtraBold,
    letterSpacing = (-0.02).em,
)

private fun TextStyle.inBrand(weight: FontWeight) = copy(
    fontFamily = Archivo,
    fontWeight = weight,
    letterSpacing = 0.em,
)

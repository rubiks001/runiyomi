package eu.kanade.presentation.more

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import runiyomi.brand.MadeByRubiks
import runiyomi.brand.RuniyomiCube
import runiyomi.brand.RuniyomiLogo

/** The cube, or with [full] the whole logo and who made it. */
@Composable
fun LogoHeader(
    iconPadding: PaddingValues = PaddingValues(),
    full: Boolean = false,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (full) {
            Column(
                modifier = Modifier.padding(iconPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                RuniyomiLogo(modifier = Modifier.width(240.dp))
                MadeByRubiks(modifier = Modifier.padding(top = 32.dp))
            }
        } else {
            RuniyomiCube(
                modifier = Modifier
                    .padding(iconPadding)
                    .height(80.dp),
            )
        }

        HorizontalDivider()
    }
}

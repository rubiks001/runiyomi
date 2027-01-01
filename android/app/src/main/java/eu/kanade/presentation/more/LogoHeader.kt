package eu.kanade.presentation.more

import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import runiyomi.brand.MadeByRubiks
import runiyomi.brand.RuniyomiCube
import runiyomi.brand.RuniyomiLogo

/**
 * The cube, or with [full] the whole logo and who made it.
 *
 * @param onTap for the whole logo. It looks like nothing happens, as it's no button.
 */
@Composable
fun LogoHeader(
    iconPadding: PaddingValues = PaddingValues(),
    full: Boolean = false,
    onTap: () -> Unit = {},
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
                RuniyomiLogo(modifier = Modifier.width(240.dp).pointerInput(Unit) { detectTapGestures { onTap() } })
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

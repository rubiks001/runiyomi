package runiyomi.layout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.util.system.toast
import mihon.app.di.appGraph
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeRating
import runiyomi.brand.CubeScene
import runiyomi.moment.CubeMoments
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** Asks how someone likes [layout]. Closing it without an answer means not to ask again. */
@Composable
internal fun RateLayoutDialog(layout: AppLayout, onClose: () -> Unit) {
    val context = LocalContext.current
    val ratings = remember { context.appGraph.layoutRatings }
    var cubes by rememberSaveable { mutableIntStateOf(ratings.use(layout).get().cubes) }
    val name = stringResource(layout.titleRes)
    val skip = {
        ratings.skip(layout)
        onClose()
    }

    AlertDialog(
        onDismissRequest = skip,
        icon = { CubeAnimation(CubeScene.LAYOUT, Modifier.height(64.dp), runs = 3) },
        title = { Text(stringResource(MR.strings.layout_rating_title, name)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CubeRating(
                    value = cubes,
                    onChange = { cubes = it },
                    label = { stringResource(MR.strings.layout_rating_cubes, it) },
                )
                Text(stringResource(MR.strings.layout_rating_text), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            Button(
                enabled = cubes > 0,
                onClick = {
                    ratings.rate(layout, cubes)
                    val thanks = context.stringResource(MR.strings.layout_rating_thanks, name)
                    if (!CubeMoments.show(context, CubeScene.DONE, thanks)) context.toast(thanks)
                    onClose()
                },
            ) {
                Text(stringResource(MR.strings.layout_rating_send))
            }
        },
        dismissButton = {
            TextButton(onClick = skip) { Text(stringResource(MR.strings.onboarding_action_skip)) }
        },
    )
}

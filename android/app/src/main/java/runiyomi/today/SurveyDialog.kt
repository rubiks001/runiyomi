package runiyomi.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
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

/** Asks [survey]. Closing it without an answer means not to ask it again. */
@Composable
internal fun SurveyDialog(survey: Survey, onClose: () -> Unit) {
    val context = LocalContext.current
    val today = remember { context.appGraph.today }
    // From 1, or 0 while nothing is chosen
    var chosen by rememberSaveable { mutableIntStateOf(0) }
    val skip = {
        today.skip(survey)
        onClose()
    }

    AlertDialog(
        onDismissRequest = skip,
        icon = { CubeAnimation(CubeScene.LAYOUT, Modifier.height(64.dp), runs = 3) },
        title = { Text(survey.question) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (survey.isCubes) {
                    CubeRating(
                        value = chosen,
                        onChange = { chosen = it },
                        label = { stringResource(MR.strings.layout_rating_cubes, it) },
                    )
                } else {
                    Column(Modifier.fillMaxWidth().selectableGroup()) {
                        survey.answers.forEachIndexed { index, answer ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(selected = chosen == index + 1, role = Role.RadioButton) { chosen = index + 1 }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                RadioButton(selected = chosen == index + 1, onClick = null)
                                Text(answer, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
                Text(stringResource(MR.strings.survey_text), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            Button(
                enabled = chosen > 0,
                onClick = {
                    today.answer(survey, chosen)
                    today.sendSoon()
                    val thanks = context.stringResource(MR.strings.survey_thanks)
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

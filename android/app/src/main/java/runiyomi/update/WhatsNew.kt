package runiyomi.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.kanade.domain.base.BasePreferences
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.util.system.openInBrowser
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeScene
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

/** What a version brought, told once after updating to it. Someone new to the app has nothing to compare it with. */
object WhatsNew {

    /** The version the notes below are about. */
    private const val VERSION_CODE = 54

    private val notes = listOf(
        MR.strings.whats_new_spotlight,
        MR.strings.whats_new_size,
        MR.strings.whats_new_quick,
        MR.strings.whats_new_notifications,
        MR.strings.whats_new_side_bar,
        MR.strings.whats_new_videos,
        MR.strings.whats_new_store,
        MR.strings.whats_new_removed,
        MR.strings.whats_new_rating,
    )

    /** Call before the version that was used last is replaced by this one. */
    fun prepare(lastVersionCode: Int, preferences: BasePreferences) {
        if (lastVersionCode in 1..<VERSION_CODE && BuildConfig.VERSION_CODE >= VERSION_CODE) {
            preferences.showWhatsNew.set(true)
        }
    }

    @Composable
    fun Dialog(preferences: BasePreferences) {
        val isNew = preferences.showWhatsNew.collectAsState()
        if (!isNew.value) return
        val context = LocalContext.current
        val close = { preferences.showWhatsNew.set(false) }
        AlertDialog(
            onDismissRequest = close,
            icon = { CubeAnimation(CubeScene.DONE, Modifier.height(72.dp)) },
            title = { Text(stringResource(MR.strings.whats_new_title, BuildConfig.VERSION_NAME.substringBefore('-'))) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    notes.forEach { note ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("\u2022")
                            Text(stringResource(note))
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = close) { Text(stringResource(MR.strings.whats_new_close)) } },
            dismissButton = {
                TextButton(
                    onClick = {
                        close()
                        context.openInBrowser(WEBSITE)
                    },
                ) {
                    Text(stringResource(MR.strings.whats_new_everything))
                }
            },
        )
    }

    private const val WEBSITE = "https://runiyomi.rubiks.website/#new"
}

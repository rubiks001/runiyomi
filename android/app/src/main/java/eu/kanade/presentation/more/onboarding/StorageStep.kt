package eu.kanade.presentation.more.onboarding

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.more.settings.screen.SettingsDataScreen
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import runiyomi.local.PickerFolder
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.storage.service.AppFolder
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import java.io.File

/** Where downloads, backups and local manga go: the folder that the app makes itself, unless the user wants another. */
internal class StorageStep : OnboardingStep {

    private enum class Choice { DEFAULT, BEFORE, OTHER }

    private var places by mutableStateOf<AppFolder.Places?>(null)
    private var choice by mutableStateOf(Choice.DEFAULT)

    /** What was opened in Android's picker last. */
    private var picked: Choice? = null

    /** What the chosen folder still needs before going on. Only there while the step is shown. */
    private var finish: ((next: () -> Unit) -> Unit)? = null

    override val isComplete: Boolean
        get() = places != null

    override fun onAccept(next: () -> Unit) {
        finish?.invoke(next)
    }

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val graph = remember { context.appGraph }
        val location = graph.storagePreferences.baseStorageDirectory
        val locationUri by location.collectAsState()
        // What to do once the folder is there
        var next by remember { mutableStateOf<(() -> Unit)?>(null) }
        var opened by remember { mutableStateOf(Choice.OTHER) }

        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                SettingsDataScreen.useStorageLocation(context, location, uri)
                choice = opened
                picked = opened
                next?.invoke()
            }
            next = null
        }
        val open = { which: Choice, start: File, then: (() -> Unit)? ->
            opened = which
            next = then
            try {
                picker.launch(PickerFolder.start(start))
            } catch (_: ActivityNotFoundException) {
                context.toast(MR.strings.file_picker_error)
            }
        }
        val makeDefault = { then: (() -> Unit)? ->
            val folder = places!!.default
            if (graph.appFolder.use(folder)) {
                picked = null
                then?.invoke()
            } else {
                context.toast(context.stringResource(MR.strings.storage_failed_to_create_directory, folder.path))
            }
        }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isAllowed ->
            if (isAllowed) makeDefault(next)
            next = null
        }

        LaunchedEffect(Unit) {
            if (places != null) return@LaunchedEffect
            val found = withContext(Dispatchers.IO) { graph.appFolder.look() }
            choice = when {
                // Someone can go through the setup again later
                location.isSet() && location.get() != location.defaultValue() -> Choice.OTHER
                found.before != null -> Choice.BEFORE
                else -> Choice.DEFAULT
            }
            places = found
        }
        DisposableEffect(Unit) {
            finish = { then ->
                when (choice) {
                    Choice.OTHER -> then()
                    // Android shows what's in it once it was opened
                    Choice.BEFORE -> if (picked == Choice.BEFORE) then() else open(Choice.BEFORE, places!!.before!!, then)
                    Choice.DEFAULT -> if (graph.appFolder.isAllowed()) {
                        makeDefault(then)
                    } else {
                        next = then
                        ask.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    }
                }
            }
            onDispose { finish = null }
        }

        val found = places ?: return
        Column(
            modifier = Modifier
                .padding(16.dp)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            Text(
                text = stringResource(MR.strings.onboarding_storage_where, stringResource(MR.strings.app_name)),
                style = MaterialTheme.typography.titleMedium,
            )
            found.before?.let { before ->
                FolderChoice(
                    title = stringResource(MR.strings.onboarding_storage_before),
                    place = context.placeOf(before.path),
                    text = stringResource(MR.strings.onboarding_storage_before_summary),
                    isChosen = choice == Choice.BEFORE,
                    onClick = { choice = Choice.BEFORE },
                )
            }
            FolderChoice(
                title = stringResource(
                    if (found.before == null) {
                        MR.strings.onboarding_storage_default
                    } else {
                        MR.strings.onboarding_storage_new
                    },
                ),
                place = context.placeOf(found.default.path),
                text = stringResource(MR.strings.onboarding_storage_default_summary).takeIf { found.before == null },
                isChosen = choice == Choice.DEFAULT,
                onClick = { choice = Choice.DEFAULT },
            )
            FolderChoice(
                title = stringResource(MR.strings.onboarding_storage_other),
                place = remember(locationUri, choice) {
                    SettingsDataScreen.folderPath(context, locationUri)?.let { context.placeOf(it) }
                }.takeIf { choice == Choice.OTHER },
                text = stringResource(MR.strings.onboarding_storage_other_summary),
                isChosen = choice == Choice.OTHER,
                onClick = { open(Choice.OTHER, Environment.getExternalStorageDirectory(), null) },
            )
        }
    }

    @Composable
    private fun FolderChoice(title: String, place: String?, text: String?, isChosen: Boolean, onClick: () -> Unit) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (isChosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = isChosen, role = Role.RadioButton, onClick = onClick)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = isChosen, onClick = null)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(text = title, style = MaterialTheme.typography.titleSmall)
                    place?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium) }
                    text?.let { Text(text = it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }

    /** "Internal storage › Documents › Runiyomi" instead of the whole path. */
    private fun Context.placeOf(path: String): String {
        val storage = Environment.getExternalStorageDirectory().path
        if (path != storage && !path.startsWith("$storage/")) return path
        val folders = path.removePrefix(storage).split('/').filter { it.isNotEmpty() }
        return (listOf(stringResource(MR.strings.local_internal_storage)) + folders).joinToString(" › ")
    }
}

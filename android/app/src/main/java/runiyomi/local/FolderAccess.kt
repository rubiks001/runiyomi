package runiyomi.local

import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import eu.kanade.presentation.more.settings.screen.SettingsDataScreen
import eu.kanade.tachiyomi.util.system.toast
import mihon.app.di.appGraph
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import java.io.File

/** Folders on the phone as Android's folder picker knows them. */
object PickerFolder {
    private const val AUTHORITY = "com.android.externalstorage.documents"

    fun id(folder: File, storage: File): String = "primary:" + folder.relativeTo(storage).invariantSeparatorsPath

    /** Where the picker should open. */
    fun start(folder: File): Uri =
        DocumentsContract.buildDocumentUri(AUTHORITY, id(folder, Environment.getExternalStorageDirectory()))

    fun isSame(picked: Uri, folder: File): Boolean =
        picked.authority == AUTHORITY &&
            DocumentsContract.getTreeDocumentId(picked) == id(folder, Environment.getExternalStorageDirectory())
}

/** Says that Android hides files in the main folder, as the names of their folders show without them. */
@Composable
fun HiddenFilesNotice(modifier: Modifier = Modifier) {
    val allow = rememberFolderAccess() ?: return
    Surface(
        onClick = allow,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = stringResource(MR.strings.local_folders_allow),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(MR.strings.local_folders_allow_summary),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/**
 * Lets Runiyomi see what the user copied into the folder that it made itself, by opening Android's picker in it.
 * Null when nothing is hidden.
 */
@Composable
fun rememberFolderAccess(): (() -> Unit)? {
    val context = LocalContext.current
    val graph = remember { context.appGraph }
    val location = graph.storagePreferences.baseStorageDirectory
    val uri by location.collectAsState()
    val folder = remember(uri) { uri.toUri().path?.let(::File) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { picked ->
        when {
            picked == null || folder == null -> Unit
            // Any other folder would move the downloads and backups
            PickerFolder.isSame(picked, folder) -> SettingsDataScreen.useStorageLocation(context, location, picked)
            else -> context.toast(context.stringResource(MR.strings.local_folders_allow_wrong, folder.name))
        }
    }
    if (folder == null || !graph.appFolder.hidesFiles(uri)) return null
    return {
        try {
            pick.launch(PickerFolder.start(folder))
        } catch (_: ActivityNotFoundException) {
            context.toast(MR.strings.file_picker_error)
        }
    }
}

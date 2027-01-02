package runiyomi.local

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.hippo.unifile.UniFile
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.Delete
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.storage.displayablePath
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import tachiyomi.source.local.io.PhoneVideos

/** Lists the folders the local source reads, and lets the user add and remove them. */
class LocalFoldersScreen : Screen() {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val preferences = remember { context.appGraph.storagePreferences }
        val folders by preferences.localFolders.collectAsState()
        val allowAccess = rememberFolderAccess()
        var folderToRemove by rememberSaveable { mutableStateOf<String?>(null) }

        val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            val folder = uri?.let { keepAccess(context, it) } ?: return@rememberLauncherForActivityResult
            if (folder in folders) {
                context.toast(MR.strings.local_folders_exists)
            } else {
                preferences.localFolders.set(folders + folder)
            }
        }

        Scaffold(
            topBar = {
                AppBar(
                    title = stringResource(MR.strings.local_folders),
                    navigateUp = navigator::pop,
                    scrollBehavior = it,
                )
            },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    text = { Text(stringResource(MR.strings.local_folders_add)) },
                    icon = { Icon(MaterialSymbols.Rounded.Add, contentDescription = stringResource(MR.strings.local_folders_add)) },
                    onClick = {
                        try {
                            pickFolder.launch(null)
                        } catch (_: ActivityNotFoundException) {
                            context.toast(MR.strings.file_picker_error)
                        }
                    },
                )
            },
        ) { contentPadding ->
            ScrollbarLazyColumn(contentPadding = contentPadding) {
                item {
                    Text(
                        text = stringResource(MR.strings.local_folders_info),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(MR.strings.local_folders_main)) },
                        supportingContent = { Text(stringResource(MR.strings.local_folders_main_summary)) },
                    )
                }
                allowAccess?.let { allow ->
                    item {
                        ListItem(
                            headlineContent = { Text(stringResource(MR.strings.local_folders_allow)) },
                            supportingContent = { Text(stringResource(MR.strings.local_folders_allow_summary)) },
                            modifier = Modifier.clickable(onClick = allow),
                        )
                    }
                }
                item { PhoneVideosSetting(preferences.showPhoneVideos) }
                items(folders.sorted(), key = { it }) { folder ->
                    val status by folderStatus(folder)
                    ListItem(
                        headlineContent = { Text(status.path) },
                        supportingContent = if (status.isReachable) {
                            null
                        } else {
                            {
                                Text(
                                    text = stringResource(MR.strings.local_folders_unreachable),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        },
                        trailingContent = {
                            IconButton(onClick = { folderToRemove = folder }) {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.Delete,
                                    contentDescription = stringResource(MR.strings.action_remove),
                                )
                            }
                        },
                    )
                }
                // Keeps the last folder clear of the button
                item { Text("", modifier = Modifier.padding(vertical = 32.dp)) }
            }
        }

        folderToRemove?.let { folder ->
            val status by folderStatus(folder)
            AlertDialog(
                onDismissRequest = { folderToRemove = null },
                title = { Text(stringResource(MR.strings.local_folders_remove)) },
                text = { Text(stringResource(MR.strings.local_folders_remove_summary, status.path)) },
                dismissButton = {
                    TextButton(onClick = { folderToRemove = null }) {
                        Text(stringResource(MR.strings.action_cancel))
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            preferences.localFolders.set(folders - folder)
                            folderToRemove = null
                        },
                    ) {
                        Text(stringResource(MR.strings.action_remove))
                    }
                },
            )
        }
    }

    @Composable
    private fun PhoneVideosSetting(preference: Preference<Boolean>) {
        val context = LocalContext.current
        val phoneVideos = remember { PhoneVideos(context.applicationContext) }
        val isOn by preference.collectAsState()
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isAllowed ->
            if (isAllowed) preference.set(true) else context.toast(MR.strings.local_phone_videos_denied)
        }
        ListItem(
            headlineContent = { Text(stringResource(MR.strings.local_phone_videos)) },
            supportingContent = { Text(stringResource(MR.strings.local_phone_videos_summary)) },
            trailingContent = { Switch(checked = isOn && phoneVideos.isAllowed(), onCheckedChange = null) },
            modifier = Modifier.toggleable(value = isOn && phoneVideos.isAllowed(), role = Role.Switch) { turnOn ->
                when {
                    !turnOn -> preference.set(false)
                    phoneVideos.isAllowed() -> preference.set(true)
                    else -> ask.launch(PhoneVideos.PERMISSION)
                }
            },
        )
    }

    private data class FolderStatus(val path: String, val isReachable: Boolean)

    @Composable
    private fun folderStatus(folder: String) = LocalContext.current.let { context ->
        produceState(FolderStatus(folder.toUri().lastPathSegment ?: folder, isReachable = true), folder) {
            value = withContext(Dispatchers.IO) {
                val directory = UniFile.fromUri(context, folder.toUri())
                FolderStatus(
                    path = directory?.displayablePath ?: value.path,
                    isReachable = directory?.isDirectory == true,
                )
            }
        }
    }

    private fun keepAccess(context: Context, uri: Uri): String? {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (e: SecurityException) {
            // Some devices can't grant this, but still allow access
            logcat(LogPriority.ERROR, e)
            context.toast(MR.strings.file_picker_uri_permission_unsupported)
        }
        return UniFile.fromUri(context, uri)?.uri?.toString()
    }
}

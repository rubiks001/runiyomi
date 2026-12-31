package runiyomi.saved

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.system.toShareIntent
import eu.kanade.tachiyomi.util.system.toast
import runiyomi.brand.CubeScene
import runiyomi.local.DeleteLocalFilesDialog
import runiyomi.moment.CubeMoments
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** Shows the images saved from the reader, and lets the user view, share, edit, rename and delete them. */
class SavedPagesScreen : Screen() {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<SavedPagesViewModel>()
        val state by viewModel.state.collectAsState()
        val gridState = rememberLazyGridState()

        var toDelete by remember { mutableStateOf<List<SavedPage>>(emptyList()) }
        var toRename by remember { mutableStateOf<SavedPage?>(null) }
        var showOptions by rememberSaveable { mutableStateOf(false) }
        var canSeeAll by remember { mutableStateOf(context.canReadAllImages()) }

        val askForAccess = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            viewModel.onAccessResult(it.resultCode == Activity.RESULT_OK)
        }
        val askToReadAll = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            canSeeAll = it
            if (!it) context.toast(MR.strings.saved_pages_permission_denied)
            viewModel.load()
        }

        // Also finds what changed while the app was in the background
        LifecycleResumeEffect(Unit) {
            canSeeAll = context.canReadAllImages()
            viewModel.load()
            onPauseOrDispose {}
        }

        LaunchedEffect(Unit) {
            viewModel.events.collect { event ->
                when (event) {
                    is SavedPagesViewModel.Event.Message -> context.toast(event.text)
                    is SavedPagesViewModel.Event.Edited ->
                        CubeMoments.showOrToast(context, CubeScene.CROP, event.text)
                    is SavedPagesViewModel.Event.AskForAccess ->
                        askForAccess.launch(IntentSenderRequest.Builder(event.request).build())
                }
            }
        }

        val share: (List<SavedPage>) -> Unit = { pages ->
            if (pages.isNotEmpty()) context.share(viewModel.shareUris(pages))
        }

        val editing = state.pages.find { it.uri == state.editing }
        val isViewing = state.viewing != null && state.pages.isNotEmpty()

        when {
            editing != null -> {
                BackHandler(onBack = viewModel::closeEditor)
                SavedPageEditor(
                    page = editing,
                    isSaving = state.isSaving,
                    open = viewModel::openForEditing,
                    onClose = viewModel::closeEditor,
                    onReplace = { viewModel.replace(editing, it) },
                    onSaveCopy = { viewModel.saveCopy(editing, it) },
                )
            }
            isViewing -> {
                BackHandler { viewModel.view(null) }
                SavedPageViewer(
                    pages = state.pages,
                    current = state.viewing,
                    read = viewModel::read,
                    onShow = viewModel::view,
                    onClose = { viewModel.view(null) },
                    onShare = { share(listOf(it)) },
                    onEdit = viewModel::edit,
                    onRename = { toRename = it },
                    onDelete = { toDelete = listOf(it) },
                )
            }
            else -> {
                BackHandler(enabled = state.selection.isNotEmpty()) { viewModel.clearSelection() }
                BackHandler(enabled = state.selection.isEmpty() && state.query != null) { viewModel.search(null) }
                SavedPagesGrid(
                    state = state,
                    gridState = gridState,
                    preferences = viewModel.preferences,
                    navigateUp = navigator::pop,
                    onSearch = viewModel::search,
                    onOpen = viewModel::view,
                    onToggle = viewModel::toggle,
                    onToggleAll = viewModel::toggleAll,
                    onInvertSelection = viewModel::invertSelection,
                    onClearSelection = viewModel::clearSelection,
                    onShareSelected = { share(state.selected) },
                    onDeleteSelected = { toDelete = state.selected },
                    onShowOptions = { showOptions = true },
                    onFindOlder = { askToReadAll.launch(readPermission) }.takeUnless { canSeeAll },
                )
            }
        }

        if (showOptions) {
            SavedPagesOptions(viewModel.preferences, onDismissRequest = { showOptions = false })
        }

        if (toDelete.isNotEmpty()) {
            // The dialog clears the list before it confirms
            val pages = toDelete
            DeleteLocalFilesDialog(
                message = pages.singleOrNull()?.name
                    ?: stringResource(MR.strings.saved_pages_delete_count, pages.size),
                onDismissRequest = { toDelete = emptyList() },
                onConfirm = { viewModel.delete(pages) },
            )
        }

        toRename?.let { page ->
            RenameSavedPageDialog(
                page = page,
                onDismissRequest = { toRename = null },
                onConfirm = { viewModel.rename(page, it) },
            )
        }
    }

    private fun Context.share(uris: List<Uri>) {
        val intent = if (uris.size == 1) {
            uris.single().toShareIntent(this, "image/*")
        } else {
            uris.toShareIntent(this)
        }
        startActivity(intent)
    }

    private fun List<Uri>.toShareIntent(context: Context): Intent {
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(this@toShareIntent))
            clipData = ClipData.newRawUri(null, first()).also { clip ->
                drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            }
            type = "image/*"
            flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
        return Intent.createChooser(send, context.stringResource(MR.strings.action_share))
    }
}

/**
 * Android shows an app only the images it saved since it was installed. This lets it see the older ones.
 * Before Android 10 it's also needed to see and change any saved image.
 */
private val readPermission = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> Manifest.permission.READ_MEDIA_IMAGES
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> Manifest.permission.READ_EXTERNAL_STORAGE
    else -> Manifest.permission.WRITE_EXTERNAL_STORAGE
}

private fun Context.canReadAllImages() =
    ContextCompat.checkSelfPermission(this, readPermission) == PackageManager.PERMISSION_GRANTED

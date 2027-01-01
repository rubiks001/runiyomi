package runiyomi.trash

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import runiyomi.trash.TrashedItem.Kind
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.VideoUtil
import tachiyomi.i18n.MR
import kotlin.time.Clock

/**
 * Says what was just deleted and offers to undo it, on whichever screen the user is by then.
 *
 * @param onUndone called after a page was put back, as the open chapter doesn't have it yet.
 */
@Composable
fun UndoMessages(modifier: Modifier = Modifier, onUndone: () -> Unit = {}) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val trash = remember { context.appGraph.trash }
    val hostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val currentOnUndone by rememberUpdatedState(onUndone)

    LaunchedEffect(trash, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            trash.notice.collectLatest { notice ->
                if (notice == null) return@collectLatest
                // Too late if the user left the app in the meantime
                if (Clock.System.now().toEpochMilliseconds() - notice.at > MAX_AGE) {
                    trash.dismiss(notice)
                    return@collectLatest
                }
                val result = hostState.showSnackbar(
                    message = when {
                        notice.count > 1 -> context.stringResource(MR.strings.trash_deleted_count, notice.count)
                        notice.kind == Kind.MANGA -> context.stringResource(MR.strings.trash_deleted_manga)
                        notice.kind == Kind.PAGE && !VideoUtil.isVideo(notice.title) ->
                            context.stringResource(MR.strings.trash_deleted_page)
                        else -> context.stringResource(MR.strings.trash_deleted)
                    },
                    actionLabel = context.stringResource(MR.strings.action_undo),
                    duration = SnackbarDuration.Long,
                )
                if (result != SnackbarResult.ActionPerformed) {
                    trash.dismiss(notice)
                } else {
                    // Undoing also takes the notice away, which ends this block
                    scope.launch {
                        if (!trash.undo(notice)) {
                            context.toast(MR.strings.trash_restore_failed)
                        } else if (notice.kind == Kind.PAGE) {
                            currentOnUndone()
                        }
                    }
                }
            }
        }
    }

    // Clear of the tabs and buttons at the bottom
    SnackbarHost(hostState, modifier.navigationBarsPadding().padding(bottom = 80.dp))
}

private const val MAX_AGE = 20_000L

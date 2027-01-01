package runiyomi.moment

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import eu.kanade.tachiyomi.util.system.activeNetworkState
import eu.kanade.tachiyomi.util.system.networkStateFlow
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import runiyomi.brand.CubeScene
import tachiyomi.i18n.MR
import kotlin.time.Duration.Companion.seconds

/** The cube falls asleep when the connection is lost, and is glad when it's back. */
@Composable
fun ConnectionMoments() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            context.isConnectedFlow().changes().collect { isConnected ->
                if (isConnected) {
                    CubeMoments.show(context, CubeScene.DONE, MR.strings.connection_back)
                } else {
                    CubeMoments.show(context, CubeScene.OFFLINE, MR.strings.connection_lost)
                }
            }
        }
    }
}

private fun Context.isConnectedFlow() = networkStateFlow()
    .map { it.isConnected }
    // Nothing is reported while there is no connection
    .onStart { emit(activeNetworkState().isConnected) }

/**
 * Leaves out how it is at first, which the user didn't see change, and short gaps such as those between Wi-Fi and mobile
 * data.
 */
@OptIn(FlowPreview::class)
internal fun Flow<Boolean>.changes(): Flow<Boolean> = debounce(2.seconds).distinctUntilChanged().drop(1)

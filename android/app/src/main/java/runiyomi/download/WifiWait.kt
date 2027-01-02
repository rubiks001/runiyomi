package runiyomi.download

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import eu.kanade.tachiyomi.util.system.activeNetworkState
import eu.kanade.tachiyomi.util.system.networkStateFlow
import mihon.app.di.appGraph
import tachiyomi.presentation.core.util.collectAsState

/** Whether downloads wait because they are only for Wi-Fi, which otherwise only a notification says. */
@Composable
fun waitsForWifi(): Boolean {
    val context = LocalContext.current
    val onlyWifi by remember { context.appGraph.downloadPreferences.downloadOnlyOverWifi }.collectAsState()
    val isWifi by produceState(context.activeNetworkState().isWifi) { context.networkStateFlow().collect { value = it.isWifi } }
    return onlyWifi && !isWifi
}

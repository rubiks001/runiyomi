package runiyomi.moment

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import mihon.app.di.appGraph
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeScene
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import kotlin.math.ceil
import kotlin.time.Duration.Companion.milliseconds

/** Shows with a movement of the cube what just happened, where there would otherwise be a toast. */
object CubeMoments {

    private class Moment(val scene: CubeScene, val text: String) {
        /** Short ones play again, so that the text can be read. */
        val runs = ceil(MIN_SECONDS / scene.seconds).toInt()
    }

    private val moments = MutableSharedFlow<Moment>(extraBufferCapacity = 4)

    /** @return false if the user turned these off or has none of the app's screens open. */
    fun show(context: Context, scene: CubeScene, text: String): Boolean {
        if (!context.appGraph.uiPreferences.smallAnimations.get()) return false
        return moments.subscriptionCount.value > 0 && moments.tryEmit(Moment(scene, text))
    }

    fun show(context: Context, scene: CubeScene, text: StringResource) =
        show(context, scene, context.stringResource(text))

    /** Call on the main thread. */
    fun showOrToast(context: Context, scene: CubeScene, text: StringResource) {
        if (!show(context, scene, text)) context.toast(text)
    }

    /** Lets touches through to what is below it. */
    @Composable
    fun Host(modifier: Modifier = Modifier) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        var isShown by remember { mutableStateOf(false) }
        // Kept while it fades out
        var shown by remember { mutableStateOf<Moment?>(null) }

        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    moments.collectLatest { moment ->
                        shown = moment
                        isShown = true
                        delay((moment.runs * moment.scene.seconds * 1000).toInt().milliseconds)
                        isShown = false
                    }
                } finally {
                    isShown = false
                }
            }
        }

        AnimatedVisibility(
            visible = isShown,
            // Clear of the tabs and buttons at the bottom
            modifier = modifier.navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 96.dp),
            enter = fadeIn() + scaleIn(initialScale = 0.8f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
        ) {
            val moment = shown ?: return@AnimatedVisibility
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(start = 20.dp, end = 24.dp, top = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CubeAnimation(moment.scene, Modifier.height(44.dp), runs = moment.runs)
                    Text(
                        text = moment.text,
                        modifier = Modifier
                            .widthIn(max = 320.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }

    /** For dialogs that ask before something is deleted. Null if the user turned the animations off. */
    @Composable
    fun warningIcon(): (@Composable () -> Unit)? {
        val context = LocalContext.current
        val isOn by remember { context.appGraph.uiPreferences.smallAnimations }.collectAsState()
        return if (isOn) WarningIcon else null
    }

    private val WarningIcon: @Composable () -> Unit = {
        CubeAnimation(CubeScene.WARNING, Modifier.height(56.dp), runs = 1)
    }

    private const val MIN_SECONDS = 2.4f
}

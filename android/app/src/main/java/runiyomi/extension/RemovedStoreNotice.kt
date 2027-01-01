package runiyomi.extension

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import coil3.request.ImageRequest
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.util.system.toast
import mihon.app.di.appGraph
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeScene
import runiyomi.brand.halvesApart
import runiyomi.layout.LocalAppLayout
import runiyomi.moment.CubeMoments
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** The sources that don't work anymore because the user removed the store they came from. */
val LocalLostSources = staticCompositionLocalOf { emptyMap<Long, RemovedStore>() }

/** The removed store this extension came from, if no other one stands in for it. */
fun List<RemovedStore>.storeOf(extension: Extension): RemovedStore? {
    if (extension !is Extension.Installed || extension.store != null) return null
    return find { it.signingKey in extension.signatures }
}

/** Shows a cover as come apart if the store its source is from was removed. */
@Composable
internal fun Modifier.lostSource(cover: Any?, hasSign: Boolean = true): Modifier {
    val lost = LocalLostSources.current
    if (lost.isEmpty() || sourceOf(cover) !in lost) return this
    val description = stringResource(MR.strings.store_removed)
    return semantics { stateDescription = description }.halvesApart(hasSign)
}

private fun sourceOf(cover: Any?): Long? = when (cover) {
    is MangaCover -> cover.sourceId
    is Manga -> cover.source
    is ImageRequest -> sourceOf(cover.data)
    else -> null
}

fun Context.bringBack(store: RemovedStore) {
    appGraph.removedStores.bringBack(store)
    val text = stringResource(MR.strings.store_removed_is_back, store.name)
    if (!CubeMoments.show(this, CubeScene.RESTORE, text)) toast(text)
}

/** On the page of a manga whose source is lost: what that means, and the ways out. */
@Composable
internal fun RemovedStoreCard(store: RemovedStore, onMigrate: (() -> Unit)?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val line = MaterialTheme.colorScheme.outline
    val corner = if (LocalAppLayout.current.isClassic) 12.dp else 16.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            // Dashed, as the place of something that was taken out
            .drawBehind {
                val stroke = 1.5.dp.toPx()
                drawRoundRect(
                    color = line,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(corner.toPx()),
                    style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))),
                )
            }
            .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        CubeAnimation(CubeScene.DISCONNECTED, Modifier.padding(top = 10.dp).height(58.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(MR.strings.store_removed), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(MR.strings.store_removed_manga, store.name),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Button(onClick = { context.bringBack(store) }) {
                    Text(stringResource(MR.strings.store_removed_add_back))
                }
                if (onMigrate != null) {
                    TextButton(onClick = onMigrate) { Text(stringResource(MR.strings.action_migrate)) }
                }
            }
        }
    }
}

/** For an extension that is switched off because its store was removed. */
@Composable
internal fun RemovedStoreDialog(
    store: RemovedStore,
    onTrust: () -> Unit,
    onUninstall: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = { CubeAnimation(CubeScene.DISCONNECTED, Modifier.height(72.dp)) },
        title = { Text(stringResource(MR.strings.store_removed)) },
        text = { Text(stringResource(MR.strings.store_removed_extension, store.name)) },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                Button(
                    onClick = {
                        context.bringBack(store)
                        onDismissRequest()
                    },
                ) {
                    Text(stringResource(MR.strings.store_removed_add_back))
                }
                TextButton(
                    onClick = {
                        onTrust()
                        onDismissRequest()
                    },
                ) {
                    Text(stringResource(MR.strings.store_removed_use_anyway))
                }
                TextButton(
                    onClick = {
                        onUninstall()
                        onDismissRequest()
                    },
                ) {
                    Text(stringResource(MR.strings.ext_uninstall))
                }
            }
        },
    )
}

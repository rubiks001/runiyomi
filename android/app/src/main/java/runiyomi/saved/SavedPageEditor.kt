package runiyomi.saved

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import kotlinx.coroutines.CancellationException
import logcat.LogPriority
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.RotateLeft
import mihon.icons.materialsymbols.rounded.RotateRight
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeScene
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.math.abs
import kotlin.math.min

/** Crops and turns an image. Nothing is written until the user picks a copy or confirms replacing it. */
@Composable
fun SavedPageEditor(
    page: SavedPage,
    isSaving: Boolean,
    open: suspend (SavedPage) -> EditablePage,
    onClose: () -> Unit,
    onReplace: (PageEdit) -> Unit,
    onSaveCopy: (PageEdit) -> Unit,
) {
    var editable by remember { mutableStateOf<EditablePage?>(null) }
    var error by remember { mutableStateOf<StringResource?>(null) }
    var edit by rememberSaveable(stateSaver = pageEditSaver) { mutableStateOf(PageEdit()) }
    var confirmReplace by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(page) {
        try {
            editable = open(page)
        } catch (e: CancellationException) {
            throw e
        } catch (_: AnimatedPageException) {
            error = MR.strings.saved_pages_edit_animated
        } catch (e: Exception) {
            page.logcat(LogPriority.ERROR, e)
            error = MR.strings.saved_pages_open_failed
        } catch (_: OutOfMemoryError) {
            error = MR.strings.saved_pages_too_large
        }
    }

    Scaffold(
        topBar = {
            AppBar(
                title = stringResource(MR.strings.saved_pages_edit),
                navigateUp = onClose,
                navigationIcon = MaterialSymbols.Rounded.Close,
                actions = {
                    val isReady = editable != null
                    AppBarActions(
                        listOf(
                            AppBar.Action(
                                title = stringResource(MR.strings.action_reset),
                                icon = MaterialSymbols.Rounded.Refresh,
                                onClick = { edit = PageEdit() },
                                enabled = isReady && !edit.isUnchanged,
                            ),
                            AppBar.Action(
                                title = stringResource(MR.strings.saved_pages_rotate_left),
                                icon = MaterialSymbols.Rounded.RotateLeft,
                                onClick = { edit = edit.turnLeft() },
                                enabled = isReady,
                            ),
                            AppBar.Action(
                                title = stringResource(MR.strings.saved_pages_rotate_right),
                                icon = MaterialSymbols.Rounded.RotateRight,
                                onClick = { edit = edit.turnRight() },
                                enabled = isReady,
                            ),
                        ),
                    )
                },
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val canSave = editable != null && !edit.isUnchanged && !isSaving
                if (editable?.canReplace == true) {
                    OutlinedButton(
                        onClick = { confirmReplace = true },
                        enabled = canSave,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(MR.strings.saved_pages_replace))
                    }
                }
                Button(
                    onClick = { onSaveCopy(edit) },
                    enabled = canSave,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(MR.strings.saved_pages_save_copy))
                }
            }
        },
    ) { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            val preview = editable?.preview
            when {
                error != null -> Text(stringResource(error!!))
                isSaving -> CubeAnimation(CubeScene.CROP, Modifier.height(96.dp).progressSemantics())
                preview == null -> CircularProgressIndicator()
                else -> {
                    val image = remember(preview, edit.quarterTurns) { preview.turned(edit.quarterTurns) }
                    CropPreview(
                        image = image.asImageBitmap(),
                        crop = edit.crop,
                        onCrop = { edit = edit.copy(crop = it) },
                    )
                }
            }
        }
    }

    if (confirmReplace) {
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text(stringResource(MR.strings.saved_pages_replace)) },
            text = { Text(stringResource(MR.strings.saved_pages_replace_warning)) },
            dismissButton = {
                TextButton(onClick = { confirmReplace = false }) { Text(stringResource(MR.strings.action_cancel)) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmReplace = false
                        onReplace(edit)
                    },
                ) {
                    Text(stringResource(MR.strings.saved_pages_replace), color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }
}

@Composable
private fun CropPreview(
    image: ImageBitmap,
    crop: CropArea,
    onCrop: (CropArea) -> Unit,
) {
    BoxWithConstraints(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val shown = remember(image, constraints) {
            fit(image.width, image.height, constraints.maxWidth, constraints.maxHeight)
        }
        // Lets a finger hold an edge from outside the image too
        val reach = with(density) { 24.dp.toPx() }
        val currentCrop by rememberUpdatedState(crop)
        val currentOnCrop by rememberUpdatedState(onCrop)
        val size = with(density) { Modifier.size(shown.width.toDp(), shown.height.toDp()) }
        // Larger than the space there is, which size() would not allow
        val touchSize = with(density) {
            Modifier.requiredSize((shown.width + 2 * reach).toDp(), (shown.height + 2 * reach).toDp())
        }

        Image(bitmap = image, contentDescription = null, modifier = size)
        Canvas(modifier = size) {
            val area = Size((crop.right - crop.left) * shown.width, (crop.bottom - crop.top) * shown.height)
            val start = Offset(crop.left * shown.width, crop.top * shown.height)
            val end = Offset(start.x + area.width, start.y + area.height)
            val shade = Color.Black.copy(alpha = 0.6f)
            drawRect(shade, Offset.Zero, Size(shown.width.toFloat(), start.y))
            drawRect(shade, Offset(0f, end.y), Size(shown.width.toFloat(), shown.height - end.y))
            drawRect(shade, Offset(0f, start.y), Size(start.x, area.height))
            drawRect(shade, Offset(end.x, start.y), Size(shown.width - end.x, area.height))
            // Dark under light, so that the frame shows on white pages
            drawRect(Color.Black, start, area, style = Stroke(4.dp.toPx()))
            drawRect(Color.White, start, area, style = Stroke(2.dp.toPx()))
            listOf(start, Offset(end.x, start.y), Offset(start.x, end.y), end).forEach {
                drawCircle(Color.Black, 9.dp.toPx(), it)
                drawCircle(Color.White, 7.dp.toPx(), it)
            }
        }
        Box(
            modifier = touchSize.pointerInput(shown) {
                val minSize = 24.dp.toPx()
                var handle: CropHandle? = null
                detectDragGestures(
                    onDragStart = {
                        handle = handleAt(Offset(it.x - reach, it.y - reach), currentCrop, shown, reach)
                    },
                    onDragEnd = { handle = null },
                    onDragCancel = { handle = null },
                ) { change, drag ->
                    handle?.let {
                        change.consume()
                        currentOnCrop(
                            currentCrop.drag(
                                handle = it,
                                dx = drag.x / shown.width,
                                dy = drag.y / shown.height,
                                minWidth = min(1f, minSize / shown.width),
                                minHeight = min(1f, minSize / shown.height),
                            ),
                        )
                    }
                }
            },
        )
    }
}

/** The largest size with the same shape that fits. */
internal fun fit(width: Int, height: Int, maxWidth: Int, maxHeight: Int): IntSize {
    val scale = min(maxWidth.toFloat() / width, maxHeight.toFloat() / height)
    return IntSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
}

/** What a finger at [position] holds. A corner or an edge has to be within [reach] pixels. */
internal fun handleAt(position: Offset, crop: CropArea, image: IntSize, reach: Float): CropHandle? {
    val left = crop.left * image.width
    val top = crop.top * image.height
    val right = crop.right * image.width
    val bottom = crop.bottom * image.height
    if (position.x !in (left - reach)..(right + reach) || position.y !in (top - reach)..(bottom + reach)) return null

    // In a small area both sides can be in reach, and then the nearest one counts
    val isLeft = abs(position.x - left) <= reach && abs(position.x - left) <= abs(position.x - right)
    val isRight = !isLeft && abs(position.x - right) <= reach
    val isTop = abs(position.y - top) <= reach && abs(position.y - top) <= abs(position.y - bottom)
    val isBottom = !isTop && abs(position.y - bottom) <= reach
    return CropHandle.entries.first {
        it.left == isLeft && it.top == isTop && it.right == isRight && it.bottom == isBottom
    }
}

private fun Bitmap.turned(quarterTurns: Int): Bitmap {
    if (quarterTurns == 0) return this
    val matrix = Matrix().apply { postRotate(quarterTurns * 90f) }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, false)
}

private val pageEditSaver: Saver<PageEdit, Any> = listSaver(
    save = { listOf(it.quarterTurns.toFloat(), it.crop.left, it.crop.top, it.crop.right, it.crop.bottom) },
    restore = { PageEdit(it[0].toInt(), CropArea(it[1], it[2], it[3], it[4])) },
)

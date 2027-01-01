package runiyomi.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.presentation.core.util.collectAsState

/** Whether episodes have a picture in lists. */
@Composable
internal fun showsEpisodePictures(): Boolean {
    val context = LocalContext.current
    val isOn by remember { context.appGraph.playerPreferences.listPictures }.collectAsState()
    return isOn
}

/** A picture from the video with how long it is, and how much of it was seen. */
@Composable
internal fun EpisodePictureBox(chapter: Chapter, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val pictures = remember { context.appGraph.episodePictures }
    val picture by produceState(pictures.recent(chapter), chapter.url, chapter.dateUpload) {
        value = pictures.get(chapter)
    }
    val image = picture?.image
    // Shown at once if it's there from before
    val alpha by animateFloatAsState(if (image != null) 1f else 0f, label = "picture")
    Box(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .clip(MaterialTheme.shapes.extraSmall)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { this.alpha = alpha }
                    .background(Color.Black),
                // One that was filmed upright would only show its middle
                contentScale = if (image.width >= image.height) ContentScale.Crop else ContentScale.Fit,
            )
        }
        val seconds = picture?.seconds ?: 0
        if (seconds > 0) {
            Text(
                text = formatTime(seconds),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(3.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
            val seen = if (chapter.read) 1f else (chapter.lastPageRead / seconds.toFloat()).coerceIn(0f, 1f)
            if (seen > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(seen)
                        .height(3.dp)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

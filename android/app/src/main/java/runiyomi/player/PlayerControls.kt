package runiyomi.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowBack
import mihon.icons.materialsymbols.rounded.AspectRatio
import mihon.icons.materialsymbols.rounded.Lock
import mihon.icons.materialsymbols.rounded.MoreVert
import mihon.icons.materialsymbols.rounded.PictureInPictureAlt
import mihon.icons.materialsymbols.rounded.Replay
import mihon.icons.materialsymbols.rounded.ScreenRotation
import mihon.icons.materialsymbols.rounded.SkipNext
import mihon.icons.materialsymbols.rounded.SkipPrevious
import mihon.icons.materialsymbols.rounded.Subtitles
import mihon.icons.materialsymbols.rounded.Tune
import mihon.icons.materialsymbols.rounded.VideoLibrary
import mihon.icons.materialsymbols.rounded.VolumeOff
import mihon.icons.materialsymbols.rounded.VolumeUp
import mihon.icons.materialsymbols.roundedfilled.Pause
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** What the buttons over the video do. */
class PlayerActions(
    val onBack: () -> Unit,
    val onLock: () -> Unit,
    val onSmallWindow: (() -> Unit)?,
    val onRotate: () -> Unit,
    val onFit: () -> Unit,
    val onEpisodes: () -> Unit,
    val onTracks: () -> Unit,
    val onSpeed: () -> Unit,
    val onOptions: () -> Unit,
    val onDetails: () -> Unit,
)

@Composable
fun PlayerControls(
    state: PlayerViewModel.State,
    viewModel: PlayerViewModel,
    /** Where the finger is on the position bar or while swiping, null if the video just plays. */
    seekTarget: Long?,
    position: Long,
    skipIntro: Int,
    actions: PlayerActions,
    onSeek: (Long) -> Unit,
    onSeekEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayerButton(
                MaterialSymbols.AutoMirroredRounded.ArrowBack,
                stringResource(MR.strings.action_bar_up_description),
                onClick = actions.onBack,
            )
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val name = state.current?.name.orEmpty()
                if (name.isNotEmpty()) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (actions.onSmallWindow != null) {
                PlayerButton(
                    MaterialSymbols.Rounded.PictureInPictureAlt,
                    stringResource(MR.strings.player_small_window),
                    onClick = actions.onSmallWindow,
                )
            }
            if (state.episodes.size > 1) {
                PlayerButton(
                    MaterialSymbols.Rounded.VideoLibrary,
                    stringResource(MR.strings.player_episodes),
                    onClick = actions.onEpisodes,
                )
            }
            PlayerButton(
                MaterialSymbols.Rounded.Tune,
                stringResource(MR.strings.player_options),
                onClick = actions.onOptions,
            )
            PlayerButton(
                MaterialSymbols.Rounded.MoreVert,
                stringResource(MR.strings.video_details),
                onClick = actions.onDetails,
            )
        }

        if (seekTarget == null && !state.hasFailed) {
            CenterButtons(state = state, viewModel = viewModel, modifier = Modifier.align(Alignment.Center))
        }

        Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp)) {
            PositionBar(
                position = seekTarget ?: position,
                duration = state.duration,
                onSeek = onSeek,
                onSeekEnd = onSeekEnd,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerButton(MaterialSymbols.Rounded.Lock, stringResource(MR.strings.player_lock), onClick = actions.onLock)
                PlayerButton(
                    if (state.isMuted) MaterialSymbols.Rounded.VolumeOff else MaterialSymbols.Rounded.VolumeUp,
                    stringResource(if (state.isMuted) MR.strings.video_sound_on else MR.strings.video_sound_off),
                    onClick = { viewModel.setMuted(!state.isMuted) },
                )
                if (state.subtitleTracks.isNotEmpty() || state.soundTracks.size > 1) {
                    PlayerButton(
                        MaterialSymbols.Rounded.Subtitles,
                        stringResource(MR.strings.player_subtitles_and_sound),
                        onClick = actions.onTracks,
                    )
                }
                val speedDescription = stringResource(MR.strings.player_speed)
                PlayerTextButton(formatSpeed(state.speed), "$speedDescription ${formatSpeed(state.speed)}", actions.onSpeed)
                if (skipIntro > 0 && !state.isClip) {
                    PlayerTextButton(
                        text = "+$skipIntro",
                        description = stringResource(MR.strings.player_skip_seconds, skipIntro),
                        onClick = { viewModel.seekBy(skipIntro * 1000L) },
                    )
                }
                PlayerButton(
                    MaterialSymbols.Rounded.AspectRatio,
                    stringResource(MR.strings.player_fit),
                    onClick = actions.onFit,
                )
                PlayerButton(
                    MaterialSymbols.Rounded.ScreenRotation,
                    stringResource(MR.strings.player_rotate),
                    onClick = actions.onRotate,
                )
            }
        }
    }
}

@Composable
private fun CenterButtons(state: PlayerViewModel.State, viewModel: PlayerViewModel, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!state.isClip) {
            BigButton(
                icon = MaterialSymbols.Rounded.SkipPrevious,
                description = stringResource(MR.strings.player_previous),
                size = 52,
                enabled = state.previous != null,
                onClick = viewModel::playPrevious,
            )
        }
        Box(contentAlignment = Alignment.Center) {
            BigButton(
                icon = when {
                    state.isEnded -> MaterialSymbols.Rounded.Replay
                    state.isPlaying -> MaterialSymbols.RoundedFilled.Pause
                    else -> MaterialSymbols.RoundedFilled.PlayArrow
                },
                description = stringResource(
                    when {
                        state.isEnded -> MR.strings.player_replay
                        state.isPlaying -> MR.strings.action_pause
                        else -> MR.strings.video_play
                    },
                ),
                size = 68,
                enabled = true,
                onClick = viewModel::togglePlaying,
            )
            if (state.isLoading) CircularProgressIndicator(modifier = Modifier.size(68.dp), color = Color.White)
        }
        if (!state.isClip) {
            BigButton(
                icon = MaterialSymbols.Rounded.SkipNext,
                description = stringResource(MR.strings.player_next),
                size = 52,
                enabled = state.next != null,
                onClick = viewModel::playNext,
            )
        }
    }
}

@Composable
private fun PositionBar(position: Long, duration: Long, onSeek: (Long) -> Unit, onSeekEnd: () -> Unit) {
    var showsRest by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatTime(position / 1000),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
        )
        val description = stringResource(MR.strings.video_position)
        val end = duration.coerceAtLeast(1).toFloat()
        val value = position.toFloat().coerceIn(0f, end)
        val sliderState = key(end) { rememberSliderState(value = value, trackRange = 0f..end) }
        sliderState.value = value
        Slider(
            state = sliderState,
            onValueChange = { onSeek(it.toLong()) },
            onValueChangeFinished = onSeekEnd,
            enabled = duration > 0,
            // Thinner than usual to cover less of the video, but as easy to grab. White, as the theme's colour can be
            // too dark to see over a video
            thumb = { Box(Modifier.size(16.dp).background(Color.White, CircleShape)) },
            track = {
                Box(Modifier.fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.35f), CircleShape)) {
                    Box(Modifier.fillMaxWidth(value / end).fillMaxHeight().background(Color.White, CircleShape))
                }
            },
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp).semantics { contentDescription = description },
        )
        // Shows what's left after a tap, like other players
        Text(
            text = if (showsRest) "-" + formatTime((duration - position) / 1000) else formatTime(duration / 1000),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { showsRest = !showsRest }
                .padding(horizontal = 4.dp, vertical = 8.dp),
        )
    }
}

@Composable
internal fun PlayerButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(46.dp)) {
        Icon(imageVector = icon, contentDescription = description, tint = Color.White)
    }
}

@Composable
private fun PlayerTextButton(text: String, description: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.height(46.dp).semantics { contentDescription = description },
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
    ) {
        Text(text = text, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

@Composable
private fun BigButton(icon: ImageVector, description: String, size: Int, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(size.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier.size((size * 0.62f).dp),
        )
    }
}

/** Darkens the video behind the controls, most at the edges where the text is. */
@Composable
internal fun ControlsShade(modifier: Modifier = Modifier) {
    val dark = Color.Black.copy(alpha = 0.7f)
    val light = Color.Black.copy(alpha = 0.2f)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0f to dark, 0.3f to light, 0.6f to light, 1f to dark)),
    )
}

/** Shows how loud or bright it is while that changes. */
@Composable
internal fun LevelIndicator(icon: ImageVector, level: Float, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = (level * 100).toInt().toString(),
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.widthIn(min = 28.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Box(
            modifier = Modifier
                .width(6.dp)
                .heightIn(max = 120.dp)
                .height(120.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.3f)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(level).background(Color.White))
        }
        Icon(imageVector = icon, contentDescription = null, tint = Color.White)
    }
}

/** A short message over the video, such as the speed or how far it skipped. */
@Composable
internal fun PlayerPill(text: String, icon: ImageVector?, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.6f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(imageVector = icon, contentDescription = null, tint = Color.White)
        Text(text = text, color = Color.White, style = MaterialTheme.typography.titleSmall)
    }
}

/** What's at the position the user is looking for. */
@Composable
internal fun SeekTarget(target: Long, start: Long, frame: ImageBitmap?, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (frame != null) {
            Image(
                bitmap = frame,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .heightIn(max = 130.dp)
                    .widthIn(max = 220.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black),
            )
            Spacer(Modifier.height(8.dp))
        }
        val difference = (target - start) / 1000
        val sign = if (difference < 0) "-" else "+"
        PlayerPill(text = "${formatTime(target / 1000)}  ($sign${formatTime(kotlin.math.abs(difference))})", icon = null)
    }
}

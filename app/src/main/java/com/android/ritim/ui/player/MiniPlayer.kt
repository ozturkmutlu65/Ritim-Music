package com.android.ritim.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.ritim.R
import com.android.ritim.Ritim
import com.android.ritim.playback.PlayerConnection
import com.android.ritim.ui.components.Artwork
import com.android.ritim.ui.components.rememberArtworkColor

/**
 * The bar above the navigation: current song, like, play/pause, next. Tap to open the player,
 * swipe sideways to change songs.
 */
@Composable
fun MiniPlayer(
    state: PlayerConnection.State,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val song = state.currentSong ?: return
    val library by Ritim.library.library.collectAsStateWithLifecycle()
    val isLiked = library.liked.any { it.id == song.id }
    val position by remember(song.id) { Ritim.player.position(1000L) }
        .collectAsStateWithLifecycle(initialValue = 0L)
    val progress = when (state.durationMs > 0) {
        true -> (position.toFloat() / state.durationMs).coerceIn(0f, 1f)
        false -> 0f
    }

    val color = rememberArtworkColor(
        url = song.thumbnailUrl,
        fallback = MaterialTheme.colorScheme.surfaceContainerHighest,
    )

    var dragTotal by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(color)
            .clickable(onClick = onOpen)
            .pointerInput(song.id) {
                detectHorizontalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onDragEnd = {
                        when {
                            dragTotal < -SWIPE_THRESHOLD -> Ritim.player.next()
                            dragTotal > SWIPE_THRESHOLD -> Ritim.player.previous()
                        }
                        dragTotal = 0f
                    },
                ) { _, dragAmount -> dragTotal += dragAmount }
            },
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(
                url = song.thumbnailUrl,
                modifier = Modifier.size(42.dp),
                shape = RoundedCornerShape(6.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                song.artist?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = { Ritim.library.toggleLike(song) }) {
                Icon(
                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = stringResource(if (isLiked) R.string.unlike else R.string.like),
                    tint = if (isLiked) MaterialTheme.colorScheme.primary else Color.White,
                )
            }
            IconButton(onClick = { Ritim.player.togglePlayPause() }) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(
                        if (state.isPlaying) R.string.pause else R.string.play
                    ),
                    tint = Color.White,
                    modifier = Modifier.size(30.dp),
                )
            }
            IconButton(onClick = { Ritim.player.next() }, enabled = state.hasNext) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = stringResource(R.string.next),
                    tint = Color.White.copy(alpha = if (state.hasNext) 1f else 0.4f),
                )
            }
        }

        Box(modifier = Modifier.padding(horizontal = 8.dp)) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.25f),
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
        }
    }
}

private const val SWIPE_THRESHOLD = 120f

package com.android.rhythm.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.playback.PlayerConnection
import com.android.rhythm.ui.LocalAppActions
import com.android.rhythm.ui.Routes
import com.android.rhythm.ui.components.Artwork
import com.android.rhythm.ui.components.formatDuration
import com.android.rhythm.ui.components.rememberArtworkColor
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Full screen player, Spotify style: cover color background, big cover, thin seek bar and the
 * controls. Swipe down to close it, swipe the cover to change songs.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NowPlayingScreen(
    state: PlayerConnection.State,
    onClose: () -> Unit,
) {
    val actions = LocalAppActions.current
    val song = state.currentSong
    val scope = rememberCoroutineScope()
    var showQueue by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }

    BackHandler(onBack = onClose)

    val library by Rhythm.library.library.collectAsStateWithLifecycle()
    val isLiked = song != null && library.liked.any { it.id == song.id }
    val station = song?.let { stationOf(it) }
    val isFavoriteStation = station != null && library.stations.any { it.id == station.id }

    val position by remember { Rhythm.player.position(250L) }
        .collectAsStateWithLifecycle(initialValue = 0L)
    var seekingFraction by remember { mutableStateOf<Float?>(null) }

    val background = MaterialTheme.colorScheme.background
    val color = rememberArtworkColor(
        url = song?.thumbnailUrl,
        fallback = MaterialTheme.colorScheme.surfaceContainerHighest,
    )

    // Swipe down to close
    val dragOffset = remember { Animatable(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset { IntOffset(0, dragOffset.value.roundToInt()) }
            .background(background)
            .background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.35f), background)))
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (dragOffset.value > size.height * CLOSE_FRACTION) {
                                onClose()
                                dragOffset.snapTo(0f)
                            } else {
                                dragOffset.animateTo(0f, tween(200))
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch { dragOffset.animateTo(0f, tween(200)) }
                    },
                ) { change, dragAmount ->
                    change.consume()
                    scope.launch {
                        dragOffset.snapTo((dragOffset.value + dragAmount).coerceAtLeast(0f))
                    }
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.close),
                        tint = Color.White,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.now_playing).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                    Text(
                        text = state.source ?: song?.album ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                IconButton(
                    onClick = { song?.let { actions.showSongMenu(it) } },
                    enabled = song != null && !state.isLive,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.more_options),
                        tint = if (state.isLive) Color.Transparent else Color.White,
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            // Cover, swipe it to change songs
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp),
                contentAlignment = Alignment.Center,
            ) {
                val coverOffset = remember { Animatable(0f) }
                val widthPx = constraints.maxWidth.toFloat()

                Artwork(
                    url = song?.thumbnailUrl,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .graphicsLayer {
                            translationX = coverOffset.value
                            alpha = 1f - (abs(coverOffset.value) / widthPx).coerceIn(0f, 0.7f)
                        }
                        .pointerInput(state.hasNext, state.hasPrevious) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    val offset = coverOffset.value
                                    scope.launch {
                                        when {
                                            offset < -widthPx * SWIPE_FRACTION && state.hasNext -> {
                                                coverOffset.animateTo(-widthPx, tween(150))
                                                Rhythm.player.next()
                                                coverOffset.snapTo(widthPx)
                                                coverOffset.animateTo(0f, tween(200))
                                            }

                                            offset > widthPx * SWIPE_FRACTION -> {
                                                coverOffset.animateTo(widthPx, tween(150))
                                                Rhythm.player.previous()
                                                coverOffset.snapTo(-widthPx)
                                                coverOffset.animateTo(0f, tween(200))
                                            }

                                            else -> coverOffset.animateTo(0f, tween(200))
                                        }
                                    }
                                },
                                onDragCancel = {
                                    scope.launch { coverOffset.animateTo(0f, tween(200)) }
                                },
                            ) { change, dragAmount ->
                                change.consume()
                                scope.launch { coverOffset.snapTo(coverOffset.value + dragAmount) }
                            }
                        },
                    shape = RoundedCornerShape(10.dp),
                )
            }

            Spacer(Modifier.weight(1f))

            // Title, artist, like
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song?.title.orEmpty(),
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(),
                    )
                    Text(
                        text = song?.artist.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(enabled = song?.artistId != null) {
                            song?.artistId?.let { actions.openArtist(it) }
                        },
                    )
                }
                when {
                    state.isLive -> if (station != null) {
                        IconButton(onClick = { Rhythm.library.toggleFavoriteStation(station) }) {
                            Icon(
                                imageVector = when (isFavoriteStation) {
                                    true -> Icons.Rounded.Star
                                    false -> Icons.Rounded.StarBorder
                                },
                                contentDescription = stringResource(
                                    if (isFavoriteStation) R.string.radio_unfavorite
                                    else R.string.radio_favorite
                                ),
                                tint = when (isFavoriteStation) {
                                    true -> MaterialTheme.colorScheme.primary
                                    false -> Color.White
                                },
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }

                    else -> IconButton(
                        onClick = { song?.let { Rhythm.library.toggleLike(it) } },
                        enabled = song != null,
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = stringResource(if (isLiked) R.string.unlike else R.string.like),
                            tint = if (isLiked) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Seek bar and times, or a "live" mark for radio
            if (state.isLive) {
                LiveBadge()
            } else {
                val duration = state.durationMs
                val fraction = when (duration > 0) {
                    true -> position.toFloat() / duration
                    false -> 0f
                }
                SeekBar(
                    fraction = fraction,
                    onSeeking = { seekingFraction = it },
                    onSeek = { value ->
                        if (duration > 0) {
                            Rhythm.player.seekTo((value * duration).toLong())
                        }
                    },
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    val shownPosition = seekingFraction?.let { (it * duration).toLong() } ?: position
                    Text(
                        text = formatDuration(shownPosition.coerceAtMost(duration.coerceAtLeast(0L))),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (duration > 0) formatDuration(duration) else "--:--",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Controls: five equal columns
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.isLive) {
                    Spacer(Modifier.weight(1f))
                } else {
    ToggleButton(
                        icon = Icons.Rounded.Shuffle,
                        active = state.shuffle,
                        contentDescription = stringResource(R.string.shuffle),
                        onClick = { Rhythm.player.toggleShuffle() },
                        modifier = Modifier.weight(1f),
                    )
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    IconButton(
                        onClick = { Rhythm.player.previous() },
                        modifier = Modifier.size(56.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = stringResource(R.string.previous),
                            tint = Color.White,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable { Rhythm.player.togglePlayPause() },
                        contentAlignment = Alignment.Center,
                    ) {
                        when (state.isBuffering && !state.isPlaying) {
                            true -> CircularProgressIndicator(
                                color = Color.Black,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(28.dp),
                            )

                            false -> Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    if (state.isPlaying) R.string.pause else R.string.play
                                ),
                                tint = Color.Black,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    IconButton(
                        onClick = { Rhythm.player.next() },
                        enabled = state.hasNext,
                        modifier = Modifier.size(56.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.next),
                            tint = Color.White.copy(alpha = if (state.hasNext) 1f else 0.4f),
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }
                if (state.isLive) {
                    Spacer(Modifier.weight(1f))
                } else {
    ToggleButton(
                        icon = when (state.repeatMode) {
                            Player.REPEAT_MODE_ONE -> Icons.Rounded.RepeatOne
                            else -> Icons.Rounded.Repeat
                        },
                        active = state.repeatMode != Player.REPEAT_MODE_OFF,
                        contentDescription = stringResource(R.string.repeat),
                        onClick = { Rhythm.player.cycleRepeatMode() },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Lyrics, sleep timer, equalizer, queue
            val sleepMinutes = rememberSleepTimerMinutes()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!state.isLive) {
                    IconButton(onClick = { showLyrics = true }, enabled = song != null) {
                        Icon(
                            imageVector = Icons.Rounded.FormatQuote,
                            contentDescription = stringResource(R.string.lyrics),
                            tint = Color.White,
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { showSleepTimer = true }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = stringResource(R.string.sleep_timer),
                        tint = when (sleepMinutes) {
                            null -> Color.White
                            else -> MaterialTheme.colorScheme.primary
                        },
                    )
                    sleepMinutes?.let { minutes ->
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = when (minutes) {
                                0 -> stringResource(R.string.sleep_timer_end_of_song_short)
                                else -> stringResource(R.string.minutes_short, minutes)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        onClose()
                        actions.navigate(Routes.EQUALIZER)
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Equalizer,
                        contentDescription = stringResource(R.string.equalizer),
                        tint = Color.White,
                    )
                }
                if (!state.isLive) {
                    TextButton(onClick = { showSpeed = true }) {
                        Text(
                            text = formatSpeed(state.speed),
                            style = MaterialTheme.typography.labelLarge,
                            color = when (state.speed) {
                                1f -> Color.White
                                else -> MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { showQueue = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = stringResource(R.string.queue),
                        tint = Color.White,
                    )
                }
            }
        }
    }

    if (showQueue) {
        QueueSheet(state = state, onDismiss = { showQueue = false })
    }

    if (showLyrics && song != null) {
        LyricsSheet(song = song, background = color, onDismiss = { showLyrics = false })
    }

    if (showSleepTimer) {
        SleepTimerSheet(onDismiss = { showSleepTimer = false })
    }

    if (showSpeed) {
        SpeedSheet(speed = state.speed, onDismiss = { showSpeed = false })
    }
}

/**
 * Shown instead of the seek bar for live radio.
 */
@Composable
private fun LiveBadge() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFFE53935))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Text(
                text = stringResource(R.string.live).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.live_radio),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.75f),
        )
    }
}

/**
 * Shuffle and repeat: tinted with a dot under it when on, so it's obvious.
 */
@Composable
private fun ToggleButton(
    icon: ImageVector,
    active: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = when (active) {
        true -> MaterialTheme.colorScheme.primary
        false -> Color.White.copy(alpha = 0.85f)
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(26.dp),
            )
            if (active) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 3.dp)
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(tint),
                )
            }
        }
    }
}

private const val CLOSE_FRACTION = 0.2f
private const val SWIPE_FRACTION = 0.25f

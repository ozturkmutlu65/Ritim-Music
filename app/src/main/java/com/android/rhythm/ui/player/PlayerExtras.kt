package com.android.rhythm.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.data.Error
import com.android.rhythm.data.LyricsRepository
import com.android.rhythm.data.Result
import com.android.rhythm.data.model.Song
import com.android.rhythm.playback.SleepTimer
import kotlinx.coroutines.delay

// Lyrics

/**
 * The lyrics of the song playing. Synced ones follow the music: the current line is lit and
 * kept in view, tapping a line goes there.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSheet(
    song: Song,
    background: Color,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val lyrics by produceState<Result<LyricsRepository.Lyrics, Error>?>(null, song.id) {
        value = Rhythm.lyrics.lyrics(song)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .padding(horizontal = 24.dp),
        ) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                maxLines = 1,
            )
            song.artist?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(16.dp))

            when (val result = lyrics) {
                null -> Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = Color.White)
                }

                is Result.Failure -> LyricsMessage(stringResource(R.string.lyrics_error))

                is Result.Success -> when (val data = result.data) {
                    LyricsRepository.Lyrics.NotFound ->
                        LyricsMessage(stringResource(R.string.lyrics_not_found))

                    is LyricsRepository.Lyrics.Plain -> Text(
                        text = data.text,
                        style = MaterialTheme.typography.titleMedium.copy(lineHeight = 30.sp),
                        color = Color.White,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(bottom = 32.dp),
                    )

                    is LyricsRepository.Lyrics.Synced -> SyncedLyrics(data.lines)
                }
            }
        }
    }
}

@Composable
private fun SyncedLyrics(lines: List<LyricsRepository.Line>) {
    val position by remember { Rhythm.player.position(200L) }
        .collectAsStateWithLifecycle(initialValue = 0L)
    val current = lines.indexOfLast { it.timeMs <= position }
    val listState = rememberLazyListState()

    // Keep the current line a bit below the top
    LaunchedEffect(current) {
        if (current >= 0) {
            listState.animateScrollToItem((current - 2).coerceAtLeast(0))
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = 200.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(lines) { index, line ->
            Text(
                text = line.text.ifEmpty { "♪" },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = when {
                    index == current -> Color.White
                    index < current -> Color.White.copy(alpha = 0.45f)
                    else -> Color.White.copy(alpha = 0.65f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { Rhythm.player.seekTo(line.timeMs) },
            )
        }
    }
}

@Composable
private fun LyricsMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = Color.White.copy(alpha = 0.8f),
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp),
    )
}

// Sleep timer

private val SLEEP_MINUTES = listOf(5, 10, 15, 30, 45, 60, 90)

/**
 * Remaining minutes of the sleep timer, updated while shown; null when it's off, 0 for
 * "end of song".
 */
@Composable
fun rememberSleepTimerMinutes(): Int? {
    val state by SleepTimer.state.collectAsStateWithLifecycle()
    var minutes by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(state) {
        while (true) {
            minutes = when (val current = state) {
                SleepTimer.State.Off -> null
                SleepTimer.State.EndOfSong -> 0
                is SleepTimer.State.Until -> ((current.remainingMs + 59_999) / 60_000).toInt()
            }
            if (state !is SleepTimer.State.Until) {
                break
            }
            delay(1_000)
        }
    }

    return minutes
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val state by SleepTimer.state.collectAsStateWithLifecycle()
    val minutes = rememberSleepTimerMinutes()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.sleep_timer),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            if (minutes != null && minutes > 0) {
                Text(
                    text = pluralStringResource(R.plurals.sleep_timer_remaining, minutes, minutes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            SLEEP_MINUTES.forEach { option ->
                TimerOption(
                    text = pluralStringResource(R.plurals.minutes, option, option),
                    selected = false,
                ) {
                    SleepTimer.start(option)
                    onDismiss()
                }
            }
            TimerOption(
                text = stringResource(R.string.sleep_timer_end_of_song),
                selected = state is SleepTimer.State.EndOfSong,
            ) {
                SleepTimer.startEndOfSong()
                onDismiss()
            }
            if (state !is SleepTimer.State.Off) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            SleepTimer.cancel()
                            onDismiss()
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TimerOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(16.dp))
                    Text(
                        text = stringResource(R.string.sleep_timer_off),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimerOption(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

// Playback speed

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

fun formatSpeed(speed: Float): String =
    (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()).replace('.', ',') + "x"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedSheet(speed: Float, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.playback_speed),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SPEEDS.forEach { option ->
                TimerOption(
                    text = when (option) {
                        1f -> stringResource(R.string.playback_speed_normal)
                        else -> formatSpeed(option)
                    },
                    selected = kotlin.math.abs(option - speed) < 0.01f,
                ) {
                    Rhythm.player.setSpeed(option)
                    onDismiss()
                }
            }
        }
    }
}

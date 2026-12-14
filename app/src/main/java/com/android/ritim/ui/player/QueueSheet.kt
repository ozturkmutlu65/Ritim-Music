package com.android.ritim.ui.player

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.ritim.R
import com.android.ritim.Ritim
import com.android.ritim.playback.PlayerConnection
import com.android.ritim.ui.components.SongRow

/**
 * The queue: the song playing now, what the user queued and what autoplay added.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    state: PlayerConnection.State,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentPosition = state.queue.indexOfFirst { it.index == state.currentIndex }
    val current = state.queue.getOrNull(currentPosition)
    val upcoming = when (currentPosition) {
        -1 -> state.queue
        else -> state.queue.drop(currentPosition + 1)
    }
    val queued = upcoming.filter { !it.isAutoplay }
    val autoplay = upcoming.filter { it.isAutoplay }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f),
            state = rememberLazyListState(),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            current?.let { item ->
                item(key = "now_title") { QueueHeader(stringResource(R.string.now_playing)) }
                item(key = "now/${item.index}") {
                    SongRow(
                        song = item.song,
                        onClick = {},
                        onMore = null,
                        isCurrent = true,
                    )
                }
            }

            if (queued.isNotEmpty()) {
                item(key = "next_title") {
                    QueueHeader(
                        state.source?.let { stringResource(R.string.next_from, it) }
                            ?: stringResource(R.string.next_in_queue)
                    )
                }
                items(queued, key = { "q/${it.index}/${it.song.id}" }) { item ->
                    QueueRow(item)
                }
            }

            if (autoplay.isNotEmpty()) {
                item(key = "autoplay_title") {
                    QueueHeader(stringResource(R.string.autoplay_similar))
                }
                items(autoplay, key = { "a/${it.index}/${it.song.id}" }) { item ->
                    QueueRow(item)
                }
            }
        }
    }
}

@Composable
private fun QueueHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun QueueRow(item: PlayerConnection.QueueItem) {
    SongRow(
        song = item.song,
        onClick = { Ritim.player.skipToQueueItem(item.index) },
        onMore = null,
        trailing = {
            IconButton(onClick = { Ritim.player.removeFromQueue(item.index) }) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.remove),
                )
            }
        },
    )
}

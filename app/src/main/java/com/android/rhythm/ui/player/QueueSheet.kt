package com.android.rhythm.ui.player

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.android.rhythm.ui.components.DragHandle
import com.android.rhythm.ui.components.rememberReorderState
import com.android.rhythm.ui.components.reorderableItem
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
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.playback.PlayerConnection
import com.android.rhythm.ui.components.SongRow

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

    // Upcoming songs as shown, moved right away while dragging, saved when dropped
    val listState = rememberLazyListState()
    val reorderable = !state.shuffle
    val local = remember { mutableStateListOf(*upcoming.toTypedArray()) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(upcoming, dragging) {
        if (!dragging && local.toList() != upcoming) {
            local.clear()
            local.addAll(upcoming)
        }
    }

    val reorder = rememberReorderState(
        listState = listState,
        onMove = { from, to ->
            dragging = true
            val fromIndex = local.indexOfFirst { it.key() == from }
            val toIndex = local.indexOfFirst { it.key() == to }
            if (fromIndex >= 0 && toIndex >= 0) {
                local.add(toIndex, local.removeAt(fromIndex))
            }
        },
        onDrop = { key ->
            val item = local.firstOrNull { it.key() == key }
            val position = local.indexOfFirst { it.key() == key }
            if (item != null && position >= 0 && state.currentIndex >= 0) {
                val target = state.currentIndex + 1 + position
                if (target != item.index) {
                    Rhythm.player.moveInQueue(item.index, target)
                }
            }
            dragging = false
        },
        canMoveOver = { key -> (key as? String)?.startsWith(UPCOMING_KEY) == true },
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f),
            state = listState,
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

            when (reorderable) {
                // In play order: drag to reorder
                true -> if (local.isNotEmpty()) {
                    item(key = "next_title") {
                        QueueHeader(
                            state.source?.let { stringResource(R.string.next_from, it) }
                                ?: stringResource(R.string.next_in_queue)
                        )
                    }
                    items(local, key = { it.key() }) { item ->
                        QueueRow(
                            item = item,
                            modifier = reorderableItem(reorder, item.key()),
                            handle = { DragHandle(reorder, item.key()) },
                        )
                    }
                }

                // Shuffled: the play order isn't the list's, no dragging
                false -> {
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
    }
}

private const val UPCOMING_KEY = "u/"

private fun PlayerConnection.QueueItem.key() = "$UPCOMING_KEY$index/${song.id}"

@Composable
private fun QueueHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun QueueRow(
    item: PlayerConnection.QueueItem,
    modifier: Modifier = Modifier,
    handle: (@Composable () -> Unit)? = null,
) {
    SongRow(
        song = item.song,
        onClick = { Rhythm.player.skipToQueueItem(item.index) },
        onMore = null,
        modifier = modifier,
        trailing = {
            if (item.isAutoplay) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = stringResource(R.string.autoplay_similar),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
            IconButton(onClick = { Rhythm.player.removeFromQueue(item.index) }) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.remove),
                )
            }
            handle?.let {
                Box(
                    modifier = Modifier.size(40.dp),
                    contentAlignment = Alignment.Center,
                ) { it() }
            }
        },
    )
}

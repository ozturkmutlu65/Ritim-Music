package com.android.rhythm.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import com.android.rhythm.ui.components.DragHandle
import com.android.rhythm.ui.components.rememberReorderState
import com.android.rhythm.ui.components.reorderableItem
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.data.model.Song
import com.android.rhythm.playback.Downloads
import com.android.rhythm.ui.LocalAppActions
import com.android.rhythm.ui.components.Artwork
import com.android.rhythm.ui.components.MessageBox
import com.android.rhythm.ui.components.SongRow
import com.android.rhythm.ui.components.formatDuration
import com.android.rhythm.ui.components.rememberArtworkColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A page listing songs under a big header: albums, playlists, liked songs, history.
 *
 * @param source Shown in the player when played from here
 * @param numbered Show track numbers instead of covers (albums)
 * @param userPlaylistId The user playlist shown, so the song menu can remove songs from it
 * @param actions Extra buttons in the top bar
 * @param onRefresh Enables pull to refresh
 * @param extraContent More items after the songs (an artist's albums...)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongCollection(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    placeholder: ImageVector,
    songs: List<Song>,
    source: String,
    emptyMessage: String,
    modifier: Modifier = Modifier,
    artworkShape: Shape = RoundedCornerShape(8.dp),
    numbered: Boolean = false,
    downloadable: Boolean = true,
    userPlaylistId: String? = null,
    actions: @Composable () -> Unit = {},
    onRefresh: (suspend () -> Unit)? = null,
    extraContent: LazyListScope.() -> Unit = {},
) {
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    // A user playlist can be reordered: its songs as shown, moved while dragging
    val reorderable = userPlaylistId != null
    val local = remember(userPlaylistId) { mutableStateListOf(*songs.toTypedArray()) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(songs, dragging) {
        if (!dragging && local.toList() != songs) {
            local.clear()
            local.addAll(songs)
        }
    }
    val reorder = rememberReorderState(
        listState = listState,
        onMove = { from, to ->
            dragging = true
            val fromIndex = local.indexOfFirst { "$SONG_KEY${it.id}" == from }
            val toIndex = local.indexOfFirst { "$SONG_KEY${it.id}" == to }
            if (fromIndex >= 0 && toIndex >= 0) {
                local.add(toIndex, local.removeAt(fromIndex))
            }
        },
        onDrop = { key ->
            val from = songs.indexOfFirst { "$SONG_KEY${it.id}" == key }
            val to = local.indexOfFirst { "$SONG_KEY${it.id}" == key }
            if (userPlaylistId != null && from >= 0 && to >= 0 && from != to) {
                Rhythm.library.moveInPlaylist(userPlaylistId, from, to)
            }
            dragging = false
        },
        canMoveOver = { key -> (key as? String)?.startsWith(SONG_KEY) == true },
    )
    val appActions = LocalAppActions.current
    val playerState by Rhythm.player.state.collectAsStateWithLifecycle()
    val downloads by Downloads.items.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentId = playerState.currentSong?.id

    val headerColor = rememberArtworkColor(
        url = artworkUrl,
        fallback = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
    val background = MaterialTheme.colorScheme.background

    Box(modifier = modifier.fillMaxSize()) {
        val list: @Composable () -> Unit = {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item(key = "header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(headerColor, background)))
                            .statusBarsPadding()
                            .padding(top = 56.dp, start = 20.dp, end = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Artwork(
                            url = artworkUrl,
                            modifier = Modifier.size(230.dp),
                            shape = artworkShape,
                            placeholder = placeholder,
                        )
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        subtitle?.takeIf { it.isNotBlank() }?.let {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                item(key = "controls") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val totalMs = songs.sumOf { it.durationMs ?: 0L }
                        Text(
                            text = listOfNotNull(
                                pluralStringResource(R.plurals.song_count, songs.size, songs.size),
                                totalMs.takeIf { it > 0 }?.let { formatDuration(it) },
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (songs.isNotEmpty() && downloadable) {
                            val songDownloads = songs.mapNotNull { downloads[it.id] }
                            val allDone = songDownloads.size == songs.size &&
                                    songDownloads.all { it.state == Downloads.State.COMPLETED }
                            val inProgress = songDownloads.any {
                                it.state == Downloads.State.QUEUED ||
                                        it.state == Downloads.State.DOWNLOADING
                            }
                            IconButton(
                                onClick = {
                                    when {
                                        allDone -> appActions.toast(R.string.all_downloaded)
                                        inProgress -> appActions.toast(R.string.downloading)
                                        else -> {
                                            Downloads.download(context, songs)
                                            appActions.toast(R.string.download_started)
                                        }
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = when {
                                        allDone -> Icons.Rounded.DownloadDone
                                        inProgress -> Icons.Rounded.Downloading
                                        else -> Icons.Rounded.Download
                                    },
                                    contentDescription = stringResource(R.string.download_all),
                                    tint = when (allDone) {
                                        true -> MaterialTheme.colorScheme.primary
                                        false -> LocalContentColor.current
                                    },
                                )
                            }
                        }
                        if (songs.isNotEmpty()) {
                            IconButton(
                                onClick = { Rhythm.player.play(songs, source = source, shuffle = true) },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = stringResource(R.string.shuffle),
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            FilledIconButton(
                                onClick = { Rhythm.player.play(songs, source = source) },
                                modifier = Modifier.size(56.dp),
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(R.string.play),
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                        }
                    }
                }

                if (songs.isEmpty()) {
                    item(key = "empty") {
                        MessageBox(
                            message = emptyMessage,
                            modifier = Modifier.height(240.dp),
                            icon = placeholder,
                        )
                    }
                }

                if (reorderable) {
                    // User playlist: drag songs by their handle to reorder
                    items(local, key = { "$SONG_KEY${it.id}" }) { song ->
                        SongRow(
                            song = song,
                            onClick = { appActions.openItem(song, local.toList(), source) },
                            onMore = { appActions.showSongMenu(song, userPlaylistId) },
                            isCurrent = song.id == currentId,
                            modifier = reorderableItem(reorder, "$SONG_KEY${song.id}"),
                            trailing = {
                                downloads[song.id]?.let { DownloadBadge(it) }
                                Box(
                                    modifier = Modifier.size(40.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    DragHandle(reorder, "$SONG_KEY${song.id}")
                                }
                            },
                        )
                    }
                } else itemsIndexed(songs, key = { index, song -> "$index/${song.id}" }) { index, song ->
                    SongRow(
                        song = song,
                        onClick = { appActions.openItem(song, songs, source) },
                        onMore = { appActions.showSongMenu(song, userPlaylistId) },
                        isCurrent = song.id == currentId,
                        number = if (numbered) index + 1 else null,
                        showArtwork = !numbered,
                        trailing = downloads[song.id]?.let { download ->
                            @Composable { DownloadBadge(download) }
                        },
                    )
                }

                extraContent()
            }
        }

        when (val refresh = onRefresh) {
            null -> list()
            else -> PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    scope.launch {
                        refreshing = true
                        refresh()
                        delay(REFRESH_FEEDBACK_MS)
                        refreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                list()
            }
        }

        // Top bar over the header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = { appActions.back() }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                )
            }
            Row { actions() }
        }
    }
}

/**
 * Small download state icon next to a song.
 */
@Composable
fun DownloadBadge(download: Downloads.Item) {
    when (download.state) {
        Downloads.State.COMPLETED -> Icon(
            imageVector = Icons.Rounded.DownloadDone,
            contentDescription = stringResource(R.string.downloaded),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )

        Downloads.State.QUEUED, Downloads.State.DOWNLOADING -> when (val percent = download.percent) {
            // Size not known yet: spinning
            null, 0f -> CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
            )

            else -> CircularProgressIndicator(
                progress = { (percent ?: 0f) / 100f },
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
            )
        }

        Downloads.State.FAILED -> Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = stringResource(R.string.download_failed),
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** How long the refresh indicator stays: reading local data is instant */
private const val REFRESH_FEEDBACK_MS = 400L

private const val SONG_KEY = "song/"

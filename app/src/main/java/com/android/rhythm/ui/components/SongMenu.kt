package com.android.rhythm.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.data.model.Song
import com.android.rhythm.playback.Downloads
import com.android.rhythm.ui.AppActions

/**
 * The song menu and the "add to playlist" dialog, shown over the whole app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongMenuHost(actions: AppActions) {
    val song = actions.menuSong
    if (song != null) {
        val library by Rhythm.library.library.collectAsStateWithLifecycle()
        val isLiked = library.liked.any { it.id == song.id }
        val downloads by Downloads.items.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val playlistId = actions.menuPlaylistId

        ModalBottomSheet(
            onDismissRequest = { actions.dismissSongMenu() },
            sheetState = sheetState,
        ) {
            fun close(block: () -> Unit) {
                actions.dismissSongMenu()
                block()
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(
                        url = song.thumbnailUrl,
                        modifier = Modifier.size(56.dp),
                        shape = RoundedCornerShape(6.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        song.artist?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                MenuItem(
                    icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    text = stringResource(if (isLiked) R.string.unlike else R.string.like),
                ) { close { actions.toggleLike(song) } }
                MenuItem(Icons.AutoMirrored.Rounded.PlaylistPlay, stringResource(R.string.play_next)) {
                    close {
                        Rhythm.player.playNext(song)
                        actions.toast(R.string.will_play_next)
                    }
                }
                MenuItem(
                    Icons.AutoMirrored.Rounded.QueueMusic,
                    stringResource(R.string.add_to_queue),
                ) {
                    close {
                        Rhythm.player.addToQueue(song)
                        actions.toast(R.string.added_to_queue)
                    }
                }
                MenuItem(
                    Icons.AutoMirrored.Rounded.PlaylistAdd,
                    stringResource(R.string.add_to_playlist),
                ) { close { actions.addToPlaylistSong = song } }
                val download = downloads[song.id]
                when (download?.state) {
                    Downloads.State.COMPLETED -> MenuItem(
                        Icons.Rounded.DownloadDone,
                        stringResource(R.string.remove_download),
                    ) { close { Downloads.remove(context, song.id) } }

                    Downloads.State.QUEUED, Downloads.State.DOWNLOADING -> MenuItem(
                        Icons.Rounded.Downloading,
                        stringResource(R.string.cancel_download),
                    ) { close { Downloads.remove(context, song.id) } }

                    else -> MenuItem(Icons.Rounded.Download, stringResource(R.string.download)) {
                        close {
                            Downloads.download(context, listOf(song))
                            actions.toast(R.string.download_started)
                        }
                    }
                }
                if (playlistId != null) {
                    MenuItem(
                        Icons.Rounded.RemoveCircleOutline,
                        stringResource(R.string.remove_from_playlist),
                    ) { close { Rhythm.library.removeFromPlaylist(playlistId, song.id) } }
                }
                MenuItem(Icons.Rounded.Sensors, stringResource(R.string.start_radio)) {
                    close { actions.startRadio(song) }
                }
                song.artistId?.let { artistId ->
                    MenuItem(Icons.Rounded.Person, stringResource(R.string.go_to_artist)) {
                        close { actions.openArtist(artistId) }
                    }
                }
                song.albumId?.let { albumId ->
                    MenuItem(Icons.Rounded.Album, stringResource(R.string.go_to_album)) {
                        close { actions.openAlbum(albumId) }
                    }
                }
                MenuItem(Icons.Rounded.Share, stringResource(R.string.share)) {
                    close { actions.share(song) }
                }
            }
        }
    }

    actions.addToPlaylistSong?.let { pending ->
        AddToPlaylistDialog(
            song = pending,
            onDismiss = { actions.addToPlaylistSong = null },
            onAdded = { name ->
                actions.addToPlaylistSong = null
                actions.toast(name)
            },
        )
    }
}

@Composable
private fun MenuItem(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(20.dp))
        Text(text = text, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Pick one of the user's playlists for [song], or make a new one.
 *
 * @param onAdded Called with the message to show once added
 */
@Composable
fun AddToPlaylistDialog(
    song: Song,
    onDismiss: () -> Unit,
    onAdded: (String) -> Unit,
) {
    val library by Rhythm.library.library.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }

    val addedMessage = stringResource(R.string.added_to_playlist)
    val alreadyMessage = stringResource(R.string.already_in_playlist)

    if (creating) {
        NameDialog(
            title = stringResource(R.string.new_playlist),
            initial = "",
            confirmLabel = stringResource(R.string.create),
            onConfirm = { name ->
                Rhythm.library.createPlaylist(name, listOf(song))
                onAdded(addedMessage.format(name))
            },
            onDismiss = { creating = false },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_to_playlist)) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { creating = true }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(16.dp))
                        Text(
                            text = stringResource(R.string.new_playlist),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                items(library.playlists, key = { it.id }) { playlist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val added = Rhythm.library.addToPlaylist(playlist.id, song)
                                onAdded(
                                    when (added) {
                                        true -> addedMessage.format(playlist.name)
                                        false -> alreadyMessage.format(playlist.name)
                                    }
                                )
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Artwork(
                            url = playlist.songs.firstOrNull()?.thumbnailUrl,
                            modifier = Modifier.size(40.dp),
                            shape = RoundedCornerShape(4.dp),
                            placeholder = Icons.AutoMirrored.Rounded.QueueMusic,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = playlist.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = pluralStringResource(
                                    R.plurals.song_count,
                                    playlist.songs.size,
                                    playlist.songs.size,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/**
 * Asks for a name: new playlist, rename.
 */
@Composable
fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.playlist_name)) },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

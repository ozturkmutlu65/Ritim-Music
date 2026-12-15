package com.android.rhythm.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.data.Error
import com.android.rhythm.data.Result
import com.android.rhythm.data.model.Song
import com.android.rhythm.playback.Downloads
import com.android.rhythm.ui.LocalAppActions
import com.android.rhythm.ui.components.LoadingBox
import com.android.rhythm.ui.components.MessageBox
import com.android.rhythm.ui.components.MusicItemCard
import com.android.rhythm.ui.components.NameDialog
import com.android.rhythm.ui.components.SectionHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Loads one online page (album, playlist, artist).
 */
class PageViewModel<T>(
    private val loader: suspend () -> Result<T, Error>,
) : ViewModel() {
    sealed interface UiState<out T> {
        data object Loading : UiState<Nothing>
        data object Error : UiState<Nothing>
        data class Content<T>(val data: T) : UiState<T>
    }

    private val _state = MutableStateFlow<UiState<T>>(UiState.Loading)
    val state = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = UiState.Loading
        viewModelScope.launch {
            _state.value = when (val result = withContext(Dispatchers.IO) { loader() }) {
                is Result.Success -> UiState.Content(result.data)
                is Result.Failure -> UiState.Error
            }
        }
    }
}

@Composable
private fun <T> PageContent(
    viewModel: PageViewModel<T>,
    content: @Composable (T) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    when (val current = state) {
        PageViewModel.UiState.Loading -> LoadingBox()
        PageViewModel.UiState.Error -> MessageBox(
            message = stringResource(R.string.page_error),
            actionLabel = stringResource(R.string.retry),
            onAction = { viewModel.load() },
        )

        is PageViewModel.UiState.Content -> content(current.data)
    }
}

@Composable
fun AlbumScreen(id: String) {
    val viewModel = viewModel { PageViewModel { Rhythm.repository.album(id) } }
    val actions = LocalAppActions.current

    PageContent(viewModel) { page ->
        SongCollection(
            title = page.album.title,
            subtitle = listOfNotNull(
                page.album.artist,
                page.album.year?.toString(),
            ).joinToString(" • "),
            artworkUrl = page.album.thumbnailUrl,
            placeholder = Icons.Rounded.Album,
            songs = page.songs,
            source = page.album.title,
            emptyMessage = stringResource(R.string.no_songs),
            numbered = true,
            actions = {
                page.album.artistId?.let { artistId ->
                    IconButton(onClick = { actions.openArtist(artistId) }) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = stringResource(R.string.go_to_artist),
                        )
                    }
                }
            },
        )
    }
}

@Composable
fun PlaylistScreen(id: String) {
    val viewModel = viewModel { PageViewModel { Rhythm.repository.playlist(id) } }

    PageContent(viewModel) { page ->
        SongCollection(
            title = page.playlist.title,
            subtitle = page.playlist.author,
            artworkUrl = page.playlist.thumbnailUrl,
            placeholder = Icons.AutoMirrored.Rounded.QueueMusic,
            songs = page.songs,
            source = page.playlist.title,
            emptyMessage = stringResource(R.string.no_songs),
            actions = {
                SaveAsPlaylistButton(page.playlist.title, page.songs)
            },
        )
    }
}

/**
 * Copy an online playlist into the user's playlists.
 */
@Composable
private fun SaveAsPlaylistButton(name: String, songs: List<Song>) {
    val actions = LocalAppActions.current
    val savedMessage = stringResource(R.string.playlist_saved, name)

    IconButton(
        onClick = {
            Rhythm.library.createPlaylist(name, songs)
            actions.toast(savedMessage)
        },
        enabled = songs.isNotEmpty(),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
            contentDescription = stringResource(R.string.save_to_library),
        )
    }
}

@Composable
fun ArtistScreen(id: String) {
    val viewModel = viewModel { PageViewModel { Rhythm.repository.artist(id) } }
    val actions = LocalAppActions.current

    PageContent(viewModel) { page ->
        SongCollection(
            title = page.artist.title,
            subtitle = stringResource(R.string.type_artist),
            artworkUrl = page.artist.thumbnailUrl,
            placeholder = Icons.Rounded.Person,
            artworkShape = CircleShape,
            songs = page.songs,
            source = page.artist.title,
            emptyMessage = stringResource(R.string.no_songs),
            actions = {
                page.songs.firstOrNull()?.let { first ->
                    IconButton(onClick = { actions.startRadio(first) }) {
                        Icon(
                            imageVector = Icons.Rounded.Sensors,
                            contentDescription = stringResource(R.string.start_radio),
                        )
                    }
                }
            },
            extraContent = {
                page.sections.forEach { section ->
                    item(key = "header/${section.key}") {
                        SectionHeader(title = section.title)
                    }
                    item(key = "row/${section.key}") {
                        val songs = section.items.filterIsInstance<Song>()
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(section.items, key = { "${it::class.simpleName}/${it.id}" }) {
                                MusicItemCard(
                                    item = it,
                                    onClick = { actions.openItem(it, songs, section.title) },
                                    onLongClick = (it as? Song)?.let { song ->
                                        { actions.showSongMenu(song) }
                                    },
                                )
                            }
                        }
                    }
                }
            },
        )
    }
}

@Composable
fun LikedScreen() {
    val library by Rhythm.library.library.collectAsStateWithLifecycle()
    val title = stringResource(R.string.liked_songs)

    SongCollection(
        title = title,
        subtitle = null,
        artworkUrl = library.liked.firstOrNull()?.thumbnailUrl,
        placeholder = Icons.Rounded.Favorite,
        songs = library.liked,
        source = title,
        emptyMessage = stringResource(R.string.liked_empty),
    )
}

@Composable
fun DownloadsScreen() {
    val downloads by Downloads.items.collectAsStateWithLifecycle()
    val title = stringResource(R.string.downloads)

    // Downloading (and failed) ones on top, with their progress, then the downloaded ones
    val completed = downloads.values.filter { it.state == Downloads.State.COMPLETED }
        .map { it.song }
    val notDone = downloads.values.filter { it.state != Downloads.State.COMPLETED }
        .map { it.song }
    val pending = notDone.size

    SongCollection(
        title = title,
        subtitle = pending.takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.downloads_pending, it, it)
        },
        artworkUrl = completed.firstOrNull()?.thumbnailUrl,
        placeholder = Icons.Rounded.DownloadDone,
        songs = notDone + completed,
        source = title,
        emptyMessage = stringResource(R.string.downloads_empty),
        downloadable = false,
        onRefresh = { Downloads.refresh() },
    )
}

@Composable
fun HistoryScreen() {
    val library by Rhythm.library.library.collectAsStateWithLifecycle()
    val title = stringResource(R.string.history)
    var confirmClear by remember { mutableStateOf(false) }

    SongCollection(
        title = title,
        subtitle = null,
        artworkUrl = library.history.firstOrNull()?.thumbnailUrl,
        placeholder = Icons.Rounded.History,
        songs = library.history,
        source = title,
        emptyMessage = stringResource(R.string.history_empty),
        actions = {
            if (library.history.isNotEmpty()) {
                IconButton(onClick = { confirmClear = true }) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.clear_history),
                    )
                }
            }
        },
    )

    if (confirmClear) {
        ConfirmDialog(
            text = stringResource(R.string.clear_history_confirm),
            onConfirm = {
                Rhythm.library.clearHistory()
                confirmClear = false
            },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
fun UserPlaylistScreen(id: String) {
    val library by Rhythm.library.library.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current
    val playlist = library.playlists.firstOrNull { it.id == id }

    var menuOpen by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (playlist == null) {
        MessageBox(message = stringResource(R.string.playlist_missing))
        return
    }

    SongCollection(
        title = playlist.name,
        subtitle = stringResource(R.string.your_playlist),
        artworkUrl = playlist.songs.firstOrNull()?.thumbnailUrl,
        placeholder = Icons.AutoMirrored.Rounded.QueueMusic,
        songs = playlist.songs,
        source = playlist.name,
        emptyMessage = stringResource(R.string.playlist_empty),
        userPlaylistId = playlist.id,
        actions = {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.more_options),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.rename)) },
                    leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                    onClick = {
                        menuOpen = false
                        renaming = true
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete_playlist)) },
                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                    onClick = {
                        menuOpen = false
                        confirmDelete = true
                    },
                )
            }
        },
    )

    if (renaming) {
        NameDialog(
            title = stringResource(R.string.rename),
            initial = playlist.name,
            confirmLabel = stringResource(R.string.save),
            onConfirm = {
                Rhythm.library.renamePlaylist(playlist.id, it)
                renaming = false
            },
            onDismiss = { renaming = false },
        )
    }

    if (confirmDelete) {
        ConfirmDialog(
            text = stringResource(R.string.delete_playlist_confirm, playlist.name),
            onConfirm = {
                confirmDelete = false
                Rhythm.library.deletePlaylist(playlist.id)
                actions.back()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
fun ConfirmDialog(
    text: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

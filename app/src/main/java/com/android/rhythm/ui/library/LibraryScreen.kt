package com.android.rhythm.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.playback.Downloads
import com.android.rhythm.ui.LocalAppActions
import com.android.rhythm.ui.Routes
import com.android.rhythm.ui.components.Artwork
import com.android.rhythm.ui.components.NameDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen() {
    val library by Rhythm.library.library.collectAsStateWithLifecycle()
    val downloads by Downloads.items.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current
    var creating by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    // Library tab tapped again: back to the top, downloads read again
    LaunchedEffect(Unit) {
        actions.reselects.filter { it == Routes.LIBRARY }.collect {
            if (listState.layoutInfo.totalItemsCount > 0) listState.animateScrollToItem(0)
            refreshing = true
            Downloads.refresh()
            delay(REFRESH_FEEDBACK_MS)
            refreshing = false
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.library),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { creating = true }) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.new_playlist),
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                scope.launch {
                    refreshing = true
                    Downloads.refresh()
                    delay(REFRESH_FEEDBACK_MS)
                    refreshing = false
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
                item(key = "liked") {
                    LibraryRow(
                        title = stringResource(R.string.liked_songs),
                        subtitle = pluralStringResource(
                            R.plurals.song_count,
                            library.liked.size,
                            library.liked.size,
                        ),
                        onClick = { actions.navigate(Routes.LIKED) },
                    ) {
                        GradientTile(
                            icon = Icons.Rounded.Favorite,
                            colors = listOf(Color(0xFF4A2FBD), Color(0xFF8E7CF0)),
                        )
                    }
                }

                item(key = "downloads") {
                    val downloaded = downloads.values.count { it.state == Downloads.State.COMPLETED }
                    LibraryRow(
                        title = stringResource(R.string.downloads),
                        subtitle = pluralStringResource(R.plurals.song_count, downloaded, downloaded),
                        onClick = { actions.navigate(Routes.DOWNLOADS) },
                    ) {
                        GradientTile(
                            icon = Icons.Rounded.DownloadDone,
                            colors = listOf(Color(0xFFB4441E), Color(0xFFFF8A65)),
                        )
                    }
                }

                item(key = "history") {
                    LibraryRow(
                        title = stringResource(R.string.history),
                        subtitle = pluralStringResource(
                            R.plurals.song_count,
                            library.history.size,
                            library.history.size,
                        ),
                        onClick = { actions.navigate(Routes.HISTORY) },
                    ) {
                        GradientTile(
                            icon = Icons.Rounded.History,
                            colors = listOf(Color(0xFF0F6E5C), Color(0xFF39C3A2)),
                        )
                    }
                }

                item(key = "new") {
                    LibraryRow(
                        title = stringResource(R.string.new_playlist),
                        subtitle = null,
                        onClick = { creating = true },
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                        }
                    }
                }

                items(library.playlists, key = { it.id }) { playlist ->
                    LibraryRow(
                        title = playlist.name,
                        subtitle = stringResource(R.string.your_playlist) + " • " +
                                pluralStringResource(
                                    R.plurals.song_count,
                                    playlist.songs.size,
                                    playlist.songs.size,
                                ),
                        onClick = { actions.openUserPlaylist(playlist.id) },
                    ) {
                        Artwork(
                            url = playlist.songs.firstOrNull()?.thumbnailUrl,
                            modifier = Modifier.size(64.dp),
                            shape = RoundedCornerShape(6.dp),
                            placeholder = Icons.AutoMirrored.Rounded.QueueMusic,
                        )
                    }
                }
            }
        }
    }

    if (creating) {
        NameDialog(
            title = stringResource(R.string.new_playlist),
            initial = "",
            confirmLabel = stringResource(R.string.create),
            onConfirm = { name ->
                creating = false
                val id = Rhythm.library.createPlaylist(name)
                actions.openUserPlaylist(id)
            },
            onDismiss = { creating = false },
        )
    }
}

@Composable
private fun LibraryRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            subtitle?.let {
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
}

@Composable
private fun GradientTile(icon: ImageVector, colors: List<Color>) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(28.dp),
        )
    }
}

/** How long the refresh indicator stays: reading local data is instant */
private const val REFRESH_FEEDBACK_MS = 400L

package com.android.rhythm.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavHostController
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.data.model.Album
import com.android.rhythm.data.model.Artist
import com.android.rhythm.data.model.MusicItem
import com.android.rhythm.data.model.Playlist
import com.android.rhythm.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object Routes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val EQUALIZER = "equalizer"
    const val MOOD = "mood/{browseId}?params={params}&title={title}"
    const val LIKED = "liked"
    const val HISTORY = "history"
    const val DOWNLOADS = "downloads"
    const val RADIO = "radio"
    const val RADIO_CATEGORY = "radio/category/{key}"
    const val RADIO_PROVINCE = "radio/province/{name}"
    const val ALBUM = "album/{id}"
    const val ARTIST = "artist/{id}"
    const val PLAYLIST = "playlist/{id}"
    const val USER_PLAYLIST = "user_playlist/{id}"

    fun album(id: String) = "album/${Uri.encode(id)}"
    fun artist(id: String) = "artist/${Uri.encode(id)}"
    fun playlist(id: String) = "playlist/${Uri.encode(id)}"
    fun userPlaylist(id: String) = "user_playlist/${Uri.encode(id)}"
    fun mood(browseId: String, params: String?, title: String) =
        "mood/${Uri.encode(browseId)}?params=${Uri.encode(params.orEmpty())}&title=${Uri.encode(title)}"

    fun radioCategory(key: String) = "radio/category/${Uri.encode(key)}"
    fun radioProvince(name: String) = "radio/province/${Uri.encode(name)}"
}

/**
 * What screens can ask the app to do: navigate, play, show the song menu.
 */
class AppActions(
    private val context: Context,
    private val navController: NavHostController,
    private val scope: CoroutineScope,
    val openPlayer: () -> Unit,
    val closePlayer: () -> Unit,
) {
    /** Song whose menu is shown */
    var menuSong by mutableStateOf<Song?>(null)
        private set

    /** User playlist the menu was opened from, to offer removing the song from it */
    var menuPlaylistId by mutableStateOf<String?>(null)
        private set

    /** Song waiting for a playlist to be picked */
    var addToPlaylistSong by mutableStateOf<Song?>(null)

    private val _reselects = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /**
     * Routes of tabs tapped again while open: their screen scrolls up and refreshes.
     */
    val reselects: SharedFlow<String> = _reselects.asSharedFlow()

    fun reselect(route: String) {
        _reselects.tryEmit(route)
    }

    fun showSongMenu(song: Song, userPlaylistId: String? = null) {
        menuSong = song
        menuPlaylistId = userPlaylistId
    }

    fun dismissSongMenu() {
        menuSong = null
        menuPlaylistId = null
    }

    fun navigate(route: String) {
        closePlayer()
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

    fun back() {
        navController.popBackStack()
    }

    fun openAlbum(id: String) = navigate(Routes.album(id))
    fun openArtist(id: String) = navigate(Routes.artist(id))
    fun openPlaylist(id: String) = navigate(Routes.playlist(id))
    fun openUserPlaylist(id: String) = navigate(Routes.userPlaylist(id))

    /**
     * Open an item: play a song (with the songs around it), open the page of anything else.
     *
     * @param songs The songs listed with it, played as the queue
     * @param source Where it's played from, shown in the player
     */
    fun openItem(item: MusicItem, songs: List<Song> = listOf(), source: String? = null) {
        when (item) {
            is Song -> {
                val queue = songs.takeIf { list -> list.any { it.id == item.id } }
                    ?: listOf(item)
                Rhythm.player.play(
                    songs = queue,
                    index = queue.indexOfFirst { it.id == item.id }.coerceAtLeast(0),
                    source = source,
                )
            }

            is Album -> openAlbum(item.id)
            is Artist -> openArtist(item.id)
            is Playlist -> openPlaylist(item.id)
        }
    }

    /**
     * Play [song] followed by songs like it (YouTube Music's radio of it).
     *
     * @param source Shown in the player, "<song> radio" by default
     */
    fun startRadio(song: Song, source: String? = null) {
        Rhythm.player.play(
            songs = listOf(song),
            source = source ?: context.getString(R.string.radio_of, song.title),
        )

        // With autoplay on, the playback service fills the queue with similar songs on its
        // own: adding them here too would queue them twice
        if (Rhythm.settings.current.autoplay) {
            return
        }

        scope.launch {
            val radio = withContext(Dispatchers.IO) {
                runCatching { Rhythm.repository.radio(song.id) }.getOrNull().orEmpty()
            }
            if (radio.isEmpty()) {
                toast(R.string.radio_failed)
            } else {
                Rhythm.player.addToQueue(radio)
            }
        }
    }

    fun toggleLike(song: Song) {
        val liked = Rhythm.library.isLiked(song.id)
        Rhythm.library.toggleLike(song)
        toast(if (liked) R.string.removed_from_liked else R.string.added_to_liked)
    }

    fun share(song: Song) {
        val intent = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "${song.title} - https://music.youtube.com/watch?v=${song.id}")
        context.startActivity(
            Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun toast(message: Int) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}

val LocalAppActions = staticCompositionLocalOf<AppActions> {
    error("AppActions not provided")
}

package com.android.rhythm.data

import android.content.Context
import android.util.Log
import com.android.rhythm.data.model.RADIO_ID_PREFIX
import com.android.rhythm.data.model.RadioStation
import com.android.rhythm.data.model.Song
import com.android.rhythm.data.model.UserPlaylist
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Everything the user keeps on the device: liked songs, listening history and playlists.
 * It's one small JSON file, written in the background after each change.
 */
class LibraryStore(context: Context) {
    @Serializable
    data class Library(
        val liked: List<Song> = listOf(),
        val history: List<Song> = listOf(),
        val playlists: List<UserPlaylist> = listOf(),
        val stations: List<RadioStation> = listOf(),
    )

    private val file = File(context.filesDir, FILE_NAME)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _library = MutableStateFlow(load())
    val library: StateFlow<Library> = _library.asStateFlow()

    private val saveRequests = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            for (request in saveRequests) {
                save(_library.value)
            }
        }
    }

    // Liked songs

    fun isLiked(songId: String) = _library.value.liked.any { it.id == songId }

    fun toggleLike(song: Song) = update { library ->
        when (library.liked.any { it.id == song.id }) {
            true -> library.copy(liked = library.liked.filter { it.id != song.id })
            false -> library.copy(liked = listOf(song) + library.liked)
        }
    }

    // Radio stations

    fun isFavoriteStation(stationId: String) = _library.value.stations.any { it.id == stationId }

    fun toggleFavoriteStation(station: RadioStation) = update { library ->
        when (library.stations.any { it.id == station.id }) {
            true -> library.copy(stations = library.stations.filter { it.id != station.id })
            false -> library.copy(stations = listOf(station) + library.stations)
        }
    }

    // History

    fun recordPlayed(song: Song) = update { library ->
        if (song.id.startsWith(RADIO_ID_PREFIX)) {
            return@update library
        }
        if (library.history.firstOrNull()?.id == song.id) {
            library
        } else {
            library.copy(
                history = (listOf(song) + library.history.filter { it.id != song.id })
                    .take(MAX_HISTORY)
            )
        }
    }

    fun clearHistory() = update { it.copy(history = listOf()) }

    // Playlists

    fun createPlaylist(name: String, songs: List<Song> = listOf()): String {
        val id = UUID.randomUUID().toString()
        update { library ->
            library.copy(
                playlists = listOf(
                    UserPlaylist(
                        id = id,
                        name = name.trim().ifEmpty { "?" },
                        songs = songs.distinctBy { it.id },
                        createdAtMs = System.currentTimeMillis(),
                    )
                ) + library.playlists
            )
        }
        return id
    }

    fun renamePlaylist(id: String, name: String) = updatePlaylist(id) {
        it.copy(name = name.trim().ifEmpty { it.name })
    }

    fun deletePlaylist(id: String) = update { library ->
        library.copy(playlists = library.playlists.filter { it.id != id })
    }

    /**
     * @return Whether the song was added, false if it was already there
     */
    fun addToPlaylist(id: String, song: Song): Boolean {
        val playlist = _library.value.playlists.firstOrNull { it.id == id } ?: return false
        if (playlist.songs.any { it.id == song.id }) {
            return false
        }
        updatePlaylist(id) { it.copy(songs = it.songs + song) }
        return true
    }

    fun removeFromPlaylist(id: String, songId: String) = updatePlaylist(id) { playlist ->
        playlist.copy(songs = playlist.songs.filter { it.id != songId })
    }

    fun moveInPlaylist(id: String, from: Int, to: Int) = updatePlaylist(id) { playlist ->
        if (from !in playlist.songs.indices || to !in playlist.songs.indices) {
            playlist
        } else {
            playlist.copy(
                songs = playlist.songs.toMutableList().apply { add(to, removeAt(from)) }
            )
        }
    }

    private fun updatePlaylist(id: String, block: (UserPlaylist) -> UserPlaylist) =
        update { library ->
            library.copy(
                playlists = library.playlists.map { if (it.id == id) block(it) else it }
            )
        }

    @Synchronized
    private fun update(block: (Library) -> Library) {
        val old = _library.value
        val new = block(old)
        if (new != old) {
            _library.value = new
            saveRequests.trySend(Unit)
        }
    }

    private fun load(): Library = try {
        when (file.exists()) {
            true -> json.decodeFromString(Library.serializer(), file.readText()).let { library ->
                // Favorite stations saved before their names were cleaned up
                library.copy(
                    stations = library.stations.map {
                        it.copy(name = RadioCatalog.displayName(it.name, it.country))
                    }
                )
            }

            false -> Library()
        }
    } catch (e: IOException) {
        Log.e(LOG_TAG, "Failed to read the library", e)
        Library()
    } catch (e: SerializationException) {
        Log.e(LOG_TAG, "Invalid library file", e)
        Library()
    } catch (e: IllegalArgumentException) {
        Log.e(LOG_TAG, "Invalid library file", e)
        Library()
    }

    private fun save(library: Library) {
        try {
            val temp = File(file.parentFile, "$FILE_NAME.tmp")
            temp.writeText(json.encodeToString(Library.serializer(), library))
            if (!temp.renameTo(file)) {
                file.writeText(temp.readText())
                temp.delete()
            }
        } catch (e: IOException) {
            Log.e(LOG_TAG, "Failed to save the library", e)
        }
    }

    companion object {
        private const val LOG_TAG = "LibraryStore"
        private const val FILE_NAME = "library.json"
        private const val MAX_HISTORY = 200
    }
}

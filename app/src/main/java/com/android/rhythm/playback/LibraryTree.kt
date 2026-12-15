package com.android.rhythm.playback

import android.content.Context
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.data.RadioCatalog
import com.android.rhythm.data.Result
import com.android.rhythm.data.model.Section
import com.android.rhythm.data.model.Song
import com.android.rhythm.data.youtube.YouTubeMusicClient
import java.util.concurrent.ConcurrentHashMap

/**
 * What Android Auto (and other media browsers) can browse: the home page, the library and
 * the radio, as folders of playable items.
 */
class LibraryTree(private val context: Context) {
    /** Items handed out, by media ID: browsers give back only the ID when playing one */
    private val knownItems = ConcurrentHashMap<String, MediaItem>()

    /** Folder each playable item was listed in, to queue the whole folder when played */
    private val parents = ConcurrentHashMap<String, String>()

    /** Children of each folder, as last listed */
    private val children = ConcurrentHashMap<String, List<MediaItem>>()

    private val homeSections = ConcurrentHashMap<String, Section>()

    fun root(): MediaItem = folder(ROOT, context.getString(R.string.app_name))

    /**
     * Children of a folder, null when there's no such folder.
     */
    suspend fun children(parentId: String): List<MediaItem>? {
        val items = when {
            parentId == ROOT -> listOf(
                folder(HOME, context.getString(R.string.tab_home)),
                folder(LIKED, context.getString(R.string.liked_songs)),
                folder(DOWNLOADS, context.getString(R.string.downloads)),
                folder(PLAYLISTS, context.getString(R.string.auto_playlists)),
                folder(HISTORY, context.getString(R.string.history)),
                folder(RADIO_FAVORITES, context.getString(R.string.radio_favorites)),
                folder(RADIO_POPULAR, context.getString(R.string.radio_popular)),
            )

            parentId == HOME -> when (val result = Rhythm.repository.home()) {
                is Result.Success -> result.data.mapNotNull { section ->
                    val songs = section.items.filterIsInstance<Song>()
                    if (songs.isEmpty()) {
                        return@mapNotNull null
                    }
                    homeSections[section.key] = section
                    folder(
                        "$HOME_SECTION${section.key}",
                        section.title,
                        songs.firstOrNull()?.thumbnailUrl,
                    )
                }

                is Result.Failure -> listOf()
            }

            parentId.startsWith(HOME_SECTION) -> homeSections[parentId.removePrefix(HOME_SECTION)]
                ?.items
                ?.filterIsInstance<Song>()
                ?.map { it.toMediaItem() }
                ?: listOf()

            parentId == LIKED -> Rhythm.library.library.value.liked.map { it.toMediaItem() }

            parentId == HISTORY -> Rhythm.library.library.value.history.map { it.toMediaItem() }

            parentId == DOWNLOADS -> Downloads.items.value.values
                .filter { it.state == Downloads.State.COMPLETED }
                .map { it.song.toMediaItem() }

            parentId == PLAYLISTS -> Rhythm.library.library.value.playlists.map { playlist ->
                folder(
                    "$PLAYLIST${playlist.id}",
                    playlist.name,
                    playlist.songs.firstOrNull()?.thumbnailUrl,
                )
            }

            parentId.startsWith(PLAYLIST) -> Rhythm.library.library.value.playlists
                .firstOrNull { it.id == parentId.removePrefix(PLAYLIST) }
                ?.songs
                ?.map { it.toMediaItem() }
                ?: listOf()

            parentId == RADIO_FAVORITES -> Rhythm.library.library.value.stations
                .map { it.toMediaItem() }

            parentId == RADIO_POPULAR -> when (
                val result = Rhythm.radio.country(Rhythm.settings.current.radioCountryCode)
            ) {
                is Result.Success -> {
                    val well = RadioCatalog.wellKnown(result.data)
                    well.ifEmpty { result.data.take(MAX_RADIO) }.map { it.toMediaItem() }
                }

                is Result.Failure -> listOf()
            }

            else -> return null
        }

        remember(parentId, items)
        return items
    }

    suspend fun search(query: String): List<MediaItem> {
        val songs = when (
            val result = Rhythm.repository.search(query, YouTubeMusicClient.SearchFilter.SONGS)
        ) {
            is Result.Success -> result.data.filterIsInstance<Song>()
            is Result.Failure -> listOf()
        }
        val items = songs.map { it.toMediaItem() }
        remember("$SEARCH$query", items)
        return items
    }

    /**
     * The full item for a media ID a browser gave back.
     */
    fun item(mediaId: String): MediaItem? = knownItems[mediaId]

    /**
     * Played one item from a folder: the folder becomes the queue, starting at that item.
     */
    fun expand(mediaId: String): Pair<List<MediaItem>, Int>? {
        val parent = parents[mediaId] ?: return null
        val siblings = children[parent]?.filter { it.mediaMetadata.isPlayable == true }
            ?: return null
        val index = siblings.indexOfFirst { it.mediaId == mediaId }
        if (index < 0 || siblings.size < 2) {
            return null
        }
        return siblings to index
    }

    private fun remember(parentId: String, items: List<MediaItem>) {
        children[parentId] = items
        items.forEach { item ->
            knownItems[item.mediaId] = item
            if (item.mediaMetadata.isPlayable == true && !parentId.startsWith(SEARCH)) {
                parents[item.mediaId] = parentId
            }
        }
    }

    private fun folder(id: String, title: String, artworkUrl: String? = null): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .apply { artworkUrl?.let { setArtworkUri(it.toUri()) } }
                    .build()
            )
            .build()

    companion object {
        const val ROOT = "root"
        private const val HOME = "home"
        private const val HOME_SECTION = "home/"
        private const val LIKED = "liked"
        private const val HISTORY = "history"
        private const val DOWNLOADS = "downloads"
        private const val PLAYLISTS = "playlists"
        private const val PLAYLIST = "playlist/"
        private const val RADIO_FAVORITES = "radio/favorites"
        private const val RADIO_POPULAR = "radio/popular"
        private const val SEARCH = "search/"

        private const val MAX_RADIO = 50

        /**
         * Root hints for Android Auto: lists for folders, grid for nothing.
         */
        fun rootExtras() = Bundle().apply {
            putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1)
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 1)
            putBoolean("android.media.browse.SEARCH_SUPPORTED", true)
        }
    }
}

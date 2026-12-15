package com.android.rhythm.data.model

import kotlinx.serialization.Serializable

/**
 * Anything that can be shown in a list or a carousel.
 */
sealed interface MusicItem {
    val id: String
    val title: String
    val thumbnailUrl: String?
}

@Serializable
data class Song(
    override val id: String,
    override val title: String,
    val artist: String? = null,
    val artistId: String? = null,
    val album: String? = null,
    val albumId: String? = null,
    val durationMs: Long? = null,
    override val thumbnailUrl: String? = null,
) : MusicItem

data class Album(
    override val id: String,
    override val title: String,
    val artist: String? = null,
    val artistId: String? = null,
    val year: Int? = null,
    override val thumbnailUrl: String? = null,
) : MusicItem

data class Artist(
    override val id: String,
    override val title: String,
    override val thumbnailUrl: String? = null,
) : MusicItem

data class Playlist(
    override val id: String,
    override val title: String,
    val author: String? = null,
    override val thumbnailUrl: String? = null,
) : MusicItem

/**
 * A mood or genre to browse: "Chill", "Workout", "Türkçe Pop"...
 */
data class Mood(
    val title: String,
    val browseId: String,
    val params: String?,
    /** ARGB color */
    val color: Long?,
)

/**
 * A titled group of items: a home carousel, a search shelf, an artist section.
 */
data class Section(
    val key: String,
    val title: String,
    val items: List<MusicItem>,
    val style: Style = Style.CARDS,
) {
    enum class Style {
        /** Big cards, for the first personal section */
        LARGE_CARDS,

        /** Regular cards in a horizontal row */
        CARDS,

        /** Song rows in a horizontal grid, like YouTube Music's quick picks */
        SONG_GRID,

        /** Vertical list of rows */
        LIST,
    }
}

data class AlbumPage(
    val album: Album,
    val songs: List<Song>,
)

data class PlaylistPage(
    val playlist: Playlist,
    val songs: List<Song>,
)

data class ArtistPage(
    val artist: Artist,
    val songs: List<Song>,
    val sections: List<Section>,
)

/**
 * A playlist made on the device.
 */
@Serializable
data class UserPlaylist(
    val id: String,
    val name: String,
    val songs: List<Song> = listOf(),
    val createdAtMs: Long = 0L,
)

/**
 * A live internet radio station, from Radio Browser.
 */
@Serializable
data class RadioStation(
    val id: String,
    val name: String,
    val url: String,
    val favicon: String? = null,
    val tags: String? = null,
    val country: String? = null,
    /** Province or state, as entered in Radio Browser */
    val state: String? = null,
    val codec: String? = null,
    val bitrate: Int? = null,
) {
    /** Second line in lists: "pop, turkish, 90s" */
    val details: String
        get() = tags?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.take(3)
            ?.joinToString(", ")
            .orEmpty()
}

/**
 * Prefix of the media IDs of radio stations in the player, so they're told apart from songs.
 */
const val RADIO_ID_PREFIX = "radio:"

val Song.isRadio: Boolean
    get() = id.startsWith(RADIO_ID_PREFIX)

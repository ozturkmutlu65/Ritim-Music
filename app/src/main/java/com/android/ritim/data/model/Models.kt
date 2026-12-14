package com.android.ritim.data.model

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
    /** Second line in lists: "pop, turkish • MP3 128 kbps" */
    val details: String
        get() = listOfNotNull(
            tags?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(3)
                ?.joinToString(", ")?.takeIf { it.isNotEmpty() },
            listOfNotNull(
                codec?.takeIf { it.isNotBlank() && it != "UNKNOWN" },
                bitrate?.takeIf { it > 0 }?.let { "$it kbps" },
            ).joinToString(" ").takeIf { it.isNotEmpty() },
        ).joinToString(" • ")
}

/**
 * Prefix of the media IDs of radio stations in the player, so they're told apart from songs.
 */
const val RADIO_ID_PREFIX = "radio:"

val Song.isRadio: Boolean
    get() = id.startsWith(RADIO_ID_PREFIX)

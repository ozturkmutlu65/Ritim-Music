package com.android.rhythm.playback

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.android.rhythm.data.model.RADIO_ID_PREFIX
import com.android.rhythm.data.model.RadioStation
import com.android.rhythm.data.model.Song
import com.android.rhythm.data.youtube.StreamResolver

private const val EXTRA_ARTIST_ID = "rhythm.artist_id"
private const val EXTRA_ALBUM_ID = "rhythm.album_id"
private const val EXTRA_DURATION_MS = "rhythm.duration_ms"
private const val EXTRA_AUTOPLAY = "rhythm.autoplay"

/**
 * A Media3 item for [this] song. The playback URI is resolved to a real stream when played.
 *
 * @param autoplay Whether it was added by autoplay (similar songs) rather than by the user
 */
fun Song.toMediaItem(autoplay: Boolean = false): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(StreamResolver.uriOf(id))
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(thumbnailUrl?.toUri())
            .setDurationMs(durationMs)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setExtras(
                Bundle().apply {
                    artistId?.let { putString(EXTRA_ARTIST_ID, it) }
                    albumId?.let { putString(EXTRA_ALBUM_ID, it) }
                    durationMs?.let { putLong(EXTRA_DURATION_MS, it) }
                    putBoolean(EXTRA_AUTOPLAY, autoplay)
                }
            )
            .build()
    )
    .build()

/**
 * The song a Media3 item plays.
 */
fun MediaItem.toSong(): Song {
    val metadata = mediaMetadata
    val extras = metadata.extras

    return Song(
        id = mediaId,
        title = metadata.title?.toString().orEmpty(),
        artist = metadata.artist?.toString(),
        artistId = extras?.getString(EXTRA_ARTIST_ID),
        album = metadata.albumTitle?.toString(),
        albumId = extras?.getString(EXTRA_ALBUM_ID),
        durationMs = metadata.durationMs
            ?: extras?.getLong(EXTRA_DURATION_MS, 0L)?.takeIf { it > 0L },
        thumbnailUrl = metadata.artworkUri?.toString(),
    )
}

val MediaItem.isAutoplay: Boolean
    get() = mediaMetadata.extras?.getBoolean(EXTRA_AUTOPLAY, false) == true

/**
 * A Media3 item for a live radio station. Its stream URL also goes in the request metadata,
 * which, unlike the playback URI, survives the trip from the controller to the service.
 */
fun RadioStation.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(RADIO_ID_PREFIX + id)
    .setUri(url.toUri())
    .setRequestMetadata(
        MediaItem.RequestMetadata.Builder()
            .setMediaUri(url.toUri())
            .build()
    )
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(name)
            .setArtist(details.ifEmpty { null })
            .setArtworkUri(favicon?.toUri())
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
            .build()
    )
    .build()

/**
 * Items coming from a controller lose their playback URI on the way: put it back.
 */
fun MediaItem.withPlaybackUri(): MediaItem = when {
    localConfiguration?.uri != null -> this
    requestMetadata.mediaUri != null -> buildUpon().setUri(requestMetadata.mediaUri).build()
    else -> buildUpon().setUri(StreamResolver.uriOf(mediaId)).build()
}

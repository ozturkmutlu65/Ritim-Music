package com.android.rhythm.playback

import android.content.Context
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.android.rhythm.data.model.RADIO_ID_PREFIX
import com.android.rhythm.data.model.RadioStation
import com.android.rhythm.data.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The queue and where playback was, saved so the music can go on where it stopped after the
 * app is closed (and for the system's "resume" media controls).
 */
class QueueStore(context: Context) {
    @Serializable
    data class SavedItem(
        val song: Song? = null,
        val station: RadioStation? = null,
        val isAutoplay: Boolean = false,
    )

    @Serializable
    data class SavedQueue(
        val items: List<SavedItem>,
        val index: Int,
        val positionMs: Long,
        val source: String? = null,
        val shuffle: Boolean = false,
        val repeatMode: Int = Player.REPEAT_MODE_OFF,
    ) {
        fun mediaItems(): List<MediaItem> = items.mapNotNull { item ->
            item.song?.toMediaItem(autoplay = item.isAutoplay) ?: item.station?.toMediaItem()
        }
    }

    private val file = File(context.filesDir, FILE_NAME)
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * What [player] is playing, null when nothing is queued.
     */
    fun snapshot(player: Player): SavedQueue? {
        if (player.mediaItemCount == 0) {
            return null
        }
        val items = (0 until player.mediaItemCount).map { index ->
            val item = player.getMediaItemAt(index)
            when (item.mediaId.startsWith(RADIO_ID_PREFIX)) {
                true -> SavedItem(station = item.toStation())
                false -> SavedItem(song = item.toSong(), isAutoplay = item.isAutoplay)
            }
        }
        return SavedQueue(
            items = items,
            index = player.currentMediaItemIndex.coerceIn(items.indices),
            positionMs = player.currentPosition.coerceAtLeast(0L),
            source = player.playlistMetadata.title?.toString(),
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
        )
    }

    /**
     * Write [queue]. Called from a background thread.
     */
    fun save(queue: SavedQueue) {
        try {
            val temp = File(file.parentFile, "$FILE_NAME.tmp")
            temp.writeText(json.encodeToString(SavedQueue.serializer(), queue))
            if (!temp.renameTo(file)) {
                file.writeText(temp.readText())
                temp.delete()
            }
        } catch (e: Exception) {
            Log.e(LOG_TAG, "Failed to save the queue", e)
        }
    }

    fun load(): SavedQueue? = try {
        when (file.exists()) {
            true -> json.decodeFromString(SavedQueue.serializer(), file.readText())
                .takeIf { it.items.isNotEmpty() }

            false -> null
        }
    } catch (e: Exception) {
        Log.e(LOG_TAG, "Failed to read the saved queue", e)
        null
    }

    /**
     * Put [queue] in [player], paused where it was.
     */
    fun restore(player: Player, queue: SavedQueue) {
        val items = queue.mediaItems()
        if (items.isEmpty()) {
            return
        }
        player.shuffleModeEnabled = queue.shuffle
        player.repeatMode = queue.repeatMode
        player.setMediaItems(items, queue.index.coerceIn(items.indices), queue.positionMs)
        player.setPlaylistMetadata(MediaMetadata.Builder().setTitle(queue.source).build())
        player.playWhenReady = false
        player.prepare()
    }

    private fun MediaItem.toStation() = RadioStation(
        id = mediaId.removePrefix(RADIO_ID_PREFIX),
        name = mediaMetadata.title?.toString().orEmpty(),
        url = (localConfiguration?.uri ?: requestMetadata.mediaUri)?.toString().orEmpty(),
        favicon = mediaMetadata.artworkUri?.toString(),
        tags = mediaMetadata.artist?.toString(),
    )

    companion object {
        private const val LOG_TAG = "QueueStore"
        private const val FILE_NAME = "queue.json"
    }
}

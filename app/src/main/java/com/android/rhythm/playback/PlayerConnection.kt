package com.android.rhythm.playback

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.android.rhythm.data.model.RadioStation
import com.android.rhythm.data.model.Song
import com.android.rhythm.data.model.isRadio
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

/**
 * The UI side of playback: a [MediaController] connected to [PlaybackService], with its state
 * as flows and the actions the screens need.
 */
class PlayerConnection(private val context: Context) {
    data class QueueItem(
        /** Index in the player's playlist */
        val index: Int,
        val song: Song,
        val isAutoplay: Boolean,
    )

    data class State(
        val currentSong: Song? = null,
        val currentIndex: Int = C.INDEX_UNSET,
        /** The queue in play order (shuffle aware), current song included */
        val queue: List<QueueItem> = listOf(),
        val isPlaying: Boolean = false,
        val isBuffering: Boolean = false,
        val durationMs: Long = 0L,
        val shuffle: Boolean = false,
        val repeatMode: Int = Player.REPEAT_MODE_OFF,
        val hasNext: Boolean = false,
        val hasPrevious: Boolean = false,
        /** Where the queue was started from: "Liked songs", an album title... */
        val source: String? = null,
        val speed: Float = 1f,
    ) {
        /** A live radio station is playing: no seeking, no duration */
        val isLive: Boolean
            get() = currentSong?.isRadio == true
    }

    private val scope = MainScope()

    private var controller: MediaController? = null
    private var connectJob: Job? = null

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            updateState()
        }
    }

    fun connect() {
        if (controller != null || connectJob?.isActive == true) {
            return
        }

        connectJob = scope.launch {
            try {
                val token = SessionToken(
                    context,
                    ComponentName(context, PlaybackService::class.java),
                )
                val newController = MediaController.Builder(context, token)
                    .setListener(object : MediaController.Listener {
                        override fun onDisconnected(controller: MediaController) {
                            if (this@PlayerConnection.controller === controller) {
                                this@PlayerConnection.controller = null
                                _state.value = State()
                            }
                        }
                    })
                    .buildAsync()
                    .await()

                newController.addListener(playerListener)
                controller = newController
                updateState()
            } catch (e: Exception) {
                Log.e(LOG_TAG, "Failed to connect to the playback service", e)
            }
        }
    }

    /**
     * Run [block] with the controller, connecting first if needed.
     */
    private fun withController(block: (MediaController) -> Unit) {
        controller?.let {
            block(it)
            return
        }

        connect()
        scope.launch {
            connectJob?.join()
            controller?.let(block)
        }
    }

    // Actions

    /**
     * Replace the queue with [songs] and play from [index].
     *
     * @param source Shown in the player as where the music comes from
     * @param shuffle Turn shuffle on (and start from a random song) or off
     */
    fun play(
        songs: List<Song>,
        index: Int = 0,
        source: String? = null,
        shuffle: Boolean = false,
    ) {
        if (songs.isEmpty()) {
            return
        }

        val startIndex = when (shuffle) {
            true -> songs.indices.random()
            false -> index.coerceIn(songs.indices)
        }

        withController { controller ->
            controller.shuffleModeEnabled = shuffle
            controller.setMediaItems(songs.map { it.toMediaItem() }, startIndex, 0L)
            controller.setPlaylistMetadata(
                MediaMetadata.Builder().setTitle(source).build()
            )
            controller.prepare()
            controller.play()
        }
    }

    /**
     * Play live radio stations. The others of the list are queued so next and previous switch
     * between them.
     */
    fun playStations(
        stations: List<RadioStation>,
        index: Int = 0,
        source: String? = null,
    ) {
        if (stations.isEmpty()) {
            return
        }

        withController { controller ->
            controller.shuffleModeEnabled = false
            controller.repeatMode = Player.REPEAT_MODE_OFF
            controller.setMediaItems(
                stations.map { it.toMediaItem() },
                index.coerceIn(stations.indices),
                C.TIME_UNSET,
            )
            controller.setPlaylistMetadata(
                MediaMetadata.Builder().setTitle(source).build()
            )
            controller.prepare()
            controller.play()
        }
    }

    fun playNext(song: Song) = withController { controller ->
        when (controller.mediaItemCount) {
            0 -> play(listOf(song))
            else -> controller.addMediaItem(
                controller.currentMediaItemIndex + 1,
                song.toMediaItem(),
            )
        }
    }

    fun addToQueue(song: Song) = addToQueue(listOf(song))

    fun addToQueue(songs: List<Song>) = withController { controller ->
        when (controller.mediaItemCount) {
            0 -> play(songs)
            else -> controller.addMediaItems(songs.map { it.toMediaItem() })
        }
    }

    fun togglePlayPause() = withController { controller ->
        when {
            controller.isPlaying -> controller.pause()
            else -> {
                if (controller.playbackState == Player.STATE_IDLE) {
                    controller.prepare()
                }
                if (controller.playbackState == Player.STATE_ENDED) {
                    controller.seekToDefaultPosition(0)
                }
                controller.play()
            }
        }
    }

    fun next() = withController { it.seekToNext() }

    fun previous() = withController { it.seekToPrevious() }

    fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    fun skipToQueueItem(index: Int) = withController { controller ->
        if (index in 0 until controller.mediaItemCount) {
            controller.seekToDefaultPosition(index)
            controller.prepare()
            controller.play()
        }
    }

    fun removeFromQueue(index: Int) = withController { controller ->
        if (index in 0 until controller.mediaItemCount) {
            controller.removeMediaItem(index)
        }
    }

    fun moveInQueue(from: Int, to: Int) = withController { controller ->
        val count = controller.mediaItemCount
        if (from in 0 until count && to in 0 until count) {
            controller.moveMediaItem(from, to)
        }
    }

    fun setSpeed(speed: Float) = withController { it.setPlaybackSpeed(speed) }

    fun toggleShuffle() = withController {
        it.shuffleModeEnabled = !it.shuffleModeEnabled
    }

    fun cycleRepeatMode() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /**
     * The playback position, every [intervalMs] while collected.
     */
    fun position(intervalMs: Long = 500L): Flow<Long> = flow {
        while (true) {
            emit(controller?.currentPosition ?: 0L)
            delay(intervalMs)
        }
    }

    // State

    private fun updateState() {
        val controller = controller ?: return

        val timeline = controller.currentTimeline
        val shuffle = controller.shuffleModeEnabled
        val count = controller.mediaItemCount

        // Play order, so the queue shows what will actually play next
        val order = buildList {
            if (!timeline.isEmpty) {
                var index = timeline.getFirstWindowIndex(shuffle)
                while (index != C.INDEX_UNSET && size < count) {
                    add(index)
                    index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffle)
                }
            }
        }.ifEmpty { (0 until count).toList() }

        val queue = order.filter { it < count }.map { index ->
            val item = controller.getMediaItemAt(index)
            QueueItem(index, item.toSong(), item.isAutoplay)
        }

        val currentItem = controller.currentMediaItem
        val duration = controller.duration.takeIf { it != C.TIME_UNSET && it > 0 }
            ?: currentItem?.mediaMetadata?.durationMs
            ?: 0L

        _state.value = State(
            currentSong = currentItem?.toSong(),
            currentIndex = controller.currentMediaItemIndex,
            queue = queue,
            isPlaying = controller.isPlaying,
            isBuffering = controller.playbackState == Player.STATE_BUFFERING,
            durationMs = duration,
            shuffle = shuffle,
            repeatMode = controller.repeatMode,
            hasNext = controller.hasNextMediaItem(),
            hasPrevious = controller.hasPreviousMediaItem(),
            source = controller.playlistMetadata.title?.toString(),
            speed = controller.playbackParameters.speed,
        )
    }

    companion object {
        private const val LOG_TAG = "PlayerConnection"
    }
}

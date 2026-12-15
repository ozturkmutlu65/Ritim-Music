package com.android.ritim.playback

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.android.ritim.R
import com.android.ritim.Ritim
import com.android.ritim.data.model.RADIO_ID_PREFIX
import com.android.ritim.data.youtube.YouTube
import com.android.ritim.ui.MainActivity
import com.android.ritim.widget.RitimWidget
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Plays the queue in the background, with the media notification and lock screen controls.
 *
 * On top of plain playback it:
 * - resolves YouTube stream URLs right before they're loaded ([StreamResolver])
 * - fetches a stale stream again once on a 403, and skips songs that can't be played
 * - keeps the music going with similar songs when the queue is about to end (autoplay)
 * - records the listening history used by the home page
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private var mediaSession: MediaSession? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        // Downloaded songs from the download cache, the rest streamed ([StreamResolver])
        val dataSourceFactory = Downloads.playbackDataSourceFactory

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(errorListener)
        player.addListener(queueListener)
        player.addListener(extrasListener)

        // Equalizer on the player's audio, set again whenever the settings change
        AudioEffects.attach(player.audioSessionId, Ritim.settings.current)
        scope.launch {
            Ritim.settings.values.collect { AudioEffects.apply(it) }
        }

        // Sleep timer
        scope.launch {
            SleepTimer.state.collectLatest { state ->
                player.pauseAtEndOfMediaItems = state is SleepTimer.State.EndOfSong
                if (state is SleepTimer.State.Until) {
                    delay(state.remainingMs)
                    player.pause()
                    SleepTimer.cancel()
                }
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(sessionCallback)
            .setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java)
                        .setAction(MainActivity.ACTION_OPEN_PLAYER)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
            .build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(R.drawable.ic_notification)
            }
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // The app was swiped away from recents: end everything, unless the user wants the
        // music to keep playing in the background
        val keepPlaying = !Ritim.settings.current.stopOnTaskRemoved && player.playWhenReady &&
                player.mediaItemCount > 0 && player.playbackState != Player.STATE_ENDED
        if (keepPlaying) {
            return
        }

        player.stop()
        player.clearMediaItems()
        SleepTimer.cancel()
        AudioEffects.release()
        RitimWidget.update(this, RitimWidget.Content())
        mediaSession?.release()
        mediaSession = null
        player.release()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()

        // Nothing of the app should stay behind: end the process too, unless songs are
        // downloading (their service would be killed halfway)
        if (Downloads.manager.currentDownloads.isEmpty()) {
            Process.killProcess(Process.myPid())
        }
    }

    override fun onDestroy() {
        scope.cancel()
        AudioEffects.release()
        RitimWidget.update(this, RitimWidget.Content())
        // Already released if the app was swiped away
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(
            mediaItems.map { it.withPlaybackUri() }
        )
    }

    // Errors

    /**
     * Song whose stream was already fetched again after a 403, so it isn't retried forever.
     */
    private var staleStreamRetryMediaId: String? = null

    private val errorListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            val mediaId = player.currentMediaItem?.mediaId

            Log.e(LOG_TAG, "Playback error ${error.errorCodeName} on $mediaId", error)

            // A 403 from googlevideo usually means the stream URL went stale: they expire, and
            // they're tied to the IP that asked for them (switching between Wi-Fi and mobile
            // data breaks them). Get a fresh one once before giving up on the song.
            val responseCode = generateSequence(error as Throwable) { it.cause }
                .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                .firstOrNull()
                ?.responseCode
            if (responseCode == 403 && mediaId != null && !mediaId.startsWith(RADIO_ID_PREFIX) &&
                staleStreamRetryMediaId != mediaId
            ) {
                Log.i(LOG_TAG, "Stream of $mediaId rejected, retrying with a fresh URL")
                staleStreamRetryMediaId = mediaId
                YouTube.current?.invalidateStream(mediaId)
                player.prepare()
                player.play()
                return
            }

            val isSourceError = error.errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED..
                    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED

            // Say why, logcat isn't always at hand
            val reason = generateSequence(error as Throwable) { it.cause }
                .mapNotNull { it.message?.takeIf { message -> message.isNotBlank() } }
                .lastOrNull()
                ?: error.errorCodeName
            val title = player.currentMediaItem?.mediaMetadata?.title
                ?: getString(R.string.unknown_title)
            Toast.makeText(
                this@PlaybackService,
                getString(R.string.playback_error, title, reason),
                Toast.LENGTH_LONG,
            ).show()

            if (isSourceError && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
                player.play()
            }
        }
    }

    // History and autoplay

    /**
     * Songs already used to get similar songs in the current queue.
     */
    private val autoplaySeeds = mutableSetOf<String>()

    private var autoplayRequestMediaId: String? = null
    private var autoplayFailedMediaId: String? = null
    private var autoplayFailedAtMs = 0L

    // Equalizer, sleep timer and widget

    private var widgetArtworkUrl: String? = null
    private var widgetArtwork: Bitmap? = null
    private var widgetArtworkJob: Job? = null

    private val extrasListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            AudioEffects.attach(audioSessionId, Ritim.settings.current)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // "Stop at the end of the song" did its job
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                SleepTimer.state.value is SleepTimer.State.EndOfSong
            ) {
                SleepTimer.cancel()
            }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            updateWidget()
        }
    }

    private fun updateWidget() {
        val item = player.currentMediaItem
        val metadata = item?.mediaMetadata
        val artworkUrl = metadata?.artworkUri?.toString()

        if (artworkUrl != widgetArtworkUrl) {
            widgetArtworkUrl = artworkUrl
            widgetArtwork = null
            widgetArtworkJob?.cancel()
            if (artworkUrl != null) {
                widgetArtworkJob = scope.launch {
                    val bitmap = withContext(Dispatchers.IO) {
                        runCatching {
                            val request = ImageRequest.Builder(this@PlaybackService)
                                .data(artworkUrl)
                                .size(WIDGET_ARTWORK_SIZE)
                                .allowHardware(false)
                                .build()
                            imageLoader.execute(request).image?.toBitmap()
                        }.getOrNull()
                    }
                    if (widgetArtworkUrl == artworkUrl) {
                        widgetArtwork = bitmap
                        updateWidget()
                    }
                }
            }
        }

        RitimWidget.update(
            this,
            RitimWidget.Content(
                title = metadata?.title?.toString(),
                artist = metadata?.artist?.toString(),
                artwork = widgetArtwork,
                isPlaying = player.isPlaying,
            ),
        )
    }

    private val queueListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (mediaItem?.mediaId != staleStreamRetryMediaId) {
                staleStreamRetryMediaId = null
            }

            // A new queue was set: start over
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                autoplaySeeds.clear()
                autoplayFailedMediaId = null
            }

            mediaItem?.let { item ->
                when (item.mediaId.startsWith(RADIO_ID_PREFIX)) {
                    true -> scope.launch {
                        Ritim.radio.reportClick(item.mediaId.removePrefix(RADIO_ID_PREFIX))
                    }

                    false -> Ritim.library.recordPlayed(item.toSong())
                }
            }
            maybeAppendSimilarSongs()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            maybeAppendSimilarSongs()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            maybeAppendSimilarSongs()
        }
    }

    /**
     * Like YouTube Music and Spotify: when the queue is about to end, append songs similar to
     * the current one so the music never stops.
     */
    private fun maybeAppendSimilarSongs() {
        if (!Ritim.settings.current.autoplay) {
            return
        }

        val mediaId = player.currentMediaItem?.mediaId ?: return

        // Repeat already keeps the music going, and radio stations have no similar songs
        if (player.repeatMode != Player.REPEAT_MODE_OFF || mediaId.startsWith(RADIO_ID_PREFIX)) {
            return
        }

        val remaining = player.mediaItemCount - player.currentMediaItemIndex - 1
        if (remaining >= AUTOPLAY_MIN_REMAINING ||
            mediaId in autoplaySeeds ||
            autoplayRequestMediaId == mediaId
        ) {
            return
        }

        // After a failure, wait a bit before asking again for the same song
        val now = SystemClock.elapsedRealtime()
        if (autoplayFailedMediaId == mediaId && now - autoplayFailedAtMs < AUTOPLAY_RETRY_MS) {
            return
        }

        autoplayRequestMediaId = mediaId
        Log.i(LOG_TAG, "Getting similar songs for $mediaId")

        scope.launch {
            val related = withContext(Dispatchers.IO) {
                runCatching { Ritim.repository.radio(mediaId) }
                    .onFailure { Log.e(LOG_TAG, "Failed to get similar songs", it) }
                    .getOrNull()
                    .orEmpty()
            }

            autoplayRequestMediaId = null

            if (related.isEmpty()) {
                Log.w(LOG_TAG, "No similar songs for $mediaId, will retry later")
                autoplayFailedMediaId = mediaId
                autoplayFailedAtMs = SystemClock.elapsedRealtime()
                return@launch
            }

            autoplaySeeds.add(mediaId)

            val queued = (0 until player.mediaItemCount)
                .map { player.getMediaItemAt(it).mediaId }
                .toSet()

            val newItems = related
                .filter { it.id !in queued }
                .take(AUTOPLAY_BATCH_SIZE)
                .map { it.toMediaItem(autoplay = true) }

            if (newItems.isNotEmpty()) {
                Log.i(LOG_TAG, "Adding ${newItems.size} similar songs after $mediaId")
                player.addMediaItems(newItems)
            }
        }
    }

    companion object {
        private const val LOG_TAG = "PlaybackService"

        private const val AUTOPLAY_MIN_REMAINING = 2
        private const val AUTOPLAY_BATCH_SIZE = 20
        private const val AUTOPLAY_RETRY_MS = 30_000L

        private const val WIDGET_ARTWORK_SIZE = 256
    }
}

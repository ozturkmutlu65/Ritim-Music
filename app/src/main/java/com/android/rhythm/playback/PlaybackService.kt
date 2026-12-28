package com.android.rhythm.playback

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
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.data.model.RADIO_ID_PREFIX
import com.android.rhythm.data.youtube.YouTube
import com.android.rhythm.ui.MainActivity
import com.android.rhythm.widget.RhythmWidget
import com.android.rhythm.widget.WidgetArt
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.guava.future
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
class PlaybackService : MediaLibraryService() {
    private lateinit var player: ExoPlayer
    private var mediaSession: MediaLibrarySession? = null

    private lateinit var crossfader: Crossfader
    private lateinit var queueStore: QueueStore
    private lateinit var libraryTree: LibraryTree
    private var saveJob: Job? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        // Downloaded songs from the download cache, the rest streamed ([StreamResolver])
        val dataSourceFactory = Downloads.playbackDataSourceFactory

        player = ExoPlayer.Builder(this, BufferedRenderersFactory(this))
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(errorListener)
        player.addListener(queueListener)
        player.addListener(extrasListener)

        crossfader = Crossfader(this, player, dataSourceFactory, scope)
        crossfader.start()
        queueStore = QueueStore(this)
        libraryTree = LibraryTree(this)

        // Equalizer on the player's audio, set again whenever the settings change
        AudioEffects.attach(player.audioSessionId, Rhythm.settings.current)
        scope.launch {
            Rhythm.settings.values.collect {
                AudioEffects.apply(it)
                crossfader.onSettingsChanged()
            }
        }

        // Where the music stopped last time, paused
        queueStore.load()?.let { queueStore.restore(player, it) }

        // Keep the position saved while playing
        scope.launch {
            while (true) {
                delay(POSITION_SAVE_INTERVAL_MS)
                if (player.isPlaying) {
                    scheduleSave(0L)
                }
            }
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

        mediaSession = MediaLibrarySession.Builder(this, player, sessionCallback)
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

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // The app was swiped away from recents: end everything, unless the user wants the
        // music to keep playing in the background
        val keepPlaying = !Rhythm.settings.current.stopOnTaskRemoved && player.playWhenReady &&
                player.mediaItemCount > 0 && player.playbackState != Player.STATE_ENDED
        if (keepPlaying) {
            return
        }

        // Saved first, to start from here next time
        saveJob?.cancel()
        queueStore.snapshot(player)?.let { queueStore.save(it) }

        crossfader.release()
        player.stop()
        player.clearMediaItems()
        SleepTimer.cancel()
        AudioEffects.release()
        RhythmWidget.update(this, RhythmWidget.Content())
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
        saveJob?.cancel()
        if (::player.isInitialized && mediaSession != null) {
            queueStore.snapshot(player)?.let { queueStore.save(it) }
            crossfader.release()
        }
        scope.cancel()
        AudioEffects.release()
        RhythmWidget.update(this, RhythmWidget.Content())
        // Already released if the app was swiped away
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private fun scheduleSave(delayMs: Long = SAVE_DELAY_MS) {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(delayMs)
            val snapshot = queueStore.snapshot(player) ?: return@launch
            withContext(Dispatchers.IO) { queueStore.save(snapshot) }
        }
    }

    private val sessionCallback = object : MediaLibrarySession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(
            mediaItems.map { item ->
                // Browsers (Android Auto) give back only the media ID
                when (item.mediaMetadata.title) {
                    null -> libraryTree.item(item.mediaId) ?: item
                    else -> item
                }.withPlaybackUri()
            }
        )

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            // One item picked in a folder of a browser: play the folder from it
            if (mediaItems.size == 1 && controller.packageName != packageName) {
                libraryTree.expand(mediaItems.first().mediaId)?.let { (items, index) ->
                    return Futures.immediateFuture(
                        MediaSession.MediaItemsWithStartPosition(
                            items.map { it.withPlaybackUri() },
                            index,
                            C.TIME_UNSET,
                        )
                    )
                }
            }

            return Futures.transform(
                onAddMediaItems(mediaSession, controller, mediaItems),
                { items ->
                    MediaSession.MediaItemsWithStartPosition(items, startIndex, startPositionMs)
                },
                MoreExecutors.directExecutor(),
            )
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val saved = queueStore.load()
                ?: return Futures.immediateFailedFuture(UnsupportedOperationException())
            val items = saved.mediaItems()
            if (items.isEmpty()) {
                return Futures.immediateFailedFuture(UnsupportedOperationException())
            }
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    items,
                    saved.index.coerceIn(items.indices),
                    saved.positionMs,
                )
            )
        }

        // Browsing (Android Auto)

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
            LibraryResult.ofItem(
                libraryTree.root(),
                LibraryParams.Builder().setExtras(LibraryTree.rootExtras()).build(),
            )
        )

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            scope.future<LibraryResult<ImmutableList<MediaItem>>> {
                val children = withContext(Dispatchers.IO) { libraryTree.children(parentId) }
                when {
                    children == null -> LibraryResult.ofError<ImmutableList<MediaItem>>(
                        LibraryResult.RESULT_ERROR_BAD_VALUE
                    )

                    page > 0 -> LibraryResult.ofItemList(ImmutableList.of<MediaItem>(), params)
                    else -> LibraryResult.ofItemList(ImmutableList.copyOf(children), params)
                }
            }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
            when (val item = libraryTree.item(mediaId)) {
                null -> LibraryResult.ofError<MediaItem>(LibraryResult.RESULT_ERROR_BAD_VALUE)
                else -> LibraryResult.ofItem(item, null)
            }
        )

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            scope.launch {
                val results = withContext(Dispatchers.IO) { libraryTree.search(query) }
                searchResults[query] = results
                session.notifySearchResultChanged(browser, query, results.size, params)
            }
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            scope.future<LibraryResult<ImmutableList<MediaItem>>> {
                val results = searchResults[query]
                    ?: withContext(Dispatchers.IO) { libraryTree.search(query) }
                LibraryResult.ofItemList(
                    when (page) {
                        0 -> ImmutableList.copyOf(results)
                        else -> ImmutableList.of<MediaItem>()
                    },
                    params,
                )
            }
    }

    private val searchResults = mutableMapOf<String, List<MediaItem>>()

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
    private var widgetBackground: Bitmap? = null
    private var widgetArtworkJob: Job? = null

    private val extrasListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            AudioEffects.attach(audioSessionId, Rhythm.settings.current)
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

            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_PLAYLIST_METADATA_CHANGED,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                )
            ) {
                scheduleSave()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            crossfader.onIsPlayingChanged(isPlaying)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                crossfader.onSeek()
            }
        }
    }

    private fun updateWidget() {
        val item = player.currentMediaItem
        val metadata = item?.mediaMetadata
        val artworkUrl = metadata?.artworkUri?.toString()

        if (artworkUrl != widgetArtworkUrl) {
            widgetArtworkUrl = artworkUrl
            widgetArtwork = null
            widgetBackground = null
            widgetArtworkJob?.cancel()
            if (artworkUrl != null) {
                widgetArtworkJob = scope.launch {
                    val art = withContext(Dispatchers.IO) {
                        runCatching {
                            val request = ImageRequest.Builder(this@PlaybackService)
                                .data(artworkUrl)
                                .size(WIDGET_ARTWORK_SIZE)
                                .allowHardware(false)
                                .build()
                            imageLoader.execute(request).image?.toBitmap()?.let { cover ->
                                WidgetArt.artwork(cover) to WidgetArt.background(cover)
                            }
                        }.getOrNull()
                    }
                    if (widgetArtworkUrl == artworkUrl) {
                        widgetArtwork = art?.first
                        widgetBackground = art?.second
                        updateWidget()
                    }
                }
            }
        }

        // The next songs of the queue, for the large widget
        val suggestions = upcomingIndices(RhythmWidget.SUGGESTION_COUNT).map { index ->
            val song = player.getMediaItemAt(index).toSong()
            RhythmWidget.Suggestion(
                song = song,
                queueIndex = index,
                thumbnail = song.thumbnailUrl?.let { widgetThumbnails[it] },
            )
        }
        loadWidgetThumbnails(suggestions.mapNotNull { it.song.thumbnailUrl })

        RhythmWidget.update(
            this,
            RhythmWidget.Content(
                title = metadata?.title?.toString(),
                artist = metadata?.artist?.toString(),
                artwork = widgetArtwork,
                background = widgetBackground,
                isPlaying = player.isPlaying || player.playWhenReady,
                suggestions = suggestions,
            ),
        )
    }

    /**
     * Playlist indexes of the songs that play after the current one (shuffle aware).
     */
    private fun upcomingIndices(count: Int): List<Int> {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) {
            return listOf()
        }
        val result = mutableListOf<Int>()
        var index = player.currentMediaItemIndex
        while (result.size < count) {
            index = timeline.getNextWindowIndex(
                index,
                Player.REPEAT_MODE_OFF,
                player.shuffleModeEnabled,
            )
            if (index == C.INDEX_UNSET || index == player.currentMediaItemIndex) {
                break
            }
            result.add(index)
        }
        return result
    }

    /** Small covers of the suggested songs, by URL, the last few kept */
    private val widgetThumbnails = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) =
            size > MAX_WIDGET_THUMBNAILS
    }
    private val loadingThumbnails = mutableSetOf<String>()

    private fun loadWidgetThumbnails(urls: List<String>) {
        val missing = urls.filter { it !in widgetThumbnails && it !in loadingThumbnails }
        if (missing.isEmpty()) {
            return
        }
        loadingThumbnails.addAll(missing)
        scope.launch {
            missing.forEach { url ->
                val bitmap = withContext(Dispatchers.IO) {
                    runCatching {
                        val request = ImageRequest.Builder(this@PlaybackService)
                            .data(url)
                            .size(WIDGET_THUMBNAIL_SIZE)
                            .allowHardware(false)
                            .build()
                        imageLoader.execute(request).image?.toBitmap()
                    }.getOrNull()
                }
                loadingThumbnails.remove(url)
                bitmap?.let { widgetThumbnails[url] = it }
            }
            updateWidget()
        }
    }

    private val queueListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            crossfader.onMediaItemTransition(mediaItem)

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
                        Rhythm.radio.reportClick(item.mediaId.removePrefix(RADIO_ID_PREFIX))
                    }

                    false -> Rhythm.library.recordPlayed(item.toSong())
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
        if (!Rhythm.settings.current.autoplay) {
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
                runCatching { Rhythm.repository.radio(mediaId) }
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
        private const val WIDGET_THUMBNAIL_SIZE = 128
        private const val MAX_WIDGET_THUMBNAILS = 12

        private const val SAVE_DELAY_MS = 1_000L
        private const val POSITION_SAVE_INTERVAL_MS = 15_000L
    }
}

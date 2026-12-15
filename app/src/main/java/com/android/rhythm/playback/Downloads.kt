package com.android.rhythm.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.android.rhythm.R
import com.android.rhythm.data.model.Song
import com.android.rhythm.data.model.isRadio
import com.android.rhythm.data.youtube.StreamResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors

/**
 * Songs saved for offline listening.
 *
 * Media3 downloads the streams into a cache keyed by the song's `ytmstream://` URI, the same
 * URI the player asks for: a downloaded song is then read from the cache without going online.
 */
@OptIn(UnstableApi::class)
object Downloads {
    data class Item(
        val song: Song,
        val state: State,
        /** 0..100, null when the size isn't known yet */
        val percent: Float?,
    )

    enum class State { QUEUED, DOWNLOADING, COMPLETED, FAILED }

    private const val LOG_TAG = "Downloads"
    private const val DIRECTORY = "downloads"
    private const val PROGRESS_INTERVAL_MS = 1000L

    private val json = Json { ignoreUnknownKeys = true }

    private lateinit var appContext: Context

    private val databaseProvider by lazy { StandaloneDatabaseProvider(appContext) }

    val cache: SimpleCache by lazy {
        SimpleCache(File(appContext.filesDir, DIRECTORY), NoOpCacheEvictor(), databaseProvider)
    }

    private val httpDataSourceFactory by lazy {
        DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
    }

    /**
     * Network data source that also resolves `ytmstream://` URIs, for playback.
     */
    private val playbackUpstreamFactory: DataSource.Factory by lazy {
        ResolvingDataSource.Factory(
            DefaultDataSource.Factory(appContext, httpDataSourceFactory),
            StreamResolver,
        )
    }

    /**
     * Same for downloads, always in the best quality.
     */
    val upstreamDataSourceFactory: DataSource.Factory by lazy {
        ResolvingDataSource.Factory(
            DefaultDataSource.Factory(appContext, httpDataSourceFactory),
            StreamResolver.ForDownloads,
        )
    }

    /**
     * For playback: downloaded songs come from the cache, everything else from the network.
     * Streamed songs aren't written to the cache, it only holds downloads.
     */
    val playbackDataSourceFactory: DataSource.Factory by lazy {
        CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(playbackUpstreamFactory)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    val manager: DownloadManager by lazy {
        DownloadManager(
            appContext,
            databaseProvider,
            cache,
            upstreamDataSourceFactory,
            Executors.newFixedThreadPool(2),
        ).apply {
            maxParallelDownloads = 2
            addListener(object : DownloadManager.Listener {
                override fun onDownloadChanged(
                    downloadManager: DownloadManager,
                    download: Download,
                    finalException: Exception?,
                ) {
                    Log.i(LOG_TAG, "${download.request.id}: state ${download.state}")
                    if (download.state == Download.STATE_FAILED) {
                        Log.e(LOG_TAG, "Download of ${download.request.id} failed", finalException)
                        showFailure(download, finalException)
                    }
                    refresh()
                    watchProgress()
                }

                override fun onInitialized(downloadManager: DownloadManager) {
                    refresh()
                    if (downloadManager.currentDownloads.isNotEmpty()) {
                        watchProgress()
                    }
                }

                override fun onDownloadRemoved(
                    downloadManager: DownloadManager,
                    download: Download,
                ) {
                    refresh()
                }
            })
        }
    }

    private val _items = MutableStateFlow<Map<String, Item>>(mapOf())

    /**
     * Downloads by song ID, newest first.
     */
    val items: StateFlow<Map<String, Item>> = _items.asStateFlow()

    fun init(context: Context) {
        appContext = context.applicationContext
        refresh()
    }

    fun download(context: Context, songs: List<Song>) {
        songs.filter { !it.isRadio && _items.value[it.id]?.state != State.COMPLETED }
            .forEach { song ->
                val request = DownloadRequest.Builder(song.id, StreamResolver.uriOf(song.id))
                    .setData(json.encodeToString(Song.serializer(), song).toByteArray())
                    .build()
                try {
                    DownloadService.sendAddDownload(
                        context,
                        RhythmDownloadService::class.java,
                        request,
                        false,
                    )
                } catch (e: Exception) {
                    // The service couldn't be started (background start limits): download
                    // without it, it goes on while the app is open
                    Log.w(LOG_TAG, "Download service unavailable, downloading directly", e)
                    manager.addDownload(request)
                    manager.resumeDownloads()
                }
            }
        watchProgress()
    }

    fun remove(context: Context, songId: String) {
        DownloadService.sendRemoveDownload(
            context,
            RhythmDownloadService::class.java,
            songId,
            false,
        )
    }

    fun isDownloaded(songId: String) = _items.value[songId]?.state == State.COMPLETED

    // Progress

    private val mainHandler = Handler(Looper.getMainLooper())

    private var watching = false

    /**
     * Download progress isn't reported as events, only state changes are: while something is
     * downloading, read it again every second so the progress rings move.
     */
    private fun watchProgress() {
        if (watching) {
            return
        }
        watching = true
        mainHandler.postDelayed(progressTick, PROGRESS_INTERVAL_MS)
    }

    private val progressTick = object : Runnable {
        override fun run() {
            refresh()
            val active = manager.currentDownloads.isNotEmpty()
            if (active) {
                mainHandler.postDelayed(this, PROGRESS_INTERVAL_MS)
            } else {
                watching = false
            }
        }
    }

    private fun showFailure(download: Download, exception: Exception?) {
        val title = runCatching {
            json.decodeFromString(Song.serializer(), String(download.request.data)).title
        }.getOrNull() ?: download.request.id
        val reason = generateSequence(exception as Throwable?) { it.cause }
            .mapNotNull { it.message?.takeIf { message -> message.isNotBlank() } }
            .lastOrNull()
            ?: appContext.getString(R.string.unknown_error)

        Toast.makeText(
            appContext,
            appContext.getString(R.string.download_failed_reason, title, reason),
            Toast.LENGTH_LONG,
        ).show()
    }

    /**
     * Read the downloads again.
     */
    fun refresh() {
        val downloads = mutableListOf<Download>()
        try {
            manager.downloadIndex.getDownloads().use { cursor ->
                while (cursor.moveToNext()) {
                    downloads.add(cursor.download)
                }
            }
        } catch (e: Exception) {
            Log.e(LOG_TAG, "Failed to read the downloads", e)
            return
        }

        _items.value = downloads
            .sortedByDescending { it.startTimeMs }
            .mapNotNull { download ->
                val song = runCatching {
                    json.decodeFromString(Song.serializer(), String(download.request.data))
                }.getOrNull() ?: return@mapNotNull null

                val state = when (download.state) {
                    Download.STATE_COMPLETED -> State.COMPLETED
                    Download.STATE_DOWNLOADING -> State.DOWNLOADING
                    Download.STATE_FAILED -> State.FAILED
                    Download.STATE_REMOVING -> return@mapNotNull null
                    else -> State.QUEUED
                }

                val percent = download.percentDownloaded.takeIf { it >= 0f && it.isFinite() }
                song.id to Item(song, state, percent)
            }
            .toMap()
    }
}

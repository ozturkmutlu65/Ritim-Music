package com.android.rhythm

import android.app.Application
import android.net.ConnectivityManager
import com.android.rhythm.data.LibraryStore
import com.android.rhythm.data.LyricsRepository
import com.android.rhythm.data.MusicRepository
import com.android.rhythm.data.RadioRepository
import com.android.rhythm.data.Settings
import com.android.rhythm.data.youtube.StreamResolver
import com.android.rhythm.data.youtube.YouTube
import com.android.rhythm.playback.Downloads
import com.android.rhythm.playback.PlayerConnection

/**
 * Application: holds the few app wide objects. There's no DI framework, the app is small.
 */
class RhythmApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Rhythm.init(this)
    }
}

object Rhythm {
    lateinit var settings: Settings
        private set
    lateinit var library: LibraryStore
        private set
    lateinit var repository: MusicRepository
        private set
    lateinit var player: PlayerConnection
        private set
    lateinit var radio: RadioRepository
        private set
    lateinit var lyrics: LyricsRepository
        private set

    private var initialized = false

    @Synchronized
    fun init(application: Application) {
        if (initialized) {
            return
        }

        settings = Settings(application)
        library = LibraryStore(application)
        repository = MusicRepository(application, settings, library)
        player = PlayerConnection(application)
        radio = RadioRepository()
        lyrics = LyricsRepository()
        Downloads.init(application)

        // Stream quality: the Wi-Fi or the mobile data setting, by the current network
        val connectivityManager = application.getSystemService(ConnectivityManager::class.java)
        StreamResolver.playbackQuality = {
            when (connectivityManager?.isActiveNetworkMetered == true) {
                true -> settings.current.qualityMobile
                false -> settings.current.qualityWifi
            }
        }

        // Set up the YouTube Music client (and NewPipe) right away
        settings.current.let { YouTube.client(it.language, it.region) }

        initialized = true
    }
}

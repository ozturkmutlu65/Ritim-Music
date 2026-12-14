package com.android.ritim

import android.app.Application
import com.android.ritim.data.LibraryStore
import com.android.ritim.data.MusicRepository
import com.android.ritim.data.Settings
import com.android.ritim.data.youtube.YouTube
import com.android.ritim.playback.PlayerConnection

/**
 * Application: holds the few app wide objects. There's no DI framework, the app is small.
 */
class RitimApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Ritim.init(this)
    }
}

object Ritim {
    lateinit var settings: Settings
        private set
    lateinit var library: LibraryStore
        private set
    lateinit var repository: MusicRepository
        private set
    lateinit var player: PlayerConnection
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

        // Set up the YouTube Music client (and NewPipe) right away
        settings.current.let { YouTube.client(it.language, it.region) }

        initialized = true
    }
}

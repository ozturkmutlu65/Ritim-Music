package com.android.rhythm.data.youtube

/**
 * Process wide YouTube Music client, shared by the repository and the playback service so
 * resolved stream URLs are reused. It's built again when the region or language changes.
 */
object YouTube {
    @Volatile
    private var instance: YouTubeMusicClient? = null

    fun client(language: String, region: String): YouTubeMusicClient = synchronized(this) {
        instance?.takeIf { it.language == language && it.region == region }
            ?: YouTubeMusicClient(language, region).also { instance = it }
    }

    /**
     * The current client. Only null before the app set it up.
     */
    val current: YouTubeMusicClient?
        get() = instance
}

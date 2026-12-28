package com.android.rhythm.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.android.rhythm.Rhythm
import com.android.rhythm.data.model.RADIO_ID_PREFIX
import com.android.rhythm.data.youtube.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.pow

/**
 * The main player's volume: same loudness for every song, and crossfade between songs.
 *
 * Loudness: YouTube says how much louder than its reference each song is; louder songs are
 * turned down by that much (quieter ones can't be turned up past full volume).
 *
 * Crossfade: a few seconds before the song ends, a second player gets ready on the same song
 * at the moment the fade starts. At that moment it takes over the end of the song while the
 * main player moves on to the next one: one fades out while the other fades in. The main
 * player stays the one the session, notification and queue know about.
 */
@OptIn(UnstableApi::class)
class Crossfader(
    private val context: Context,
    private val main: ExoPlayer,
    private val dataSourceFactory: DataSource.Factory,
    private val scope: CoroutineScope,
) {
    /** Loudness correction of the song on the main player */
    private var gain = 1f

    /** Main player's part of a crossfade: 0 at its start, 1 when done or none */
    private var fade = 1f

    /** Plays the end of the previous song during a crossfade */
    private var tail: ExoPlayer? = null
    private var tailGain = 1f

    /** Song the tail player is ready for, and when it takes over */
    private var preparedFor: String? = null
    private var handoffAtMs = 0L

    private var fadeJob: Job? = null
    private var gainJob: Job? = null

    private val handler = Handler(Looper.getMainLooper())

    private val tick = object : Runnable {
        override fun run() {
            check()
            handler.postDelayed(this, if (preparedFor != null) FAST_TICK_MS else TICK_MS)
        }
    }

    fun start() {
        handler.post(tick)
    }

    fun release() {
        handler.removeCallbacks(tick)
        fadeJob?.cancel()
        gainJob?.cancel()
        releaseTail()
    }

    /**
     * The main player moved to another song: get its loudness.
     */
    fun onMediaItemTransition(item: MediaItem?) {
        gainJob?.cancel()
        gain = 1f
        applyVolume()

        val mediaId = item?.mediaId ?: return
        if (!Rhythm.settings.current.normalizeVolume || mediaId.startsWith(RADIO_ID_PREFIX)) {
            return
        }

        gainJob = scope.launch {
            val loudness = withContext(Dispatchers.IO) {
                runCatching { YouTube.current?.loudnessDb(mediaId) }.getOrNull()
            }
            if (main.currentMediaItem?.mediaId == mediaId) {
                gain = gainFor(loudness)
                applyVolume()
            }
        }
    }

    /**
     * Paused or stopped mid crossfade: the old song's end stops too.
     */
    fun onIsPlayingChanged(isPlaying: Boolean) {
        if (!isPlaying && main.playbackState != Player.STATE_BUFFERING) {
            if (fadeJob?.isActive == true) {
                fadeJob?.cancel()
                fade = 1f
                applyVolume()
            }
            releaseTail()
        }
    }

    /**
     * The user seeked or skipped: a prepared hand-off is no longer right.
     */
    fun onSeek() {
        if (fadeJob?.isActive != true) {
            releaseTail()
        }
    }

    fun onSettingsChanged() {
        val item = main.currentMediaItem
        if (!Rhythm.settings.current.normalizeVolume) {
            gainJob?.cancel()
            gain = 1f
            applyVolume()
        } else if (gain == 1f && item != null) {
            onMediaItemTransition(item)
        }
    }

    private fun applyVolume() {
        main.volume = (gain * fade).coerceIn(0f, 1f)
    }

    private fun check() {
        val seconds = Rhythm.settings.current.crossfadeSeconds
        val item = main.currentMediaItem

        val possible = seconds > 0 && item != null && main.isPlaying &&
                !item.mediaId.startsWith(RADIO_ID_PREFIX) && main.hasNextMediaItem() &&
                main.repeatMode != Player.REPEAT_MODE_ONE && fadeJob?.isActive != true
        if (!possible) {
            if (preparedFor != null && fadeJob?.isActive != true) {
                releaseTail()
            }
            return
        }
        item ?: return

        val duration = main.duration
        val fadeMs = seconds * 1000L
        if (duration == C.TIME_UNSET || duration < fadeMs * 3) {
            return
        }

        val handoff = duration - fadeMs
        val position = main.currentPosition

        if (preparedFor != null && preparedFor != item.mediaId) {
            releaseTail()
        }

        if (preparedFor == null && position in (handoff - PREPARE_LEAD_MS) until handoff) {
            prepareTail(item, handoff)
        }

        if (preparedFor == item.mediaId && position >= handoffAtMs) {
            when (tail?.playbackState) {
                Player.STATE_READY -> startFade(fadeMs)
                // Not ready in time: an ordinary song change this time
                else -> releaseTail()
            }
        }
    }

    private fun prepareTail(item: MediaItem, handoffMs: Long) {
        releaseTail()

        tail = ExoPlayer.Builder(context, BufferedRenderersFactory(context))
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                // The main player holds the audio focus
                false,
            )
            .build()
            .apply {
                setMediaItem(item.withPlaybackUri(), handoffMs)
                volume = gain
                playWhenReady = false
                prepare()
            }
        tailGain = gain
        preparedFor = item.mediaId
        handoffAtMs = handoffMs
    }

    private fun startFade(fadeMs: Long) {
        val tail = tail ?: return
        preparedFor = null

        tail.play()
        fade = 0f
        applyVolume()

        // Started before skipping, so the skip isn't taken for the user's
        fadeJob = scope.launch {
            val steps = (fadeMs / FADE_STEP_MS).coerceAtLeast(1)
            for (step in 1..steps) {
                delay(FADE_STEP_MS)
                val progress = step.toFloat() / steps
                fade = progress
                applyVolume()
                tail.volume = (tailGain * (1f - progress)).coerceIn(0f, 1f)
            }
        }
        fadeJob?.invokeOnCompletion {
            fade = 1f
            applyVolume()
            releaseTail()
        }
        main.seekToNextMediaItem()
        Log.i(LOG_TAG, "Crossfading over $fadeMs ms")
    }

    private fun releaseTail() {
        tail?.let {
            runCatching {
                it.stop()
                it.release()
            }
        }
        tail = null
        preparedFor = null
    }

    companion object {
        private const val LOG_TAG = "Crossfader"

        private const val TICK_MS = 250L
        private const val FAST_TICK_MS = 20L
        private const val FADE_STEP_MS = 50L

        /** How long before the fade the second player starts loading */
        private const val PREPARE_LEAD_MS = 4_000L

        /** Never turn a song down more than this (wrong data) */
        private const val MIN_GAIN = 0.25f

        fun gainFor(loudnessDb: Double?): Float = when {
            loudnessDb == null || loudnessDb <= 0.0 -> 1f
            else -> 10.0.pow(-loudnessDb / 20.0).toFloat().coerceIn(MIN_GAIN, 1f)
        }
    }
}

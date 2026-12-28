package com.android.rhythm.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider

/**
 * The default renderers with a longer audio buffer (ExoPlayer's own is 0.5 s).
 *
 * The music keeps playing from it while the app gets no CPU time for a moment, e.g. while
 * other apps are being opened with little memory left.
 */
@OptIn(UnstableApi::class)
class BufferedRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink = DefaultAudioSink.Builder(context)
        .setEnableFloatOutput(enableFloatOutput)
        .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
        .setAudioOutputProvider(
            AudioTrackAudioOutputProvider.Builder(context)
                .setAudioTrackBufferSizeProvider(
                    DefaultAudioTrackBufferSizeProvider.Builder()
                        .setTargetPcmBufferDurationUs(PCM_BUFFER_US)
                        .build()
                )
                .build()
        )
        .build()

    private companion object {
        const val PCM_BUFFER_US = 1_500_000
    }
}

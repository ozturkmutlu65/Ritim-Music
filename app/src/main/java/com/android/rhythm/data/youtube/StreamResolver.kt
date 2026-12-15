package com.android.rhythm.data.youtube

import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

/**
 * Turns `ytmstream://audio/<videoId>` playback URIs into real stream URLs when Media3 opens
 * them. Stream URLs expire after a few hours, so they can't be stored in the media items.
 */
@OptIn(UnstableApi::class)
object StreamResolver : ResolvingDataSource.Resolver {
    const val SCHEME = "ytmstream"
    private const val AUTHORITY = "audio"

    fun uriOf(videoId: String): Uri = "$SCHEME://$AUTHORITY/$videoId".toUri()

    /**
     * Quality to play at, decided by the app (Wi-Fi or mobile data setting).
     */
    @Volatile
    var playbackQuality: () -> YouTubeMusicClient.Quality = { YouTubeMusicClient.Quality.HIGH }

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec =
        resolve(dataSpec, playbackQuality())

    /**
     * Downloads are always in the best quality, whatever the network.
     */
    object ForDownloads : ResolvingDataSource.Resolver {
        override fun resolveDataSpec(dataSpec: DataSpec): DataSpec =
            resolve(dataSpec, YouTubeMusicClient.Quality.HIGH)
    }

    private fun resolve(dataSpec: DataSpec, quality: YouTubeMusicClient.Quality): DataSpec {
        val uri = dataSpec.uri
        if (uri.scheme != SCHEME) {
            return dataSpec
        }

        val videoId = uri.lastPathSegment
            ?: throw IOException("Invalid stream URI: $uri")

        val client = YouTube.current ?: throw IOException("YouTube Music isn't ready")

        val stream = client.resolveStreamBlocking(videoId, quality)
            ?: throw IOException(
                client.failureReason(videoId) ?: "No playable stream for $videoId"
            )

        // Request googlevideo the way NewPipe does: POST with a tiny body, a request number and
        // the user agent of the client that got the URL
        return dataSpec.buildUpon()
            .setUri("${stream.url}&rn=${requestNumber.incrementAndGet()}".toUri())
            .setHttpMethod(DataSpec.HTTP_METHOD_POST)
            .setHttpBody(POST_BODY)
            .setHttpRequestHeaders(
                dataSpec.httpRequestHeaders + mapOf(
                    "User-Agent" to stream.userAgent,
                    "TE" to "trailers",
                )
            )
            .build()
    }

    private val requestNumber = AtomicLong(0)

    private val POST_BODY = byteArrayOf(0x78, 0)
}

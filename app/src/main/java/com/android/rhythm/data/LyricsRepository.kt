package com.android.rhythm.data

import android.util.Log
import com.android.rhythm.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Song lyrics from LRCLIB (lrclib.net), a free and open lyrics database, synced to the music
 * when available.
 */
class LyricsRepository {
    data class Line(
        val timeMs: Long,
        val text: String,
    )

    sealed interface Lyrics {
        /** Lines with their time: the current one can be followed */
        data class Synced(val lines: List<Line>) : Lyrics

        /** Just the text */
        data class Plain(val text: String) : Lyrics

        data object NotFound : Lyrics
    }

    @Serializable
    private data class LyricsDto(
        @SerialName("trackName") val trackName: String? = null,
        @SerialName("artistName") val artistName: String? = null,
        val duration: Double? = null,
        val instrumental: Boolean = false,
        @SerialName("plainLyrics") val plainLyrics: String? = null,
        @SerialName("syncedLyrics") val syncedLyrics: String? = null,
    )

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    private val cache = ConcurrentHashMap<String, Lyrics>()

    /**
     * Lyrics of [song]; [Lyrics.NotFound] when LRCLIB doesn't have them.
     */
    suspend fun lyrics(song: Song): Result<Lyrics, Error> {
        cache[song.id]?.let { return Result.Success(it) }

        val title = cleanTitle(song.title)
        val artist = mainArtist(song.artist)
        val durationSeconds = song.durationMs?.let { it / 1000 }

        return withContext(Dispatchers.IO) {
            try {
                // Exact match first (needs the right duration), then a search
                val exact = durationSeconds?.takeIf { artist != null }?.let { seconds ->
                    get(
                        "$BASE_URL/api/get".toHttpUrl().newBuilder()
                            .addQueryParameter("track_name", title)
                            .addQueryParameter("artist_name", artist)
                            .addQueryParameter("duration", seconds.toString())
                            .build()
                    )?.let { json.decodeFromString(LyricsDto.serializer(), it) }
                }

                val found = exact?.takeIf { it.hasLyrics() } ?: search(title, artist, durationSeconds)

                val lyrics = found?.toLyrics() ?: Lyrics.NotFound
                cache[song.id] = lyrics
                Result.Success(lyrics)
            } catch (e: IOException) {
                Log.w(LOG_TAG, "Lyrics of ${song.id} failed", e)
                Result.Failure(Error.IO)
            } catch (e: SerializationException) {
                Log.w(LOG_TAG, "Invalid lyrics response", e)
                Result.Failure(Error.DESERIALIZATION)
            } catch (e: IllegalArgumentException) {
                Log.w(LOG_TAG, "Invalid lyrics response", e)
                Result.Failure(Error.DESERIALIZATION)
            }
        }
    }

    private fun search(title: String, artist: String?, durationSeconds: Long?): LyricsDto? {
        val url = "$BASE_URL/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .apply { artist?.let { addQueryParameter("artist_name", it) } }
            .build()
        val body = get(url) ?: return null
        val results = json.decodeFromString(ListSerializer(LyricsDto.serializer()), body)
            .filter { it.hasLyrics() }

        // Closest duration first, synced ones preferred
        return results.sortedWith(
            compareBy<LyricsDto> {
                when (val seconds = durationSeconds) {
                    null -> 0.0
                    else -> abs((it.duration ?: 0.0) - seconds)
                }.let { difference -> if (difference > MAX_DURATION_DIFFERENCE_S) 1 else 0 }
            }.thenBy { if (it.syncedLyrics.isNullOrBlank()) 1 else 0 }
        ).firstOrNull()
    }

    /**
     * Body of a GET, null on 404.
     */
    private fun get(url: HttpUrl): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            return when {
                response.code == 404 -> null
                !response.isSuccessful -> throw IOException("HTTP ${response.code}")
                else -> response.body?.string()
            }
        }
    }

    private fun LyricsDto.hasLyrics() =
        instrumental || !syncedLyrics.isNullOrBlank() || !plainLyrics.isNullOrBlank()

    private fun LyricsDto.toLyrics(): Lyrics {
        syncedLyrics?.let { parseLrc(it) }?.takeIf { it.isNotEmpty() }?.let {
            return Lyrics.Synced(it)
        }
        plainLyrics?.takeIf { it.isNotBlank() }?.let { return Lyrics.Plain(it.trim()) }
        return Lyrics.NotFound
    }

    companion object {
        private const val LOG_TAG = "LyricsRepository"
        private const val BASE_URL = "https://lrclib.net"
        private const val USER_AGENT = "Rhythm/1.0 (https://github.com/ozturkmutlu65/Rhythm-Music)"
        private const val MAX_DURATION_DIFFERENCE_S = 5.0

        private val LRC_TIME = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")

        /**
         * "[01:23.45] text" lines. A line can have several times ("[00:10.00][01:10.00] chorus").
         */
        fun parseLrc(lrc: String): List<Line> = lrc.lines().flatMap { raw ->
            val times = LRC_TIME.findAll(raw).toList()
            if (times.isEmpty()) {
                return@flatMap listOf()
            }
            val text = raw.substring(times.last().range.last + 1).trim()
            times.map { match ->
                val minutes = match.groupValues[1].toLong()
                val seconds = match.groupValues[2].toLong()
                val fraction = match.groupValues[3]
                val millis = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLong() * 100
                    2 -> fraction.toLong() * 10
                    else -> fraction.take(3).toLong()
                }
                Line((minutes * 60 + seconds) * 1000 + millis, text)
            }
        }.sortedBy { it.timeMs }

        private val TITLE_NOISE = Regex(
            "\\s*[(\\[][^)\\]]*(official|video|audio|lyric|klip|clip|music|müzik|visualizer|" +
                    "hd|4k|remaster|live|canlı|akustik|acoustic|feat|ft\\.)[^)\\]]*[)\\]]",
            RegexOption.IGNORE_CASE,
        )

        /**
         * YouTube titles carry extras LRCLIB doesn't: "Şarkı (Official Video)" is "Şarkı",
         * "Sanatçı - Şarkı" is "Şarkı".
         */
        fun cleanTitle(title: String): String {
            var value = title.replace(TITLE_NOISE, "")
            val dash = value.indexOf(" - ")
            if (dash > 0) {
                value = value.substring(dash + 3)
            }
            return value
                .replace(Regex("\\s*[|｜].*$"), "")
                .replace(Regex("\\s+(ft\\.?|feat\\.?)\\s.*$", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifEmpty { title.trim() }
        }

        /**
         * The first artist: "A, B & C" is "A".
         */
        fun mainArtist(artist: String?): String? = artist
            ?.split(Regex("\\s*(,|&| ve | x | feat\\.? | ft\\.? )\\s*", RegexOption.IGNORE_CASE))
            ?.firstOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }
}

package com.android.rhythm.data

import android.util.Log
import com.android.rhythm.data.model.RadioStation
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

/**
 * Live radio stations from Radio Browser (radio-browser.info), a free and open directory.
 */
class RadioRepository {
    @Serializable
    private data class StationDto(
        @SerialName("stationuuid") val uuid: String = "",
        val name: String = "",
        val url: String = "",
        @SerialName("url_resolved") val urlResolved: String = "",
        val favicon: String = "",
        val tags: String = "",
        val countrycode: String = "",
        val state: String = "",
        val codec: String = "",
        val bitrate: Int = 0,
        @SerialName("lastcheckok") val lastCheckOk: Int = 1,
    )

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    private val listSerializer = ListSerializer(StationDto.serializer())

    /**
     * Stations seen in lists, so the player can find the one playing (to favorite it).
     */
    private val knownStations = ConcurrentHashMap<String, RadioStation>()

    fun knownStation(id: String): RadioStation? = knownStations[id]

    /**
     * The server that answered last, tried first next time.
     */
    @Volatile
    private var preferredServer = SERVERS.first()

    private data class CachedCountry(
        val countryCode: String,
        val atMs: Long,
        val stations: List<RadioStation>,
    )

    @Volatile
    private var cachedCountry: CachedCountry? = null

    @Serializable
    private data class CountryDto(
        @SerialName("iso_3166_1") val code: String = "",
        @SerialName("stationcount") val stationCount: Int = 0,
    )

    data class Country(
        /** ISO 3166-1 code: "TR" */
        val code: String,
        val stationCount: Int,
    )

    @Volatile
    private var cachedCountries: List<Country>? = null

    /**
     * Countries that have stations, most stations first.
     */
    suspend fun countries(): Result<List<Country>, Error> {
        cachedCountries?.let { return Result.Success(it) }

        val result = fetch("countries", {
            addQueryParameter("order", "stationcount")
            addQueryParameter("reverse", "true")
        }) { body ->
            json.decodeFromString(ListSerializer(CountryDto.serializer()), body)
                .filter { it.code.length == 2 && it.stationCount > 0 }
                .map { Country(it.code.uppercase(), it.stationCount) }
                // A country can come twice (different spellings of its name)
                .groupBy { it.code }
                .map { (code, entries) -> Country(code, entries.sumOf { it.stationCount }) }
                .sortedByDescending { it.stationCount }
        }
        if (result is Result.Success) {
            cachedCountries = result.data
        }
        return result
    }

    /**
     * All the stations of a country, most listened first. Categories and provinces are made
     * from these on the device, so it's one request, kept for a while.
     *
     * @param force Load again even if recently loaded (pull to refresh)
     */
    suspend fun country(
        countryCode: String,
        force: Boolean = false,
    ): Result<List<RadioStation>, Error> {
        val now = System.currentTimeMillis()
        if (!force) {
            cachedCountry?.takeIf {
                it.countryCode == countryCode && now - it.atMs < COUNTRY_CACHE_MS
            }?.let { return Result.Success(it.stations) }
        }

        val result = stations("search") {
            when (countryCode) {
                // Worldwide: the most listened stations of all countries
                WORLD -> addQueryParameter("limit", WORLD_LIMIT.toString())

                else -> {
                    addQueryParameter("countrycode", countryCode)
                    addQueryParameter("limit", COUNTRY_LIMIT.toString())
                }
            }
            addQueryParameter("order", "clickcount")
            addQueryParameter("reverse", "true")
        }
        if (result is Result.Success) {
            cachedCountry = CachedCountry(countryCode, now, result.data)
        }
        return result
    }

    suspend fun search(query: String): Result<List<RadioStation>, Error> =
        stations("search") {
            addQueryParameter("name", query)
            addQueryParameter("order", "clickcount")
            addQueryParameter("reverse", "true")
            addQueryParameter("limit", SEARCH_LIMIT.toString())
        }

    /**
     * Tell Radio Browser a station was played: that's what its popularity is made of.
     */
    suspend fun reportClick(stationId: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "$preferredServer/json/url/$stationId".toHttpUrl()
                okHttpClient.newCall(request(url)).execute().close()
            }
        }
    }

    private suspend fun stations(
        endpoint: String,
        query: HttpUrl.Builder.() -> Unit,
    ): Result<List<RadioStation>, Error> = fetch("stations/$endpoint", query) { body ->
        json.decodeFromString(listSerializer, body)
            .mapNotNull { it.toStation() }
            .distinctBy { it.url }
            // The same station added several times: keep the most listened
            .distinctBy { RadioCatalog.normalize(it.name) to it.country }
            .also { stations -> stations.forEach { knownStations[it.id] = it } }
    }

    /**
     * GET a Radio Browser JSON endpoint, trying the other servers if one fails.
     */
    private suspend fun <T> fetch(
        path: String,
        query: HttpUrl.Builder.() -> Unit,
        parse: (String) -> T,
    ): Result<T, Error> = withContext(Dispatchers.IO) {
        val servers = listOf(preferredServer) + SERVERS.filter { it != preferredServer }
        var lastError = Error.IO

        for (server in servers) {
            val url = "$server/json/$path".toHttpUrl().newBuilder()
                .addQueryParameter("hidebroken", "true")
                .apply(query)
                .build()

            try {
                okHttpClient.newCall(request(url)).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(LOG_TAG, "$server returned HTTP ${response.code}")
                        lastError = Error.INVALID_RESPONSE
                        return@use
                    }

                    val body = response.body?.string() ?: throw IOException("Empty response")
                    val data = parse(body)

                    preferredServer = server
                    return@withContext Result.Success(data)
                }
            } catch (e: IOException) {
                Log.w(LOG_TAG, "$server failed", e)
                lastError = Error.IO
            } catch (e: SerializationException) {
                Log.w(LOG_TAG, "Invalid response from $server", e)
                lastError = Error.DESERIALIZATION
            } catch (e: IllegalArgumentException) {
                Log.w(LOG_TAG, "Invalid response from $server", e)
                lastError = Error.DESERIALIZATION
            }
        }

        Result.Failure(lastError)
    }

    private fun request(url: HttpUrl) = Request.Builder()
        .url(url)
        .header("User-Agent", USER_AGENT)
        .build()

    private fun StationDto.toStation(): RadioStation? {
        val streamUrl = urlResolved.ifBlank { url }.trim()
        if (uuid.isBlank() || name.isBlank() || streamUrl.isBlank() || lastCheckOk == 0) {
            return null
        }

        return RadioStation(
            id = uuid,
            name = RadioCatalog.displayName(name, countrycode),
            url = streamUrl,
            favicon = favicon.trim().takeIf { it.startsWith("http") },
            tags = tags.takeIf { it.isNotBlank() },
            country = countrycode.takeIf { it.isNotBlank() },
            state = state.trim().takeIf { it.isNotBlank() },
            codec = codec.takeIf { it.isNotBlank() },
            bitrate = bitrate.takeIf { it > 0 },
        )
    }

    companion object {
        private const val LOG_TAG = "RadioRepository"

        private const val USER_AGENT = "Rhythm/1.0"

        private val SERVERS = listOf(
            "https://de1.api.radio-browser.info",
            "https://de2.api.radio-browser.info",
            "https://fi1.api.radio-browser.info",
            "https://all.api.radio-browser.info",
        )

        /** Country code for stations of all countries */
        const val WORLD = "WORLD"

        private const val COUNTRY_LIMIT = 3000
        private const val WORLD_LIMIT = 1000
        private const val COUNTRY_CACHE_MS = 30 * 60 * 1000L
        private const val SEARCH_LIMIT = 60
    }
}

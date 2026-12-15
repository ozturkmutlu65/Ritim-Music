package com.android.rhythm.data

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.android.rhythm.R
import com.android.rhythm.data.Result.Companion.getOrNull
import com.android.rhythm.data.Result.Companion.map
import com.android.rhythm.data.model.Album
import com.android.rhythm.data.model.AlbumPage
import com.android.rhythm.data.model.Artist
import com.android.rhythm.data.model.ArtistPage
import com.android.rhythm.data.model.Mood
import com.android.rhythm.data.model.MusicItem
import com.android.rhythm.data.model.Playlist
import com.android.rhythm.data.model.PlaylistPage
import com.android.rhythm.data.model.Section
import com.android.rhythm.data.model.Song
import com.android.rhythm.data.youtube.YouTube
import com.android.rhythm.data.youtube.YouTubeMusicClient
import com.android.rhythm.data.youtube.YouTubeMusicClient.SearchFilter
import com.android.rhythm.data.youtube.YouTubeMusicParser
import com.android.rhythm.data.youtube.YtmItem
import com.android.rhythm.data.youtube.YtmShelf
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * All the music: YouTube Music pages turned into app models, plus the personal home sections
 * built from the listening history.
 */
class MusicRepository(
    private val context: Context,
    private val settings: Settings,
    private val library: LibraryStore,
) {
    private val client: YouTubeMusicClient
        get() = settings.current.let { YouTube.client(it.language, it.region) }

    // Home

    private data class CachedHome(
        val key: String,
        val atMs: Long,
        val sections: List<Section>,
    )

    @Volatile
    private var cachedHome: CachedHome? = null

    /**
     * The home page. It's cached for a while since building it takes a dozen requests, and too
     * many of them get the anonymous session rate limited.
     *
     * @param force Load it again even if the cached one is recent (pull to refresh)
     */
    suspend fun home(force: Boolean = false): Result<List<Section>, Error> {
        val history = library.library.value.history
        val key = listOf(
            settings.current.region,
            settings.current.language,
            history.firstOrNull()?.id,
        ).joinToString("/")
        val now = SystemClock.elapsedRealtime()

        if (!force) {
            cachedHome?.takeIf { it.key == key && now - it.atMs < HOME_CACHE_MS }?.let {
                return Result.Success(it.sections)
            }
        }

        val client = client

        val sections = coroutineScope {
            // "For you": songs like the last ones played (or liked, on a fresh install)
            val seeds = history.ifEmpty { library.library.value.liked }
                .distinctBy { it.artist ?: it.id }
                .take(FOR_YOU_SEEDS)
            val forYouDeferred = seeds.map { seed -> async { similarSongs(client, seed) } }

            val homeDeferred = async {
                client.homePages().getOrNull()?.flatMap { YouTubeMusicParser.parseShelves(it) }
            }
            val chartsDeferred = async {
                client.charts().getOrNull()?.let { YouTubeMusicParser.parseShelves(it) }
            }
            val newReleasesDeferred = async {
                client.newReleases().getOrNull()?.let { YouTubeMusicParser.parseShelves(it) }
            }

            val home = homeDeferred.await().orEmpty()
            val charts = chartsDeferred.await().orEmpty()
            val newReleases = newReleasesDeferred.await().orEmpty()
            val hits = hitSongs(client, charts)

            val forYou = forYouDeferred.mapIndexedNotNull { index, deferred ->
                val seed = seeds[index]
                deferred.await()?.let { songs ->
                    Section(
                        key = "for_you_${seed.id}",
                        title = context.getString(R.string.home_similar_to, seed.title),
                        items = songs,
                        style = when (index) {
                            0 -> Section.Style.LARGE_CARDS
                            else -> Section.Style.CARDS
                        },
                    )
                }
            }

            val recentlyPlayed = history.takeIf { it.size >= MIN_RECENTLY_PLAYED }?.let {
                Section(
                    key = "recently_played",
                    title = context.getString(R.string.home_recently_played),
                    items = it.take(MAX_RECENTLY_PLAYED),
                    style = Section.Style.CARDS,
                )
            }

            val hitsSection = hits?.let {
                Section(
                    key = "hits",
                    title = context.getString(R.string.home_hits),
                    items = it,
                    style = Section.Style.SONG_GRID,
                )
            }

            val youtubeSections = (home + charts + newReleases).mapIndexed { index, shelf ->
                shelf.toSection("yt_${shelf.title ?: index}")
            }

            buildList {
                forYou.firstOrNull()?.let { add(it) }
                hitsSection?.let { add(it) }
                recentlyPlayed?.let { add(it) }
                addAll(forYou.drop(1))
                addAll(youtubeSections)
            }
                .map { section -> section.copy(items = section.items.distinctBy { it.kindKey() }) }
                .filter { it.items.isNotEmpty() && it.title.isNotBlank() }
                .distinctBy { it.key }
        }

        if (sections.isEmpty()) {
            return Result.Failure(Error.IO)
        }

        cachedHome = CachedHome(key, now, sections)
        return Result.Success(sections)
    }

    private suspend fun similarSongs(client: YouTubeMusicClient, seed: Song): List<Song>? =
        client.radio(seed.id).getOrNull()
            ?.let { YouTubeMusicParser.parseQueue(it) }
            ?.filter { it.id != seed.id }
            ?.distinctBy { it.id }
            ?.take(MAX_SIMILAR_SONGS)
            ?.map { it.toSong() }
            ?.takeIf { it.isNotEmpty() }

    /**
     * The current hit songs of the region. Charts either list them directly or link to a
     * "Top songs" playlist, in which case its songs are loaded.
     */
    private suspend fun hitSongs(
        client: YouTubeMusicClient,
        charts: List<YtmShelf>,
    ): List<Song>? {
        charts.firstOrNull { shelf ->
            shelf.items.count { it.kind == YtmItem.Kind.SONG } >= MIN_HIT_SONGS
        }?.let { shelf ->
            return shelf.items.filter { it.kind == YtmItem.Kind.SONG }.map { it.toSong() }
        }

        val playlist = charts.firstNotNullOfOrNull { shelf ->
            shelf.items.firstOrNull { it.kind == YtmItem.Kind.PLAYLIST }
        } ?: return null

        return client.browse(playlist.id).getOrNull()
            ?.let { YouTubeMusicParser.parseAllItems(it) }
            ?.filter { it.kind == YtmItem.Kind.SONG }
            ?.distinctBy { it.id }
            ?.take(MAX_HIT_SONGS)
            ?.takeIf { it.size >= MIN_HIT_SONGS }
            ?.map { it.toSong() }
    }

    // Moods and genres

    @Volatile
    private var cachedMoods: Pair<String, List<Mood>>? = null

    /**
     * YouTube Music's moods and genres, for the region's language.
     */
    suspend fun moods(): List<Mood> {
        val key = "${settings.current.region}/${settings.current.language}"
        cachedMoods?.takeIf { it.first == key }?.let { return it.second }

        val moods = client.moodsAndGenres().getOrNull()
            ?.let { YouTubeMusicParser.parseMoodGroups(it) }
            ?.flatMap { group -> group.moods }
            ?.distinctBy { it.browseId to it.params }
            ?.map { Mood(it.title, it.browseId, it.params, it.color) }
            .orEmpty()
        if (moods.isNotEmpty()) {
            cachedMoods = key to moods
        }
        return moods
    }

    /**
     * The page of a mood or genre: playlists, albums and songs, in shelves.
     */
    suspend fun moodPage(browseId: String, params: String?): Result<List<Section>, Error> =
        client.browse(browseId, params).map { response ->
            YouTubeMusicParser.parseShelves(response)
                .mapIndexed { index, shelf -> shelf.toSection("mood_$index") }
                .map { section -> section.copy(items = section.items.distinctBy { it.kindKey() }) }
                .filter { it.items.isNotEmpty() && it.title.isNotBlank() }
        }

    // Search

    /**
     * "All" search: artists, songs, albums and playlists, each from its own filtered search.
     * YouTube Music's unfiltered search comes back in a layout that often parses to nothing,
     * the filtered ones are reliable.
     */
    suspend fun searchAll(query: String): Result<List<Section>, Error> = coroutineScope {
        val groups = listOf(
            Triple(SearchFilter.ARTISTS, R.string.filter_artists, MAX_SEARCH_ARTISTS),
            Triple(SearchFilter.SONGS, R.string.filter_songs, MAX_SEARCH_SONGS),
            Triple(SearchFilter.ALBUMS, R.string.filter_albums, MAX_SEARCH_ALBUMS),
            Triple(SearchFilter.PLAYLISTS, R.string.filter_playlists, MAX_SEARCH_PLAYLISTS),
        )

        val results = groups.map { (filter, _, _) -> async { search(query, filter) } }
            .map { it.await() }

        if (results.all { it is Result.Failure }) {
            return@coroutineScope Result.Failure(Error.IO)
        }

        Result.Success(
            groups.zip(results).mapNotNull { (group, result) ->
                val (filter, title, max) = group
                result.getOrNull()
                    ?.take(max)
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { items ->
                        Section(
                            key = "search_${filter.name}",
                            title = context.getString(title),
                            items = items,
                            style = Section.Style.LIST,
                        )
                    }
            }
        )
    }

    suspend fun search(query: String, filter: SearchFilter): Result<List<MusicItem>, Error> =
        client.search(query, filter).map { response ->
            YouTubeMusicParser.parseAllItems(response)
                .distinctBy { it.kind to it.id }
                .map { it.toMusicItem() }
        }

    suspend fun searchSuggestions(input: String): List<String> =
        client.searchSuggestions(input).getOrNull()
            ?.let { YouTubeMusicParser.parseSuggestions(it) }
            .orEmpty()

    // Pages

    suspend fun album(id: String): Result<AlbumPage, Error> = client.browse(id).map { response ->
        val header = YouTubeMusicParser.parseHeader(response)
        val album = Album(
            id = id,
            title = header?.title.orEmpty(),
            artist = header?.artistName,
            artistId = header?.artistId,
            year = header?.year,
            thumbnailUrl = header?.thumbnailUrl,
        )

        val songs = YouTubeMusicParser.parseAllItems(response)
            .filter { it.kind == YtmItem.Kind.SONG }
            .distinctBy { it.id }
            .map { item ->
                // Tracks only link their artist when it differs from the album's one
                val hasOwnArtist = item.artistId != null
                item.copy(
                    artistName = when (hasOwnArtist) {
                        true -> item.artistName
                        false -> header?.artistName ?: item.artistName
                    },
                    artistId = item.artistId ?: header?.artistId,
                    albumTitle = album.title,
                    albumId = id,
                    thumbnailUrl = header?.thumbnailUrl ?: item.thumbnailUrl,
                ).toSong()
            }

        AlbumPage(album, songs)
    }

    suspend fun playlist(id: String): Result<PlaylistPage, Error> =
        client.browse(id).map { response ->
            val header = YouTubeMusicParser.parseHeader(response)
            val playlist = Playlist(
                id = id,
                title = header?.title.orEmpty(),
                author = header?.artistName,
                thumbnailUrl = header?.thumbnailUrl,
            )

            val songs = YouTubeMusicParser.parseAllItems(response)
                .filter { it.kind == YtmItem.Kind.SONG }
                .distinctBy { it.id }
                .map { it.toSong() }

            PlaylistPage(playlist, songs)
        }

    suspend fun artist(id: String): Result<ArtistPage, Error> = client.browse(id).map { response ->
        val header = YouTubeMusicParser.parseHeader(response)
        val artist = Artist(
            id = id,
            title = header?.title.orEmpty(),
            thumbnailUrl = header?.thumbnailUrl,
        )

        val shelves = YouTubeMusicParser.parseShelves(response)

        // The first song shelf is the artist's top songs, the rest go in rows below
        val songShelf = shelves.firstOrNull { shelf ->
            shelf.items.all { it.kind == YtmItem.Kind.SONG }
        }
        val songs = songShelf?.items.orEmpty()
            .distinctBy { it.id }
            .map {
                it.copy(
                    artistName = it.artistName ?: artist.title,
                    artistId = it.artistId ?: id,
                ).toSong()
            }

        val sections = shelves.filter { it !== songShelf }
            .mapIndexed { index, shelf -> shelf.toSection("artist_$index") }
            .filter { it.items.isNotEmpty() && it.title.isNotBlank() }

        ArtistPage(artist, songs, sections)
    }

    /**
     * Songs like the given one, YouTube Music's radio of it, without the song itself.
     */
    suspend fun radio(songId: String): List<Song> {
        val response = when (val result = client.radio(songId)) {
            is Result.Success -> result.data
            is Result.Failure -> {
                Log.w(LOG_TAG, "Radio of $songId failed: ${result.error}")
                return listOf()
            }
        }

        return YouTubeMusicParser.parseQueue(response)
            .filter { it.id != songId }
            .distinctBy { it.id }
            .map { it.toSong() }
    }

    // Mapping

    private fun YtmShelf.toSection(key: String): Section {
        val items = items.distinctBy { it.kind to it.id }.map { it.toMusicItem() }
        val songCount = items.count { it is Song }

        return Section(
            key = key,
            title = title.orEmpty(),
            items = items,
            style = when {
                // Song lists (quick picks, top songs) read better as rows
                items.size >= SONG_GRID_MIN_ITEMS && songCount == items.size &&
                        items.all { item -> (item as Song).album != null || item.durationMs != null } ->
                    Section.Style.SONG_GRID

                else -> Section.Style.CARDS
            },
        )
    }

    private fun MusicItem.kindKey() = "${this::class.simpleName}/$id"

    private fun YtmItem.toMusicItem(): MusicItem = when (kind) {
        YtmItem.Kind.SONG -> toSong()
        YtmItem.Kind.ALBUM -> Album(
            id = id,
            title = title.orEmpty(),
            artist = artistName,
            artistId = artistId,
            year = year,
            thumbnailUrl = thumbnailUrl,
        )

        YtmItem.Kind.ARTIST -> Artist(
            id = id,
            title = title.orEmpty(),
            thumbnailUrl = thumbnailUrl,
        )

        YtmItem.Kind.PLAYLIST -> Playlist(
            id = id,
            title = title.orEmpty(),
            author = artistName,
            thumbnailUrl = thumbnailUrl,
        )
    }

    private fun YtmItem.toSong() = Song(
        id = id,
        title = title.orEmpty(),
        artist = artistName,
        artistId = artistId,
        album = albumTitle,
        albumId = albumId,
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
    )

    companion object {
        private const val LOG_TAG = "MusicRepository"

        private const val HOME_CACHE_MS = 15 * 60 * 1000L

        private const val FOR_YOU_SEEDS = 3
        private const val MAX_SIMILAR_SONGS = 25
        private const val MIN_RECENTLY_PLAYED = 3
        private const val MAX_RECENTLY_PLAYED = 20

        private const val MIN_HIT_SONGS = 5
        private const val MAX_HIT_SONGS = 50

        private const val SONG_GRID_MIN_ITEMS = 4

        private const val MAX_SEARCH_ARTISTS = 3
        private const val MAX_SEARCH_SONGS = 10
        private const val MAX_SEARCH_ALBUMS = 6
        private const val MAX_SEARCH_PLAYLISTS = 6
    }
}

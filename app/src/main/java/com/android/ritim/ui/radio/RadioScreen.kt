package com.android.ritim.ui.radio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.ritim.R
import com.android.ritim.Ritim
import com.android.ritim.data.Result
import com.android.ritim.data.model.RADIO_ID_PREFIX
import com.android.ritim.data.model.RadioStation
import com.android.ritim.ui.components.Artwork
import com.android.ritim.ui.components.LoadingBox
import com.android.ritim.ui.components.MessageBox
import com.android.ritim.ui.components.SectionHeader
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class RadioViewModel : ViewModel() {
    sealed interface UiState {
        data object Loading : UiState
        data object Error : UiState
        data class Content(val stations: List<RadioStation>) : UiState
    }

    private val _popular = MutableStateFlow<UiState>(UiState.Loading)
    val popular = _popular.asStateFlow()

    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    private val _results = MutableStateFlow<UiState?>(null)

    /** Search results, null when not searching */
    val results = _results.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing = _isRefreshing.asStateFlow()

    private var searchJob: Job? = null

    init {
        loadPopular()

        viewModelScope.launch {
            Ritim.settings.values
                .map { it.region }
                .distinctUntilChanged()
                .drop(1)
                .collect { loadPopular() }
        }
    }

    fun loadPopular(refreshing: Boolean = false) {
        if (refreshing) {
            _isRefreshing.value = true
        } else {
            _popular.value = UiState.Loading
        }

        viewModelScope.launch {
            val result = Ritim.radio.popular(Ritim.settings.current.region)
            when (result) {
                is Result.Success -> _popular.value = UiState.Content(result.data)
                is Result.Failure -> if (_popular.value !is UiState.Content) {
                    _popular.value = UiState.Error
                }
            }
            _isRefreshing.value = false
        }
    }

    fun setQuery(query: String) {
        _query.value = query
        search(SEARCH_DELAY_MS)
    }

    fun search(delayMs: Long = 0L) {
        searchJob?.cancel()
        val query = _query.value.trim()
        if (query.length < MIN_QUERY_LENGTH) {
            _results.value = null
            return
        }

        searchJob = viewModelScope.launch {
            delay(delayMs)
            _results.value = UiState.Loading
            _results.value = when (val result = Ritim.radio.search(query)) {
                is Result.Success -> UiState.Content(result.data)
                is Result.Failure -> UiState.Error
            }
        }
    }

    companion object {
        private const val SEARCH_DELAY_MS = 500L
        private const val MIN_QUERY_LENGTH = 2
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadioScreen(viewModel: RadioViewModel = viewModel()) {
    val popular by viewModel.popular.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val library by Ritim.library.library.collectAsStateWithLifecycle()
    val playerState by Ritim.player.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current

    val favorites = library.stations
    val favoriteIds = favorites.map { it.id }.toSet()
    val playingId = playerState.currentSong?.id
        ?.takeIf { it.startsWith(RADIO_ID_PREFIX) }
        ?.removePrefix(RADIO_ID_PREFIX)

    val popularTitle = stringResource(R.string.radio_popular)
    val favoritesTitle = stringResource(R.string.radio_favorites)
    val searchTitle = stringResource(R.string.radio_search_results)

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.radio),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        )

        TextField(
            value = query,
            onValueChange = { viewModel.setQuery(it) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            placeholder = { Text(stringResource(R.string.radio_search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.setQuery("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.clear),
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    keyboard?.hide()
                    viewModel.search()
                },
            ),
        )

        val searching = results

        // Search results replace the rest while searching
        if (searching != null) {
            when (searching) {
                RadioViewModel.UiState.Loading -> LoadingBox()
                RadioViewModel.UiState.Error -> MessageBox(
                    message = stringResource(R.string.radio_error),
                    actionLabel = stringResource(R.string.retry),
                    onAction = { viewModel.search() },
                )

                is RadioViewModel.UiState.Content -> when (searching.stations.isEmpty()) {
                    true -> MessageBox(
                        message = stringResource(R.string.no_results),
                        icon = Icons.Rounded.Radio,
                    )

                    false -> StationList(
                        stations = searching.stations,
                        source = searchTitle,
                        favoriteIds = favoriteIds,
                        playingId = playingId,
                    )
                }
            }
        } else {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { viewModel.loadPopular(refreshing = true) },
                modifier = Modifier.fillMaxSize(),
            ) {
                when (val current = popular) {
                    RadioViewModel.UiState.Loading -> LoadingBox()

                    RadioViewModel.UiState.Error -> MessageBox(
                        message = stringResource(R.string.radio_error),
                        actionLabel = stringResource(R.string.retry),
                        onAction = { viewModel.loadPopular() },
                    )

                    is RadioViewModel.UiState.Content -> StationList(
                        stations = current.stations,
                        source = popularTitle,
                        favoriteIds = favoriteIds,
                        playingId = playingId,
                        header = {
                            if (favorites.isNotEmpty()) {
                                item(key = "favorites_title") {
                                    SectionHeader(title = favoritesTitle)
                                }
                                item(key = "favorites") {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        items(favorites, key = { it.id }) { station ->
                                            StationCard(
                                                station = station,
                                                isPlaying = station.id == playingId,
                                                onClick = {
                                                    Ritim.player.playStations(
                                                        favorites,
                                                        favorites.indexOf(station),
                                                        favoritesTitle,
                                                    )
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            item(key = "popular_title") {
                                SectionHeader(title = popularTitle)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun StationList(
    stations: List<RadioStation>,
    source: String,
    favoriteIds: Set<String>,
    playingId: String?,
    header: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {},
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
    ) {
        header()
        items(stations, key = { it.id }) { station ->
            StationRow(
                station = station,
                isFavorite = station.id in favoriteIds,
                isPlaying = station.id == playingId,
                onClick = {
                    Ritim.player.playStations(stations, stations.indexOf(station), source)
                },
            )
        }
    }
}

@Composable
private fun StationRow(
    station: RadioStation,
    isFavorite: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            url = station.favicon,
            modifier = Modifier.size(52.dp),
            shape = RoundedCornerShape(8.dp),
            placeholder = Icons.Rounded.Radio,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = station.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = when (isPlaying) {
                    true -> MaterialTheme.colorScheme.primary
                    false -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (station.details.isNotEmpty()) {
                Text(
                    text = station.details,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isPlaying) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = { Ritim.library.toggleFavoriteStation(station) }) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                contentDescription = stringResource(
                    if (isFavorite) R.string.radio_unfavorite else R.string.radio_favorite
                ),
                tint = when (isFavorite) {
                    true -> MaterialTheme.colorScheme.primary
                    false -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun StationCard(
    station: RadioStation,
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(110.dp)
            .clickable(onClick = onClick),
    ) {
        Artwork(
            url = station.favicon,
            modifier = Modifier.size(110.dp),
            shape = RoundedCornerShape(12.dp),
            placeholder = Icons.Rounded.Radio,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = station.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = when (isPlaying) {
                true -> MaterialTheme.colorScheme.primary
                false -> MaterialTheme.colorScheme.onSurface
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

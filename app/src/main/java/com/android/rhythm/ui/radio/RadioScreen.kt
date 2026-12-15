package com.android.rhythm.ui.radio

import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.android.rhythm.data.RadioRepository
import kotlinx.coroutines.flow.filter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.data.RadioCatalog
import com.android.rhythm.data.Result
import com.android.rhythm.data.model.RADIO_ID_PREFIX
import com.android.rhythm.data.model.RadioStation
import com.android.rhythm.ui.LocalAppActions
import com.android.rhythm.ui.Routes
import com.android.rhythm.ui.components.Artwork
import com.android.rhythm.ui.components.LoadingBox
import com.android.rhythm.ui.components.MessageBox
import com.android.rhythm.ui.components.SectionHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The radio page: the country's stations sorted into categories and provinces.
 */
class RadioViewModel : ViewModel() {
    data class Catalog(
        val popular: List<RadioStation>,
        val categories: List<Pair<RadioCatalog.Category, Int>>,
        val provinces: List<Pair<String, Int>>,
    )

    sealed interface UiState {
        data object Loading : UiState
        data object Error : UiState
        data class Content(val catalog: Catalog) : UiState
    }

    sealed interface ListState {
        data object Loading : ListState
        data object Error : ListState
        data class Content(val stations: List<RadioStation>) : ListState
    }

    private val _state = MutableStateFlow<UiState>(UiState.Loading)
    val state = _state.asStateFlow()

    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    private val _results = MutableStateFlow<ListState?>(null)

    /** Search results, null when not searching */
    val results = _results.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing = _isRefreshing.asStateFlow()

    private var searchJob: Job? = null

    init {
        load()

        viewModelScope.launch {
            Rhythm.settings.values
                .map { it.radioCountryCode }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    _state.value = UiState.Loading
                    load()
                }
        }
    }

    fun load(force: Boolean = false) {
        if (force) {
            _isRefreshing.value = true
        }

        viewModelScope.launch {
            val countryCode = Rhythm.settings.current.radioCountryCode
            when (val result = Rhythm.radio.country(countryCode, force)) {
                is Result.Success -> _state.value = UiState.Content(
                    withContext(Dispatchers.Default) { buildCatalog(result.data, countryCode) }
                )

                is Result.Failure -> if (_state.value !is UiState.Content) {
                    _state.value = UiState.Error
                }
            }
            _isRefreshing.value = false
        }
    }

    fun retry() {
        _state.value = UiState.Loading
        load(force = true)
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
            _results.value = ListState.Loading
            _results.value = when (val result = Rhythm.radio.search(query)) {
                is Result.Success -> ListState.Content(result.data)
                is Result.Failure -> ListState.Error
            }
        }
    }

    private fun buildCatalog(stations: List<RadioStation>, countryCode: String): Catalog {
        val categoryCounts = mutableMapOf<RadioCatalog.Category, Int>()
        val provinceCounts = mutableMapOf<String, Int>()

        stations.forEach { station ->
            RadioCatalog.categoriesOf(station).forEach {
                categoryCounts[it] = (categoryCounts[it] ?: 0) + 1
            }
            RadioCatalog.provinceOf(station)?.let {
                provinceCounts[it] = (provinceCounts[it] ?: 0) + 1
            }
        }

        return Catalog(
            // Well known stations first; elsewhere than Turkey, the most listened
            popular = when (countryCode) {
                "TR" -> RadioCatalog.wellKnown(stations).ifEmpty { stations.take(POPULAR_COUNT) }
                else -> stations.take(POPULAR_COUNT)
            },
            // In the enum's order (most asked first), empty ones left out
            categories = RadioCatalog.Category.entries.mapNotNull { category ->
                categoryCounts[category]?.let { category to it }
            },
            // Most stations first
            provinces = provinceCounts.entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }
                )
                .map { it.key to it.value },
        )
    }

    companion object {
        private const val SEARCH_DELAY_MS = 500L
        private const val MIN_QUERY_LENGTH = 2
        private const val POPULAR_COUNT = 50
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadioScreen(viewModel: RadioViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val library by Rhythm.library.library.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val actions = LocalAppActions.current

    val favorites = library.stations
    val favoritesTitle = stringResource(R.string.radio_favorites)
    val popularTitle = stringResource(R.string.radio_popular)
    val categoriesTitle = stringResource(R.string.radio_categories)
    val settings by Rhythm.settings.values.collectAsStateWithLifecycle()
    val countryCode = settings.radioCountryCode
    val isWorld = countryCode == RadioRepository.WORLD
    val provincesTitle = stringResource(
        if (countryCode == "TR") R.string.radio_provinces else R.string.radio_regions
    )
    var pickingCountry by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // Radio tab tapped again: back to the top, stations loaded again
    LaunchedEffect(Unit) {
        actions.reselects.filter { it == Routes.RADIO }.collect {
            viewModel.setQuery("")
            if (listState.layoutInfo.totalItemsCount > 0) listState.animateScrollToItem(0)
            viewModel.load(force = true)
        }
    }
    val searchTitle = stringResource(R.string.radio_search_results)

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.radio),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            CountryButton(countryCode = countryCode, onClick = { pickingCountry = true })
        }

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
        if (searching != null) {
            // Search results replace the rest while searching
            StationListState(
                state = searching,
                source = searchTitle,
                onRetry = { viewModel.search() },
            )
        } else {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { viewModel.load(force = true) },
                modifier = Modifier.fillMaxSize(),
            ) {
                when (val current = state) {
                    RadioViewModel.UiState.Loading -> LoadingBox()

                    RadioViewModel.UiState.Error -> MessageBox(
                        message = stringResource(R.string.radio_error),
                        actionLabel = stringResource(R.string.retry),
                        onAction = { viewModel.retry() },
                    )

                    is RadioViewModel.UiState.Content -> {
                        val catalog = current.catalog
                        StationList(
                            stations = catalog.popular,
                            source = popularTitle,
                            listState = listState,
                            header = {
                                if (favorites.isNotEmpty()) {
                                    item(key = "favorites_title") {
                                        SectionHeader(title = favoritesTitle)
                                    }
                                    item(key = "favorites") {
                                        FavoriteStations(favorites, favoritesTitle)
                                    }
                                }

                                if (catalog.categories.isNotEmpty()) {
                                    item(key = "categories_title") {
                                        SectionHeader(title = categoriesTitle)
                                    }
                                    item(key = "categories") {
                                        CategoryGrid(catalog.categories) { category ->
                                            actions.navigate(Routes.radioCategory(category.name))
                                        }
                                    }
                                }

                                if (catalog.provinces.isNotEmpty() && !isWorld) {
                                    item(key = "provinces_title") {
                                        SectionHeader(title = provincesTitle)
                                    }
                                    item(key = "provinces") {
                                        ProvinceGrid(catalog.provinces) { province ->
                                            actions.navigate(Routes.radioProvince(province))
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

    if (pickingCountry) {
        CountryPickerDialog(
            selected = countryCode,
            onSelect = { code ->
                pickingCountry = false
                Rhythm.settings.setRadioCountry(code)
            },
            onDismiss = { pickingCountry = false },
        )
    }
}

@Composable
private fun FavoriteStations(favorites: List<RadioStation>, source: String) {
    val playingId = rememberPlayingStationId()

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(favorites, key = { it.id }) { station ->
            StationCard(
                station = station,
                isPlaying = station.id == playingId,
                onClick = {
                    Rhythm.player.playStations(favorites, favorites.indexOf(station), source)
                },
            )
        }
    }
}

@Composable
private fun CategoryGrid(
    categories: List<Pair<RadioCatalog.Category, Int>>,
    onClick: (RadioCatalog.Category) -> Unit,
) {
    val rows = if (categories.size > 4) 2 else 1

    LazyHorizontalGrid(
        rows = GridCells.Fixed(rows),
        modifier = Modifier
            .fillMaxWidth()
            .height((rows * 76 + (rows - 1) * 10).dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(categories.size, key = { categories[it].first.name }) { index ->
            val (category, count) = categories[index]
            Column(
                modifier = Modifier
                    .width(150.dp)
                    .height(76.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(category.colors.first), Color(category.colors.second))
                        )
                    )
                    .clickable { onClick(category) }
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(category.title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pluralStringResource(R.plurals.station_count, count, count),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun ProvinceGrid(
    provinces: List<Pair<String, Int>>,
    onClick: (String) -> Unit,
) {
    val rows = when {
        provinces.size > 12 -> 3
        provinces.size > 4 -> 2
        else -> 1
    }

    LazyHorizontalGrid(
        rows = GridCells.Fixed(rows),
        modifier = Modifier
            .fillMaxWidth()
            .height((rows * 44 + (rows - 1) * 8).dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(provinces.size, key = { provinces[it].first }) { index ->
            val (province, count) = provinces[index]
            Row(
                modifier = Modifier
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { onClick(province) }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = province,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// Station list page: one category or one province

class RadioListViewModel(
    private val filter: (RadioStation) -> Boolean,
) : ViewModel() {
    private val _state = MutableStateFlow<RadioViewModel.ListState>(
        RadioViewModel.ListState.Loading
    )
    val state = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = RadioViewModel.ListState.Loading
        viewModelScope.launch {
            val result = Rhythm.radio.country(Rhythm.settings.current.radioCountryCode)
            _state.value = when (result) {
                is Result.Success -> RadioViewModel.ListState.Content(
                    withContext(Dispatchers.Default) { result.data.filter(filter) }
                )

                is Result.Failure -> RadioViewModel.ListState.Error
            }
        }
    }
}

@Composable
fun RadioCategoryScreen(key: String) {
    val category = RadioCatalog.Category.entries.firstOrNull { it.name == key }
    val viewModel = viewModel {
        RadioListViewModel { station ->
            category != null && category in RadioCatalog.categoriesOf(station)
        }
    }

    RadioListPage(
        title = category?.let { stringResource(it.title) }.orEmpty(),
        viewModel = viewModel,
    )
}

@Composable
fun RadioProvinceScreen(province: String) {
    val viewModel = viewModel {
        RadioListViewModel { station -> RadioCatalog.provinceOf(station) == province }
    }

    RadioListPage(title = province, viewModel = viewModel)
}

@Composable
private fun RadioListPage(
    title: String,
    viewModel: RadioListViewModel,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current
    val stations = (state as? RadioViewModel.ListState.Content)?.stations.orEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { actions.back() }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (stations.isNotEmpty()) {
                FilledIconButton(
                    onClick = { Rhythm.player.playStations(stations, 0, title) },
                    modifier = Modifier.padding(end = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.play),
                    )
                }
            }
        }

        StationListState(
            state = state,
            source = title,
            onRetry = { viewModel.load() },
        )
    }
}

// Shared pieces

@Composable
private fun StationListState(
    state: RadioViewModel.ListState,
    source: String,
    onRetry: () -> Unit,
) {
    when (state) {
        RadioViewModel.ListState.Loading -> LoadingBox()

        RadioViewModel.ListState.Error -> MessageBox(
            message = stringResource(R.string.radio_error),
            actionLabel = stringResource(R.string.retry),
            onAction = onRetry,
        )

        is RadioViewModel.ListState.Content -> when (state.stations.isEmpty()) {
            true -> MessageBox(
                message = stringResource(R.string.no_results),
                icon = Icons.Rounded.Radio,
            )

            false -> StationList(stations = state.stations, source = source)
        }
    }
}

@Composable
private fun rememberPlayingStationId(): String? {
    val playerState by Rhythm.player.state.collectAsStateWithLifecycle()
    return playerState.currentSong?.id
        ?.takeIf { it.startsWith(RADIO_ID_PREFIX) }
        ?.removePrefix(RADIO_ID_PREFIX)
}

@Composable
private fun StationList(
    stations: List<RadioStation>,
    source: String,
    listState: LazyListState = rememberLazyListState(),
    header: LazyListScope.() -> Unit = {},
) {
    val library by Rhythm.library.library.collectAsStateWithLifecycle()
    val favoriteIds = library.stations.map { it.id }.toSet()
    val playingId = rememberPlayingStationId()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
    ) {
        header()
        items(stations, key = { it.id }) { station ->
            StationRow(
                station = station,
                isFavorite = station.id in favoriteIds,
                isPlaying = station.id == playingId,
                onClick = {
                    Rhythm.player.playStations(stations, stations.indexOf(station), source)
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
            val details = listOfNotNull(
                RadioCatalog.provinceOf(station),
                station.details.ifEmpty { null },
            ).joinToString(" • ")
            if (details.isNotEmpty()) {
                Text(
                    text = details,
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
        IconButton(onClick = { Rhythm.library.toggleFavoriteStation(station) }) {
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
        Box {
            Artwork(
                url = station.favicon,
                modifier = Modifier.size(110.dp),
                shape = RoundedCornerShape(12.dp),
                placeholder = Icons.Rounded.Radio,
            )
            if (isPlaying) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(22.dp),
                )
            }
        }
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

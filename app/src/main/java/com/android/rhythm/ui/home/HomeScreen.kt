package com.android.rhythm.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.data.Result
import com.android.rhythm.data.model.Mood
import com.android.rhythm.data.model.MusicItem
import com.android.rhythm.data.model.Section
import com.android.rhythm.data.model.Song
import com.android.rhythm.ui.AppActions
import com.android.rhythm.ui.LocalAppActions
import com.android.rhythm.ui.Routes
import com.android.rhythm.ui.components.LoadingBox
import com.android.rhythm.ui.components.MessageBox
import com.android.rhythm.ui.components.MusicItemCard
import com.android.rhythm.ui.components.MusicItemRow
import com.android.rhythm.ui.components.SectionHeader
import com.android.rhythm.ui.components.SongRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

class HomeViewModel : ViewModel() {
    sealed interface UiState {
        data object Loading : UiState
        data object Error : UiState
        data class Content(val sections: List<Section>) : UiState
    }

    private val _state = MutableStateFlow<UiState>(UiState.Loading)
    val state = _state.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing = _isRefreshing.asStateFlow()

    private val _moods = MutableStateFlow<List<Mood>>(listOf())
    val moods = _moods.asStateFlow()

    private fun loadMoods() {
        viewModelScope.launch {
            _moods.value = withContext(Dispatchers.IO) {
                runCatching { Rhythm.repository.moods() }.getOrNull().orEmpty()
            }
        }
    }

    private var loading = false

    init {
        load()
        loadMoods()

        // Another region or language: another home page
        viewModelScope.launch {
            Rhythm.settings.values
                .map { it.region to it.language }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    _state.value = UiState.Loading
                    load(force = true)
                    loadMoods()
                }
        }
    }

    /**
     * @param force Skip the cache (pull to refresh)
     */
    fun load(force: Boolean = false) {
        if (loading) {
            return
        }
        loading = true
        if (force) {
            _isRefreshing.value = true
        }

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { Rhythm.repository.home(force) }

            when (result) {
                is Result.Success -> _state.value = UiState.Content(result.data)
                is Result.Failure -> if (_state.value !is UiState.Content) {
                    _state.value = UiState.Error
                }
            }

            _isRefreshing.value = false
            loading = false
        }
    }

    fun retry() {
        _state.value = UiState.Loading
        load(force = true)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(viewModel: HomeViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val moods by viewModel.moods.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current

    val listState = rememberLazyListState()

    // Coming back here: pick up the songs played since (cheap if nothing changed)
    LaunchedEffect(Unit) {
        viewModel.load()
    }

    // Home tab tapped again: back to the top, new recommendations
    LaunchedEffect(Unit) {
        actions.reselects.filter { it == Routes.HOME }.collect {
            if (listState.layoutInfo.totalItemsCount > 0) listState.animateScrollToItem(0)
            viewModel.load(force = true)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(greeting()),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { actions.navigate(Routes.SETTINGS) }) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.settings),
                )
            }
        }

        when (val current = state) {
            HomeViewModel.UiState.Loading -> LoadingBox()

            HomeViewModel.UiState.Error -> MessageBox(
                message = stringResource(R.string.home_error),
                actionLabel = stringResource(R.string.retry),
                onAction = { viewModel.retry() },
                secondaryLabel = stringResource(R.string.open_downloads),
                onSecondary = { actions.navigate(Routes.DOWNLOADS) },
            )

            is HomeViewModel.UiState.Content -> PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { viewModel.load(force = true) },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    if (moods.isNotEmpty()) {
                        item(key = "moods") {
                            MoodsRow(moods)
                        }
                    }
                    items(current.sections, key = { it.key }) { section ->
                        SectionView(section)
                    }
                }
            }
        }
    }
}

@Composable
fun SectionView(section: Section) {
    val actions = LocalAppActions.current
    val songs = section.items.filterIsInstance<Song>()

    Column {
        SectionHeader(
            title = section.title,
            onPlay = songs.takeIf { it.size > 1 }?.let { playable ->
                { Rhythm.player.play(playable, source = section.title) }
            },
        )

        when (section.style) {
            Section.Style.SONG_GRID -> {
                val rows = songs.size.coerceIn(1, 4)
                LazyHorizontalGrid(
                    rows = GridCells.Fixed(rows),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((64 * rows).dp),
                ) {
                    items(songs, key = { it.id }) { song ->
                        SongRow(
                            song = song,
                            onClick = { actions.startRadio(song, section.title) },
                            onMore = { actions.showSongMenu(song) },
                            modifier = Modifier.width(320.dp),
                        )
                    }
                }
            }

            Section.Style.LIST -> Column {
                section.items.forEach { item ->
                    MusicItemRow(
                        item = item,
                        onClick = { openHomeItem(actions, item, section.title) },
                        onMore = (item as? Song)?.let { song -> { actions.showSongMenu(song) } },
                    )
                }
            }

            Section.Style.LARGE_CARDS, Section.Style.CARDS -> LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(section.items, key = { it::class.simpleName + it.id }) { item ->
                    MusicItemCard(
                        item = item,
                        onClick = { openHomeItem(actions, item, section.title) },
                        onLongClick = (item as? Song)?.let { song ->
                            { actions.showSongMenu(song) }
                        },
                        size = when (section.style) {
                            Section.Style.LARGE_CARDS -> 180.dp
                            else -> 140.dp
                        },
                    )
                }
            }
        }
    }
}

private fun greeting(): Int = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> R.string.greeting_morning
    in 12..17 -> R.string.greeting_afternoon
    in 18..22 -> R.string.greeting_evening
    else -> R.string.greeting_night
}

/**
 * A song on the home page plays with songs like it (autoplay), not the rest of its section:
 * the section's play button is there for that. Anything else opens its page.
 */
private fun openHomeItem(actions: AppActions, item: MusicItem, source: String) {
    when (item) {
        is Song -> actions.startRadio(item, source)
        else -> actions.openItem(item)
    }
}

/**
 * YouTube Music's moods and genres, as colored tiles in two rows.
 */
@Composable
private fun MoodsRow(moods: List<Mood>) {
    val actions = LocalAppActions.current

    Column {
        SectionHeader(title = stringResource(R.string.moods_and_genres))
        LazyHorizontalGrid(
            rows = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxWidth()
                .height(108.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(moods, key = { "${it.browseId}/${it.params}" }) { mood ->
                val stripe = mood.color?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
                Row(
                    modifier = Modifier
                        .width(160.dp)
                        .height(50.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable {
                            actions.navigate(Routes.mood(mood.browseId, mood.params, mood.title))
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .fillMaxHeight()
                            .background(stripe),
                    )
                    Text(
                        text = mood.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
        }
    }
}

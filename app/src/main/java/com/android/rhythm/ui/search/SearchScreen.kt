package com.android.rhythm.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.data.Result
import com.android.rhythm.data.model.MusicItem
import com.android.rhythm.data.model.Section
import com.android.rhythm.data.model.Song
import com.android.rhythm.data.youtube.YouTubeMusicClient.SearchFilter
import com.android.rhythm.ui.LocalAppActions
import com.android.rhythm.ui.components.LoadingBox
import com.android.rhythm.ui.components.MessageBox
import com.android.rhythm.ui.components.MusicItemRow
import com.android.rhythm.ui.components.SectionHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SearchViewModel : ViewModel() {
    sealed interface Results {
        data object Idle : Results
        data object Loading : Results
        data object Error : Results
        data class Sections(val sections: List<Section>) : Results
        data class Items(val items: List<MusicItem>) : Results
    }

    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    private val _filter = MutableStateFlow<SearchFilter?>(null)
    val filter = _filter.asStateFlow()

    private val _results = MutableStateFlow<Results>(Results.Idle)
    val results = _results.asStateFlow()

    private val _suggestions = MutableStateFlow<List<String>>(listOf())
    val suggestions = _suggestions.asStateFlow()

    private var searchJob: Job? = null
    private var suggestionsJob: Job? = null

    fun setQuery(query: String) {
        _query.value = query
        scheduleSearch(SEARCH_DELAY_MS)
        loadSuggestions(query)
    }

    fun setFilter(filter: SearchFilter?) {
        _filter.value = filter
        scheduleSearch(0L)
    }

    /**
     * Search right away (keyboard search button, history entry, suggestion).
     */
    fun submit(query: String = _query.value) {
        _query.value = query
        _suggestions.value = listOf()
        suggestionsJob?.cancel()
        Rhythm.settings.addSearchQuery(query)
        scheduleSearch(0L)
    }

    private fun scheduleSearch(delayMs: Long) {
        searchJob?.cancel()

        val query = _query.value.trim()
        if (query.isEmpty()) {
            _results.value = Results.Idle
            return
        }

        val filter = _filter.value
        searchJob = viewModelScope.launch {
            delay(delayMs)
            _results.value = Results.Loading

            _results.value = withContext(Dispatchers.IO) {
                when (filter) {
                    null -> when (val result = Rhythm.repository.searchAll(query)) {
                        is Result.Success -> Results.Sections(result.data)
                        is Result.Failure -> Results.Error
                    }

                    else -> when (val result = Rhythm.repository.search(query, filter)) {
                        is Result.Success -> Results.Items(result.data)
                        is Result.Failure -> Results.Error
                    }
                }
            }
        }
    }

    private fun loadSuggestions(input: String) {
        suggestionsJob?.cancel()
        if (input.isBlank()) {
            _suggestions.value = listOf()
            return
        }

        suggestionsJob = viewModelScope.launch {
            delay(SUGGESTIONS_DELAY_MS)
            _suggestions.value = withContext(Dispatchers.IO) {
                runCatching { Rhythm.repository.searchSuggestions(input) }.getOrNull()
                    .orEmpty()
                    .filter { !it.equals(input.trim(), ignoreCase = true) }
                    .take(MAX_SUGGESTIONS)
            }
        }
    }

    companion object {
        private const val SEARCH_DELAY_MS = 600L
        private const val SUGGESTIONS_DELAY_MS = 200L
        private const val MAX_SUGGESTIONS = 4
    }
}

@Composable
fun SearchScreen(viewModel: SearchViewModel = viewModel()) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val settings by Rhythm.settings.values.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        if (query.isEmpty()) {
            focusRequester.requestFocus()
        }
    }

    val source = stringResource(R.string.search_results_source, query)

    fun open(item: MusicItem) {
        keyboard?.hide()
        Rhythm.settings.addSearchQuery(query)
        when (item) {
            // A song from the results: play it with songs like it, not the other results
            is Song -> actions.startRadio(item, source)
            else -> actions.openItem(item)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TextField(
            value = query,
            onValueChange = { viewModel.setQuery(it) },
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .focusRequester(focusRequester),
            placeholder = { Text(stringResource(R.string.search_hint)) },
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
                    viewModel.submit()
                },
            ),
        )

        if (query.isNotBlank()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val filters = listOf<Pair<SearchFilter?, Int>>(
                    null to R.string.filter_all,
                    SearchFilter.SONGS to R.string.filter_songs,
                    SearchFilter.ALBUMS to R.string.filter_albums,
                    SearchFilter.ARTISTS to R.string.filter_artists,
                    SearchFilter.PLAYLISTS to R.string.filter_playlists,
                )
                items(filters, key = { it.first?.name ?: "all" }) { (value, label) ->
                    FilterChip(
                        selected = filter == value,
                        onClick = { viewModel.setFilter(value) },
                        label = { Text(stringResource(label)) },
                    )
                }
            }
        }

        // Suggestions while typing
        if (suggestions.isNotEmpty()) {
            Column(modifier = Modifier.padding(top = 4.dp)) {
                suggestions.forEach { suggestion ->
                    QueryRow(
                        text = suggestion,
                        icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        onClick = {
                            keyboard?.hide()
                            viewModel.submit(suggestion)
                        },
                        trailing = {
                            IconButton(onClick = { viewModel.setQuery("$suggestion ") }) {
                                Icon(Icons.Rounded.NorthWest, contentDescription = null)
                            }
                        },
                    )
                }
            }
        }

        when (val current = results) {
            SearchViewModel.Results.Idle -> {
                if (settings.searchHistory.isEmpty()) {
                    MessageBox(
                        message = stringResource(R.string.search_empty_hint),
                        icon = Icons.Rounded.Search,
                    )
                } else {
                    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 8.dp, top = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.recent_searches),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { Rhythm.settings.clearSearchHistory() }) {
                                    Text(stringResource(R.string.clear_all))
                                }
                            }
                        }
                        items(settings.searchHistory, key = { it }) { entry ->
                            QueryRow(
                                text = entry,
                                icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                                onClick = {
                                    keyboard?.hide()
                                    viewModel.submit(entry)
                                },
                                trailing = {
                                    IconButton(onClick = { Rhythm.settings.removeSearchQuery(entry) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.remove),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }

            SearchViewModel.Results.Loading -> LoadingBox()

            SearchViewModel.Results.Error -> MessageBox(
                message = stringResource(R.string.search_error),
                actionLabel = stringResource(R.string.retry),
                onAction = { viewModel.submit() },
            )

            is SearchViewModel.Results.Sections -> when (current.sections.isEmpty()) {
                true -> MessageBox(
                    message = stringResource(R.string.no_results),
                    icon = Icons.Rounded.SearchOff,
                )

                false -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    current.sections.forEach { section ->
                        item(key = section.key) {
                            SectionHeader(title = section.title)
                        }
                        items(
                            section.items,
                            key = { "${section.key}/${it::class.simpleName}/${it.id}" },
                        ) { item ->
                            MusicItemRow(
                                item = item,
                                onClick = { open(item) },
                                onMore = (item as? Song)?.let { song ->
                                    { actions.showSongMenu(song) }
                                },
                            )
                        }
                    }
                }
            }

            is SearchViewModel.Results.Items -> when (current.items.isEmpty()) {
                true -> MessageBox(
                    message = stringResource(R.string.no_results),
                    icon = Icons.Rounded.SearchOff,
                )

                false -> {
                    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
                        items(
                            current.items,
                            key = { "${it::class.simpleName}/${it.id}" },
                        ) { item ->
                            MusicItemRow(
                                item = item,
                                onClick = { open(item) },
                                onMore = (item as? Song)?.let { song ->
                                    { actions.showSongMenu(song) }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueryRow(
    text: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(Modifier.width(16.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

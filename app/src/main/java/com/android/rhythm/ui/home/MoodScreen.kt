package com.android.rhythm.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.ui.LocalAppActions
import com.android.rhythm.ui.components.LoadingBox
import com.android.rhythm.ui.components.MessageBox
import com.android.rhythm.ui.detail.PageViewModel

/**
 * A mood or genre: its playlists, albums and songs.
 */
@Composable
fun MoodScreen(browseId: String, params: String?, title: String) {
    val viewModel = viewModel { PageViewModel { Rhythm.repository.moodPage(browseId, params) } }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current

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
            )
        }

        when (val current = state) {
            PageViewModel.UiState.Loading -> LoadingBox()

            PageViewModel.UiState.Error -> MessageBox(
                message = stringResource(R.string.page_error),
                actionLabel = stringResource(R.string.retry),
                onAction = { viewModel.load() },
            )

            is PageViewModel.UiState.Content -> when (current.data.isEmpty()) {
                true -> MessageBox(message = stringResource(R.string.no_results))
                false -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(current.data, key = { it.key }) { section ->
                        SectionView(section)
                    }
                }
            }
        }
    }
}

package com.android.rhythm.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.ui.components.SongMenuHost
import com.android.rhythm.ui.detail.AlbumScreen
import com.android.rhythm.ui.detail.DownloadsScreen
import com.android.rhythm.ui.detail.ArtistScreen
import com.android.rhythm.ui.detail.HistoryScreen
import com.android.rhythm.ui.detail.LikedScreen
import com.android.rhythm.ui.detail.PlaylistScreen
import com.android.rhythm.ui.detail.UserPlaylistScreen
import com.android.rhythm.ui.home.HomeScreen
import com.android.rhythm.ui.home.MoodScreen
import com.android.rhythm.ui.library.LibraryScreen
import com.android.rhythm.ui.player.MiniPlayer
import com.android.rhythm.ui.player.NowPlayingScreen
import com.android.rhythm.ui.radio.RadioCategoryScreen
import com.android.rhythm.ui.radio.RadioProvinceScreen
import com.android.rhythm.ui.radio.RadioScreen
import com.android.rhythm.ui.search.SearchScreen
import com.android.rhythm.ui.settings.EqualizerScreen
import com.android.rhythm.ui.settings.SettingsScreen

private data class Tab(
    val route: String,
    val label: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val TABS = listOf(
    Tab(Routes.HOME, R.string.tab_home, Icons.Outlined.Home, Icons.Rounded.Home),
    Tab(Routes.SEARCH, R.string.tab_search, Icons.Outlined.Search, Icons.Rounded.Search),
    Tab(Routes.RADIO, R.string.tab_radio, Icons.Outlined.Radio, Icons.Rounded.Radio),
    Tab(
        Routes.LIBRARY,
        R.string.tab_library,
        Icons.Rounded.LibraryMusic,
        Icons.Rounded.LibraryMusic,
    ),
)

/**
 * The whole app: tabs, pages, mini player and the full screen player on top.
 *
 * @param openPlayerRequest Bumped to open the player (media notification tapped)
 */
@Composable
fun RhythmApp(openPlayerRequest: Int) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playerState by Rhythm.player.state.collectAsStateWithLifecycle()

    var playerOpen by rememberSaveable { mutableStateOf(false) }

    val actions = remember(navController) {
        AppActions(
            context = context.applicationContext,
            navController = navController,
            scope = scope,
            openPlayer = { playerOpen = true },
            closePlayer = { playerOpen = false },
        )
    }

    LaunchedEffect(openPlayerRequest) {
        if (openPlayerRequest > 0) {
            playerOpen = true
        }
    }

    // Nothing to show once the queue is gone
    val hasSong = playerState.currentSong != null
    LaunchedEffect(hasSong) {
        if (!hasSong) {
            playerOpen = false
        }
    }

    CompositionLocalProvider(LocalAppActions provides actions) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    Column {
                        MiniPlayer(
                            state = playerState,
                            onOpen = { playerOpen = true },
                        )
                        BottomBar(navController = navController)
                    }
                },
            ) { padding ->
                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                    modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
                    enterTransition = { fadeIn(tween(200)) },
                    exitTransition = { fadeOut(tween(200)) },
                ) {
                    composable(Routes.HOME) { HomeScreen() }
                    composable(Routes.SEARCH) { SearchScreen() }
                    composable(Routes.LIBRARY) { LibraryScreen() }
                    composable(Routes.SETTINGS) { SettingsScreen() }
                    composable(Routes.EQUALIZER) { EqualizerScreen() }
                    composable(
                        Routes.MOOD,
                        arguments = listOf(
                            navArgument("browseId") { type = NavType.StringType },
                            navArgument("params") {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                            navArgument("title") {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                        ),
                    ) { entry ->
                        MoodScreen(
                            browseId = entry.arguments?.getString("browseId").orEmpty(),
                            params = entry.arguments?.getString("params")?.ifEmpty { null },
                            title = entry.arguments?.getString("title").orEmpty(),
                        )
                    }
                    composable(Routes.LIKED) { LikedScreen() }
                    composable(Routes.HISTORY) { HistoryScreen() }
                    composable(Routes.DOWNLOADS) { DownloadsScreen() }
                    composable(Routes.RADIO) { RadioScreen() }
                    composable(
                        Routes.RADIO_CATEGORY,
                        arguments = listOf(navArgument("key") { type = NavType.StringType }),
                    ) { entry ->
                        RadioCategoryScreen(entry.arguments?.getString("key").orEmpty())
                    }
                    composable(
                        Routes.RADIO_PROVINCE,
                        arguments = listOf(navArgument("name") { type = NavType.StringType }),
                    ) { entry ->
                        RadioProvinceScreen(entry.arguments?.getString("name").orEmpty())
                    }
                    composable(
                        Routes.ALBUM,
                        arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    ) { entry ->
                        AlbumScreen(entry.arguments?.getString("id").orEmpty())
                    }
                    composable(
                        Routes.ARTIST,
                        arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    ) { entry ->
                        ArtistScreen(entry.arguments?.getString("id").orEmpty())
                    }
                    composable(
                        Routes.PLAYLIST,
                        arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    ) { entry ->
                        PlaylistScreen(entry.arguments?.getString("id").orEmpty())
                    }
                    composable(
                        Routes.USER_PLAYLIST,
                        arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    ) { entry ->
                        UserPlaylistScreen(entry.arguments?.getString("id").orEmpty())
                    }
                }
            }

            AnimatedVisibility(
                visible = playerOpen && playerState.currentSong != null,
                enter = slideInVertically(tween(300)) { it } + fadeIn(tween(300)),
                exit = slideOutVertically(tween(250)) { it } + fadeOut(tween(250)),
            ) {
                NowPlayingScreen(
                    state = playerState,
                    onClose = { playerOpen = false },
                )
            }

            SongMenuHost(actions)
        }
    }
}

@Composable
private fun BottomBar(navController: NavHostController) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val actions = LocalAppActions.current

    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        TABS.forEach { tab ->
            val selected = destination?.hierarchy?.any {
                it.route == tab.route || it.route?.startsWith("${tab.route}/") == true
            } == true
            NavigationBarItem(
                selected = selected,
                onClick = {
                    when {
                        // Tapped again on its page: scroll up and refresh
                        destination?.route == tab.route -> actions.reselect(tab.route)

                        // On a page inside the tab (a radio category): back to the tab
                        selected -> if (!navController.popBackStack(tab.route, false)) {
                            navController.navigate(tab.route) { launchSingleTop = true }
                        }

                        else -> navController.navigate(tab.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                icon = {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.icon,
                        contentDescription = null,
                    )
                },
                label = { Text(stringResource(tab.label)) },
            )
        }
    }
}

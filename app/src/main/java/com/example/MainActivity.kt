package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.PlaylistEntity
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MiniPlayerBar
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.PlaylistDetailScreen
import com.example.ui.screens.SpotifyImportScreen
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.SpotFreeTheme
import com.example.ui.theme.SpotifyGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.MusicViewModel

enum class NavigationTab {
    HOME,
    SPOTIFY_IMPORT,
    DISCOVER
}

class MainActivity : ComponentActivity() {

    private val viewModel: MusicViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            SpotFreeTheme {
                MainAppContent(viewModel = viewModel)
            }
        }
    }
}

@Composable
fun MainAppContent(viewModel: MusicViewModel) {
    var currentTab by remember { mutableStateOf(NavigationTab.HOME) }
    var selectedPlaylistForDetail by remember { mutableStateOf<PlaylistEntity?>(null) }
    var isNowPlayingExpanded by remember { mutableStateOf(false) }

    val currentTrack by viewModel.currentTrack.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val isLoadingPlayer by viewModel.isLoadingPlayer.collectAsState()
    val positionMs by viewModel.currentPositionMs.collectAsState()
    val durationMs by viewModel.durationMs.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            containerColor = DarkBackground,
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    // Floating Mini Player Bar above Bottom Navigation
                    if (currentTrack != null && !isNowPlayingExpanded) {
                        MiniPlayerBar(
                            track = currentTrack,
                            isPlaying = isPlaying,
                            isLoading = isLoadingPlayer,
                            positionMs = positionMs,
                            durationMs = durationMs,
                            onPlayPause = { viewModel.togglePlayPause() },
                            onSkipNext = { viewModel.playNext() },
                            onClick = { isNowPlayingExpanded = true }
                        )
                    }

                    // Bottom Navigation Bar
                    if (selectedPlaylistForDetail == null) {
                        NavigationBar(
                            containerColor = DarkSurface,
                            tonalElevation = 8.dp,
                            modifier = Modifier.testTag("bottom_navigation_bar")
                        ) {
                            NavigationBarItem(
                                selected = currentTab == NavigationTab.HOME,
                                onClick = { currentTab = NavigationTab.HOME },
                                icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                                label = { Text("Home", fontWeight = FontWeight.Bold) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = SpotifyGreen,
                                    selectedTextColor = SpotifyGreen,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                    indicatorColor = SpotifyGreen.copy(alpha = 0.15f)
                                )
                            )

                            NavigationBarItem(
                                selected = currentTab == NavigationTab.SPOTIFY_IMPORT,
                                onClick = { currentTab = NavigationTab.SPOTIFY_IMPORT },
                                icon = { Icon(Icons.Default.ContentCopy, contentDescription = "Copy Spotify") },
                                label = { Text("Copy Link", fontWeight = FontWeight.Bold) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = SpotifyGreen,
                                    selectedTextColor = SpotifyGreen,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                    indicatorColor = SpotifyGreen.copy(alpha = 0.15f)
                                )
                            )

                            NavigationBarItem(
                                selected = currentTab == NavigationTab.DISCOVER,
                                onClick = { currentTab = NavigationTab.DISCOVER },
                                icon = { Icon(Icons.Default.AutoAwesome, contentDescription = "AI Discover") },
                                label = { Text("AI Discover", fontWeight = FontWeight.Bold) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = SpotifyGreen,
                                    selectedTextColor = SpotifyGreen,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                    indicatorColor = SpotifyGreen.copy(alpha = 0.15f)
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (selectedPlaylistForDetail != null) {
                    PlaylistDetailScreen(
                        playlist = selectedPlaylistForDetail!!,
                        viewModel = viewModel,
                        onBack = { selectedPlaylistForDetail = null }
                    )
                } else {
                    when (currentTab) {
                        NavigationTab.HOME -> {
                            HomeScreen(
                                viewModel = viewModel,
                                onNavigateToImport = { currentTab = NavigationTab.SPOTIFY_IMPORT },
                                onNavigateToDiscover = { currentTab = NavigationTab.DISCOVER },
                                onPlaylistSelect = { playlist ->
                                    viewModel.selectPlaylist(playlist)
                                    selectedPlaylistForDetail = playlist
                                }
                            )
                        }

                        NavigationTab.SPOTIFY_IMPORT -> {
                            SpotifyImportScreen(
                                viewModel = viewModel,
                                onPlaylistSelected = { playlist ->
                                    viewModel.selectPlaylist(playlist)
                                    selectedPlaylistForDetail = playlist
                                }
                            )
                        }

                        NavigationTab.DISCOVER -> {
                            DiscoverScreen(viewModel = viewModel)
                        }
                    }
                }
            }
        }

        // Full Screen Player Modal Transition
        AnimatedVisibility(
            visible = isNowPlayingExpanded,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            NowPlayingScreen(
                viewModel = viewModel,
                onDismiss = { isNowPlayingExpanded = false }
            )
        }
    }
}

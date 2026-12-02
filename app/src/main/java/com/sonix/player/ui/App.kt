package com.sonix.player.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sonix.player.data.Song
import com.sonix.player.playback.PlaySource
import com.sonix.player.playback.PlayerViewModel
import com.sonix.player.ui.theme.SonixBackground
import com.sonix.player.ui.theme.SonixTextSecondary

private data class Tab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val tabs = listOf(
    Tab("Home", Icons.Filled.Home, Icons.Outlined.Home),
    Tab("Search", Icons.Filled.Search, Icons.Outlined.Search),
    Tab("Your Library", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic)
)

@Composable
fun SonixApp() {
    val context = LocalContext.current
    val viewModel: HomeViewModel = viewModel()
    val player: PlayerViewModel = viewModel()
    val state by viewModel.state.collectAsState()
    val playerState by player.state.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<Detail?>(null) }
    var menuSong by remember { mutableStateOf<Song?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var pendingSong by remember { mutableStateOf<Song?>(null) }

    val permission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, permission) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted = it }

    // Needed on Android 13+ to show the playback notification and lock screen controls
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(permission)
    }
    LaunchedEffect(granted) {
        if (granted) {
            viewModel.load()
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // The player needs to know the library so it can turn queue items back into songs
    LaunchedEffect(state.songs) { player.setLibrary(state.songs) }

    // Every song that really starts playing goes into Recent + your taste
    LaunchedEffect(player) {
        player.onSongStarted = { song -> viewModel.recordPlay(song) }
    }

    // Back button: first closes Now Playing, then Settings / an album page
    BackHandler(enabled = showSettings || detail != null) {
        if (showSettings) showSettings = false else detail = null
    }
    BackHandler(enabled = showNowPlaying) { showNowPlaying = false }

    val actions = remember(viewModel, player) {
        HomeActions(
            onPlay = { song, queue, source -> player.playQueue(queue, song, source) },
            onOpenSettings = { showSettings = true },
            onOpenDetail = { d -> detail = d },
            onSongMenu = { song -> menuSong = song },
            onCreatePlaylist = {
                pendingSong = null
                showCreate = true
            },
            onRefreshPicks = { viewModel.refreshPicks(force = true) }
        )
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = SonixBackground,
            bottomBar = {
                Column {
                    MiniPlayer(player = player, onOpen = { showNowPlaying = true })
                    NavigationBar(containerColor = Color.Black.copy(alpha = 0.92f)) {
                        tabs.forEachIndexed { index, tab ->
                            val selected = index == selectedTab && !showSettings && detail == null
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    selectedTab = index
                                    showSettings = false
                                    detail = null
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, fontSize = 11.sp) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color.White,
                                    selectedTextColor = Color.White,
                                    unselectedIconColor = SonixTextSecondary,
                                    unselectedTextColor = SonixTextSecondary,
                                    indicatorColor = Color.Transparent
                                )
                            )
                        }
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
                val currentDetail = detail
                when {
                    showSettings -> SettingsScreen(
                        initialKey = viewModel.apiKey,
                        initialModel = viewModel.model,
                        onSave = { key, model -> viewModel.saveSettings(key, model) },
                        onBack = { showSettings = false }
                    )

                    currentDetail != null -> DetailScreen(
                        detail = currentDetail,
                        onBack = { detail = null },
                        onPlay = { song ->
                            player.playQueue(
                                currentDetail.songs,
                                song,
                                PlaySource(currentDetail.kind, currentDetail.title)
                            )
                        },
                        onSongMenu = { song -> menuSong = song },
                        onDeletePlaylist = { id ->
                            viewModel.deletePlaylist(id)
                            detail = null
                        },
                        onSaveAiPlaylist = { playlist ->
                            viewModel.saveAiPlaylist(playlist)
                            Toast.makeText(context, "Saved to your playlists", Toast.LENGTH_SHORT).show()
                        }
                    )

                    selectedTab == 0 -> HomeScreen(
                        state = state,
                        permissionGranted = granted,
                        onRequestPermission = { launcher.launch(permission) },
                        actions = actions
                    )

                    selectedTab == 1 -> Placeholder("Search")
                    else -> Placeholder("Your Library")
                }
            }
        }

        // The full-screen player slides up over everything
        AnimatedVisibility(
            visible = showNowPlaying && playerState.song != null,
            enter = slideInVertically(animationSpec = tween(300), initialOffsetY = { it }),
            exit = slideOutVertically(animationSpec = tween(300), targetOffsetY = { it })
        ) {
            val songId = playerState.song?.id
            Box(
                Modifier
                    .fillMaxSize()
                    // swallow taps so nothing underneath gets pressed by accident
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                NowPlayingScreen(
                    player = player,
                    liked = songId != null && songId in state.liked,
                    onToggleLike = { song -> viewModel.toggleLike(song.id) },
                    onMenu = { song -> menuSong = song },
                    onClose = { showNowPlaying = false }
                )
            }
        }
    }

    menuSong?.let { song ->
        AddToPlaylistDialog(
            song = song,
            playlists = state.playlists,
            onPick = { playlist ->
                viewModel.addToPlaylist(playlist.id, song.id)
                menuSong = null
                Toast.makeText(context, "Added to ${playlist.name}", Toast.LENGTH_SHORT).show()
            },
            onNewPlaylist = {
                pendingSong = song
                menuSong = null
                showCreate = true
            },
            onDismiss = { menuSong = null }
        )
    }

    if (showCreate) {
        CreatePlaylistDialog(
            onCreate = { name ->
                viewModel.createPlaylist(name, pendingSong?.id)
                pendingSong = null
                showCreate = false
            },
            onDismiss = {
                showCreate = false
                pendingSong = null
            }
        )
    }
}

@Composable
private fun Placeholder(name: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("$name · coming soon", color = SonixTextSecondary, fontSize = 16.sp)
    }
}

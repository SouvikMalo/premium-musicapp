package com.sonix.player.ui

import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch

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

/** What the detail pages animate between: the page, and how deep in the Back trail it is. */
private data class DetailPage(val detail: Detail, val depth: Int)

// Pages (album, artist, playlist, settings) glide in from the right and fade
private val pageEnter: EnterTransition =
    slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { it / 3 } + fadeIn(tween(260))
private val pageExit: ExitTransition =
    slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 3 } + fadeOut(tween(220))

/** The app's English font is applied here, for every screen, dialog and sheet. */
@Composable
fun SonixApp() {
    val context = LocalContext.current
    val family = remember { AppFonts.family(context) }
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme,
        shapes = MaterialTheme.shapes,
        typography = AppFonts.typography(family)
    ) {
        SonixAppContent()
    }
}

@Composable
private fun SonixAppContent() {
    val context = LocalContext.current
    val viewModel: HomeViewModel = viewModel()
    val player: PlayerViewModel = viewModel()
    val state by viewModel.state.collectAsState()
    val playerState by player.state.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<Detail?>(null) }
    // kept so the page can still be drawn while it slides away
    var lastDetail by remember { mutableStateOf<Detail?>(null, referentialEqualityPolicy()) }
    SideEffect { if (detail != null) lastDetail = detail }

    // pages opened from another page (album -> artist -> album ...) so Back goes one step back
    var detailTrail by remember { mutableStateOf<List<Detail>>(emptyList()) }
    val openDetail: (Detail) -> Unit = { d ->
        detail?.let { detailTrail = detailTrail + it }
        detail = d
    }
    val closeDetail: () -> Unit = {
        if (detailTrail.isNotEmpty()) {
            detail = detailTrail.last()
            detailTrail = detailTrail.dropLast(1)
        } else {
            detail = null
        }
    }

    // Home keeps its filter and scroll position while other pages are open
    var homeFilter by rememberSaveable { mutableIntStateOf(0) }
    val homeListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var menuSong by remember { mutableStateOf<Song?>(null) }          // "Add to playlist" dialog
    var optionsSong by remember { mutableStateOf<Song?>(null) }       // the 3-dot menu
    var detailsSong by remember { mutableStateOf<Song?>(null) }
    var deleteSong by remember { mutableStateOf<Song?>(null) }        // waiting for "are you sure?"
    var pendingDelete by remember { mutableStateOf<Song?>(null) }     // waiting for Android's own dialog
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

    // ---------- delete from device ----------
    val finishDelete: (Song) -> Unit = { song ->
        player.removeSongFromQueue(song.id)
        viewModel.onSongDeleted(song)
        Toast.makeText(context, "Deleted", Toast.LENGTH_SHORT).show()
    }

    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val song = pendingDelete
        pendingDelete = null
        if (song != null && result.resultCode == Activity.RESULT_OK) {
            if (Build.VERSION.SDK_INT < 30) {
                // Android 10: permission was just granted, now do the delete
                try {
                    context.contentResolver.delete(song.uri, null, null)
                } catch (e: Exception) {
                    // handled below by the song still being in the library
                }
            }
            finishDelete(song)
        }
    }

    val requestDelete: (Song) -> Unit = { song ->
        pendingDelete = song
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                val request = MediaStore.createDeleteRequest(context.contentResolver, listOf(song.uri))
                deleteLauncher.launch(IntentSenderRequest.Builder(request).build())
            } else {
                val rows = context.contentResolver.delete(song.uri, null, null)
                pendingDelete = null
                if (rows > 0) finishDelete(song)
            }
        } catch (e: RecoverableSecurityException) {
            deleteLauncher.launch(IntentSenderRequest.Builder(e.userAction.actionIntent).build())
        } catch (e: Exception) {
            pendingDelete = null
            Toast.makeText(context, "Couldn't delete this file", Toast.LENGTH_SHORT).show()
        }
    }

    // Back button on the Search tab goes to Home
    BackHandler(enabled = selectedTab == 1 && !showSettings && detail == null && !showNowPlaying) {
        selectedTab = 0
    }
    // Back button: first closes Now Playing, then Settings / an album page
    BackHandler(enabled = showSettings || detail != null) {
        if (showSettings) showSettings = false else closeDetail()
    }
    BackHandler(enabled = showNowPlaying) { showNowPlaying = false }

    val actions = remember(viewModel, player) {
        HomeActions(
            onPlay = { song, queue, source -> player.playQueue(queue, song, source) },
            onOpenSettings = { showSettings = true },
            onOpenDetail = { d -> openDetail(d) },
            onSongMenu = { song -> optionsSong = song },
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
                    AnimatedVisibility(
                        visible = playerState.song != null,
                        enter = expandVertically(tween(300)) + fadeIn(tween(300)),
                        exit = shrinkVertically(tween(250)) + fadeOut(tween(200))
                    ) {
                        MiniPlayer(player = player, onOpen = { showNowPlaying = true })
                    }
                    NavigationBar(containerColor = Color.Black.copy(alpha = 0.92f)) {
                        tabs.forEachIndexed { index, tab ->
                            val selected = index == selectedTab && !showSettings && detail == null
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    selectedTab = index
                                    showSettings = false
                                    detail = null
                                    detailTrail = emptyList()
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
                // the tab pages fade into each other
                Crossfade(
                    targetState = selectedTab,
                    animationSpec = tween(220),
                    label = "tabs"
                ) { tab ->
                    when (tab) {
                        0 -> HomeScreen(
                            state = state,
                            permissionGranted = granted,
                            onRequestPermission = { launcher.launch(permission) },
                            actions = actions,
                            filter = homeFilter,
                            onFilterChange = { filter ->
                                homeFilter = filter
                                scope.launch { homeListState.scrollToItem(0) }
                            },
                            listState = homeListState
                        )

                        1 -> SearchScreen(
                            state = state,
                            playingSongId = playerState.song?.id,
                            actions = actions,
                            onToggleLike = { id -> viewModel.toggleLike(id) },
                            onAddRecent = { viewModel.addRecentSearch(it) },
                            onRemoveRecent = { viewModel.removeRecentSearch(it) },
                            onBack = { selectedTab = 0 }
                        )
                        else -> Placeholder("Your Library")
                    }
                }

                // album / artist / playlist pages slide in over the page below
                val shownDetail = detail ?: lastDetail
                AnimatedVisibility(
                    visible = detail != null,
                    enter = pageEnter,
                    exit = pageExit
                ) {
                    if (shownDetail != null) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) { detectTapGestures { } }
                        ) {
                            // moving between pages (album -> artist -> album ...) slides too
                            AnimatedContent(
                                targetState = DetailPage(shownDetail, detailTrail.size),
                                contentKey = { it.detail },
                                transitionSpec = {
                                    val deeper = targetState.depth >= initialState.depth
                                    val enter = slideInHorizontally(
                                        tween(340, easing = FastOutSlowInEasing)
                                    ) { if (deeper) it / 3 else -it / 5 } + fadeIn(tween(260))
                                    val exit = slideOutHorizontally(
                                        tween(300, easing = FastOutSlowInEasing)
                                    ) { if (deeper) -it / 5 else it / 3 } + fadeOut(tween(240))
                                    (enter togetherWith exit).also {
                                        // going deeper: the new page lies on top; going back: the old one does
                                        it.targetContentZIndex = if (deeper) 1f else -1f
                                    }
                                },
                                label = "detailPages"
                            ) { page ->
                                val shown = page.detail
                                if (shown.kind == "Artist") {
                                    ArtistScreen(
                                        artistName = shown.title,
                                        allSongs = state.songs,
                                        playCounts = state.playCounts,
                                        liked = state.liked,
                                        playingSongId = playerState.song?.id,
                                        onBack = closeDetail,
                                        onPlay = { song, queue, source -> player.playQueue(queue, song, source) },
                                        onSongMenu = { song -> optionsSong = song },
                                        onToggleLike = { id -> viewModel.toggleLike(id) },
                                        onOpenDetail = openDetail
                                    )
                                } else {
                                    DetailScreen(
                                        detail = shown,
                                        onBack = closeDetail,
                                        onPlay = { song ->
                                            player.playQueue(
                                                shown.songs,
                                                song,
                                                PlaySource(shown.kind, shown.title)
                                            )
                                        },
                                        onSongMenu = { song -> optionsSong = song },
                                        onDeletePlaylist = { id ->
                                            viewModel.deletePlaylist(id)
                                            detail = null
                                            detailTrail = emptyList()
                                        },
                                        onSaveAiPlaylist = { playlist ->
                                            viewModel.saveAiPlaylist(playlist)
                                            Toast.makeText(context, "Saved to your playlists", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showSettings,
                    enter = pageEnter,
                    exit = pageExit
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) { detectTapGestures { } }
                    ) {
                        SettingsScreen(
                            initialKey = viewModel.apiKey,
                            initialModel = viewModel.model,
                            onSave = { key, model -> viewModel.saveSettings(key, model) },
                            onBack = { showSettings = false }
                        )
                    }
                }
            }
        }

        // The full-screen player slides up over everything
        AnimatedVisibility(
            visible = showNowPlaying && playerState.song != null,
            enter = slideInVertically(
                animationSpec = tween(380, easing = FastOutSlowInEasing),
                initialOffsetY = { it }
            ) + fadeIn(tween(220)),
            exit = slideOutVertically(
                animationSpec = tween(320, easing = FastOutSlowInEasing),
                targetOffsetY = { it }
            ) + fadeOut(tween(260))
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
                    onMenu = { song -> optionsSong = song },
                    onClose = { showNowPlaying = false }
                )
            }
        }
    }

    optionsSong?.let { song ->
        SongOptionsSheet(
            song = song,
            onDismiss = { optionsSong = null },
            onPlayNext = {
                player.playNext(song)
                optionsSong = null
            },
            onAddToQueue = {
                player.addToQueue(song)
                optionsSong = null
            },
            onAddToPlaylist = {
                menuSong = song
                optionsSong = null
            },
            onDetails = {
                detailsSong = song
                optionsSong = null
            },
            onDelete = {
                deleteSong = song
                optionsSong = null
            },
            // only for songs that really have an album
            onGoToAlbum = if (song.album.isNotBlank()) {
                {
                    val albumSongs = state.songs
                        .filter { it.album.isNotBlank() && it.albumId == song.albumId }
                        .sortedBy { it.track }
                    if (albumSongs.isNotEmpty()) {
                        openDetail(Detail(
                            kind = "Album",
                            title = song.album,
                            subtitle = dotted(albumArtist(albumSongs), "${albumSongs.size} songs"),
                            songs = albumSongs
                        ))
                        showSettings = false
                        showNowPlaying = false
                    }
                    optionsSong = null
                }
            } else {
                null
            }
        )
    }

    detailsSong?.let { song ->
        SongDetailsDialog(
            song = song,
            load = { viewModel.loadDetails(it) },
            onDismiss = { detailsSong = null }
        )
    }

    deleteSong?.let { song ->
        DeleteConfirmDialog(
            song = song,
            onConfirm = {
                deleteSong = null
                requestDelete(song)
            },
            onDismiss = { deleteSong = null }
        )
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

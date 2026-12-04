package com.sonix.player.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonix.player.data.AiPicks
import com.sonix.player.data.Album
import com.sonix.player.data.Artist
import com.sonix.player.data.Playlist
import com.sonix.player.data.Song
import com.sonix.player.playback.PlaySource
import com.sonix.player.ui.theme.SonixBackground
import com.sonix.player.ui.theme.SonixCard
import com.sonix.player.ui.theme.SonixGreen
import com.sonix.player.ui.theme.SonixTextSecondary
import java.util.Calendar

/** Everything the Home screen can ask the rest of the app to do. */
class HomeActions(
    val onPlay: (Song, List<Song>, PlaySource) -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenDetail: (Detail) -> Unit,
    val onSongMenu: (Song) -> Unit,
    val onCreatePlaylist: () -> Unit,
    val onRefreshPicks: () -> Unit
)

private val FILTERS = listOf("All", "Music", "Albums", "AudioBooks", "Artists", "Playlists")

/** One tile on Home: a song, an album or a playlist, each with its own label. */
private sealed interface Feature {
    val key: String
    val label: String
    val title: String
    val subtitle: String
    val cover: Song

    data class OfSong(val song: Song) : Feature {
        override val key = "s${song.id}"
        override val label = "Song"
        override val title = song.title
        override val subtitle = song.artist
        override val cover = song
    }

    data class OfAlbum(val album: Album) : Feature {
        override val key = "a${album.id}"
        override val label = "Album"
        override val title = album.name
        override val subtitle = album.artist
        override val cover = album.cover
    }

    data class OfPlaylist(val playlist: Playlist, override val cover: Song) : Feature {
        override val key = "p${playlist.id}"
        override val label = "Playlist"
        override val title = playlist.name
        override val subtitle = "${playlist.songIds.size} songs"
    }
}

@Composable
fun HomeScreen(
    state: HomeState,
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit,
    actions: HomeActions,
    filter: Int,
    onFilterChange: (Int) -> Unit,
    listState: LazyListState
) {

    val songs = state.songs
    val byId = remember(songs) { songs.associateBy { it.id } }
    val music = remember(songs) { songs.filter { !it.isAudiobook } }
    val audiobooks = remember(songs) { songs.filter { it.isAudiobook } }
    val albumSongs = remember(music) {
        music.filter { it.album.isNotBlank() }
            .groupBy { it.albumId }
            .mapValues { (_, list) -> list.sortedBy { it.track } }
    }
    val albums = remember(albumSongs) {
        albumSongs.map { (id, list) ->
            Album(id, list.first().album, albumArtist(list), list.first(), list.size)
        }
    }
    val albumById = remember(albums) { albums.associateBy { it.id } }
    // Every artist is listed on their own, and appears for every song their name is part of
    val artists = remember(music) {
        val names = LinkedHashMap<String, String>()          // lowercase -> name as first seen
        val bySong = LinkedHashMap<String, MutableList<Song>>()
        music.forEach { song ->
            song.artists.forEach { name ->
                val key = name.lowercase()
                names.getOrPut(key) { name }
                bySong.getOrPut(key) { mutableListOf() }.add(song)
            }
        }
        bySong.map { (key, list) -> Artist(names.getValue(key), list) }
            .sortedByDescending { it.songs.size }
    }

    val openAlbum = remember(albumSongs, actions) {
        { album: Album ->
            actions.onOpenDetail(
                Detail(
                    kind = "Album",
                    title = album.name,
                    subtitle = dotted(album.artist, "${album.trackCount} songs"),
                    songs = albumSongs[album.id].orEmpty()
                )
            )
        }
    }
    val openArtist = remember(actions) {
        { artist: Artist ->
            actions.onOpenDetail(
                Detail(
                    kind = "Artist",
                    title = artist.name,
                    subtitle = "${artist.songs.size} songs",
                    songs = artist.songs
                )
            )
        }
    }
    val openPlaylist = remember(byId, actions) {
        { playlist: Playlist ->
            val list = playlist.songIds.mapNotNull { byId[it] }
            actions.onOpenDetail(
                if (playlist.ai) {
                    Detail(
                        kind = "Playlist",
                        title = playlist.name,
                        subtitle = "Made for you · ${list.size} songs",
                        songs = list,
                        aiPlaylist = playlist
                    )
                } else {
                    Detail(
                        kind = "Playlist",
                        title = playlist.name,
                        subtitle = "${list.size} songs",
                        songs = list,
                        playlistId = if (playlist.id == LIKED_PLAYLIST_ID) null else playlist.id
                    )
                }
            )
        }
    }
    val openFeatureIn = remember(actions, openAlbum, openPlaylist) {
        { feature: Feature, queue: List<Song>, source: PlaySource ->
            when (feature) {
                is Feature.OfSong -> actions.onPlay(feature.song, queue, source)
                is Feature.OfAlbum -> openAlbum(feature.album)
                is Feature.OfPlaylist -> openPlaylist(feature.playlist)
            }
        }
    }

    val featured = remember(music, albums, state.playlists, state.playCounts, byId) {
        buildFeatured(music, albums, state.playlists, state.playCounts, byId)
    }
    val recent = remember(state.recentIds, byId) { state.recentIds.mapNotNull { byId[it] } }
    val picks = remember(state.ai.picks, albumById, byId) {
        buildPicks(state.ai.picks, albumById, byId)
    }
    val picksQueue = remember(picks) { picks.filterIsInstance<Feature.OfSong>().map { it.song } }
    val openFeatured = remember(openFeatureIn, music) {
        { feature: Feature -> openFeatureIn(feature, music, PlaySource("Home", "Featured")) }
    }
    val openPick = remember(openFeatureIn, picksQueue) {
        { feature: Feature -> openFeatureIn(feature, picksQueue, PlaySource("Home", "Picked for you")) }
    }

    // sliding when the filter chip changes (no fading)
    val slide = remember { SectionSlide() }
    val slideScope = rememberCoroutineScope()
    val changeFilter: (Int) -> Unit = { new ->
        if (new != filter) {
            slide.direction = if (new > filter) 1 else -1
            slideScope.launch(start = CoroutineStart.UNDISPATCHED) {
                slide.progress.snapTo(0f)
                slide.progress.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
            }
        }
        onFilterChange(new)
    }

    Box(Modifier.fillMaxSize().background(SonixBackground)) {
        // Spotify-style colour wash at the top
        Box(
            Modifier
                .fillMaxWidth()
                .height(320.dp)
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF1E4D34), SonixBackground))
                )
        )

        when {
            !permissionGranted -> PermissionPrompt(onRequestPermission)

            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = SonixGreen)
            }

            songs.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "No music found on this device",
                    color = SonixTextSecondary,
                    fontSize = 16.sp
                )
            }

            else -> CompositionLocalProvider(LocalSectionSlide provides slide) {
              LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
                item(key = "header") { Header(actions.onOpenSettings) }
                item(key = "chips") { FilterChips(filter, changeFilter) }

                when (filter) {
                    0 -> homeSections(featured, recent, picks, state, actions, openFeatured, openPick)
                    1 -> musicSection(music, actions)
                    2 -> albumsSection(albums, openAlbum)
                    3 -> audiobooksSection(audiobooks, actions)
                    4 -> artistsSection(artists, openArtist)
                    else -> playlistsSection(state.playlists, byId, actions, openPlaylist)
                }
              }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Which tiles go where
// ---------------------------------------------------------------------------------------------

private fun interleave(lists: List<List<Feature>>, max: Int): List<Feature> {
    val out = mutableListOf<Feature>()
    var i = 0
    while (out.size < max && lists.any { i < it.size }) {
        for (list in lists) {
            if (i < list.size && out.size < max) out.add(list[i])
        }
        i++
    }
    return out
}

/**
 * The artist shown under an album. If one or more artists are on EVERY track (like the
 * music director), show them. Otherwise it is "Various artists".
 */
fun albumArtist(list: List<Song>): String {
    if (list.all { it.artists.isEmpty() }) return ""
    if (list.size == 1) return list.first().artist
    val common = list
        .map { song -> song.artists.map { it.lowercase() }.toSet() }
        .reduce { acc, names -> acc intersect names }
    if (common.isEmpty()) return "Various artists"
    return list.first().artists
        .filter { it.lowercase() in common }
        .joinToString(", ")
}

/** Featured = a mix of songs, albums and playlists (most played songs first). */
private fun buildFeatured(
    music: List<Song>,
    albums: List<Album>,
    playlists: List<Playlist>,
    counts: Map<Long, Int>,
    byId: Map<Long, Song>
): List<Feature> {
    val playlistItems = playlists.mapNotNull { p ->
        p.songIds.firstNotNullOfOrNull { byId[it] }?.let { Feature.OfPlaylist(p, it) }
    }.take(2)
    val albumItems = albums.filter { it.trackCount >= 2 }
        .ifEmpty { albums }
        .take(3)
        .map { Feature.OfAlbum(it) }
    val songItems = music
        .sortedByDescending { counts[it.id] ?: 0 }
        .take(8)
        .map { Feature.OfSong(it) }

    return interleave(listOf(songItems, albumItems, playlistItems), 8)
}

/** Gemini's picks, resolved against the library. */
private fun buildPicks(
    picks: AiPicks?,
    albumById: Map<Long, Album>,
    byId: Map<Long, Song>
): List<Feature> {
    if (picks == null) return emptyList()
    val playlists = picks.playlists.mapNotNull { p ->
        p.songIds.firstNotNullOfOrNull { byId[it] }?.let { Feature.OfPlaylist(p, it) }
    }
    val albums = picks.albumIds.mapNotNull { albumById[it] }.map { Feature.OfAlbum(it) }
    val songs = picks.songIds.mapNotNull { byId[it] }
        .filter { !it.isAudiobook }
        .map { Feature.OfSong(it) }
    return interleave(listOf(playlists, albums, songs), 14)
}

// ---------------------------------------------------------------------------------------------
// Sections for each filter chip
// ---------------------------------------------------------------------------------------------

private fun LazyListScope.homeSections(
    featured: List<Feature>,
    recent: List<Song>,
    picks: List<Feature>,
    state: HomeState,
    actions: HomeActions,
    openFeatured: (Feature) -> Unit,
    openPick: (Feature) -> Unit
) {
    animatedItem(key = "t_featured") { SectionTitle("Featured") }
    animatedItem(key = "featured") { FeaturedGrid(featured, openFeatured) }

    animatedItem(key = "t_recent") { SectionTitle("Recent") }
    animatedItem(key = "recent") {
        if (recent.isEmpty()) {
            HintText("Songs you play will show up here.")
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                animatedItems(recent, key = { it.id }) { song ->
                    SongCard(song) { actions.onPlay(song, recent, PlaySource("Home", "Recent")) }
                }
            }
        }
    }

    animatedItem(key = "t_picks") {
        PicksTitle(
            hasKey = state.hasApiKey,
            loading = state.ai.loading,
            onRefresh = actions.onRefreshPicks
        )
    }
    animatedItem(key = "picks") { PicksBody(state, picks, openPick, actions) }
}

private fun LazyListScope.musicSection(music: List<Song>, actions: HomeActions) {
    if (music.isEmpty()) {
        animatedItem(key = "music_empty") { HintText("No music found. Tracks shorter than 20 minutes show up here.") }
        return
    }
    animatedItem(key = "music_top") { Spacer(Modifier.height(16.dp)) }
    animatedItems(music, key = { it.id }) { song ->
        SongRow(
            song = song,
            subtitle = song.artist,
            onClick = { actions.onPlay(song, music, PlaySource("Your library", "Music")) },
            onMenu = { actions.onSongMenu(song) }
        )
    }
}

private fun LazyListScope.albumsSection(albums: List<Album>, onOpen: (Album) -> Unit) {
    if (albums.isEmpty()) {
        animatedItem(key = "albums_empty") { HintText("No albums found yet.") }
        return
    }
    animatedItem(key = "albums_top") { Spacer(Modifier.height(12.dp)) }
    animatedItems(albums.chunked(2), key = { "al${it.first().id}" }) { pair ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            pair.forEach { album ->
                AlbumTile(album, Modifier.weight(1f)) { onOpen(album) }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

private fun LazyListScope.audiobooksSection(audiobooks: List<Song>, actions: HomeActions) {
    if (audiobooks.isEmpty()) {
        animatedItem(key = "books_empty") {
            HintText("No audiobooks found. Tracks longer than 20 minutes show up here.")
        }
        return
    }
    animatedItem(key = "books_top") { Spacer(Modifier.height(16.dp)) }
    animatedItems(audiobooks, key = { it.id }) { song ->
        SongRow(
            song = song,
            subtitle = songSubtitle(song),
            onClick = { actions.onPlay(song, audiobooks, PlaySource("Your library", "AudioBooks")) },
            onMenu = { actions.onSongMenu(song) }
        )
    }
}

private fun LazyListScope.artistsSection(artists: List<Artist>, onOpen: (Artist) -> Unit) {
    if (artists.isEmpty()) {
        animatedItem(key = "artists_empty") { HintText("No artists found yet.") }
        return
    }
    animatedItem(key = "artists_top") { Spacer(Modifier.height(16.dp)) }
    animatedItems(artists, key = { "ar${it.name}" }) { artist ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpen(artist) }
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Artwork(artist.cover, Modifier.size(56.dp), CircleShape)
            Column(Modifier.padding(start = 14.dp)) {
                Text(
                    text = artist.name,
                    color = Color.White,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Artist · ${artist.songs.size} songs",
                    color = SonixTextSecondary,
                    fontSize = 13.sp
                )
            }
        }
    }
}

private fun LazyListScope.playlistsSection(
    playlists: List<Playlist>,
    byId: Map<Long, Song>,
    actions: HomeActions,
    onOpen: (Playlist) -> Unit
) {
    animatedItem(key = "pl_top") { Spacer(Modifier.height(16.dp)) }
    animatedItem(key = "pl_create") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { actions.onCreatePlaylist() }
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(SonixCard),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    tint = SonixGreen,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text(
                text = "Create playlist",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 14.dp)
            )
        }
    }
    if (playlists.isEmpty()) {
        animatedItem(key = "pl_empty") {
            HintText("No playlists yet. Create one, then add songs with the three-dot menu.")
        }
    }
    animatedItems(playlists, key = { "pl${it.id}" }) { playlist ->
        val cover = playlist.songIds.firstNotNullOfOrNull { byId[it] }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpen(playlist) }
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (cover != null) {
                Artwork(cover, Modifier.size(56.dp), RoundedCornerShape(4.dp))
            } else {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(SonixCard),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = SonixTextSecondary
                    )
                }
            }
            Column(Modifier.padding(start = 14.dp)) {
                Text(
                    text = playlist.name,
                    color = Color.White,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Playlist · ${playlist.songIds.size} songs",
                    color = SonixTextSecondary,
                    fontSize = 13.sp
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Pieces
// ---------------------------------------------------------------------------------------------

private fun greeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        hour < 12 -> "Good morning"
        hour < 18 -> "Good afternoon"
        else -> "Good evening"
    }
}

@Composable
private fun Header(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = greeting(),
            color = Color.White,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onOpenSettings) {
            Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = "Settings",
                tint = Color.White,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun FilterChips(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FILTERS.forEachIndexed { index, label ->
            val isSelected = index == selected
            val chipColor by animateColorAsState(
                targetValue = if (isSelected) SonixGreen else SonixCard,
                animationSpec = tween(220),
                label = "chipColor"
            )
            val chipTextColor by animateColorAsState(
                targetValue = if (isSelected) Color.Black else Color.White,
                animationSpec = tween(220),
                label = "chipText"
            )
            Box(
                modifier = Modifier
                    .pressClickable(pressedScale = 0.93f) { onSelect(index) }
                    .clip(RoundedCornerShape(50))
                    .background(chipColor)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = label,
                    color = chipTextColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        color = Color.White,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 12.dp)
    )
}

@Composable
private fun HintText(text: String) {
    Text(
        text = text,
        color = SonixTextSecondary,
        fontSize = 14.sp,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun FeaturedGrid(features: List<Feature>, onClick: (Feature) -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        features.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { feature ->
                    FeaturedBox(feature, Modifier.weight(1f)) { onClick(feature) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun FeaturedBox(feature: Feature, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .pressClickable(pressedScale = 0.96f, onClick = onClick)
            .height(56.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(SonixCard.copy(alpha = 0.9f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(feature.cover, Modifier.size(56.dp), RoundedCornerShape(0.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = feature.title,
                color = Color.White,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            // The small label: Song, Album or Playlist
            Text(
                text = feature.label,
                color = SonixTextSecondary,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                letterSpacing = 0.4.sp
            )
        }
    }
}

@Composable
private fun SongCard(song: Song, onClick: () -> Unit) {
    Column(
        Modifier
            .pressClickable(pressedScale = 0.95f, onClick = onClick)
            .width(150.dp)
    ) {
        Artwork(song, Modifier.size(150.dp), RoundedCornerShape(8.dp))
        Text(
            text = song.title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp)
        )
        if (song.artist.isNotBlank()) {
            Text(
                text = song.artist,
                color = SonixTextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FeatureCard(feature: Feature, onClick: () -> Unit) {
    Column(
        Modifier
            .pressClickable(pressedScale = 0.95f, onClick = onClick)
            .width(150.dp)
    ) {
        Artwork(feature.cover, Modifier.size(150.dp), RoundedCornerShape(8.dp))
        Text(
            text = feature.title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            text = dotted(feature.label, feature.subtitle),
            color = SonixTextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AlbumTile(album: Album, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.pressClickable(pressedScale = 0.96f, onClick = onClick)) {
        Artwork(
            song = album.cover,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = RoundedCornerShape(8.dp)
        )
        Text(
            text = album.name,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            text = dotted(album.artist, "${album.trackCount} songs"),
            color = SonixTextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PicksTitle(hasKey: Boolean, loading: Boolean, onRefresh: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Picked for you",
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        if (hasKey) {
            if (loading) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = SonixGreen,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh picks",
                        tint = SonixTextSecondary
                    )
                }
            }
        } else {
            Spacer(Modifier.height(48.dp))
        }
    }
}

@Composable
private fun PicksBody(
    state: HomeState,
    picks: List<Feature>,
    openFeature: (Feature) -> Unit,
    actions: HomeActions
) {
    val error = state.ai.error
    when {
        !state.hasApiKey -> InfoCard(
            title = "Music picked for you",
            body = "Add your Gemini API key in Settings and Sonix will suggest songs, albums and playlists based on what you listen to.",
            button = "Open Settings",
            onClick = actions.onOpenSettings
        )

        picks.isEmpty() && error != null -> InfoCard(
            title = "Couldn't get your picks",
            body = error,
            button = "Try again",
            onClick = actions.onRefreshPicks
        )

        picks.isEmpty() -> HintText("Finding music you'll love…")

        else -> Column {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                animatedItems(picks, key = { it.key }, slide = false) { feature ->
                    FeatureCard(feature) { openFeature(feature) }
                }
            }
            if (error != null) HintText(error)
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String, button: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SonixCard)
            .padding(16.dp)
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = body,
            color = SonixTextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = SonixGreen,
                contentColor = Color.Black
            )
        ) {
            Text(button, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PermissionPrompt(onRequest: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Let Sonix find your music",
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = "We need access to the audio files on your phone to show your library.",
            color = SonixTextSecondary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(SonixGreen)
                .clickable { onRequest() }
                .padding(horizontal = 32.dp, vertical = 12.dp)
        ) {
            Text(
                text = "Allow access",
                color = Color.Black,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
    }
}

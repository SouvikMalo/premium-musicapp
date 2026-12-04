package com.sonix.player.ui

import android.util.Size
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonix.player.data.Album
import com.sonix.player.data.Song
import com.sonix.player.playback.PlaySource
import com.sonix.player.ui.theme.SonixBackground
import com.sonix.player.ui.theme.SonixGreen
import com.sonix.player.ui.theme.SonixTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SONGS_SHOWN = 6
private const val ALBUMS_SHOWN = 3

private class AlbumEntry(val album: Album, val songs: List<Song>, val byArtist: Int)
private class RelatedArtist(val name: String, val songs: List<Song>, val together: Int)
private class ArtistPage(
    val songs: List<Song>,
    val albums: List<AlbumEntry>,
    val related: List<RelatedArtist>
)

/** Everything on the artist page, worked out from the songs on the phone. */
private fun buildArtistPage(name: String, all: List<Song>, counts: Map<Long, Int>): ArtistPage {
    val key = name.lowercase()
    val music = all.filter { !it.isAudiobook }

    // the artist's songs, most played first
    val mine = music
        .filter { song -> song.artists.any { it.lowercase() == key } }
        .sortedWith(compareByDescending<Song> { counts[it.id] ?: 0 }.thenBy { it.title.lowercase() })
    val mineIds = mine.mapTo(HashSet()) { it.id }

    // every album that has at least one song by the artist
    val albums = music
        .filter { it.album.isNotBlank() }
        .groupBy { it.albumId }
        .filter { (_, list) -> list.any { it.id in mineIds } }
        .map { (id, list) ->
            val sorted = list.sortedBy { it.track }
            AlbumEntry(
                album = Album(id, sorted.first().album, albumArtist(sorted), sorted.first(), sorted.size),
                songs = sorted,
                byArtist = list.count { it.id in mineIds }
            )
        }
        .sortedWith(compareByDescending<AlbumEntry> { it.byArtist }.thenBy { it.album.name.lowercase() })

    // everyone who is credited on a song together with the artist
    val together = HashMap<String, Int>()
    val names = HashMap<String, String>()
    mine.forEach { song ->
        song.artists.forEach { n ->
            val k = n.lowercase()
            if (k != key) {
                together[k] = (together[k] ?: 0) + 1
                names.getOrPut(k) { n }
            }
        }
    }
    val theirSongs = HashMap<String, MutableList<Song>>()
    music.forEach { song ->
        song.artists.forEach { n ->
            val k = n.lowercase()
            if (k in together) theirSongs.getOrPut(k) { mutableListOf() }.add(song)
        }
    }
    val related = together.entries
        .sortedWith(
            compareByDescending<Map.Entry<String, Int>> { it.value }
                .thenBy { names.getValue(it.key).lowercase() }
        )
        .mapNotNull { entry ->
            val list = theirSongs[entry.key] ?: return@mapNotNull null
            RelatedArtist(names.getValue(entry.key), list, entry.value)
        }

    return ArtistPage(mine, albums, related)
}

/**
 * The artist page: big cover, the artist's Musics, the Albums they are on, and the
 * Related artists they made songs with. Everything comes from the files on the phone.
 */
@Composable
fun ArtistScreen(
    artistName: String,
    allSongs: List<Song>,
    playCounts: Map<Long, Int>,
    liked: Set<Long>,
    playingSongId: Long?,
    onBack: () -> Unit,
    onPlay: (Song, List<Song>, PlaySource) -> Unit,
    onSongMenu: (Song) -> Unit,
    onToggleLike: (Long) -> Unit,
    onOpenDetail: (Detail) -> Unit
) {
    val page = remember(artistName, allSongs, playCounts) { buildArtistPage(artistName, allSongs, playCounts) }
    val source = PlaySource("Artist", artistName)

    var songsExpanded by rememberSaveable(artistName) { mutableStateOf(false) }
    var albumsExpanded by rememberSaveable(artistName) { mutableStateOf(false) }

    val shownSongs = if (songsExpanded) page.songs else page.songs.take(SONGS_SHOWN)
    val shownAlbums = if (albumsExpanded) page.albums else page.albums.take(ALBUMS_SHOWN)

    Box(
        Modifier
            .fillMaxSize()
            .background(SonixBackground)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            // ---------- big cover with the name ----------
            item(key = "hero") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                ) {
                    HeroImage(
                        candidates = remember(page) { page.songs.distinctBy { it.albumId } },
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.40f),
                                    0.25f to Color.Transparent,
                                    0.55f to Color.Transparent,
                                    1f to SonixBackground
                                )
                            )
                    )
                    Text(
                        text = artistName,
                        color = Color.White,
                        fontSize = 38.sp,
                        lineHeight = 44.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                    )
                }
            }

            // ---------- song count, shuffle, play ----------
            item(key = "actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dotted(
                            "${page.songs.size} songs",
                            if (page.albums.isNotEmpty()) "${page.albums.size} albums" else ""
                        ),
                        color = SonixTextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            if (page.songs.isNotEmpty()) {
                                val queue = page.songs.shuffled()
                                onPlay(queue.first(), queue, source)
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = "Shuffle",
                            tint = SonixGreen,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .pressClickable(pressedScale = 0.92f) {
                                page.songs.firstOrNull()?.let { onPlay(it, page.songs, source) }
                            }
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(SonixGreen),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.Black,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }

            // ---------- Musics ----------
            if (page.songs.isNotEmpty()) {
                item(key = "t_musics") { SectionTitle("Musics") }
                itemsIndexed(shownSongs, key = { _, song -> "m${song.id}" }) { i, song ->
                    MusicRow(
                        number = i + 1,
                        song = song,
                        playing = song.id == playingSongId,
                        liked = song.id in liked,
                        onClick = { onPlay(song, page.songs, source) },
                        onToggleLike = { onToggleLike(song.id) },
                        onMenu = { onSongMenu(song) }
                    )
                }
                if (page.songs.size > SONGS_SHOWN) {
                    item(key = "more_musics") {
                        PillButton(if (songsExpanded) "Show less" else "See more") {
                            songsExpanded = !songsExpanded
                        }
                    }
                }
            }

            // ---------- Albums ----------
            if (page.albums.isNotEmpty()) {
                item(key = "t_albums") { SectionTitle("Albums") }
                items(shownAlbums, key = { "al${it.album.id}" }) { entry ->
                    AlbumRow(entry) {
                        onOpenDetail(
                            Detail(
                                kind = "Album",
                                title = entry.album.name,
                                subtitle = dotted(entry.album.artist, "${entry.songs.size} songs"),
                                songs = entry.songs
                            )
                        )
                    }
                }
                if (page.albums.size > ALBUMS_SHOWN) {
                    item(key = "more_albums") {
                        PillButton(if (albumsExpanded) "Show less" else "See all albums") {
                            albumsExpanded = !albumsExpanded
                        }
                    }
                }
            }

            // ---------- Related artists ----------
            if (page.related.isNotEmpty()) {
                item(key = "t_related") { SectionTitle("Related artists") }
                item(key = "related") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(page.related, key = { it.name.lowercase() }) { artist ->
                            RelatedArtistCard(artist) {
                                onOpenDetail(
                                    Detail(
                                        kind = "Artist",
                                        title = artist.name,
                                        subtitle = "${artist.songs.size} songs",
                                        songs = artist.songs
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        // back button stays on top while the page scrolls
        Box(
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = 12.dp, top = 8.dp)
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Color.White
            )
        }
    }
}

/** The big picture at the top: the first cover that has real artwork, in higher quality. */
@Composable
private fun HeroImage(candidates: List<Song>, modifier: Modifier) {
    val context = LocalContext.current
    var bitmap by remember(candidates.firstOrNull()?.id) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(candidates) {
        bitmap = withContext(Dispatchers.IO) {
            var found: ImageBitmap? = null
            for (song in candidates.take(8)) {
                found = try {
                    context.contentResolver
                        .loadThumbnail(song.uri, Size(900, 900), null)
                        .asImageBitmap()
                } catch (e: Exception) {
                    null
                }
                if (found != null) break
            }
            found
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (bitmap != null) 1f else 0f,
        animationSpec = tween(300),
        label = "heroAlpha"
    )

    Box(modifier) {
        val art = bitmap
        if (art == null) {
            // no artwork at all: the coloured placeholder
            candidates.firstOrNull()?.let { Artwork(it, Modifier.fillMaxSize(), RectangleShape) }
        } else {
            Image(
                bitmap = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { this.alpha = alpha }
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)
    )
}

@Composable
private fun MusicRow(
    number: Int,
    song: Song,
    playing: Boolean,
    liked: Boolean,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    onMenu: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = number.toString(),
            color = if (playing) SonixGreen else SonixTextSecondary,
            fontSize = 14.sp,
            modifier = Modifier.width(26.dp)
        )
        Artwork(song, Modifier.size(52.dp), RoundedCornerShape(4.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp)
        ) {
            Text(
                text = song.title,
                color = if (playing) SonixGreen else Color.White,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // the album, only when the song really has one in its tags
            if (song.album.isNotBlank()) {
                Text(
                    text = song.album,
                    color = SonixTextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        AddCheckButton(liked = liked, onClick = onToggleLike)
        IconButton(onClick = onMenu) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = "More",
                tint = Color.White
            )
        }
    }
}

@Composable
private fun AlbumRow(entry: AlbumEntry, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(entry.album.cover, Modifier.size(88.dp), RoundedCornerShape(4.dp))
        Column(Modifier.padding(start = 16.dp)) {
            Text(
                text = entry.album.name,
                color = Color.White,
                fontSize = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Album • ${entry.songs.size} songs",
                color = SonixTextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun RelatedArtistCard(artist: RelatedArtist, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(140.dp)
            .pressClickable(pressedScale = 0.96f, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Artwork(artist.songs.first(), Modifier.size(140.dp), CircleShape)
        Text(
            text = artist.name,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp)
        )
        Text(
            text = if (artist.together == 1) "1 song together" else "${artist.together} songs together",
            color = SonixTextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
    }
}

/** The outlined round button, like "See discography". */
@Composable
private fun PillButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .pressClickable(pressedScale = 0.95f, onClick = onClick)
                .clip(RoundedCornerShape(50))
                .border(1.dp, Color(0xFF7A7A7A), RoundedCornerShape(50))
                .padding(horizontal = 18.dp, vertical = 9.dp)
        )
    }
}

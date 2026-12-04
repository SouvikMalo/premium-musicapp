package com.sonix.player.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonix.player.data.Album
import com.sonix.player.data.Artist
import com.sonix.player.data.Playlist
import com.sonix.player.data.RecentSearch
import com.sonix.player.data.Song
import com.sonix.player.playback.PlaySource
import com.sonix.player.ui.theme.SonixBackground
import com.sonix.player.ui.theme.SonixGreen
import com.sonix.player.ui.theme.SonixTextSecondary
import java.text.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val FieldColor = Color(0xFF2A2A2A)
private val IconGray = Color(0xFFB3B3B3)

// ---------------------------------------------------------------------------------------------
// Matching
// ---------------------------------------------------------------------------------------------

private val ACCENTS = Regex("\\p{InCombiningDiacriticalMarks}+")

/** Lowercase and without accents, so "Beyoncé" is found by typing "beyonce". */
private fun fold(s: String): String =
    ACCENTS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase()

/** 0 = no match. Higher is a better match. */
private fun textScore(text: String, q: String, tokens: List<String>): Int {
    if (text.isEmpty()) return 0
    if (text == q) return 100
    if (text.startsWith(q)) return 85
    var from = 0
    var first = -1
    while (true) {
        val at = text.indexOf(q, from)
        if (at < 0) break
        if (first < 0) first = at
        if (at == 0 || !text[at - 1].isLetterOrDigit()) return 70     // start of a word
        from = at + 1
    }
    if (first >= 0) return 55
    if (tokens.size > 1 && tokens.all { text.contains(it) }) return 40
    return 0
}

private sealed interface Hit {
    data class OfSong(val song: Song) : Hit
    data class OfAlbum(val album: Album, val songs: List<Song>) : Hit
    data class OfArtist(val artist: Artist) : Hit
    data class OfPlaylist(val playlist: Playlist, val songs: List<Song>) : Hit
}

private val Hit.key: String
    get() = when (this) {
        is Hit.OfSong -> "s${song.id}"
        is Hit.OfAlbum -> "a${album.id}"
        is Hit.OfArtist -> "r${artist.name.lowercase()}"
        is Hit.OfPlaylist -> "p${playlist.id}"
    }

private fun Hit.toRecent(): RecentSearch = when (this) {
    is Hit.OfSong -> RecentSearch("song", song.id.toString())
    is Hit.OfAlbum -> RecentSearch("album", album.id.toString())
    is Hit.OfArtist -> RecentSearch("artist", artist.name.lowercase())
    is Hit.OfPlaylist -> RecentSearch("playlist", playlist.id)
}

private fun Hit.cover(): Song = when (this) {
    is Hit.OfSong -> song
    is Hit.OfAlbum -> album.cover
    is Hit.OfArtist -> artist.cover
    is Hit.OfPlaylist -> songs.first()
}

private fun bulleted(vararg parts: String): String =
    parts.filter { it.isNotBlank() }.joinToString(" • ")

private fun Hit.subtitle(): String = when (this) {
    is Hit.OfSong -> bulleted(if (song.isAudiobook) "Audiobook" else "Song", song.artist)
    is Hit.OfAlbum -> bulleted("Album", album.artist)
    is Hit.OfArtist -> "Artist"
    is Hit.OfPlaylist -> "Playlist"
}

private class Scored(val score: Int, val rank: Int, val name: String, val hit: Hit)

private class SongKey(val song: Song, val title: String, val artist: String, val album: String)

/** Everything searchable, prepared once off the main thread. */
private class SearchIndex(songs: List<Song>, userPlaylists: List<Playlist>) {

    val byId: Map<Long, Song> = songs.associateBy { it.id }
    private val songKeys = songs.map { SongKey(it, fold(it.title), fold(it.artist), fold(it.album)) }

    private val music = songs.filter { !it.isAudiobook }
    val albumSongs: Map<Long, List<Song>> = music
        .filter { it.album.isNotBlank() }
        .groupBy { it.albumId }
        .mapValues { (_, list) -> list.sortedBy { it.track } }
    private val albums: List<Album> = albumSongs.map { (id, list) ->
        Album(id, list.first().album, albumArtist(list), list.first(), list.size)
    }
    private val albumById = albums.associateBy { it.id }
    private val albumKeys = albums.map { Triple(it, fold(it.name), fold(it.artist)) }

    private val artists: List<Artist> = run {
        val names = LinkedHashMap<String, String>()
        val bySong = LinkedHashMap<String, MutableList<Song>>()
        music.forEach { song ->
            song.artists.forEach { name ->
                val key = name.lowercase()
                names.getOrPut(key) { name }
                bySong.getOrPut(key) { mutableListOf() }.add(song)
            }
        }
        bySong.map { (key, list) -> Artist(names.getValue(key), list) }
    }
    private val artistByKey = artists.associateBy { it.name.lowercase() }
    private val artistKeys = artists.map { it to fold(it.name) }

    private val playlists: List<Pair<Playlist, List<Song>>> = userPlaylists
        .filter { !it.ai }
        .mapNotNull { p ->
            val list = p.songIds.mapNotNull { byId[it] }
            if (list.isEmpty()) null else p to list
        }
    private val playlistById = playlists.associateBy { it.first.id }
    private val playlistKeys = playlists.map { it to fold(it.first.name) }

    fun resolve(r: RecentSearch): Hit? = when (r.type) {
        "song" -> r.key.toLongOrNull()?.let { byId[it] }?.let { Hit.OfSong(it) }
        "album" -> r.key.toLongOrNull()?.let { id ->
            albumById[id]?.let { Hit.OfAlbum(it, albumSongs[id].orEmpty()) }
        }
        "artist" -> artistByKey[r.key]?.let { Hit.OfArtist(it) }
        "playlist" -> playlistById[r.key]?.let { (p, list) -> Hit.OfPlaylist(p, list) }
        else -> null
    }

    fun search(raw: String): List<Hit> {
        val q = fold(raw.trim())
        if (q.isEmpty()) return emptyList()
        val tokens = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val out = ArrayList<Scored>()

        songKeys.forEach { k ->
            val own = textScore(k.title, q, tokens)
            val related = maxOf(textScore(k.artist, q, tokens), textScore(k.album, q, tokens)) * 45 / 100
            val score = maxOf(own, related)
            if (score > 0) out.add(Scored(score, 0, k.song.title.lowercase(), Hit.OfSong(k.song)))
        }
        artistKeys.forEach { (artist, name) ->
            val score = textScore(name, q, tokens)
            if (score > 0) out.add(Scored(score, 1, name, Hit.OfArtist(artist)))
        }
        albumKeys.forEach { (album, name, artistName) ->
            val score = maxOf(textScore(name, q, tokens) * 9 / 10, textScore(artistName, q, tokens) * 3 / 10)
            if (score > 0) {
                out.add(Scored(score, 2, name, Hit.OfAlbum(album, albumSongs[album.id].orEmpty())))
            }
        }
        playlistKeys.forEach { (pair, name) ->
            val score = textScore(name, q, tokens)
            if (score > 0) out.add(Scored(score, 3, name, Hit.OfPlaylist(pair.first, pair.second)))
        }

        return out
            .sortedWith(
                compareByDescending<Scored> { it.score }
                    .thenBy { it.rank }
                    .thenBy { it.name }
            )
            .take(80)
            .map { it.hit }
    }
}

// ---------------------------------------------------------------------------------------------
// Screen
// ---------------------------------------------------------------------------------------------

@Composable
fun SearchScreen(
    state: HomeState,
    playingSongId: Long?,
    actions: HomeActions,
    onToggleLike: (Long) -> Unit,
    onAddRecent: (RecentSearch) -> Unit,
    onRemoveRecent: (RecentSearch) -> Unit,
    onBack: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()

    val index by produceState<SearchIndex?>(null, state.songs, state.playlists) {
        value = withContext(Dispatchers.Default) { SearchIndex(state.songs, state.playlists) }
    }

    var hits by remember { mutableStateOf<List<Hit>>(emptyList()) }
    var hitsFor by remember { mutableStateOf("") }
    LaunchedEffect(query, index) {
        val idx = index
        val q = query.trim()
        if (idx == null || q.isEmpty()) {
            hits = emptyList()
            hitsFor = ""
        } else {
            delay(120) // wait for a pause in typing
            hits = withContext(Dispatchers.Default) { idx.search(q) }
            hitsFor = q
        }
    }

    // the keyboard opens right away, like in the picture
    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (e: Exception) {
            // not attached yet, the user can tap the field
        }
    }
    LaunchedEffect(query) { listState.scrollToItem(0) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { if (it) keyboard?.hide() }
    }

    val playingSong = playingSongId?.let { index?.byId?.get(it) }
    fun isPlaying(hit: Hit): Boolean {
        val p = playingSong ?: return false
        return when (hit) {
            is Hit.OfSong -> hit.song.id == p.id
            is Hit.OfAlbum -> p.album.isNotBlank() && p.albumId == hit.album.id
            is Hit.OfArtist -> p.artists.any { it.lowercase() == hit.artist.name.lowercase() }
            is Hit.OfPlaylist -> false
        }
    }

    val open: (Hit, List<Song>) -> Unit = { hit, queue ->
        onAddRecent(hit.toRecent())
        focusManager.clearFocus()
        when (hit) {
            is Hit.OfSong -> actions.onPlay(
                hit.song,
                queue,
                PlaySource("Search", query.trim().ifEmpty { "Recents" })
            )

            is Hit.OfAlbum -> actions.onOpenDetail(
                Detail(
                    kind = "Album",
                    title = hit.album.name,
                    subtitle = dotted(hit.album.artist, "${hit.songs.size} songs"),
                    songs = hit.songs
                )
            )

            is Hit.OfArtist -> actions.onOpenDetail(
                Detail(
                    kind = "Artist",
                    title = hit.artist.name,
                    subtitle = "${hit.artist.songs.size} songs",
                    songs = hit.artist.songs
                )
            )

            is Hit.OfPlaylist -> actions.onOpenDetail(
                Detail(
                    kind = "Playlist",
                    title = hit.playlist.name,
                    subtitle = "${hit.songs.size} songs",
                    songs = hit.songs,
                    playlistId = if (hit.playlist.id == LIKED_PLAYLIST_ID) null else hit.playlist.id
                )
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SonixBackground)
            .statusBarsPadding()
    ) {
        // ---------- back arrow + search field ----------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(start = 4.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                focusManager.clearFocus()
                onBack()
            }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(FieldColor)
                    .padding(start = 14.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 16.sp),
                    cursorBrush = SolidColor(SonixGreen),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "What do you want to listen to?",
                                    color = SonixTextSecondary,
                                    fontSize = 16.sp,
                                    maxLines = 1
                                )
                            }
                            inner()
                        }
                    }
                )
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF9A9A9A))
                            .clickable { query = "" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Clear",
                            tint = FieldColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        // ---------- recents or results ----------
        val searching = query.isNotBlank()
        val recents = remember(state.recentSearches, index) {
            val idx = index
            if (idx == null) emptyList() else state.recentSearches.mapNotNull { r ->
                idx.resolve(r)?.let { r to it }
            }
        }
        val songQueue = remember(hits) { hits.filterIsInstance<Hit.OfSong>().map { it.song } }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            when {
                state.songs.isEmpty() -> item(key = "empty_library") {
                    Message("Your music will show up here", "Allow access to your audio files to search them.")
                }

                !searching && recents.isEmpty() -> item(key = "empty_recents") {
                    Message("Play what you love", "Search for songs, albums and artists on your device.")
                }

                !searching -> {
                    item(key = "recents_title") {
                        Text(
                            text = "Recents",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 10.dp)
                        )
                    }
                    items(recents, key = { (r, _) -> "rec_${r.type}_${r.key}" }) { (recent, hit) ->
                        Box(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)) {
                            HitRow(
                                hit = hit,
                                playing = isPlaying(hit),
                                onClick = { open(hit, listOfNotNull((hit as? Hit.OfSong)?.song)) }
                            ) {
                                if (hit is Hit.OfSong) {
                                    AddCheckButton(hit.song.id in state.liked) { onToggleLike(hit.song.id) }
                                }
                                IconButton(onClick = { onRemoveRecent(recent) }) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Remove from recents",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                hitsFor == query.trim() && hits.isEmpty() -> item(key = "no_results") {
                    Message(
                        "Couldn't find \"${query.trim()}\"",
                        "Check the spelling or try a different word."
                    )
                }

                else -> items(hits, key = { it.key }) { hit ->
                    HitRow(
                        hit = hit,
                        playing = isPlaying(hit),
                        onClick = { open(hit, songQueue) }
                    ) {
                        if (hit is Hit.OfSong) {
                            IconButton(onClick = { actions.onSongMenu(hit.song) }) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "More",
                                    tint = Color.White
                                )
                            }
                            AddCheckButton(hit.song.id in state.liked) { onToggleLike(hit.song.id) }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Pieces
// ---------------------------------------------------------------------------------------------

@Composable
private fun HitRow(
    hit: Hit,
    playing: Boolean,
    onClick: () -> Unit,
    trailing: @Composable RowScope.() -> Unit
) {
    val title = when (hit) {
        is Hit.OfSong -> hit.song.title
        is Hit.OfAlbum -> hit.album.name
        is Hit.OfArtist -> hit.artist.name
        is Hit.OfPlaylist -> hit.playlist.name
    }
    val round = hit is Hit.OfArtist

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(
            song = hit.cover(),
            modifier = Modifier.size(52.dp),
            shape = if (round) CircleShape else RoundedCornerShape(4.dp)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = if (playing) SonixGreen else Color.White,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (round) VerifiedBadge()
            }
            Text(
                text = hit.subtitle(),
                color = SonixTextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        trailing()
    }
}

/** The small green tick next to artist names. */
@Composable
private fun VerifiedBadge() {
    Box(
        modifier = Modifier
            .padding(start = 6.dp)
            .size(15.dp)
            .clip(CircleShape)
            .background(SonixGreen),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = null,
            tint = Color.Black,
            modifier = Modifier.size(10.dp)
        )
    }
}

/** "+" turns into a green check once the song is in Liked Songs. */
@Composable
internal fun AddCheckButton(liked: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .pressClickable(pressedScale = 0.85f, onClick = onClick)
            .size(48.dp),
        contentAlignment = Alignment.Center
    ) {
        Crossfade(targetState = liked, animationSpec = tween(160), label = "likeButton") { on ->
            if (on) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(SonixGreen),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Remove from Liked Songs",
                        tint = Color.Black,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .border(1.5.dp, IconGray, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Add to Liked Songs",
                        tint = IconGray,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun Message(title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = body,
            color = SonixTextSecondary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

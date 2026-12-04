package com.sonix.player.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sonix.player.data.AiPicks
import com.sonix.player.data.AppStore
import com.sonix.player.data.MusicRepository
import com.sonix.player.data.Playlist
import com.sonix.player.data.RecentSearch
import com.sonix.player.data.Recommender
import com.sonix.player.data.Song
import com.sonix.player.data.SongDetails
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The playlist the "+" button on Now Playing saves songs into. */
const val LIKED_PLAYLIST_ID = "liked_songs"

data class AiState(
    val loading: Boolean = false,
    val picks: AiPicks? = null,
    val error: String? = null
)

data class HomeState(
    val songs: List<Song> = emptyList(),
    val loading: Boolean = true,
    val recentIds: List<Long> = emptyList(),
    val playCounts: Map<Long, Int> = emptyMap(),
    val playlists: List<Playlist> = emptyList(),
    val hasApiKey: Boolean = false,
    val liked: Set<Long> = emptySet(),
    val recentSearches: List<RecentSearch> = emptyList(),
    val ai: AiState = AiState()
)

class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = MusicRepository(app)
    private val store = AppStore(app)

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<HomeState> = _state

    private fun initialState(): HomeState {
        var playlists = store.loadPlaylists()

        // Older versions kept liked songs in a separate list. Move them into the playlist.
        val old = store.loadLiked()
        if (old.isNotEmpty()) {
            if (playlists.none { it.id == LIKED_PLAYLIST_ID }) {
                playlists = listOf(
                    Playlist(LIKED_PLAYLIST_ID, "Liked Songs", old.toList().reversed())
                ) + playlists
                store.savePlaylists(playlists)
            }
            store.saveLiked(emptySet())
        }

        return HomeState(
            hasApiKey = store.apiKey.isNotBlank(),
            playlists = playlists,
            liked = likedIds(playlists),
            recentSearches = store.loadRecentSearches()
        )
    }

    private fun likedIds(playlists: List<Playlist>): Set<Long> =
        playlists.firstOrNull { it.id == LIKED_PLAYLIST_ID }?.songIds?.toSet() ?: emptySet()

    val apiKey: String get() = store.apiKey
    val model: String get() = store.model

    fun load() {
        viewModelScope.launch {
            // only show the big spinner the very first time
            _state.update { it.copy(loading = it.songs.isEmpty()) }

            val songs = repository.loadSongs()
            val existing = songs.mapTo(HashSet()) { it.id }
            val history = store.loadHistory().filter { it in existing }
            val counts = history.groupingBy { it }.eachCount()
            val recent = history.asReversed().distinct().take(RECENT_COUNT)

            _state.update {
                it.copy(songs = songs, loading = false, recentIds = recent, playCounts = counts)
            }
            refreshPicks(force = false)
        }
    }

    suspend fun loadDetails(song: Song): SongDetails = repository.loadDetails(song)

    /** After a file was deleted from the phone: clean up playlists and reload the library. */
    fun onSongDeleted(song: Song) {
        updatePlaylists(_state.value.playlists.map { it.copy(songIds = it.songIds - song.id) })
        load()
    }

    /** Called whenever a song is tapped. Real playback gets attached here in the next step. */
    fun recordPlay(song: Song) {
        store.addPlay(song.id)
        _state.update { s ->
            s.copy(
                recentIds = (listOf(song.id) + s.recentIds.filter { it != song.id }).take(RECENT_COUNT),
                playCounts = s.playCounts + (song.id to ((s.playCounts[song.id] ?: 0) + 1))
            )
        }
    }

    // ---------- liked songs ----------

    /**
     * The "+" / green check on Now Playing. The first time, it creates the "Liked Songs"
     * playlist. After that it adds the song there (newest first), or removes it.
     */
    fun toggleLike(songId: Long) {
        val playlists = _state.value.playlists
        val liked = playlists.firstOrNull { it.id == LIKED_PLAYLIST_ID }

        val updated = if (liked == null) {
            listOf(Playlist(LIKED_PLAYLIST_ID, "Liked Songs", listOf(songId))) + playlists
        } else {
            playlists.map {
                when {
                    it.id != LIKED_PLAYLIST_ID -> it
                    songId in it.songIds -> it.copy(songIds = it.songIds - songId)
                    else -> it.copy(songIds = listOf(songId) + it.songIds)
                }
            }
        }
        updatePlaylists(updated)
    }

    // ---------- recent searches ----------

    fun addRecentSearch(item: RecentSearch) {
        val list = (listOf(item) + _state.value.recentSearches.filter { it != item }).take(30)
        store.saveRecentSearches(list)
        _state.update { it.copy(recentSearches = list) }
    }

    fun removeRecentSearch(item: RecentSearch) {
        val list = _state.value.recentSearches.filter { it != item }
        store.saveRecentSearches(list)
        _state.update { it.copy(recentSearches = list) }
    }

    // ---------- playlists ----------

    fun createPlaylist(name: String, firstSongId: Long?) {
        val clean = name.trim().take(40)
        if (clean.isEmpty()) return
        val playlist = Playlist(
            id = UUID.randomUUID().toString(),
            name = clean,
            songIds = listOfNotNull(firstSongId)
        )
        updatePlaylists(_state.value.playlists + playlist)
    }

    fun addToPlaylist(playlistId: String, songId: Long) {
        updatePlaylists(
            _state.value.playlists.map {
                if (it.id == playlistId && songId !in it.songIds) {
                    // Liked Songs shows the newest first, other playlists add at the end
                    if (it.id == LIKED_PLAYLIST_ID) {
                        it.copy(songIds = listOf(songId) + it.songIds)
                    } else {
                        it.copy(songIds = it.songIds + songId)
                    }
                } else {
                    it
                }
            }
        )
    }

    fun deletePlaylist(playlistId: String) {
        updatePlaylists(_state.value.playlists.filter { it.id != playlistId })
    }

    /** Turns one of Gemini's suggested mixes into a normal playlist the user owns. */
    fun saveAiPlaylist(playlist: Playlist) {
        updatePlaylists(
            _state.value.playlists + Playlist(
                id = UUID.randomUUID().toString(),
                name = playlist.name,
                songIds = playlist.songIds
            )
        )
    }

    private fun updatePlaylists(list: List<Playlist>) {
        store.savePlaylists(list)
        _state.update { it.copy(playlists = list, liked = likedIds(list)) }
    }

    // ---------- settings + AI picks ----------

    fun saveSettings(key: String, model: String) {
        val newKey = key.trim()
        store.apiKey = newKey
        store.model = model
        _state.update { it.copy(hasApiKey = newKey.isNotBlank()) }
        if (newKey.isBlank()) {
            store.clearPicks()
            _state.update { it.copy(ai = AiState()) }
        } else {
            refreshPicks(force = true)
        }
    }

    fun refreshPicks(force: Boolean) {
        val key = store.apiKey
        val current = _state.value
        if (key.isBlank() || current.songs.isEmpty() || current.ai.loading) return

        val cached = store.loadPicks()
        if (!force && cached != null &&
            System.currentTimeMillis() - cached.time < PICKS_MAX_AGE_MS
        ) {
            _state.update { it.copy(ai = AiState(picks = cached.picks)) }
            return
        }

        val previous = current.ai.picks ?: cached?.picks
        _state.update { it.copy(ai = AiState(loading = true, picks = previous)) }

        viewModelScope.launch {
            try {
                val picks = Recommender.pick(
                    apiKey = key,
                    model = store.model,
                    songs = current.songs,
                    counts = current.playCounts,
                    recentIds = current.recentIds
                )
                store.savePicks(picks)
                _state.update { it.copy(ai = AiState(picks = picks)) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        ai = AiState(
                            picks = previous,
                            error = e.message ?: "Couldn't get picks from Gemini."
                        )
                    )
                }
            }
        }
    }

    private companion object {
        const val RECENT_COUNT = 10
        const val PICKS_MAX_AGE_MS = 12 * 60 * 60 * 1000L
    }
}

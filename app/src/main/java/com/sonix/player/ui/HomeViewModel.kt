package com.sonix.player.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sonix.player.data.MusicRepository
import com.sonix.player.data.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class HomeState(
    val songs: List<Song> = emptyList(),
    val loading: Boolean = true
)

class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = MusicRepository(app)

    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true)
            val songs = repository.loadSongs()
            _state.value = HomeState(songs = songs, loading = false)
        }
    }
}

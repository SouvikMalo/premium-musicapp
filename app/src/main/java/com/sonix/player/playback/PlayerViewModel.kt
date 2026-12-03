package com.sonix.player.playback

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Size
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.palette.graphics.Palette
import com.sonix.player.data.LyricsReader
import com.sonix.player.data.Lyrics
import com.sonix.player.data.Song
import com.sonix.player.data.lineIndexAt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the queue came from, shown at the top of Now Playing: "Playing from <type>" + <name>. */
data class PlaySource(val type: String, val name: String)

data class PlayerUiState(
    val song: Song? = null,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val source: PlaySource = PlaySource("Your library", ""),
    val accent: Int? = null,
    val sleepLabel: String? = null,
    val lyrics: Lyrics? = null
)

data class QueueEntry(val index: Int, val song: Song)

data class QueueSnapshot(val entries: List<QueueEntry>, val currentIndex: Int)

const val DEFAULT_ACCENT = 0xFF4A5A5A.toInt()

/** The app's remote control for the background player. */
class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val context = app.applicationContext

    private var controller: MediaController? = null
    private var pending: ((MediaController) -> Unit)? = null
    private var library: Map<Long, Song> = emptyMap()
    private var source = PlaySource("Your library", "")
    private var lastStartedId: Long? = null
    private var sleepAtEndOfTrack = false
    private var sleepJob: Job? = null
    private var accentJob: Job? = null
    private var lyricsJob: Job? = null

    // Shuffle is done by this app (not by ExoPlayer), so "Play next" really is next.
    private var shuffleOn = false
    private var originalIds: List<String> = emptyList()

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state

    // Kept separate from the rest so the whole screen does not redraw 4 times a second
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position

    /** Called when a song really starts playing (used for Recent + your taste). */
    var onSongStarted: ((Song) -> Unit)? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refresh()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (sleepAtEndOfTrack && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                controller?.pause()
                sleepAtEndOfTrack = false
                setSleepLabel(null)
            }
        }
    }

    init {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                try {
                    val c = future.get()
                    c.addListener(listener)
                    controller = c
                    // a song that was already playing is not a "new" play
                    lastStartedId = c.currentMediaItem?.mediaId?.toLongOrNull()
                    pending?.invoke(c)
                    pending = null
                    refresh()
                } catch (e: Exception) {
                    // service not reachable: the UI just stays idle
                }
            },
            ContextCompat.getMainExecutor(context)
        )
        startTicker()
    }

    // ---------- library + queue ----------

    fun setLibrary(songs: List<Song>) {
        library = songs.associateBy { it.id }
        refresh()
    }

    fun playQueue(queue: List<Song>, start: Song, from: PlaySource) {
        if (queue.isEmpty()) return
        val index = queue.indexOfFirst { it.id == start.id }.coerceAtLeast(0)

        // Keep the queue a sensible size around the tapped song
        val first = (index - 100).coerceAtLeast(0)
        val last = (index + 300).coerceAtMost(queue.size)
        val window = queue.subList(first, last)
        originalIds = window.map { it.id.toString() }

        val ordered: List<Song>
        val startIndex: Int
        if (shuffleOn) {
            ordered = listOf(start) + window.filter { it.id != start.id }.shuffled()
            startIndex = 0
        } else {
            ordered = window
            startIndex = index - first
        }
        val items = ordered.map { it.toMediaItem() }

        source = from
        _state.update { it.copy(source = from) }

        withController { c ->
            c.setMediaItems(items, startIndex, 0L)
            c.prepare()
            c.play()
        }
    }

    fun queueSnapshot(): QueueSnapshot {
        val c = controller ?: return QueueSnapshot(emptyList(), -1)
        val entries = (0 until c.mediaItemCount).mapNotNull { i ->
            val id = c.getMediaItemAt(i).mediaId.toLongOrNull()
            val song = if (id == null) null else library[id]
            if (song == null) null else QueueEntry(i, song)
        }
        return QueueSnapshot(entries, c.currentMediaItemIndex)
    }

    fun skipToQueueIndex(index: Int) {
        withController { c ->
            c.seekToDefaultPosition(index)
            c.play()
        }
    }

    // ---------- controls ----------

    fun togglePlay() {
        val c = controller ?: return
        when {
            c.playbackState == Player.STATE_ENDED -> {
                c.seekToDefaultPosition()
                c.play()
            }
            c.playWhenReady -> c.pause()
            else -> c.play()
        }
    }

    fun next() {
        controller?.seekToNextMediaItem()
    }

    /** Restarts the song if it is past 3 seconds, otherwise goes to the previous one. */
    fun previous() {
        controller?.seekToPrevious()
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        _position.value = ms
    }

    /**
     * Shuffle mixes the songs that are still to come. Songs you queued yourself stay on top,
     * and turning shuffle off puts the rest back in the original order.
     */
    fun toggleShuffle() {
        val c = controller ?: return
        val count = c.mediaItemCount

        if (count > 0) {
            val start = firstNonQueuedIndex(c)
            if (!shuffleOn) originalIds = (0 until count).map { c.getMediaItemAt(it).mediaId }

            if (start < count) {
                val tail = (start until count).map { c.getMediaItemAt(it) }
                val reordered = if (!shuffleOn) {
                    tail.shuffled()
                } else {
                    val position = originalIds.withIndex().associate { (i, id) -> id to i }
                    tail.sortedBy { position[it.mediaId] ?: Int.MAX_VALUE }
                }
                c.replaceMediaItems(start, count, reordered)
            }
        }
        shuffleOn = !shuffleOn
        refresh()
    }

    // ---------- play next / add to queue ----------

    /** Plays this song right after the current one. */
    fun playNext(song: Song) {
        enqueue(song, atFront = true)
    }

    /** Plays this song after the songs you already queued (or next, if you queued none). */
    fun addToQueue(song: Song) {
        enqueue(song, atFront = false)
    }

    private fun enqueue(song: Song, atFront: Boolean) {
        val c = controller
        if (c == null || c.mediaItemCount == 0) {
            // nothing is playing yet: just start this song
            playQueue(listOf(song), song, PlaySource("Your library", ""))
            return
        }
        val current = c.currentMediaItemIndex
        val count = c.mediaItemCount

        // the end of the block of songs queued by the user, directly after the current song
        var blockEnd = current
        while (blockEnd + 1 < count && isUserAdded(c.getMediaItemAt(blockEnd + 1))) blockEnd++

        // if the song is already waiting in the queue, it jumps to the new spot
        val id = song.id.toString()
        val existing = (current + 1 until count).firstOrNull { c.getMediaItemAt(it).mediaId == id }
        if (existing != null) {
            c.removeMediaItem(existing)
            if (existing <= blockEnd) blockEnd--
        }

        val insertAt = if (atFront) current + 1 else blockEnd + 1
        c.addMediaItem(insertAt, song.toMediaItem(userAdded = true))

        Toast.makeText(
            context,
            if (atFront) "Will play next" else "Added to queue",
            Toast.LENGTH_SHORT
        ).show()
    }

    /** Used after a file is deleted from the phone. */
    fun removeSongFromQueue(songId: Long) {
        val c = controller ?: return
        val target = songId.toString()
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (c.getMediaItemAt(i).mediaId == target) c.removeMediaItem(i)
        }
    }

    private fun isUserAdded(item: MediaItem): Boolean =
        item.mediaMetadata.extras?.getBoolean(EXTRA_USER_ADDED, false) == true

    /** First index after the current song and the songs the user queued. */
    private fun firstNonQueuedIndex(c: MediaController): Int {
        var end = c.currentMediaItemIndex
        while (end + 1 < c.mediaItemCount && isUserAdded(c.getMediaItemAt(end + 1))) end++
        return end + 1
    }

    // ---------- sleep timer ----------

    /** minutes: null = off, 0 = end of this track, otherwise that many minutes. */
    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        sleepAtEndOfTrack = false
        when {
            minutes == null -> setSleepLabel(null)
            minutes == 0 -> {
                sleepAtEndOfTrack = true
                setSleepLabel(SLEEP_END_OF_TRACK)
            }
            else -> {
                setSleepLabel("$minutes min")
                sleepJob = viewModelScope.launch {
                    delay(minutes * 60_000L)
                    controller?.pause()
                    setSleepLabel(null)
                }
            }
        }
    }

    private fun setSleepLabel(label: String?) {
        _state.update { it.copy(sleepLabel = label) }
    }

    // ---------- internals ----------

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else pending = block
    }

    private fun Song.toMediaItem(userAdded: Boolean = false): MediaItem =
        MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setArtworkUri(uri)
                    .setExtras(Bundle().apply { putBoolean(EXTRA_USER_ADDED, userAdded) })
                    .build()
            )
            .build()

    private fun refresh() {
        val c = controller ?: return
        val id = c.currentMediaItem?.mediaId?.toLongOrNull()
        val song = if (id == null) null else library[id]

        val duration = c.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: song?.durationMs
            ?: 0L
        val playing = c.playWhenReady && c.playbackState != Player.STATE_ENDED

        val previousSongId = _state.value.song?.id
        _state.update {
            it.copy(
                song = song,
                isPlaying = playing,
                durationMs = duration,
                shuffle = shuffleOn,
                hasNext = c.hasNextMediaItem(),
                hasPrevious = c.hasPreviousMediaItem(),
                source = source,
                // lyrics belong to one song: clear them when the song changes
                lyrics = if (song?.id == previousSongId) it.lyrics else null
            )
        }
        _position.value = c.currentPosition.coerceAtLeast(0L)

        if (song != null && song.id != previousSongId) {
            loadAccent(song)
            loadLyrics(song)
        }

        if (playing && song != null && song.id != lastStartedId) {
            lastStartedId = song.id
            onSongStarted?.invoke(song)
        }
    }

    private fun startTicker() {
        viewModelScope.launch {
            while (isActive) {
                val c = controller
                if (c != null && c.isPlaying) {
                    _position.value = c.currentPosition.coerceAtLeast(0L)
                }
                delay(250)
            }
        }
    }

    /** Reads the lyrics stored inside the song file (if there are any). */
    private fun loadLyrics(song: Song) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            val lyrics = LyricsReader.read(context, song.uri)
            _state.update { if (it.song?.id == song.id) it.copy(lyrics = lyrics) else it }
        }
    }

    /** Which lyric line is being sung. Only emits when the line changes. */
    fun lineIndexFlow(lyrics: Lyrics): Flow<Int> =
        position.map { lineIndexAt(lyrics, it) }.distinctUntilChanged()

    /** The colour of the artwork, used for the gradient background. */
    private fun loadAccent(song: Song) {
        accentJob?.cancel()
        accentJob = viewModelScope.launch {
            val color = withContext(Dispatchers.IO) {
                try {
                    val loaded = context.contentResolver.loadThumbnail(song.uri, Size(200, 200), null)
                    val bitmap = if (loaded.config == Bitmap.Config.HARDWARE) {
                        loaded.copy(Bitmap.Config.ARGB_8888, false)
                    } else {
                        loaded
                    }
                    pickAccent(Palette.from(bitmap).generate())
                } catch (e: Exception) {
                    DEFAULT_ACCENT
                }
            }
            _state.update { if (it.song?.id == song.id) it.copy(accent = color) else it }
        }
    }

    private fun pickAccent(palette: Palette): Int {
        val swatches = listOfNotNull(
            palette.dominantSwatch,
            palette.vibrantSwatch,
            palette.mutedSwatch,
            palette.darkVibrantSwatch,
            palette.darkMutedSwatch,
            palette.lightVibrantSwatch,
            palette.lightMutedSwatch
        )
        val hsl = FloatArray(3)
        for (swatch in swatches) {
            ColorUtils.colorToHSL(swatch.rgb, hsl)
            // skip near-black, near-white and grey swatches if a colourful one exists
            if (hsl[2] in 0.10f..0.92f && hsl[1] > 0.12f) return swatch.rgb
        }
        return swatches.firstOrNull()?.rgb ?: DEFAULT_ACCENT
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        super.onCleared()
    }

    companion object {
        const val SLEEP_END_OF_TRACK = "End of track"
        private const val EXTRA_USER_ADDED = "sonix_user_added"
    }
}

package com.sonix.player.data

import android.net.Uri

/** Tracks longer than this are treated as audiobooks, shorter ones as music. */
const val AUDIOBOOK_THRESHOLD_MS = 20 * 60 * 1000L

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val track: Int,
    val durationMs: Long,
    val dateAdded: Long,
    val uri: Uri
) {
    val isAudiobook: Boolean get() = durationMs > AUDIOBOOK_THRESHOLD_MS
}

data class Album(
    val id: Long,
    val name: String,
    val artist: String,
    val cover: Song,
    val trackCount: Int
)

data class Artist(
    val name: String,
    val songs: List<Song>
) {
    val cover: Song get() = songs.first()
}

data class Playlist(
    val id: String,
    val name: String,
    val songIds: List<Long>,
    val ai: Boolean = false
)

/** What Gemini picked for the user. Only ids that exist in the library are kept. */
data class AiPicks(
    val songIds: List<Long>,
    val albumIds: List<Long>,
    val playlists: List<Playlist>
) {
    val isEmpty: Boolean get() = songIds.isEmpty() && albumIds.isEmpty() && playlists.isEmpty()
}

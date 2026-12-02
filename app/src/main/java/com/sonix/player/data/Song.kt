package com.sonix.player.data

import android.net.Uri

/** Tracks longer than this are treated as audiobooks, shorter ones as music. */
const val AUDIOBOOK_THRESHOLD_MS = 20 * 60 * 1000L

// "Pritam, Arijit Singh" / "Pritam & Arijit Singh" / "Pritam and Arijit Singh" / "Pritam feat. Arijit Singh"
private val ARTIST_SEPARATOR = Regex(
    """\s*(?:,|;|&|\bfeat\b\.?|\bft\b\.?|\bfeaturing\b|\band\b)\s*""",
    RegexOption.IGNORE_CASE
)

// Band names that contain a separator and must stay in one piece. Add your own here (lowercase).
private val NO_SPLIT = setOf(
    "simon & garfunkel",
    "hall & oates",
    "mumford & sons",
    "brooks & dunn",
    "earth, wind & fire",
    "earth, wind and fire",
    "florence and the machine",
    "hootie and the blowfish",
    "crosby, stills, nash & young",
    "tyler, the creator"
)

/** "Pritam, Arijit Singh" -> ["Pritam", "Arijit Singh"] */
fun splitArtists(raw: String): List<String> {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return emptyList()
    if (trimmed.lowercase() in NO_SPLIT) return listOf(trimmed)
    val parts = trimmed.split(ARTIST_SEPARATOR)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
    return parts.ifEmpty { listOf(trimmed) }
}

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

    /** Every artist on this track, listed individually. */
    val artists: List<String> = splitArtists(artist)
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

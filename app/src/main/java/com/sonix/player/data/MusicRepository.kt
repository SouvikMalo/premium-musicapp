package com.sonix.player.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MusicRepository(private val context: Context) {

    suspend fun loadSongs(): List<Song> = withContext(Dispatchers.IO) {
        val songs = mutableListOf<Song>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED
        )

        // Music AND audiobooks, but no ringtones / notification sounds / very short clips
        val selection =
            "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.IS_AUDIOBOOK} != 0)" +
                " AND ${MediaStore.Audio.Media.DURATION} >= 30000"
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        context.contentResolver.query(collection, projection, selection, null, sortOrder)
            ?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val trackCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    songs += Song(
                        id = id,
                        title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Unknown title",
                        artist = clean(cursor.getString(artistCol), "Unknown artist"),
                        album = clean(cursor.getString(albumCol), "Unknown album"),
                        albumId = cursor.getLong(albumIdCol),
                        track = cursor.getInt(trackCol),
                        durationMs = cursor.getLong(durationCol),
                        dateAdded = cursor.getLong(addedCol),
                        uri = ContentUris.withAppendedId(collection, id)
                    )
                }
            }

        mergeSameAlbums(songs)
    }

    /**
     * Android gives an album a different id when its songs have different artist tags.
     * So songs of ONE album can end up as several albums. Here every song whose album
     * name matches (ignoring capitals and extra spaces) gets the same album id.
     */
    private fun mergeSameAlbums(songs: List<Song>): List<Song> {
        val canonicalIds = HashMap<String, Long>()
        return songs.map { song ->
            if (song.album == UNKNOWN_ALBUM) {
                song
            } else {
                val key = song.album.lowercase().replace(Regex("\\s+"), " ").trim()
                val canonical = canonicalIds.getOrPut(key) { song.albumId }
                if (canonical == song.albumId) song else song.copy(albumId = canonical)
            }
        }
    }

    private companion object {
        const val UNKNOWN_ALBUM = "Unknown album"
    }

    private fun clean(value: String?, fallback: String): String =
        if (value.isNullOrBlank() || value == "<unknown>") fallback else value
}

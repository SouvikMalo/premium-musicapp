package com.sonix.player.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** File information shown on the Details screen. */
data class SongDetails(
    val fileName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val location: String
)

class MusicRepository(private val context: Context) {

    private val store = AppStore(context)

    private data class Raw(
        val id: Long,
        val title: String,
        val artist: String,   // "" when the file has no artist
        val album: String,    // "" when MediaStore has no album
        val albumId: Long,
        val track: Int,
        val durationMs: Long,
        val dateAdded: Long,
        val uri: Uri,
        val folder: String    // name of the folder the file is in
    )

    suspend fun loadSongs(): List<Song> = withContext(Dispatchers.IO) {
        val raws = queryAll()
        val withoutAlbumTag = idsWithoutAlbumTag(raws)

        val songs = raws.map { r ->
            Song(
                id = r.id,
                title = r.title,
                artist = r.artist,
                // No album tag (only a folder name) -> no album at all
                album = if (r.id in withoutAlbumTag) "" else r.album,
                albumId = r.albumId,
                track = r.track,
                durationMs = r.durationMs,
                dateAdded = r.dateAdded,
                uri = r.uri
            )
        }
        mergeSameAlbums(songs)
    }

    private fun queryAll(): List<Raw> {
        val result = mutableListOf<Raw>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.RELATIVE_PATH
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
                val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val path = cursor.getString(pathCol).orEmpty()
                    result += Raw(
                        id = id,
                        title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Unknown title",
                        artist = clean(cursor.getString(artistCol)),
                        album = clean(cursor.getString(albumCol)),
                        albumId = cursor.getLong(albumIdCol),
                        track = cursor.getInt(trackCol),
                        durationMs = cursor.getLong(durationCol),
                        dateAdded = cursor.getLong(addedCol),
                        uri = ContentUris.withAppendedId(collection, id),
                        folder = path.trimEnd('/').substringAfterLast('/')
                    )
                }
            }
        return result
    }

    /**
     * When a file has no album tag, Android quietly uses the FOLDER name as the album
     * (for example "Download" or "WhatsApp Audio"). So if the album is the same as the
     * folder name, we read the file's real tag to find out if the album is genuine.
     * The answers are remembered, so this only happens once per file.
     */
    private suspend fun idsWithoutAlbumTag(raws: List<Raw>): Set<Long> = coroutineScope {
        val suspicious = raws.filter { it.album.isNotEmpty() && it.album.equals(it.folder, ignoreCase = true) }
        if (suspicious.isEmpty()) return@coroutineScope emptySet<Long>()

        val saved = store.loadAlbumChecks()
        val real = saved.first.toMutableSet()
        val none = saved.second.toMutableSet()

        val todo = suspicious.filter { it.id !in real && it.id !in none }
        if (todo.isNotEmpty()) {
            val limiter = Semaphore(4)
            val results = todo.map { raw ->
                async {
                    limiter.withPermit { raw.id to hasAlbumTag(raw.uri) }
                }
            }.awaitAll()
            results.forEach { (id, hasTag) -> if (hasTag) real.add(id) else none.add(id) }

            val existing = raws.mapTo(HashSet()) { it.id }
            store.saveAlbumChecks(
                real.filter { it in existing }.toSet(),
                none.filter { it in existing }.toSet()
            )
        }

        suspicious.map { it.id }.filter { it in none }.toSet()
    }

    /** True if the file itself has an album tag. If the file can't be read, we trust Android. */
    private fun hasAlbumTag(uri: Uri): Boolean {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            !retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).isNullOrBlank()
        } catch (e: Exception) {
            true
        } finally {
            retriever.release()
        }
    }

    /**
     * Android gives an album a different id when its songs have different artist tags.
     * So songs of ONE album can end up as several albums. Here every song whose album
     * name matches (ignoring capitals and extra spaces) gets the same album id.
     */
    private fun mergeSameAlbums(songs: List<Song>): List<Song> {
        val canonicalIds = HashMap<String, Long>()
        return songs.map { song ->
            if (song.album.isEmpty()) {
                song
            } else {
                val key = song.album.lowercase().replace(Regex("\\s+"), " ").trim()
                val canonical = canonicalIds.getOrPut(key) { song.albumId }
                if (canonical == song.albumId) song else song.copy(albumId = canonical)
            }
        }
    }

    /** File name, size, type and folder of one song. */
    @Suppress("DEPRECATION")
    suspend fun loadDetails(song: Song): SongDetails = withContext(Dispatchers.IO) {
        var fileName = ""
        var sizeBytes = 0L
        var mimeType = ""
        var relativePath = ""
        var fullPath = ""

        val projection = arrayOf(
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DATA
        )
        try {
            context.contentResolver.query(song.uri, projection, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    fileName = c.getString(0).orEmpty()
                    sizeBytes = c.getLong(1)
                    mimeType = c.getString(2).orEmpty()
                    relativePath = c.getString(3).orEmpty()
                    fullPath = c.getString(4).orEmpty()
                }
            }
        } catch (e: Exception) {
            // leave the fields empty
        }

        val location = when {
            fullPath.isNotBlank() -> fullPath.substringBeforeLast('/')
            relativePath.isNotBlank() -> relativePath.trimEnd('/')
            else -> ""
        }
        SongDetails(fileName, sizeBytes, mimeType, location)
    }

    /** Missing and "<unknown>" values become an empty string, so the app can simply hide them. */
    private fun clean(value: String?): String =
        if (value.isNullOrBlank() || value == "<unknown>") "" else value.trim()
}

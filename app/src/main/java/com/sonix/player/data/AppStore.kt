package com.sonix.player.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash"

class CachedPicks(val time: Long, val picks: AiPicks)

/** One entry in the search screen's Recents: type is song, album, artist or playlist. */
data class RecentSearch(val type: String, val key: String)

internal fun JSONArray?.longs(): List<Long> {
    if (this == null) return emptyList()
    return (0 until length()).map { optLong(it, -1L) }.filter { it >= 0L }
}

/** Small on-device storage: API key, play history, playlists and the cached AI picks. */
class AppStore(context: Context) {

    private val prefs = context.getSharedPreferences("sonix", Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString("gemini_key", "") ?: ""
        set(value) { prefs.edit().putString("gemini_key", value.trim()).apply() }

    var model: String
        get() = (prefs.getString("gemini_model", DEFAULT_GEMINI_MODEL) ?: DEFAULT_GEMINI_MODEL)
            .ifBlank { DEFAULT_GEMINI_MODEL }
        set(value) { prefs.edit().putString("gemini_model", value.trim()).apply() }

    // ---------- play history (song ids, oldest first) ----------

    fun loadHistory(): List<Long> {
        val raw = prefs.getString("history", "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split(',').mapNotNull { it.toLongOrNull() }
    }

    fun addPlay(songId: Long) {
        val items = loadHistory().toMutableList()
        items.add(songId)
        val trimmed = if (items.size > MAX_HISTORY) items.takeLast(MAX_HISTORY) else items
        prefs.edit().putString("history", trimmed.joinToString(",")).apply()
    }

    // ---------- album tag checks (see MusicRepository) ----------

    /** Returns (ids that have a real album tag, ids that have none). */
    fun loadAlbumChecks(): Pair<Set<Long>, Set<Long>> = idSet("album_real") to idSet("album_none")

    fun saveAlbumChecks(real: Set<Long>, none: Set<Long>) {
        prefs.edit()
            .putString("album_real", real.joinToString(","))
            .putString("album_none", none.joinToString(","))
            .apply()
    }

    private fun idSet(key: String): Set<Long> {
        val raw = prefs.getString(key, "") ?: ""
        if (raw.isEmpty()) return emptySet()
        return raw.split(',').mapNotNull { it.toLongOrNull() }.toSet()
    }

    // ---------- liked songs ----------

    fun loadLiked(): Set<Long> {
        val raw = prefs.getString("liked", "") ?: ""
        if (raw.isEmpty()) return emptySet()
        return raw.split(',').mapNotNull { it.toLongOrNull() }.toSet()
    }

    fun saveLiked(ids: Set<Long>) {
        prefs.edit().putString("liked", ids.joinToString(",")).apply()
    }

    // ---------- playlists ----------

    fun loadPlaylists(): List<Playlist> = try {
        val arr = JSONArray(prefs.getString("playlists", "[]") ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Playlist(
                id = o.getString("id"),
                name = o.getString("name"),
                songIds = o.optJSONArray("songIds").longs()
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun savePlaylists(list: List<Playlist>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("songIds", JSONArray(p.songIds))
            )
        }
        prefs.edit().putString("playlists", arr.toString()).apply()
    }

    // ---------- recent searches (newest first) ----------

    fun loadRecentSearches(): List<RecentSearch> = try {
        val arr = JSONArray(prefs.getString("recent_searches", "[]") ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            RecentSearch(o.getString("t"), o.getString("k"))
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun saveRecentSearches(list: List<RecentSearch>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("t", it.type).put("k", it.key)) }
        prefs.edit().putString("recent_searches", arr.toString()).apply()
    }

    // ---------- cached AI picks ----------

    fun savePicks(picks: AiPicks) {
        val playlists = JSONArray()
        picks.playlists.forEach { p ->
            playlists.put(
                JSONObject().put("name", p.name).put("songIds", JSONArray(p.songIds))
            )
        }
        val o = JSONObject()
            .put("time", System.currentTimeMillis())
            .put("songs", JSONArray(picks.songIds))
            .put("albums", JSONArray(picks.albumIds))
            .put("playlists", playlists)
        prefs.edit().putString("picks", o.toString()).apply()
    }

    fun loadPicks(): CachedPicks? = try {
        val raw = prefs.getString("picks", null)
        if (raw == null) {
            null
        } else {
            val o = JSONObject(raw)
            val pl = o.optJSONArray("playlists")
            val playlists = (0 until (pl?.length() ?: 0)).mapNotNull { i ->
                val p = pl?.optJSONObject(i) ?: return@mapNotNull null
                Playlist(
                    id = "ai_$i",
                    name = p.optString("name"),
                    songIds = p.optJSONArray("songIds").longs(),
                    ai = true
                )
            }
            CachedPicks(
                time = o.optLong("time", 0L),
                picks = AiPicks(
                    songIds = o.optJSONArray("songs").longs(),
                    albumIds = o.optJSONArray("albums").longs(),
                    playlists = playlists
                )
            )
        }
    } catch (e: Exception) {
        null
    }

    fun clearPicks() {
        prefs.edit().remove("picks").apply()
    }

    private companion object {
        const val MAX_HISTORY = 1000
    }
}

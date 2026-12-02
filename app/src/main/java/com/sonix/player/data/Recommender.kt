package com.sonix.player.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Asks Gemini to pick songs, albums and playlists from the user's OWN library,
 * based on what they play most and what they played recently.
 */
object Recommender {

    suspend fun pick(
        apiKey: String,
        model: String,
        songs: List<Song>,
        counts: Map<Long, Int>,
        recentIds: List<Long>
    ): AiPicks = withContext(Dispatchers.IO) {
        val music = songs.filter { !it.isAudiobook }
        if (music.isEmpty()) throw IllegalStateException("No music found on this device yet.")

        val byId = music.associateBy { it.id }
        val albumSizes = music.filter { it.album.isNotBlank() }.groupingBy { it.albumId }.eachCount()

        // A compact, varied sample so the prompt stays small
        val top = music.filter { (counts[it.id] ?: 0) > 0 }
            .sortedByDescending { counts[it.id] ?: 0 }
            .take(60)
        val recent = recentIds.mapNotNull { byId[it] }
        val newest = music.take(80)
        val random = music.shuffled().take(100)
        val candidates = (top + recent + newest + random).distinctBy { it.id }.take(240)

        val candidateAlbums = candidates.filter { it.album.isNotBlank() }.groupBy { it.albumId }

        val prompt = buildString {
            appendLine("You are the recommendation engine of a personal, offline music player.")
            appendLine("Pick things from the user's OWN library, based on their listening habits.")
            appendLine()
            if (top.isEmpty()) {
                appendLine("The user has no listening history yet. Infer their taste from the library itself.")
            } else {
                appendLine("MOST PLAYED (id|title|artist|plays):")
                top.take(25).forEach {
                    appendLine("${it.id}|${it.title.tidy()}|${it.artist.tidy()}|${counts[it.id]}")
                }
                appendLine()
                appendLine("RECENTLY PLAYED, newest first (ids): ${recentIds.joinToString(",")}")
            }
            appendLine()
            appendLine("LIBRARY SONGS (id|title|artist|album):")
            candidates.forEach {
                appendLine("${it.id}|${it.title.tidy()}|${it.artist.tidy()}|${it.album.tidy()}")
            }
            appendLine()
            appendLine("LIBRARY ALBUMS (albumId|name|artist|tracks):")
            candidateAlbums.forEach { (albumId, list) ->
                val first = list.first()
                appendLine("$albumId|${first.album.tidy()}|${first.artist.tidy()}|${albumSizes[albumId] ?: list.size}")
            }
            appendLine()
            appendLine("TASK:")
            appendLine("- Choose up to 8 songs, up to 6 albums and up to 3 playlists.")
            appendLine("- Mix familiar favourites with a few songs/albums they have not played much but would likely enjoy.")
            appendLine("- Each playlist is a themed mix (mood, genre, activity) of 6 to 12 songs with a short catchy name (max 4 words).")
            appendLine("- Use ONLY ids that appear in the lists above. Song ids come from LIBRARY SONGS, album ids from LIBRARY ALBUMS.")
            appendLine("- Answer with JSON only, in exactly this shape:")
            appendLine("""{"songs":[123,456],"albums":[11,22],"playlists":[{"name":"Late Night Drive","songIds":[1,2,3,4,5,6]}]}""")
        }

        val raw = try {
            callGemini(apiKey, model, prompt)
        } catch (e: UnknownHostException) {
            throw IllegalStateException("No internet connection.")
        } catch (e: SocketTimeoutException) {
            throw IllegalStateException("Gemini took too long to answer. Try again.")
        }

        parse(raw, byId.keys, albumSizes.keys)
    }

    private fun String.tidy(): String =
        replace(Regex("[\\r\\n|]+"), " ").trim().take(60)

    private fun callGemini(apiKey: String, model: String, prompt: String): String {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
        val body = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", prompt))
                    )
                )
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("temperature", 0.9)
            )

        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("x-goog-api-key", apiKey)
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IOException(friendlyError(code, raw))
            return raw
        } finally {
            conn.disconnect()
        }
    }

    private fun friendlyError(code: Int, raw: String): String {
        val msg: String = try {
            JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
        } catch (e: Exception) {
            ""
        }
        return when (code) {
            400, 401, 403 ->
                if (msg.contains("API key", ignoreCase = true)) {
                    "Gemini says the API key isn't valid. Check it in Settings."
                } else {
                    "Gemini rejected the request ($code). $msg".trim()
                }
            404 -> "Gemini model not found. Change the model name in Settings."
            429 -> "Gemini rate limit reached. Try again in a minute."
            else -> "Gemini error $code. $msg".trim()
        }
    }

    private fun parse(raw: String, songIds: Set<Long>, albumIds: Set<Long>): AiPicks {
        val root = JSONObject(raw)
        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            throw IllegalStateException("Gemini returned no answer. Try again.")
        }
        val parts = candidates.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts")
            ?: throw IllegalStateException("Gemini returned an empty answer. Try again.")

        val text = buildString {
            for (i in 0 until parts.length()) append(parts.getJSONObject(i).optString("text"))
        }
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) throw IllegalStateException("Gemini's answer wasn't readable. Try again.")
        val json = JSONObject(text.substring(start, end + 1))

        val pickedSongs = json.optJSONArray("songs").longs()
            .filter { it in songIds }.distinct().take(8)
        val pickedAlbums = json.optJSONArray("albums").longs()
            .filter { it in albumIds }.distinct().take(6)

        val pl = json.optJSONArray("playlists")
        val playlists = (0 until (pl?.length() ?: 0)).mapNotNull { i ->
            val o = pl?.optJSONObject(i) ?: return@mapNotNull null
            val ids = o.optJSONArray("songIds").longs().filter { it in songIds }.distinct()
            val name = o.optString("name").trim().take(40)
            if (name.isNotEmpty() && ids.size >= 3) {
                Playlist(id = "ai_$i", name = name, songIds = ids.take(15), ai = true)
            } else {
                null
            }
        }.take(3)

        val picks = AiPicks(pickedSongs, pickedAlbums, playlists)
        if (picks.isEmpty) throw IllegalStateException("Gemini didn't return usable picks. Try again.")
        return picks
    }
}

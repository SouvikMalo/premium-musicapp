package com.sonix.player.data

/** One line of lyrics. timeMs is -1 when the lyrics are not time-synced. */
data class LyricLine(val timeMs: Long, val text: String)

data class Lyrics(
    val lines: List<LyricLine>,
    val synced: Boolean
)

/** Index of the line that is being sung at [positionMs], or -1 (not synced / not started yet). */
fun lineIndexAt(lyrics: Lyrics, positionMs: Long): Int {
    if (!lyrics.synced) return -1
    val target = positionMs + 250 // show a line a moment before it is sung
    var low = 0
    var high = lyrics.lines.size - 1
    var answer = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lyrics.lines[mid].timeMs <= target) {
            answer = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return answer
}

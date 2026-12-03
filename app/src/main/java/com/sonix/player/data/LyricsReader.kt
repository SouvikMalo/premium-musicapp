package com.sonix.player.data

import android.content.Context
import android.net.Uri
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads the lyrics that are stored INSIDE an audio file.
 * Android has no API for this, so the tags are read directly:
 *  - MP3  : ID3v2  (USLT frame, or a TXXX frame called LYRICS)
 *  - M4A  : the "©lyr" tag
 *  - FLAC : LYRICS / UNSYNCEDLYRICS comment
 */
object LyricsReader {

    suspend fun read(context: Context, uri: Uri): Lyrics? = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val channel = FileInputStream(pfd.fileDescriptor).channel
                val raw = readRawLyrics(channel)
                if (raw == null) null else LrcParser.parse(raw)
            }
        } catch (e: Exception) {
            null
        }
    }

    private val LYRICS_KEYS = setOf("LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS", "SYNCEDLYRICS", "LRC")
    private val TIMESTAMP = Regex("""\[\d{1,3}:\d{2}""")

    private fun isSynced(text: String): Boolean = TIMESTAMP.containsMatchIn(text)

    private fun readRawLyrics(ch: FileChannel): String? {
        ch.position(0)
        val magic = readFully(ch, 12) ?: return null
        return when {
            matches(magic, 0, "ID3") -> readId3(ch)
            matches(magic, 4, "ftyp") -> readMp4(ch)
            matches(magic, 0, "fLaC") -> readFlac(ch)
            else -> null
        }
    }

    // ---------------------------------------------------------------------------------------
    // small helpers
    // ---------------------------------------------------------------------------------------

    private fun matches(bytes: ByteArray, offset: Int, text: String): Boolean {
        if (bytes.size < offset + text.length) return false
        for (i in text.indices) {
            if (bytes[offset + i] != text[i].code.toByte()) return false
        }
        return true
    }

    private fun readFully(ch: FileChannel, n: Int): ByteArray? {
        if (n < 0 || n > 16_000_000) return null
        val buffer = ByteBuffer.allocate(n)
        while (buffer.hasRemaining()) {
            if (ch.read(buffer) < 0) return null
        }
        return buffer.array()
    }

    private fun skip(ch: FileChannel, n: Long) {
        ch.position(ch.position() + n)
    }

    private fun syncsafe(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0x7F) shl 21) or
            ((b[offset + 1].toInt() and 0x7F) shl 14) or
            ((b[offset + 2].toInt() and 0x7F) shl 7) or
            (b[offset + 3].toInt() and 0x7F)

    private fun bigEndianInt(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0xFF) shl 24) or
            ((b[offset + 1].toInt() and 0xFF) shl 16) or
            ((b[offset + 2].toInt() and 0xFF) shl 8) or
            (b[offset + 3].toInt() and 0xFF)

    private fun bigEndianLong(b: ByteArray): Long {
        var value = 0L
        for (i in 0 until 8) value = (value shl 8) or (b[i].toLong() and 0xFF)
        return value
    }

    // ---------------------------------------------------------------------------------------
    // MP3: ID3v2
    // ---------------------------------------------------------------------------------------

    private fun readId3(ch: FileChannel): String? {
        ch.position(0)
        val header = readFully(ch, 10) ?: return null
        val version = header[3].toInt()
        if (version < 2 || version > 4) return null
        val flags = header[5].toInt()
        val end = 10L + syncsafe(header, 6)

        // skip the extended header if there is one
        if (version >= 3 && (flags and 0x40) != 0) {
            val ext = readFully(ch, 4) ?: return null
            val extra = if (version == 4) syncsafe(ext, 0) - 4 else bigEndianInt(ext, 0)
            if (extra > 0) skip(ch, extra.toLong())
        }

        val frameHeaderSize = if (version == 2) 6 else 10
        var best: String? = null

        while (ch.position() + frameHeaderSize <= end) {
            val fh = readFully(ch, frameHeaderSize) ?: break
            if (fh[0].toInt() == 0) break // padding: no more frames

            val id = String(fh, 0, if (version == 2) 3 else 4, Charsets.ISO_8859_1)
            val size = when (version) {
                2 -> ((fh[3].toInt() and 0xFF) shl 16) or ((fh[4].toInt() and 0xFF) shl 8) or (fh[5].toInt() and 0xFF)
                4 -> syncsafe(fh, 4)
                else -> bigEndianInt(fh, 4)
            }
            if (size <= 0 || ch.position() + size > end) break

            val isLyricsFrame = id == "USLT" || id == "ULT"
            val isTextFrame = id == "TXXX" || id == "TXX"

            if ((isLyricsFrame || isTextFrame) && size <= 4_000_000) {
                val data = readFully(ch, size) ?: break
                val text = if (isLyricsFrame) decodeUslt(data) else decodeTxxx(data)
                if (!text.isNullOrBlank()) {
                    // if a file has several, prefer the time-synced one
                    if (best == null || (isSynced(text) && !isSynced(best))) best = text
                }
            } else {
                skip(ch, size.toLong()) // pictures etc. are skipped, never loaded
            }
        }
        return best
    }

    /** USLT: encoding, 3-byte language, descriptor, text. */
    private fun decodeUslt(data: ByteArray): String? {
        if (data.size < 5) return null
        val encoding = data[0].toInt()
        val terminator = findTerminator(data, 4, encoding) ?: return null
        return decodeText(data, terminator.first + terminator.second, data.size, encoding)
    }

    /** TXXX: encoding, descriptor, text. Only used when the descriptor says it holds lyrics. */
    private fun decodeTxxx(data: ByteArray): String? {
        if (data.size < 3) return null
        val encoding = data[0].toInt()
        val terminator = findTerminator(data, 1, encoding) ?: return null
        val description = decodeText(data, 1, terminator.first, encoding).trim().uppercase()
        if (description !in LYRICS_KEYS) return null
        return decodeText(data, terminator.first + terminator.second, data.size, encoding)
    }

    /** Returns (index, length) of the end-of-string marker. */
    private fun findTerminator(data: ByteArray, from: Int, encoding: Int): Pair<Int, Int>? {
        if (encoding == 1 || encoding == 2) {
            var i = from
            while (i + 1 < data.size) {
                if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) return i to 2
                i += 2
            }
            return null
        }
        for (i in from until data.size) {
            if (data[i].toInt() == 0) return i to 1
        }
        return null
    }

    private fun decodeText(data: ByteArray, from: Int, to: Int, encoding: Int): String {
        if (from >= to) return ""
        val bytes = data.copyOfRange(from, to)
        val text = when (encoding) {
            1 -> String(bytes, Charsets.UTF_16)   // understands the byte-order mark
            2 -> String(bytes, Charsets.UTF_16BE)
            3 -> String(bytes, Charsets.UTF_8)
            else -> decodeLatinOrUtf8(bytes)
        }
        return text.replace("\uFEFF", "").trimEnd('\u0000')
    }

    /** "Latin-1" tags very often really hold UTF-8 (Hindi, Bengali ...). Try UTF-8 first. */
    private fun decodeLatinOrUtf8(bytes: ByteArray): String =
        try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: CharacterCodingException) {
            String(bytes, Charsets.ISO_8859_1)
        }

    // ---------------------------------------------------------------------------------------
    // M4A / AAC: moov > udta > meta > ilst > ©lyr > data
    // ---------------------------------------------------------------------------------------

    private class Box(val contentStart: Long, val end: Long)

    private fun findBox(ch: FileChannel, from: Long, to: Long, type: String): Box? {
        var pos = from
        while (pos + 8 <= to) {
            ch.position(pos)
            val h = readFully(ch, 8) ?: return null
            var size = bigEndianInt(h, 0).toLong() and 0xFFFFFFFFL
            val name = String(h, 4, 4, Charsets.ISO_8859_1)
            var headerLength = 8
            if (size == 1L) {
                val big = readFully(ch, 8) ?: return null
                size = bigEndianLong(big)
                headerLength = 16
            } else if (size == 0L) {
                size = to - pos
            }
            if (size < headerLength) return null
            if (name == type) return Box(pos + headerLength, pos + size)
            pos += size
        }
        return null
    }

    private fun readMp4(ch: FileChannel): String? {
        val fileSize = ch.size()
        val moov = findBox(ch, 0, fileSize, "moov") ?: return null
        val udta = findBox(ch, moov.contentStart, moov.end, "udta") ?: return null
        val meta = findBox(ch, udta.contentStart, udta.end, "meta") ?: return null
        // "meta" starts with 4 bytes of version/flags
        val ilst = findBox(ch, meta.contentStart + 4, meta.end, "ilst") ?: return null
        val lyr = findBox(ch, ilst.contentStart, ilst.end, "\u00A9lyr") ?: return null
        val data = findBox(ch, lyr.contentStart, lyr.end, "data") ?: return null

        // data box: 4 bytes type/flags + 4 bytes locale, then the text
        val textStart = data.contentStart + 8
        val length = (data.end - textStart).toInt()
        if (length <= 0 || length > 4_000_000) return null
        ch.position(textStart)
        val bytes = readFully(ch, length) ?: return null
        return String(bytes, Charsets.UTF_8).trimEnd('\u0000')
    }

    // ---------------------------------------------------------------------------------------
    // FLAC: Vorbis comments
    // ---------------------------------------------------------------------------------------

    private fun readFlac(ch: FileChannel): String? {
        ch.position(4) // after "fLaC"
        while (true) {
            val h = readFully(ch, 4) ?: return null
            val isLast = (h[0].toInt() and 0x80) != 0
            val type = h[0].toInt() and 0x7F
            val length = ((h[1].toInt() and 0xFF) shl 16) or
                ((h[2].toInt() and 0xFF) shl 8) or
                (h[3].toInt() and 0xFF)
            if (type == 4 && length in 1..4_000_000) {
                val block = readFully(ch, length) ?: return null
                return parseVorbisComments(block)
            }
            skip(ch, length.toLong())
            if (isLast) return null
        }
    }

    private fun parseVorbisComments(block: ByteArray): String? {
        var pos = 0

        fun readInt32(): Int {
            val value = (block[pos].toInt() and 0xFF) or
                ((block[pos + 1].toInt() and 0xFF) shl 8) or
                ((block[pos + 2].toInt() and 0xFF) shl 16) or
                ((block[pos + 3].toInt() and 0xFF) shl 24)
            pos += 4
            return value
        }

        try {
            val vendorLength = readInt32()
            pos += vendorLength
            val count = readInt32()
            var best: String? = null

            for (i in 0 until count) {
                val length = readInt32()
                if (length < 0 || pos + length > block.size) break
                val entry = String(block, pos, length, Charsets.UTF_8)
                pos += length

                val equals = entry.indexOf('=')
                if (equals > 0 && entry.substring(0, equals).uppercase() in LYRICS_KEYS) {
                    val value = entry.substring(equals + 1)
                    if (value.isNotBlank() && (best == null || (isSynced(value) && !isSynced(best)))) {
                        best = value
                    }
                }
            }
            return best
        } catch (e: Exception) {
            return null
        }
    }
}

/** Turns "[00:04.45] line" text into lyrics. Also accepts plain, unsynced lyrics. */
object LrcParser {

    private val LEADING_TIME = Regex("""^\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET = Regex("""^\[offset:\s*([+-]?\d+)]""", RegexOption.IGNORE_CASE)
    private val META_TAG = Regex("""^\[[A-Za-z]+:[^\]]*]$""")
    private val WORD_TIME = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")

    fun parse(raw: String): Lyrics? {
        val rows = raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')

        // [offset:+500] shifts every time
        var offset = 0L
        for (row in rows) {
            val match = OFFSET.find(row.trim())
            if (match != null) {
                offset = match.groupValues[1].toLongOrNull() ?: 0L
                break
            }
        }

        val timed = mutableListOf<LyricLine>()
        val plain = mutableListOf<String>()

        for (row in rows) {
            val trimmed = row.trim()
            if (OFFSET.containsMatchIn(trimmed)) continue

            var rest = trimmed
            val times = mutableListOf<Long>()
            while (true) {
                val match = LEADING_TIME.find(rest) ?: break
                val minutes = match.groupValues[1].toLong()
                val seconds = match.groupValues[2].toLong()
                val fraction = match.groupValues[3].padEnd(3, '0').take(3).toLong()
                times += (minutes * 60_000L + seconds * 1000L + fraction - offset).coerceAtLeast(0L)
                rest = rest.substring(match.range.last + 1)
            }

            if (times.isNotEmpty()) {
                val text = rest.replace(WORD_TIME, "").trim()
                times.forEach { timed += LyricLine(it, text) }
            } else if (!META_TAG.matches(trimmed)) {
                plain += trimmed
            }
        }

        val syncedLines = timed.filter { it.text.isNotBlank() }.sortedBy { it.timeMs }
        if (syncedLines.isNotEmpty()) return Lyrics(syncedLines, synced = true)

        // not synced: keep the text, but squeeze long runs of empty lines
        val cleaned = mutableListOf<String>()
        for (line in plain) {
            if (line.isEmpty() && (cleaned.isEmpty() || cleaned.last().isEmpty())) continue
            cleaned += line
        }
        while (cleaned.isNotEmpty() && cleaned.last().isEmpty()) cleaned.removeAt(cleaned.size - 1)
        if (cleaned.none { it.isNotBlank() }) return null

        return Lyrics(cleaned.map { LyricLine(-1L, it) }, synced = false)
    }
}

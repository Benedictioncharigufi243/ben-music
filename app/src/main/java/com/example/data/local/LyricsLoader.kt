package com.example.data.local

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.data.model.AudioTrack
import com.example.data.model.LyricLine
import com.example.data.model.TrackLyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset
import java.util.regex.Pattern

/**
 * Pure offline lyrics loader supporting:
 * 1. Sidecar .lrc file sitting next to the audio file (same folder & base name)
 * 2. Embedded lyrics tags inside MP3 (ID3v2 USLT/SYLT), M4A/MP4 (©lyr), and FLAC/OGG Vorbis comments
 * 3. Manually picked .lrc files via Storage Access Framework
 */
class LyricsLoader(private val context: Context) {

    private val lrcLinePattern = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?](.*)")
    private val timeTagPattern = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")

    suspend fun loadLyrics(track: AudioTrack): TrackLyrics? = withContext(Dispatchers.IO) {
        // 1. Check sidecar .lrc next to file path
        loadSidecarLrc(track)?.let { return@withContext it }

        // 2. Try MediaStore lookup for matching .lrc file (Android 10+ Scoped Storage friendly)
        loadMediaStoreLrc(track)?.let { return@withContext it }

        // 3. Parse embedded lyrics directly from the audio file stream
        loadEmbeddedLyrics(track)?.let { return@withContext it }

        null
    }

    suspend fun loadFromUri(uri: Uri, sourceLabel: String = "Fichier .lrc importé"): TrackLyrics? =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val text = stream.bufferedReader(Charsets.UTF_8).readText()
                    parseLyricsText(text, sourceLabel)
                }
            }.getOrNull()
        }

    private fun loadSidecarLrc(track: AudioTrack): TrackLyrics? {
        val rawPath = track.filePath ?: return null
        val audioFile = File(rawPath)
        val parent = audioFile.parentFile ?: return null
        val baseName = audioFile.nameWithoutExtension

        val candidates = listOf(
            File(parent, "$baseName.lrc"),
            File(parent, "$baseName.LRC"),
            File(parent, "${track.title}.lrc")
        )
        for (file in candidates) {
            if (file.exists() && file.canRead() && file.length() in 4..512_000) {
                val text = runCatching { readTextAutoCharset(file.readBytes()) }.getOrNull()
                if (!text.isNullOrBlank()) {
                    parseLyricsText(text, "Fichier .lrc")?.let { return it }
                }
            }
        }
        return null
    }

    private fun loadMediaStoreLrc(track: AudioTrack): TrackLyrics? {
        val rawPath = track.filePath ?: return null
        val baseName = File(rawPath).nameWithoutExtension
        if (baseName.isBlank() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null

        val filesUri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME
        )
        val selection = "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?"
        val selectionArgs = arrayOf("$baseName.lrc")

        return runCatching {
            context.contentResolver.query(filesUri, projection, selection, selectionArgs, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID))
                        val lrcUri = Uri.withAppendedPath(filesUri, id.toString())
                        context.contentResolver.openInputStream(lrcUri)?.use { stream ->
                            val text = readTextAutoCharset(stream.readBytes())
                            parseLyricsText(text, "Fichier .lrc")
                        }
                    } else null
                }
        }.getOrNull()
    }

    private fun loadEmbeddedLyrics(track: AudioTrack): TrackLyrics? {
        val uri = runCatching { Uri.parse(track.uri) }.getOrNull() ?: return null
        val header = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val maxRead = 256 * 1024 // Read up to 256 KB header/tags for instant performance
                val buf = ByteArray(maxRead)
                var total = 0
                while (total < maxRead) {
                    val read = stream.read(buf, total, maxRead - total)
                    if (read <= 0) break
                    total += read
                }
                buf.copyOf(total)
            }
        }.getOrNull() ?: return null

        if (header.size < 16) return null

        // Check ID3v2 (MP3, WAV, etc.)
        if (header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()) {
            parseId3v2Lyrics(header)?.let { text ->
                parseLyricsText(text, "Paroles intégrées (ID3)")?.let { return it }
            }
        }

        // Check FLAC metadata block (fLaC) or OGG Vorbis comment
        if (header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
            header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte()
        ) {
            parseVorbisCommentLyrics(header)?.let { text ->
                parseLyricsText(text, "Paroles intégrées (FLAC)")?.let { return it }
            }
        }

        // Check MP4/M4A ©lyr atom
        parseMp4LyricsAtom(header)?.let { text ->
            parseLyricsText(text, "Paroles intégrées (M4A)")?.let { return it }
        }

        // Fallback Vorbis check for OGG/Opus
        parseVorbisCommentLyrics(header)?.let { text ->
            parseLyricsText(text, "Paroles intégrées")?.let { return it }
        }

        return null
    }

    private fun parseId3v2Lyrics(data: ByteArray): String? {
        if (data.size < 10) return null
        val versionMajor = data[3].toInt() and 0xFF
        val tagSize = syncsafeInt(data, 6)
        val end = minOf(data.size, 10 + tagSize)
        var offset = 10

        while (offset + 10 <= end) {
            val frameId = String(data, offset, 4, Charsets.ISO_8859_1)
            if (frameId.all { it == '\u0000' }) break

            val frameSize = if (versionMajor >= 4) {
                syncsafeInt(data, offset + 4)
            } else {
                bigEndianInt(data, offset + 4)
            }
            if (frameSize <= 0 || offset + 10 + frameSize > data.size) break

            if (frameId == "USLT") {
                val contentStart = offset + 10
                val encoding = data[contentStart].toInt() and 0xFF
                var cursor = contentStart + 4 // encoding (1) + lang (3)
                val frameEnd = contentStart + frameSize
                if (cursor < frameEnd) {
                    // Skip descriptor string terminated by null byte(s)
                    val isUtf16 = encoding == 1 || encoding == 2
                    if (isUtf16) {
                        while (cursor + 1 < frameEnd && !(data[cursor] == 0.toByte() && data[cursor + 1] == 0.toByte())) {
                            cursor += 2
                        }
                        cursor += 2
                    } else {
                        while (cursor < frameEnd && data[cursor] != 0.toByte()) {
                            cursor += 1
                        }
                        cursor += 1
                    }
                    if (cursor < frameEnd) {
                        val charset = when (encoding) {
                            1 -> Charsets.UTF_16
                            2 -> Charsets.UTF_16BE
                            3 -> Charsets.UTF_8
                            else -> Charsets.ISO_8859_1
                        }
                        val decoded = runCatching {
                            String(data, cursor, frameEnd - cursor, charset)
                                .replace("\u0000", "")
                                .trim()
                        }.getOrNull()
                        if (!decoded.isNullOrBlank()) return decoded
                    }
                }
            }
            offset += 10 + frameSize
        }
        return null
    }

    private fun parseMp4LyricsAtom(data: ByteArray): String? {
        // Look for "©lyr" (0xA9, 'l', 'y', 'r') followed by "data" atom
        val needle = byteArrayOf(0xA9.toByte(), 'l'.code.toByte(), 'y'.code.toByte(), 'r'.code.toByte())
        var idx = indexOf(data, needle, 0)
        while (idx >= 0) {
            val dataIdx = indexOf(data, "data".toByteArray(Charsets.ISO_8859_1), idx + 4)
            if (dataIdx in (idx + 4)..(idx + 32) && dataIdx >= 4 && dataIdx + 12 < data.size) {
                val atomLen = bigEndianInt(data, dataIdx - 4)
                val textStart = dataIdx + 12
                val textEnd = minOf(data.size, (dataIdx - 4) + atomLen)
                if (atomLen > 16 && textEnd > textStart) {
                    val text = runCatching {
                        String(data, textStart, textEnd - textStart, Charsets.UTF_8).trim()
                    }.getOrNull()
                    if (!text.isNullOrBlank()) return text
                }
            }
            idx = indexOf(data, needle, idx + 4)
        }
        return null
    }

    private fun parseVorbisCommentLyrics(data: ByteArray): String? {
        val keys = listOf("LYRICS=", "UNSYNCEDLYRICS=", "lyrics=", "unsyncedlyrics=")
        for (key in keys) {
            val keyBytes = key.toByteArray(Charsets.UTF_8)
            val idx = indexOf(data, keyBytes, 0)
            if (idx >= 4) {
                val len = littleEndianInt(data, idx - 4)
                if (len in (keyBytes.size + 4)..120_000 && (idx - 4 + 4 + len) <= data.size) {
                    val textStart = idx + keyBytes.size
                    val textLen = len - keyBytes.size
                    val text = runCatching {
                        String(data, textStart, textLen, Charsets.UTF_8).trim()
                    }.getOrNull()
                    if (!text.isNullOrBlank()) return text
                }
            }
        }
        return null
    }

    fun parseLyricsText(raw: String, sourceLabel: String): TrackLyrics? {
        val cleaned = raw.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (cleaned.isBlank()) return null

        val syncedLines = mutableListOf<LyricLine>()
        val plainLines = mutableListOf<LyricLine>()

        for (line in cleaned.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            // Skip metadata headers like [ar:Artist], [ti:Title], [al:Album], [by:Author]
            if (trimmed.matches(Regex("^\\[(ar|ti|al|by|offset|length|re|ve):.*]$", RegexOption.IGNORE_CASE))) {
                continue
            }

            val tagMatcher = timeTagPattern.matcher(trimmed)
            val timestamps = mutableListOf<Long>()
            var lastEnd = 0
            while (tagMatcher.find()) {
                val min = tagMatcher.group(1)?.toLongOrNull() ?: 0L
                val sec = tagMatcher.group(2)?.toLongOrNull() ?: 0L
                val fracRaw = tagMatcher.group(3)
                val fracMs = when (fracRaw?.length) {
                    1 -> fracRaw.toLong() * 100L
                    2 -> fracRaw.toLong() * 10L
                    3 -> fracRaw.toLong()
                    else -> 0L
                }
                timestamps += (min * 60_000L) + (sec * 1000L) + fracMs
                lastEnd = tagMatcher.end()
            }

            if (timestamps.isNotEmpty()) {
                val lyricText = trimmed.substring(lastEnd).trim()
                if (lyricText.isNotEmpty()) {
                    for (ts in timestamps) {
                        syncedLines += LyricLine(ts, lyricText)
                    }
                }
            } else if (!lrcLinePattern.matcher(trimmed).matches()) {
                plainLines += LyricLine(-1L, trimmed)
            }
        }

        return when {
            syncedLines.isNotEmpty() -> TrackLyrics(
                lines = syncedLines.sortedBy { it.timeMs },
                isSynced = true,
                sourceLabel = sourceLabel
            )
            plainLines.isNotEmpty() -> TrackLyrics(
                lines = plainLines,
                isSynced = false,
                sourceLabel = sourceLabel
            )
            else -> null
        }
    }

    private fun readTextAutoCharset(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        return if (utf8.contains('\uFFFD')) {
            String(bytes, Charset.forName("windows-1252"))
        } else {
            utf8
        }
    }

    private fun syncsafeInt(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0x7F) shl 21) or
            ((data[offset + 1].toInt() and 0x7F) shl 14) or
            ((data[offset + 2].toInt() and 0x7F) shl 7) or
            (data[offset + 3].toInt() and 0x7F)
    }

    private fun bigEndianInt(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)
    }

    private fun littleEndianInt(data: ByteArray, offset: Int): Int {
        return (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray, start: Int): Int {
        if (needle.isEmpty()) return -1
        val max = haystack.size - needle.size
        outer@ for (i in start..max) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}

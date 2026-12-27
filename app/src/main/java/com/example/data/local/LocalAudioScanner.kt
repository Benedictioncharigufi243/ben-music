package com.example.data.local

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class LocalAudioScanner(private val context: Context) {

    /**
     * Fast single-pass query against Android MediaStore index (no recursive filesystem walk).
     * Captures folder path/name and absolute file path (for sidecar .lrc lyrics lookup)
     * across all major audio formats.
     */
    suspend fun scanMediaStore(skipShortAudio: Boolean): List<TrackEntity> = withContext(Dispatchers.IO) {
        val tracks = mutableListOf<TrackEntity>()
        val minDuration = if (skipShortAudio) 10_000L else 0L

        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projectionList = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.IS_MUSIC,
            @Suppress("DEPRECATION")
            MediaStore.Audio.Media.DATA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList += MediaStore.Audio.Media.RELATIVE_PATH
            projectionList += MediaStore.Audio.Media.BUCKET_DISPLAY_NAME
        }

        val selection = "${MediaStore.Audio.Media.DURATION} >= ?"
        val selectionArgs = arrayOf(minDuration.toString())
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        val albumArtBaseUri = Uri.parse("content://media/external/audio/albumart")

        runCatching {
            context.contentResolver.query(
                collection,
                projectionList.toTypedArray(),
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val displayNameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val isMusicCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC)
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1
                val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                } else -1

                while (cursor.moveToNext()) {
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol)?.lowercase().orEmpty() else ""
                    val isMusicFlag = if (isMusicCol >= 0) cursor.getInt(isMusicCol) != 0 else true
                    val displayName = if (displayNameCol >= 0) cursor.getString(displayNameCol) else null

                    val isSupportedAudio = isMusicFlag ||
                        mime.startsWith("audio/") ||
                        mime == "application/ogg" ||
                        displayName.hasAudioExtension()
                    if (!isSupportedAudio) continue

                    val mediaId = cursor.getLong(idCol)
                    val rawTitle = cursor.getString(titleCol)
                    val title = when {
                        !rawTitle.isNullOrBlank() && rawTitle != "<unknown>" -> rawTitle
                        !displayName.isNullOrBlank() -> displayName.substringBeforeLast('.')
                        else -> "Titre inconnu"
                    }

                    val rawArtist = cursor.getString(artistCol)
                    val artist = if (rawArtist.isNullOrBlank() || rawArtist == "<unknown>") {
                        "Artiste inconnu"
                    } else {
                        rawArtist
                    }

                    val rawAlbum = cursor.getString(albumCol)
                    val album = if (rawAlbum.isNullOrBlank() || rawAlbum == "<unknown>") {
                        "Album inconnu"
                    } else {
                        rawAlbum
                    }

                    val rawFilePath = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val rawRelPath = if (relPathCol >= 0) cursor.getString(relPathCol) else null
                    val rawBucket = if (bucketCol >= 0) cursor.getString(bucketCol) else null

                    val folderPath = when {
                        !rawRelPath.isNullOrBlank() -> rawRelPath.trimEnd('/')
                        !rawFilePath.isNullOrBlank() -> {
                            File(rawFilePath).parent?.let { parent ->
                                parent.removePrefix("/storage/emulated/0/").ifBlank { parent }
                            } ?: "Stockage interne"
                        }
                        else -> "Musique"
                    }.ifBlank { "Stockage interne" }

                    val folderName = when {
                        !rawBucket.isNullOrBlank() -> rawBucket
                        folderPath.contains("/") -> folderPath.substringAfterLast('/')
                        else -> folderPath
                    }.ifBlank { "Stockage interne" }

                    val albumId = cursor.getLong(albumIdCol)
                    val duration = cursor.getLong(durationCol).coerceAtLeast(0L)
                    val dateAdded = cursor.getLong(dateAddedCol) * 1000L

                    val contentUri = ContentUris.withAppendedId(collection, mediaId).toString()
                    val artworkUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(albumArtBaseUri, albumId).toString()
                    } else {
                        null
                    }

                    tracks += TrackEntity(
                        id = "ms_$mediaId",
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = duration,
                        uri = contentUri,
                        artworkUri = artworkUri,
                        dateAdded = if (dateAdded > 0L) dateAdded else System.currentTimeMillis(),
                        isImported = false,
                        folderPath = folderPath,
                        folderName = folderName,
                        filePath = rawFilePath
                    )
                }
            }
        }
        tracks
    }

    suspend fun importFromUri(uri: Uri): TrackEntity? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }

        val retriever = MediaMetadataRetriever()
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var durationMs = 0L

        try {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            // Fall back to display name
        } finally {
            runCatching { retriever.release() }
        }

        val fallbackName = queryDisplayName(uri)
            ?.substringBeforeLast('.')
            ?.takeIf { it.isNotBlank() }
            ?: "Audio importé"

        val finalTitle = title?.takeIf { it.isNotBlank() } ?: fallbackName
        val finalArtist = artist?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Artiste inconnu"
        val finalAlbum = album?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Fichiers importés"

        val stableId = "imp_${uri.toString().hashCode().toUInt()}"
        TrackEntity(
            id = stableId,
            title = finalTitle,
            artist = finalArtist,
            album = finalAlbum,
            durationMs = durationMs.coerceAtLeast(0L),
            uri = uri.toString(),
            artworkUri = null,
            dateAdded = System.currentTimeMillis(),
            isImported = true,
            folderPath = "Fichiers importés",
            folderName = "Fichiers importés",
            filePath = null
        )
    }

    private fun String?.hasAudioExtension(): Boolean {
        if (this.isNullOrBlank()) return false
        val ext = substringAfterLast('.', "").lowercase()
        return ext in AUDIO_EXTENSIONS
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
    }.getOrNull()

    companion object {
        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "m4a", "aac", "flac", "ogg", "opus", "wav",
            "amr", "awb", "3gp", "3ga", "wma", "aiff", "aif",
            "ape", "wv", "mka", "alac", "mid", "midi", "mp2", "ac3", "eac3"
        )
    }
}

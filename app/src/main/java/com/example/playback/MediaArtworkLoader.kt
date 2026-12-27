package com.example.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.example.data.model.AudioTrack
import com.example.data.model.CoverStyle
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves and caches compact JPEG artwork bytes so Media3 notifications and lockscreen
 * controls always display a crisp album cover (embedded/MediaStore art or Ben Music fallback).
 */
object MediaArtworkLoader {
    private val byteCache = ConcurrentHashMap<String, ByteArray>()
    private val fallbackCache = ConcurrentHashMap<Int, ByteArray>()

    fun loadArtworkBytes(context: Context, track: AudioTrack): ByteArray? {
        val key = track.artworkUri?.takeIf { it.isNotBlank() } ?: "fallback_${track.id}"
        byteCache[key]?.let { return it }

        val resolved = track.artworkUri?.takeIf { it.isNotBlank() }?.let { rawUri ->
            decodeScaledJpeg(context, Uri.parse(rawUri), maxDim = 512)
        } ?: loadFallbackBytes(context, track.id)

        if (resolved != null && byteCache.size < 40) {
            byteCache[key] = resolved
        }
        return resolved
    }

    private fun loadFallbackBytes(context: Context, seedId: String): ByteArray? {
        val resId = CoverStyle.forSeed(seedId.hashCode().toLong()).drawableRes
        fallbackCache[resId]?.let { return it }
        return runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            val bmp = BitmapFactory.decodeResource(context.resources, resId, opts) ?: return@runCatching null
            val scaled = scaleDown(bmp, 512)
            compressJpeg(scaled).also {
                if (scaled !== bmp) scaled.recycle()
                bmp.recycle()
                fallbackCache[resId] = it
            }
        }.getOrNull()
    }

    private fun decodeScaledJpeg(context: Context, uri: Uri, maxDim: Int): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val raw = BitmapFactory.decodeStream(stream) ?: return@runCatching null
            val scaled = scaleDown(raw, maxDim)
            val bytes = compressJpeg(scaled)
            if (scaled !== raw) scaled.recycle()
            raw.recycle()
            bytes
        }
    }.getOrNull()

    private fun scaleDown(src: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(src.width, src.height)
        if (maxSide <= maxDim) return src
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun compressJpeg(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
        return out.toByteArray()
    }
}

fun AudioTrack.toMedia3Item(context: Context, includeArtworkBytes: Boolean = false): MediaItem {
    val extras = Bundle().apply {
        putString("track_id", id)
        putLong("duration_ms", durationMs)
    }
    val metaBuilder = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album)
        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
        .setArtworkUri(artworkUri?.let { Uri.parse(it) })
        .setExtras(extras)

    if (includeArtworkBytes) {
        val bytes = MediaArtworkLoader.loadArtworkBytes(context, this)
        if (bytes != null) {
            metaBuilder.setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }
    }

    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(Uri.parse(uri))
        .setMediaMetadata(metaBuilder.build())
        .build()
}

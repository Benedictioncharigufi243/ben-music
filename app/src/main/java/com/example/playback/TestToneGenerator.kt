package com.example.playback

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Generates a real, warm synthesized acoustic chord via AudioTrack so users can
 * audition equalizer changes right inside the Equalizer screen.
 */
class TestToneGenerator(private val audioEffectsManager: AudioEffectsManager) {
    private var job: Job? = null

    fun isPlaying(): Boolean = job?.isActive == true

    fun start(scope: CoroutineScope, onFinished: () -> Unit) {
        stop()
        job = scope.launch(Dispatchers.Default) {
            val sampleRate = 44100
            val durationSec = 4
            val totalSamples = sampleRate * durationSec
            val minBuffer = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuffer * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return@launch

            try {
                audioEffectsManager.attachToSession(track.audioSessionId)
                track.play()

                // Warm Fmaj7 acoustic pad spanning low, mid, and high frequencies
                val freqs = doubleArrayOf(87.31, 174.61, 220.0, 261.63, 329.63, 659.25)
                val amps = doubleArrayOf(0.28, 0.24, 0.16, 0.14, 0.10, 0.08)
                val chunk = ShortArray(2048)
                var sampleIndex = 0

                while (isActive && sampleIndex < totalSamples) {
                    val count = minOf(chunk.size, totalSamples - sampleIndex)
                    for (i in 0 until count) {
                        val n = sampleIndex + i
                        val t = n.toDouble() / sampleRate
                        val fadeIn = (t / 0.25).coerceIn(0.0, 1.0)
                        val fadeOut = ((durationSec - t) / 0.45).coerceIn(0.0, 1.0)
                        val env = fadeIn * fadeOut * 0.55

                        var value = 0.0
                        for (fIdx in freqs.indices) {
                            value += sin(2.0 * PI * freqs[fIdx] * t) * amps[fIdx]
                        }
                        chunk[i] = (value * env * Short.MAX_VALUE).toInt().coerceIn(
                            Short.MIN_VALUE.toInt(),
                            Short.MAX_VALUE.toInt()
                        ).toShort()
                    }
                    track.write(chunk, 0, count)
                    sampleIndex += count
                }
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
                onFinished()
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}

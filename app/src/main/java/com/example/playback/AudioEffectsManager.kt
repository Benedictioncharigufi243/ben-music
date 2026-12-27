package com.example.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import com.example.data.model.EqBandMeta
import com.example.data.model.EqualizerSettings
import com.example.data.model.formatFrequencyHz
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AudioEffectsHardwareInfo(
    val isAttached: Boolean = false,
    val bands: List<EqBandMeta> = DEFAULT_BANDS,
    val minBandLevelMb: Int = -1500,
    val maxBandLevelMb: Int = 1500,
    val hasBassBoost: Boolean = true,
    val hasVirtualizer: Boolean = true,
    val hasLoudness: Boolean = true
) {
    companion object {
        val DEFAULT_BANDS = listOf(
            EqBandMeta(0, 60, "60 Hz"),
            EqBandMeta(1, 230, "230 Hz"),
            EqBandMeta(2, 910, "910 Hz"),
            EqBandMeta(3, 3600, "3.6 kHz"),
            EqBandMeta(4, 14000, "14 kHz")
        )
    }
}

class AudioEffectsManager {
    private var currentSessionId: Int = 0
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var lastSettings: EqualizerSettings = EqualizerSettings()

    private val _hardwareInfo = MutableStateFlow(AudioEffectsHardwareInfo())
    val hardwareInfo: StateFlow<AudioEffectsHardwareInfo> = _hardwareInfo.asStateFlow()

    @Synchronized
    fun getCurrentSessionId(): Int = currentSessionId

    @Synchronized
    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        if (audioSessionId == currentSessionId && equalizer != null) {
            applySettings(lastSettings)
            return
        }
        releaseEffects()
        currentSessionId = audioSessionId

        var bands = AudioEffectsHardwareInfo.DEFAULT_BANDS
        var minMb = -1500
        var maxMb = 1500

        equalizer = runCatching {
            Equalizer(0, audioSessionId).also { eq ->
                val range = eq.bandLevelRange
                if (range != null && range.size >= 2) {
                    minMb = range[0].toInt()
                    maxMb = range[1].toInt()
                }
                val numBands = eq.numberOfBands.toInt().coerceAtLeast(0)
                if (numBands > 0) {
                    bands = (0 until numBands.coerceAtMost(5)).map { idx ->
                        val freqHz = (eq.getCenterFreq(idx.toShort()) / 1000).coerceAtLeast(20)
                        EqBandMeta(idx, freqHz, formatFrequencyHz(freqHz))
                    }
                }
            }
        }.getOrNull()

        bassBoost = runCatching {
            BassBoost(0, audioSessionId).takeIf { it.strengthSupported || true }
        }.getOrNull()

        @Suppress("DEPRECATION")
        virtualizer = runCatching {
            Virtualizer(0, audioSessionId)
        }.getOrNull()

        loudnessEnhancer = runCatching {
            LoudnessEnhancer(audioSessionId)
        }.getOrNull()

        _hardwareInfo.value = AudioEffectsHardwareInfo(
            isAttached = equalizer != null,
            bands = bands,
            minBandLevelMb = minMb,
            maxBandLevelMb = maxMb,
            hasBassBoost = bassBoost != null,
            hasVirtualizer = virtualizer != null,
            hasLoudness = loudnessEnhancer != null
        )

        applySettings(lastSettings)
    }

    @Synchronized
    fun applySettings(settings: EqualizerSettings) {
        lastSettings = settings
        val enabled = settings.enabled

        equalizer?.let { eq ->
            runCatching {
                eq.enabled = enabled
                val range = eq.bandLevelRange
                val min = range?.getOrNull(0)?.toInt() ?: -1500
                val max = range?.getOrNull(1)?.toInt() ?: 1500
                val count = eq.numberOfBands.toInt()
                for (i in 0 until count) {
                    val level = settings.bandLevelsMb.getOrElse(i) { 0 }.coerceIn(min, max).toShort()
                    eq.setBandLevel(i.toShort(), level)
                }
            }
        }

        bassBoost?.let { bb ->
            runCatching {
                bb.enabled = enabled && settings.bassBoostStrength > 0
                if (bb.strengthSupported) {
                    bb.setStrength(settings.bassBoostStrength.coerceIn(0, 1000).toShort())
                }
            }
        }

        @Suppress("DEPRECATION")
        virtualizer?.let { vz ->
            runCatching {
                vz.enabled = enabled && settings.virtualizerStrength > 0
                if (vz.strengthSupported) {
                    vz.setStrength(settings.virtualizerStrength.coerceIn(0, 1000).toShort())
                }
            }
        }

        loudnessEnhancer?.let { le ->
            runCatching {
                le.enabled = enabled && settings.loudnessGainMb > 0
                le.setTargetGain(settings.loudnessGainMb.coerceIn(0, 1200))
            }
        }
    }

    @Synchronized
    fun releaseEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        @Suppress("DEPRECATION")
        runCatching { virtualizer?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudnessEnhancer = null
        currentSessionId = 0
        _hardwareInfo.value = _hardwareInfo.value.copy(isAttached = false)
    }
}

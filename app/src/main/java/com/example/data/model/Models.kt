package com.example.data.model

import androidx.annotation.DrawableRes
import com.example.R

enum class ThemeMode(val label: String) {
    SYSTEM("Système"),
    LIGHT("Mode jour"),
    DARK("Mode sombre")
}

enum class RepeatModeOption(val label: String) {
    OFF("Désactivé"),
    ALL("Tout répéter"),
    ONE("Répéter ce titre")
}

enum class LibraryTab(val label: String) {
    TRACKS("Titres"),
    FOLDERS("Dossiers"),
    ARTISTS("Artistes"),
    ALBUMS("Albums"),
    FAVORITES("Favoris")
}

enum class SortOption(val label: String) {
    TITLE("Titre (A-Z)"),
    ARTIST("Artiste"),
    ALBUM("Album"),
    DURATION("Durée"),
    RECENT("Ajout récent")
}

enum class CoverStyle(val key: String, val label: String, @DrawableRes val drawableRes: Int) {
    MIDNIGHT("midnight", "Ondes d'or", R.drawable.img_cover_midnight_1798381020782),
    SUNRISE("sunrise", "Rubans d'ivoire", R.drawable.img_cover_sunrise_1798381020797),
    ACOUSTIC("acoustic", "Acoustique", R.drawable.img_cover_acoustic_1798381022009);

    companion object {
        fun fromKey(key: String?): CoverStyle =
            entries.firstOrNull { it.key == key } ?: MIDNIGHT

        fun forSeed(seed: Long): CoverStyle =
            entries[(kotlin.math.abs(seed) % entries.size).toInt()]
    }
}

data class AudioTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val uri: String,
    val artworkUri: String? = null,
    val dateAdded: Long = 0L,
    val isFavorite: Boolean = false,
    val isImported: Boolean = false,
    val folderPath: String = "Musique",
    val folderName: String = "Musique",
    val filePath: String? = null
)

data class Playlist(
    val id: Long,
    val name: String,
    val description: String,
    val coverKey: String,
    val trackCount: Int = 0,
    val createdAt: Long = 0L
)

data class LyricLine(
    val timeMs: Long, // -1L for unsynchronized plain text lines
    val text: String
)

data class TrackLyrics(
    val lines: List<LyricLine>,
    val isSynced: Boolean,
    val sourceLabel: String // e.g., "Fichier .lrc", "Paroles intégrées", "Fichier importé"
)

data class EqBandMeta(
    val index: Int,
    val centerFreqHz: Int,
    val label: String
)

data class EqPreset(
    val id: String,
    val name: String,
    val bandLevelsMb: List<Int>,
    val bassBoost: Int = 0,
    val virtualizer: Int = 0,
    val isCustom: Boolean = false
) {
    companion object {
        val BUILT_IN: List<EqPreset> = listOf(
            EqPreset("flat", "Plat", listOf(0, 0, 0, 0, 0), bassBoost = 0, virtualizer = 0),
            EqPreset("bass", "Basses+", listOf(600, 420, 120, -60, 100), bassBoost = 680, virtualizer = 200),
            EqPreset("pop", "Pop", listOf(-120, 280, 480, 320, -80), bassBoost = 250, virtualizer = 250),
            EqPreset("rock", "Rock", listOf(520, 280, -140, 360, 560), bassBoost = 420, virtualizer = 300),
            EqPreset("jazz", "Jazz", listOf(380, 180, -120, 220, 420), bassBoost = 200, virtualizer = 350),
            EqPreset("classical", "Classique", listOf(420, 220, -80, 300, 460), bassBoost = 120, virtualizer = 450),
            EqPreset("vocal", "Vocal", listOf(-240, 140, 560, 440, 120), bassBoost = 0, virtualizer = 180),
            EqPreset("electro", "Électro", listOf(580, 360, 0, 260, 580), bassBoost = 620, virtualizer = 520),
            EqPreset("warm", "Chaleureux", listOf(320, 260, 180, -40, -160), bassBoost = 380, virtualizer = 220)
        )
    }
}

data class EqualizerSettings(
    val enabled: Boolean = true,
    val activePresetId: String = "warm",
    val bandLevelsMb: List<Int> = listOf(320, 260, 180, -40, -160),
    val bassBoostStrength: Int = 380,   // 0..1000
    val virtualizerStrength: Int = 220, // 0..1000
    val loudnessGainMb: Int = 0         // 0..1200
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val ignoreAudioFocus: Boolean = true,
    val pauseOnNoisy: Boolean = true,
    val gaplessPlayback: Boolean = true,
    val skipShortAudio: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeOption = RepeatModeOption.OFF,
    val sortOption: SortOption = SortOption.TITLE,
    val equalizer: EqualizerSettings = EqualizerSettings()
)

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val hours = minutes / 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes % 60, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

fun formatFrequencyHz(hz: Int): String = when {
    hz >= 1000 -> {
        val k = hz / 1000f
        if (k % 1f == 0f) "${k.toInt()} kHz" else "%.1f kHz".format(k)
    }
    else -> "$hz Hz"
}

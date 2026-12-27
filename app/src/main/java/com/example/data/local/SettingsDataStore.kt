package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppSettings
import com.example.data.model.EqualizerSettings
import com.example.data.model.RepeatModeOption
import com.example.data.model.SortOption
import com.example.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.benMusicDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ben_music_settings"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val IGNORE_AUDIO_FOCUS = booleanPreferencesKey("ignore_audio_focus")
        val PAUSE_ON_NOISY = booleanPreferencesKey("pause_on_noisy")
        val GAPLESS_PLAYBACK = booleanPreferencesKey("gapless_playback")
        val SKIP_SHORT_AUDIO = booleanPreferencesKey("skip_short_audio")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val SHUFFLE_ENABLED = booleanPreferencesKey("shuffle_enabled")
        val REPEAT_MODE = stringPreferencesKey("repeat_mode")
        val SORT_OPTION = stringPreferencesKey("sort_option")

        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET_ID = stringPreferencesKey("eq_preset_id")
        val EQ_BANDS_CSV = stringPreferencesKey("eq_bands_csv")
        val EQ_BASS_BOOST = intPreferencesKey("eq_bass_boost")
        val EQ_VIRTUALIZER = intPreferencesKey("eq_virtualizer")
        val EQ_LOUDNESS = intPreferencesKey("eq_loudness")
    }

    val settingsFlow: Flow<AppSettings> = context.benMusicDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let { raw ->
            runCatching { ThemeMode.valueOf(raw) }.getOrNull()
        } ?: ThemeMode.DARK

        val repeat = prefs[Keys.REPEAT_MODE]?.let { raw ->
            runCatching { RepeatModeOption.valueOf(raw) }.getOrNull()
        } ?: RepeatModeOption.OFF

        val sort = prefs[Keys.SORT_OPTION]?.let { raw ->
            runCatching { SortOption.valueOf(raw) }.getOrNull()
        } ?: SortOption.TITLE

        val defaultEq = EqualizerSettings()
        val bands = prefs[Keys.EQ_BANDS_CSV]
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.takeIf { it.size == 5 }
            ?: defaultEq.bandLevelsMb

        AppSettings(
            themeMode = theme,
            ignoreAudioFocus = prefs[Keys.IGNORE_AUDIO_FOCUS] ?: true,
            pauseOnNoisy = prefs[Keys.PAUSE_ON_NOISY] ?: true,
            gaplessPlayback = prefs[Keys.GAPLESS_PLAYBACK] ?: true,
            skipShortAudio = prefs[Keys.SKIP_SHORT_AUDIO] ?: true,
            playbackSpeed = (prefs[Keys.PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.5f, 2.0f),
            shuffleEnabled = prefs[Keys.SHUFFLE_ENABLED] ?: false,
            repeatMode = repeat,
            sortOption = sort,
            equalizer = EqualizerSettings(
                enabled = prefs[Keys.EQ_ENABLED] ?: defaultEq.enabled,
                activePresetId = prefs[Keys.EQ_PRESET_ID] ?: defaultEq.activePresetId,
                bandLevelsMb = bands,
                bassBoostStrength = (prefs[Keys.EQ_BASS_BOOST] ?: defaultEq.bassBoostStrength).coerceIn(0, 1000),
                virtualizerStrength = (prefs[Keys.EQ_VIRTUALIZER] ?: defaultEq.virtualizerStrength).coerceIn(0, 1000),
                loudnessGainMb = (prefs[Keys.EQ_LOUDNESS] ?: defaultEq.loudnessGainMb).coerceIn(0, 1200)
            )
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.benMusicDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setIgnoreAudioFocus(enabled: Boolean) {
        context.benMusicDataStore.edit { it[Keys.IGNORE_AUDIO_FOCUS] = enabled }
    }

    suspend fun setPauseOnNoisy(enabled: Boolean) {
        context.benMusicDataStore.edit { it[Keys.PAUSE_ON_NOISY] = enabled }
    }

    suspend fun setGaplessPlayback(enabled: Boolean) {
        context.benMusicDataStore.edit { it[Keys.GAPLESS_PLAYBACK] = enabled }
    }

    suspend fun setSkipShortAudio(enabled: Boolean) {
        context.benMusicDataStore.edit { it[Keys.SKIP_SHORT_AUDIO] = enabled }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.benMusicDataStore.edit { it[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setShuffleEnabled(enabled: Boolean) {
        context.benMusicDataStore.edit { it[Keys.SHUFFLE_ENABLED] = enabled }
    }

    suspend fun setRepeatMode(mode: RepeatModeOption) {
        context.benMusicDataStore.edit { it[Keys.REPEAT_MODE] = mode.name }
    }

    suspend fun setSortOption(option: SortOption) {
        context.benMusicDataStore.edit { it[Keys.SORT_OPTION] = option.name }
    }

    suspend fun updateEqualizer(transform: (EqualizerSettings) -> EqualizerSettings) {
        context.benMusicDataStore.edit { prefs ->
            val currentBands = prefs[Keys.EQ_BANDS_CSV]
                ?.split(",")
                ?.mapNotNull { it.trim().toIntOrNull() }
                ?.takeIf { it.size == 5 }
                ?: EqualizerSettings().bandLevelsMb

            val current = EqualizerSettings(
                enabled = prefs[Keys.EQ_ENABLED] ?: true,
                activePresetId = prefs[Keys.EQ_PRESET_ID] ?: "warm",
                bandLevelsMb = currentBands,
                bassBoostStrength = prefs[Keys.EQ_BASS_BOOST] ?: 380,
                virtualizerStrength = prefs[Keys.EQ_VIRTUALIZER] ?: 220,
                loudnessGainMb = prefs[Keys.EQ_LOUDNESS] ?: 0
            )
            val next = transform(current)
            prefs[Keys.EQ_ENABLED] = next.enabled
            prefs[Keys.EQ_PRESET_ID] = next.activePresetId
            prefs[Keys.EQ_BANDS_CSV] = next.bandLevelsMb.joinToString(",")
            prefs[Keys.EQ_BASS_BOOST] = next.bassBoostStrength.coerceIn(0, 1000)
            prefs[Keys.EQ_VIRTUALIZER] = next.virtualizerStrength.coerceIn(0, 1000)
            prefs[Keys.EQ_LOUDNESS] = next.loudnessGainMb.coerceIn(0, 1200)
        }
    }
}

package com.example.data.repository

import android.net.Uri
import com.example.data.local.CustomEqPresetEntity
import com.example.data.local.FavoriteEntity
import com.example.data.local.LocalAudioScanner
import com.example.data.local.MusicDao
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistTrackCrossRef
import com.example.data.local.SettingsDataStore
import com.example.data.local.TrackEntity
import com.example.data.model.AppSettings
import com.example.data.model.AudioTrack
import com.example.data.model.EqPreset
import com.example.data.model.EqualizerSettings
import com.example.data.model.Playlist
import com.example.data.model.RepeatModeOption
import com.example.data.model.SortOption
import com.example.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class MusicRepository(
    private val dao: MusicDao,
    private val scanner: LocalAudioScanner,
    private val settingsDataStore: SettingsDataStore
) {
    val settingsFlow: Flow<AppSettings> = settingsDataStore.settingsFlow

    val allTracksFlow: Flow<List<AudioTrack>> = combine(
        dao.observeAllTracks(),
        dao.observeFavoriteIds()
    ) { entities, favoriteIds ->
        val favSet = favoriteIds.toSet()
        entities.map { it.toDomain(it.id in favSet) }
    }

    val playlistsFlow: Flow<List<Playlist>> = dao.observePlaylistsWithCounts().map { list ->
        list.map { proj ->
            Playlist(
                id = proj.id,
                name = proj.name,
                description = proj.description,
                coverKey = proj.coverKey,
                trackCount = proj.trackCount,
                createdAt = proj.createdAt
            )
        }
    }

    val customEqPresetsFlow: Flow<List<EqPreset>> = dao.observeCustomEqPresets().map { list ->
        list.map { entity ->
            val bands = entity.bandLevelsCsv
                .split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .takeIf { it.size == 5 } ?: listOf(0, 0, 0, 0, 0)
            EqPreset(
                id = entity.id,
                name = entity.name,
                bandLevelsMb = bands,
                bassBoost = entity.bassBoost,
                virtualizer = entity.virtualizer,
                isCustom = true
            )
        }
    }

    fun observePlaylist(playlistId: Long): Flow<Playlist?> = dao.observePlaylist(playlistId).map { entity ->
        entity?.let {
            Playlist(
                id = it.id,
                name = it.name,
                description = it.description,
                coverKey = it.coverKey,
                createdAt = it.createdAt
            )
        }
    }

    fun observePlaylistTracks(playlistId: Long): Flow<List<AudioTrack>> = combine(
        dao.observeTracksForPlaylist(playlistId),
        dao.observeFavoriteIds()
    ) { entities, favoriteIds ->
        val favSet = favoriteIds.toSet()
        entities.map { it.toDomain(it.id in favSet) }
    }

    suspend fun getAllTracksSnapshot(): List<AudioTrack> {
        return dao.getAllTracksOnce().map { it.toDomain(isFavorite = false) }
    }

    suspend fun getTrackById(id: String): AudioTrack? {
        return dao.getTrackById(id)?.toDomain(isFavorite = false)
    }

    suspend fun scanDeviceLibrary(skipShortAudio: Boolean): Int {
        val found = scanner.scanMediaStore(skipShortAudio)
        if (found.isEmpty()) {
            dao.clearScannedTracks()
        } else {
            dao.removeStaleScannedTracks(found.map { it.id })
            dao.upsertTracks(found)
        }
        return found.size
    }

    suspend fun importAudioUris(uris: List<Uri>): List<AudioTrack> {
        val imported = mutableListOf<AudioTrack>()
        for (uri in uris) {
            val entity = scanner.importFromUri(uri) ?: continue
            dao.upsertTrack(entity)
            imported += entity.toDomain(isFavorite = false)
        }
        return imported
    }

    suspend fun toggleFavorite(trackId: String, currentlyFavorite: Boolean) {
        if (currentlyFavorite) {
            dao.removeFavorite(trackId)
        } else {
            dao.addFavorite(FavoriteEntity(trackId))
        }
    }

    suspend fun createPlaylist(name: String, description: String, coverKey: String): Long {
        return dao.insertPlaylist(
            PlaylistEntity(
                name = name.trim(),
                description = description.trim(),
                coverKey = coverKey
            )
        )
    }

    suspend fun updatePlaylist(playlist: Playlist) {
        dao.updatePlaylist(
            PlaylistEntity(
                id = playlist.id,
                name = playlist.name.trim(),
                description = playlist.description.trim(),
                coverKey = playlist.coverKey,
                createdAt = playlist.createdAt
            )
        )
    }

    suspend fun deletePlaylist(playlistId: Long) {
        dao.deletePlaylist(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: Long, trackId: String) {
        val nextPos = dao.getNextPlaylistPosition(playlistId)
        dao.addTrackToPlaylist(PlaylistTrackCrossRef(playlistId, trackId, position = nextPos))
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        dao.removeTrackFromPlaylist(playlistId, trackId)
    }

    suspend fun deleteImportedTrack(trackId: String) {
        dao.deleteTrack(trackId)
        dao.removeFavorite(trackId)
    }

    suspend fun saveCustomEqPreset(name: String, eq: EqualizerSettings) {
        val id = "custom_${System.currentTimeMillis()}"
        dao.upsertCustomEqPreset(
            CustomEqPresetEntity(
                id = id,
                name = name.trim(),
                bandLevelsCsv = eq.bandLevelsMb.joinToString(","),
                bassBoost = eq.bassBoostStrength,
                virtualizer = eq.virtualizerStrength
            )
        )
    }

    suspend fun deleteCustomEqPreset(presetId: String) {
        dao.deleteCustomEqPreset(presetId)
    }

    // Settings delegations
    suspend fun setThemeMode(mode: ThemeMode) = settingsDataStore.setThemeMode(mode)
    suspend fun setIgnoreAudioFocus(enabled: Boolean) = settingsDataStore.setIgnoreAudioFocus(enabled)
    suspend fun setPauseOnNoisy(enabled: Boolean) = settingsDataStore.setPauseOnNoisy(enabled)
    suspend fun setGaplessPlayback(enabled: Boolean) = settingsDataStore.setGaplessPlayback(enabled)
    suspend fun setSkipShortAudio(enabled: Boolean) = settingsDataStore.setSkipShortAudio(enabled)
    suspend fun setPlaybackSpeed(speed: Float) = settingsDataStore.setPlaybackSpeed(speed)
    suspend fun setShuffleEnabled(enabled: Boolean) = settingsDataStore.setShuffleEnabled(enabled)
    suspend fun setRepeatMode(mode: RepeatModeOption) = settingsDataStore.setRepeatMode(mode)
    suspend fun setSortOption(option: SortOption) = settingsDataStore.setSortOption(option)
    suspend fun updateEqualizer(transform: (EqualizerSettings) -> EqualizerSettings) =
        settingsDataStore.updateEqualizer(transform)

    private fun TrackEntity.toDomain(isFavorite: Boolean): AudioTrack = AudioTrack(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        uri = uri,
        artworkUri = artworkUri,
        dateAdded = dateAdded,
        isFavorite = isFavorite,
        isImported = isImported,
        folderPath = folderPath,
        folderName = folderName,
        filePath = filePath
    )
}

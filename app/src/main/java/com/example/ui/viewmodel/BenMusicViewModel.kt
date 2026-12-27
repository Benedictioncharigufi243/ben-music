package com.example.ui.viewmodel

import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.model.AppSettings
import com.example.data.model.AudioTrack
import com.example.data.model.EqPreset
import com.example.data.model.LibraryTab
import com.example.data.model.Playlist
import com.example.data.model.RepeatModeOption
import com.example.data.model.SortOption
import com.example.data.model.ThemeMode
import com.example.data.model.TrackLyrics
import com.example.playback.AudioEffectsHardwareInfo
import com.example.playback.PlaybackUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryFilterState(
    val searchQuery: String = "",
    val activeTab: LibraryTab = LibraryTab.TRACKS,
    val selectedFolder: String? = null,
    val selectedArtist: String? = null,
    val selectedAlbum: String? = null,
    val isScanning: Boolean = false
)

class BenMusicViewModel(
    private val application: Application,
    private val container: AppContainer
) : ViewModel() {

    private val repo = container.repository
    private val player = container.playbackController
    private val effects = container.audioEffectsManager
    private val toneGenerator = container.testToneGenerator
    private val lyricsLoader = container.lyricsLoader

    private var mediaStoreObserver: ContentObserver? = null
    private var debouncedScanJob: Job? = null
    private val manualLyricsCache = mutableMapOf<String, TrackLyrics>()

    val settings: StateFlow<AppSettings> = repo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings()
    )

    val allTracks: StateFlow<List<AudioTrack>> = repo.allTracksFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val playlists: StateFlow<List<Playlist>> = repo.playlistsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val customEqPresets: StateFlow<List<EqPreset>> = repo.customEqPresetsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val playbackState: StateFlow<PlaybackUiState> = player.state
    val hardwareInfo: StateFlow<AudioEffectsHardwareInfo> = effects.hardwareInfo

    private val _filterState = MutableStateFlow(LibraryFilterState())
    val filterState: StateFlow<LibraryFilterState> = _filterState.asStateFlow()

    private val _currentLyrics = MutableStateFlow<TrackLyrics?>(null)
    val currentLyrics: StateFlow<TrackLyrics?> = _currentLyrics.asStateFlow()

    private val _isLoadingLyrics = MutableStateFlow(false)
    val isLoadingLyrics: StateFlow<Boolean> = _isLoadingLyrics.asStateFlow()

    private val _isTestTonePlaying = MutableStateFlow(false)
    val isTestTonePlaying: StateFlow<Boolean> = _isTestTonePlaying.asStateFlow()

    private val _selectedPlaylistId = MutableStateFlow<Long?>(null)
    val selectedPlaylistId: StateFlow<Long?> = _selectedPlaylistId.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    val filteredTracks: StateFlow<List<AudioTrack>> = combine(
        allTracks,
        settings,
        _filterState
    ) { tracks, appSettings, filter ->
        val query = filter.searchQuery.trim().lowercase()
        val byTab = when (filter.activeTab) {
            LibraryTab.FAVORITES -> tracks.filter { it.isFavorite }
            LibraryTab.FOLDERS -> if (filter.selectedFolder != null) {
                tracks.filter { it.folderPath == filter.selectedFolder }
            } else tracks
            LibraryTab.ARTISTS -> if (filter.selectedArtist != null) {
                tracks.filter { it.artist == filter.selectedArtist }
            } else tracks
            LibraryTab.ALBUMS -> if (filter.selectedAlbum != null) {
                tracks.filter { it.album == filter.selectedAlbum }
            } else tracks
            LibraryTab.TRACKS -> tracks
        }
        val byQuery = if (query.isEmpty()) {
            byTab
        } else {
            byTab.filter {
                it.title.lowercase().contains(query) ||
                    it.artist.lowercase().contains(query) ||
                    it.album.lowercase().contains(query) ||
                    it.folderName.lowercase().contains(query)
            }
        }
        when (appSettings.sortOption) {
            SortOption.TITLE -> byQuery.sortedBy { it.title.lowercase() }
            SortOption.ARTIST -> byQuery.sortedBy { it.artist.lowercase() }
            SortOption.ALBUM -> byQuery.sortedBy { it.album.lowercase() }
            SortOption.DURATION -> byQuery.sortedByDescending { it.durationMs }
            SortOption.RECENT -> byQuery.sortedByDescending { it.dateAdded }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    init {
        player.connect()
        viewModelScope.launch {
            allTracks.collect { tracks ->
                player.updateTrackMetadataCache(tracks)
            }
        }
        // Automatically load offline lyrics whenever the active track changes
        viewModelScope.launch {
            playbackState
                .map { it.currentTrack }
                .distinctUntilChanged { old, new -> old?.id == new?.id }
                .collect { track ->
                    if (track == null) {
                        _currentLyrics.value = null
                        _isLoadingLyrics.value = false
                    } else {
                        val manual = manualLyricsCache[track.id]
                        if (manual != null) {
                            _currentLyrics.value = manual
                            _isLoadingLyrics.value = false
                        } else {
                            _isLoadingLyrics.value = true
                            _currentLyrics.value = lyricsLoader.loadLyrics(track)
                            _isLoadingLyrics.value = false
                        }
                    }
                }
        }
        registerMediaStoreObserver()
    }

    private fun registerMediaStoreObserver() {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                debouncedScanJob?.cancel()
                debouncedScanJob = viewModelScope.launch(Dispatchers.IO) {
                    delay(1200L)
                    runCatching {
                        repo.scanDeviceLibrary(settings.value.skipShortAudio)
                    }
                }
            }
        }
        runCatching {
            application.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                observer
            )
            mediaStoreObserver = observer
        }
    }

    // Library actions
    fun updateSearchQuery(query: String) {
        _filterState.value = _filterState.value.copy(searchQuery = query)
    }

    fun selectTab(tab: LibraryTab) {
        _filterState.value = _filterState.value.copy(
            activeTab = tab,
            selectedFolder = null,
            selectedArtist = null,
            selectedAlbum = null
        )
    }

    fun selectFolder(folderPath: String?) {
        _filterState.value = _filterState.value.copy(selectedFolder = folderPath)
    }

    fun selectArtist(artist: String?) {
        _filterState.value = _filterState.value.copy(selectedArtist = artist)
    }

    fun selectAlbum(album: String?) {
        _filterState.value = _filterState.value.copy(selectedAlbum = album)
    }

    fun scanDeviceLibrary(silent: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!silent) {
                _filterState.value = _filterState.value.copy(isScanning = true)
            }
            val result = runCatching {
                repo.scanDeviceLibrary(settings.value.skipShortAudio)
            }.onFailure { error ->
                if (error is CancellationException) throw error
            }
            if (!silent) {
                _filterState.value = _filterState.value.copy(isScanning = false)
                result
                    .onSuccess { count ->
                        if (count > 0) {
                            _snackbarEvents.emit("$count titre${if (count > 1) "s" else ""} trouvé${if (count > 1) "s" else ""} sur l'appareil")
                        } else {
                            _snackbarEvents.emit("Aucun fichier audio détecté. Essayez « Importer » dans Paramètres.")
                        }
                    }
                    .onFailure {
                        _snackbarEvents.emit("Échec du scan de la bibliothèque. Les titres existants sont conservés.")
                    }
            }
        }
    }

    fun importAudioFiles(uris: List<Uri>, playImmediately: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val imported = repo.importAudioUris(uris)
            if (imported.isNotEmpty()) {
                _snackbarEvents.emit(
                    "${imported.size} fichier${if (imported.size > 1) "s" else ""} importé${if (imported.size > 1) "s" else ""}"
                )
                if (playImmediately) {
                    player.playQueue(imported, startIndex = 0)
                }
            }
        }
    }

    fun loadLyricsFromUri(uri: Uri) {
        val activeTrack = playbackState.value.currentTrack ?: return
        viewModelScope.launch {
            val parsed = lyricsLoader.loadFromUri(uri, "Fichier .lrc")
            if (parsed != null) {
                manualLyricsCache[activeTrack.id] = parsed
                _currentLyrics.value = parsed
                _snackbarEvents.emit("Paroles chargées (${parsed.lines.size} lignes)")
            } else {
                _snackbarEvents.emit("Impossible de lire ce fichier de paroles")
            }
        }
    }

    fun deleteImportedTrack(track: AudioTrack) {
        if (!track.isImported) return
        viewModelScope.launch {
            repo.deleteImportedTrack(track.id)
            _snackbarEvents.emit("« ${track.title} » retiré de la bibliothèque")
        }
    }

    fun toggleFavorite(track: AudioTrack) {
        viewModelScope.launch {
            repo.toggleFavorite(track.id, track.isFavorite)
        }
    }

    // Playback & DJ Mode actions
    fun toggleDjMode() {
        val tracks = allTracks.value
        if (tracks.isEmpty()) {
            viewModelScope.launch {
                _snackbarEvents.emit("Ajoutez ou scannez des musiques pour lancer le mode DJ")
            }
            return
        }
        if (playbackState.value.isDjMode) {
            player.stopDjMode()
            viewModelScope.launch { _snackbarEvents.emit("Mode DJ désactivé") }
        } else {
            player.startDjMode(tracks)
            viewModelScope.launch { _snackbarEvents.emit("Mode DJ activé • Mix aléatoire avec fondu") }
        }
    }

    fun playTrack(track: AudioTrack, sourceList: List<AudioTrack>) {
        val list = if (sourceList.isNotEmpty()) sourceList else listOf(track)
        val index = list.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        player.playQueue(list, startIndex = index)
    }

    fun playAll(tracks: List<AudioTrack>, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        viewModelScope.launch { repo.setShuffleEnabled(shuffle) }
        val start = if (shuffle) tracks.indices.random() else 0
        player.playQueue(tracks, startIndex = start, shuffle = shuffle)
    }

    fun togglePlayPause() = player.togglePlayPause()
    fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    fun skipNext() = player.skipNext()
    fun skipPrevious() = player.skipPrevious()
    fun skipToQueueIndex(index: Int) = player.skipToQueueIndex(index)

    fun toggleShuffle() {
        val next = !playbackState.value.shuffleEnabled
        player.setShuffle(next)
        viewModelScope.launch { repo.setShuffleEnabled(next) }
    }

    fun cycleRepeatMode() {
        val next = when (playbackState.value.repeatMode) {
            RepeatModeOption.OFF -> RepeatModeOption.ALL
            RepeatModeOption.ALL -> RepeatModeOption.ONE
            RepeatModeOption.ONE -> RepeatModeOption.OFF
        }
        player.setRepeatMode(next)
        viewModelScope.launch { repo.setRepeatMode(next) }
    }

    fun setPlaybackSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
        viewModelScope.launch { repo.setPlaybackSpeed(speed) }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        player.setSleepTimerMinutes(minutes)
        viewModelScope.launch {
            if (minutes > 0) {
                _snackbarEvents.emit("Minuteur de sommeil réglé sur $minutes min")
            } else {
                _snackbarEvents.emit("Minuteur de sommeil désactivé")
            }
        }
    }

    fun setSleepAtEndOfTrack(enabled: Boolean) {
        player.setSleepAtEndOfTrack(enabled)
        viewModelScope.launch {
            if (enabled) {
                _snackbarEvents.emit("Arrêt prévu à la fin du morceau")
            } else {
                _snackbarEvents.emit("Minuteur de sommeil désactivé")
            }
        }
    }

    // Playlist actions
    fun openPlaylist(playlistId: Long?) {
        _selectedPlaylistId.value = playlistId
    }

    fun observePlaylist(playlistId: Long) = repo.observePlaylist(playlistId)
    fun observePlaylistTracks(playlistId: Long) = repo.observePlaylistTracks(playlistId)

    fun createPlaylist(name: String, description: String, coverKey: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repo.createPlaylist(name, description, coverKey)
            _snackbarEvents.emit("Playlist « ${name.trim()} » créée")
        }
    }

    fun updatePlaylist(playlist: Playlist) {
        if (playlist.name.isBlank()) return
        viewModelScope.launch {
            repo.updatePlaylist(playlist)
            _snackbarEvents.emit("Playlist mise à jour")
        }
    }

    fun deletePlaylist(playlist: Playlist) {
        viewModelScope.launch {
            repo.deletePlaylist(playlist.id)
            if (_selectedPlaylistId.value == playlist.id) {
                _selectedPlaylistId.value = null
            }
            _snackbarEvents.emit("Playlist « ${playlist.name} » supprimée")
        }
    }

    fun addTrackToPlaylist(playlistId: Long, track: AudioTrack, playlistName: String) {
        viewModelScope.launch {
            repo.addTrackToPlaylist(playlistId, track.id)
            _snackbarEvents.emit("Ajouté à « $playlistName »")
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, track: AudioTrack) {
        viewModelScope.launch {
            repo.removeTrackFromPlaylist(playlistId, track.id)
            _snackbarEvents.emit("Retiré de la playlist")
        }
    }

    // Equalizer actions
    fun setEqEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.updateEqualizer { it.copy(enabled = enabled) }
        }
    }

    fun applyEqPreset(preset: EqPreset) {
        viewModelScope.launch {
            repo.updateEqualizer {
                it.copy(
                    enabled = true,
                    activePresetId = preset.id,
                    bandLevelsMb = preset.bandLevelsMb,
                    bassBoostStrength = preset.bassBoost,
                    virtualizerStrength = preset.virtualizer
                )
            }
        }
    }

    fun updateEqBand(index: Int, levelMb: Int) {
        viewModelScope.launch {
            repo.updateEqualizer { current ->
                val updated = current.bandLevelsMb.toMutableList()
                while (updated.size < 5) updated.add(0)
                if (index in updated.indices) {
                    updated[index] = levelMb
                }
                current.copy(
                    enabled = true,
                    activePresetId = "custom",
                    bandLevelsMb = updated
                )
            }
        }
    }

    fun setBassBoost(strength: Int) {
        viewModelScope.launch {
            repo.updateEqualizer { it.copy(enabled = true, bassBoostStrength = strength.coerceIn(0, 1000)) }
        }
    }

    fun setVirtualizer(strength: Int) {
        viewModelScope.launch {
            repo.updateEqualizer { it.copy(enabled = true, virtualizerStrength = strength.coerceIn(0, 1000)) }
        }
    }

    fun setLoudnessGain(gainMb: Int) {
        viewModelScope.launch {
            repo.updateEqualizer { it.copy(enabled = true, loudnessGainMb = gainMb.coerceIn(0, 1200)) }
        }
    }

    fun resetEqualizer() {
        applyEqPreset(EqPreset.BUILT_IN.first())
        viewModelScope.launch {
            repo.updateEqualizer { it.copy(loudnessGainMb = 0) }
            _snackbarEvents.emit("Égaliseur réinitialisé")
        }
    }

    fun saveCustomEqPreset(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repo.saveCustomEqPreset(name, settings.value.equalizer)
            _snackbarEvents.emit("Préréglage « ${name.trim()} » enregistré")
        }
    }

    fun deleteCustomEqPreset(preset: EqPreset) {
        viewModelScope.launch {
            repo.deleteCustomEqPreset(preset.id)
            _snackbarEvents.emit("Préréglage supprimé")
        }
    }

    fun toggleTestTone() {
        if (_isTestTonePlaying.value) {
            toneGenerator.stop()
            _isTestTonePlaying.value = false
        } else {
            _isTestTonePlaying.value = true
            toneGenerator.start(viewModelScope) {
                _isTestTonePlaying.value = false
            }
        }
    }

    // Settings actions
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repo.setThemeMode(mode) }
    }

    fun cycleDayDarkMode() {
        val current = settings.value.themeMode
        val next = if (current == ThemeMode.LIGHT) ThemeMode.DARK else ThemeMode.LIGHT
        setThemeMode(next)
    }

    fun setIgnoreAudioFocus(enabled: Boolean) {
        viewModelScope.launch {
            repo.setIgnoreAudioFocus(enabled)
            _snackbarEvents.emit(
                if (enabled) "La musique continuera même pendant une vidéo"
                else "La musique se mettra en pause si une vidéo démarre"
            )
        }
    }

    fun setPauseOnNoisy(enabled: Boolean) {
        viewModelScope.launch { repo.setPauseOnNoisy(enabled) }
    }

    fun setGaplessPlayback(enabled: Boolean) {
        viewModelScope.launch { repo.setGaplessPlayback(enabled) }
    }

    fun setSkipShortAudio(enabled: Boolean) {
        viewModelScope.launch { repo.setSkipShortAudio(enabled) }
    }

    fun setSortOption(option: SortOption) {
        viewModelScope.launch { repo.setSortOption(option) }
    }

    override fun onCleared() {
        toneGenerator.stop()
        debouncedScanJob?.cancel()
        mediaStoreObserver?.let { observer ->
            runCatching { application.contentResolver.unregisterContentObserver(observer) }
        }
        super.onCleared()
    }

    class Factory(
        private val application: Application,
        private val container: AppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BenMusicViewModel(application, container) as T
        }
    }
}

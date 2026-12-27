package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AudioTrack
import com.example.data.model.CoverStyle
import com.example.ui.components.AddToPlaylistSheet
import com.example.ui.components.MiniPlayerBar
import com.example.ui.screens.EqualizerScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NowPlayingSheet
import com.example.ui.screens.PlaylistEditorDialog
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SleepTimerModalSheet
import com.example.ui.viewmodel.BenMusicViewModel

enum class MainDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    LIBRARY("library", "Musique", Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic),
    PLAYLISTS("playlists", "Playlists", Icons.Rounded.QueueMusic, Icons.Outlined.QueueMusic),
    EQUALIZER("equalizer", "Égaliseur", Icons.Rounded.GraphicEq, Icons.Outlined.GraphicEq),
    SETTINGS("settings", "Paramètres", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

@Composable
fun BenMusicApp(viewModel: BenMusicViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val filteredTracks by viewModel.filteredTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val customPresets by viewModel.customEqPresets.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val hardwareInfo by viewModel.hardwareInfo.collectAsStateWithLifecycle()
    val selectedPlaylistId by viewModel.selectedPlaylistId.collectAsStateWithLifecycle()
    val isTestTonePlaying by viewModel.isTestTonePlaying.collectAsStateWithLifecycle()
    val currentLyrics by viewModel.currentLyrics.collectAsStateWithLifecycle()
    val isLoadingLyrics by viewModel.isLoadingLyrics.collectAsStateWithLifecycle()

    var currentDestination by remember { mutableStateOf(MainDestination.LIBRARY) }
    var isPlayerExpanded by remember { mutableStateOf(false) }
    var trackForPlaylistSheet by remember { mutableStateOf<AudioTrack?>(null) }
    var showQuickCreatePlaylist by remember { mutableStateOf(false) }
    var showGlobalSleepSheet by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Gracefully continue either way */ }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.scanDeviceLibrary()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val notifGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!notifGranted) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    val importAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importAudioFiles(uris, playImmediately = allTracks.isEmpty())
        }
    }

    val importLrcLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.loadLyricsFromUri(uri)
        }
    }

    val triggerScan: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            audioPermission
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.scanDeviceLibrary()
        } else {
            audioPermissionLauncher.launch(audioPermission)
        }
    }

    val triggerImport: () -> Unit = {
        importAudioLauncher.launch(arrayOf("audio/*"))
    }

    val triggerPickLrc: () -> Unit = {
        importLrcLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
    }

    // Fast automatic silent scan on launch: cached Room library renders instantly (<1s),
    // then MediaStore index refreshes automatically in the background.
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            audioPermission
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.scanDeviceLibrary(silent = true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val notifGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!notifGranted) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        } else {
            audioPermissionLauncher.launch(audioPermission)
        }
    }

    val hasMiniPlayer = playbackState.currentTrack != null

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (!useRail) {
                    Column {
                        AnimatedVisibility(
                            visible = hasMiniPlayer,
                            enter = slideInVertically { it } + fadeIn(),
                            exit = slideOutVertically { it } + fadeOut()
                        ) {
                            playbackState.currentTrack?.let { current ->
                                MiniPlayerBar(
                                    track = current,
                                    isPlaying = playbackState.isPlaying,
                                    positionMs = playbackState.positionMs,
                                    durationMs = playbackState.durationMs,
                                    onExpand = { isPlayerExpanded = true },
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onNext = viewModel::skipNext
                                )
                            }
                        }
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            MainDestination.entries.forEach { dest ->
                                val selected = currentDestination == dest
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentDestination = dest },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label, maxLines = 1) },
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (useRail) 0.dp else innerPadding.calculateBottomPadding())
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.statusBars)
                    ) {
                        MainDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentDestination = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.statusBars)
                ) {
                    Crossfade(
                        targetState = currentDestination,
                        label = "main_nav_crossfade"
                    ) { dest ->
                        when (dest) {
                            MainDestination.LIBRARY -> LibraryScreen(
                                allTracks = allTracks,
                                filteredTracks = filteredTracks,
                                playlistCount = playlists.size,
                                filterState = filterState,
                                settings = settings,
                                playbackState = playbackState,
                                bottomPaddingDp = if (useRail && hasMiniPlayer) 86 else 12,
                                onSearchChange = viewModel::updateSearchQuery,
                                onSelectTab = viewModel::selectTab,
                                onSelectFolder = viewModel::selectFolder,
                                onSelectArtist = viewModel::selectArtist,
                                onSelectAlbum = viewModel::selectAlbum,
                                onSortChange = viewModel::setSortOption,
                                onToggleDjMode = viewModel::toggleDjMode,
                                onScanClick = triggerScan,
                                onImportClick = triggerImport,
                                onPlayTrack = viewModel::playTrack,
                                onPlayAll = viewModel::playAll,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onAddToPlaylist = { trackForPlaylistSheet = it },
                                onDeleteImported = viewModel::deleteImportedTrack,
                                onToggleTheme = viewModel::cycleDayDarkMode,
                                onOpenEqualizer = { currentDestination = MainDestination.EQUALIZER },
                                onOpenSleepTimer = { showGlobalSleepSheet = true }
                            )

                            MainDestination.PLAYLISTS -> PlaylistsScreen(
                                playlists = playlists,
                                allTracks = allTracks,
                                selectedPlaylistId = selectedPlaylistId,
                                playbackState = playbackState,
                                bottomPaddingDp = if (useRail && hasMiniPlayer) 86 else 12,
                                viewModel = viewModel,
                                onCreatePlaylist = viewModel::createPlaylist,
                                onUpdatePlaylist = viewModel::updatePlaylist,
                                onDeletePlaylist = viewModel::deletePlaylist,
                                onOpenPlaylist = viewModel::openPlaylist,
                                onOpenFolders = {
                                    viewModel.selectTab(com.example.data.model.LibraryTab.FOLDERS)
                                    currentDestination = MainDestination.LIBRARY
                                },
                                onPlayTrack = viewModel::playTrack,
                                onPlayAll = viewModel::playAll,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onAddToPlaylistSheet = { trackForPlaylistSheet = it }
                            )

                            MainDestination.EQUALIZER -> EqualizerScreen(
                                eqSettings = settings.equalizer,
                                hardwareInfo = hardwareInfo,
                                customPresets = customPresets,
                                isTestTonePlaying = isTestTonePlaying,
                                bottomPaddingDp = if (useRail && hasMiniPlayer) 86 else 12,
                                onToggleEnabled = viewModel::setEqEnabled,
                                onApplyPreset = viewModel::applyEqPreset,
                                onUpdateBand = viewModel::updateEqBand,
                                onBassBoostChange = viewModel::setBassBoost,
                                onVirtualizerChange = viewModel::setVirtualizer,
                                onLoudnessChange = viewModel::setLoudnessGain,
                                onReset = viewModel::resetEqualizer,
                                onSaveCustomPreset = viewModel::saveCustomEqPreset,
                                onDeleteCustomPreset = viewModel::deleteCustomEqPreset,
                                onToggleTestTone = viewModel::toggleTestTone
                            )

                            MainDestination.SETTINGS -> SettingsScreen(
                                settings = settings,
                                trackCount = allTracks.size,
                                playlistCount = playlists.size,
                                sleepTimerRemainingSec = playbackState.sleepTimerRemainingSec,
                                sleepAtEndOfTrack = playbackState.sleepAtEndOfTrack,
                                bottomPaddingDp = if (useRail && hasMiniPlayer) 86 else 12,
                                onThemeModeChange = viewModel::setThemeMode,
                                onIgnoreAudioFocusChange = viewModel::setIgnoreAudioFocus,
                                onPauseOnNoisyChange = viewModel::setPauseOnNoisy,
                                onGaplessChange = viewModel::setGaplessPlayback,
                                onSkipShortChange = viewModel::setSkipShortAudio,
                                onPlaybackSpeedChange = viewModel::setPlaybackSpeed,
                                onOpenSleepTimer = { showGlobalSleepSheet = true },
                                onScanClick = triggerScan,
                                onImportClick = triggerImport
                            )
                        }
                    }

                    if (useRail && hasMiniPlayer) {
                        playbackState.currentTrack?.let { current ->
                            MiniPlayerBar(
                                track = current,
                                isPlaying = playbackState.isPlaying,
                                positionMs = playbackState.positionMs,
                                durationMs = playbackState.durationMs,
                                onExpand = { isPlayerExpanded = true },
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onNext = viewModel::skipNext,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 12.dp)
                            )
                        }
                    }
                }
            }
        }

        // Full-Screen Now Playing Overlay
        AnimatedVisibility(
            visible = isPlayerExpanded && playbackState.currentTrack != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            NowPlayingSheet(
                playbackState = playbackState,
                ignoreAudioFocus = settings.ignoreAudioFocus,
                lyrics = currentLyrics,
                isLoadingLyrics = isLoadingLyrics,
                onDismiss = { isPlayerExpanded = false },
                onTogglePlayPause = viewModel::togglePlayPause,
                onSeekTo = viewModel::seekTo,
                onNext = viewModel::skipNext,
                onPrevious = viewModel::skipPrevious,
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onToggleFavorite = viewModel::toggleFavorite,
                onAddToPlaylist = { trackForPlaylistSheet = it },
                onOpenEqualizer = { currentDestination = MainDestination.EQUALIZER },
                onToggleDjMode = viewModel::toggleDjMode,
                onPickLrcFile = triggerPickLrc,
                onSetSpeed = viewModel::setPlaybackSpeed,
                onSetSleepTimer = viewModel::setSleepTimerMinutes,
                onSetSleepAtEndOfTrack = viewModel::setSleepAtEndOfTrack,
                onSkipToQueueIndex = viewModel::skipToQueueIndex
            )
        }
    }

    if (showGlobalSleepSheet) {
        SleepTimerModalSheet(
            remainingSec = playbackState.sleepTimerRemainingSec,
            stopAtEndOfTrack = playbackState.sleepAtEndOfTrack,
            onDismiss = { showGlobalSleepSheet = false },
            onSelectMinutes = { mins ->
                viewModel.setSleepTimerMinutes(mins)
                showGlobalSleepSheet = false
            },
            onSelectEndOfTrack = {
                viewModel.setSleepAtEndOfTrack(true)
                showGlobalSleepSheet = false
            }
        )
    }

    // Add to Playlist Modal Sheet
    trackForPlaylistSheet?.let { track ->
        AddToPlaylistSheet(
            track = track,
            playlists = playlists,
            onDismiss = { trackForPlaylistSheet = null },
            onSelectPlaylist = { playlist ->
                viewModel.addTrackToPlaylist(playlist.id, track, playlist.name)
                trackForPlaylistSheet = null
            },
            onCreateNewPlaylist = {
                showQuickCreatePlaylist = true
            }
        )
    }

    if (showQuickCreatePlaylist) {
        PlaylistEditorDialog(
            title = "Nouvelle playlist",
            initialName = "",
            initialDescription = "",
            initialCoverKey = CoverStyle.SUNRISE.key,
            confirmLabel = "Créer",
            onDismiss = { showQuickCreatePlaylist = false },
            onConfirm = { name, desc, cover ->
                viewModel.createPlaylist(name, desc, cover)
                showQuickCreatePlaylist = false
            }
        )
    }
}

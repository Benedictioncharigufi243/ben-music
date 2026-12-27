package com.example.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.local.PlaybackStateStore
import com.example.data.local.SavedPlaybackSnapshot
import com.example.data.model.AudioTrack
import com.example.data.model.RepeatModeOption
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val currentTrack: AudioTrack? = null,
    val queue: List<AudioTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeOption = RepeatModeOption.OFF,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerRemainingSec: Int = 0,
    val sleepAtEndOfTrack: Boolean = false,
    val isDjMode: Boolean = false
)

class PlaybackController(
    private val context: Context,
    private val playbackStateStore: PlaybackStateStore
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var progressJob: Job? = null
    private var sleepTimerJob: Job? = null

    private var trackMap: Map<String, AudioTrack> = emptyMap()
    private var hasAttemptedRestore = false
    private var lastObservedMediaId: String? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    fun connect() {
        if (controllerFuture != null || mediaController != null) return
        val token = SessionToken(context, ComponentName(context, BenMusicPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                val controller = runCatching { future.get() }.getOrNull() ?: return@addListener
                mediaController = controller
                attachListener(controller)
                syncFromController(controller)
                startProgressLoop()
            },
            MoreExecutors.directExecutor()
        )
    }

    private fun attachListener(controller: MediaController) {
        controller.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncFromController(controller)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && _state.value.sleepAtEndOfTrack) {
                    _state.update { it.copy(sleepAtEndOfTrack = false, sleepTimerRemainingSec = 0) }
                }
                syncFromController(controller)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val newId = mediaItem?.mediaId
                val prevId = lastObservedMediaId
                lastObservedMediaId = newId

                // Stop playback at end of current track if sleep-at-end-of-track is armed
                if (_state.value.sleepAtEndOfTrack && prevId != null && newId != prevId &&
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
                ) {
                    controller.pause()
                    controller.volume = 1.0f
                    _state.update { it.copy(sleepAtEndOfTrack = false, sleepTimerRemainingSec = 0) }
                }
                syncFromController(controller)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                syncFromController(controller)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                syncFromController(controller)
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                syncFromController(controller)
            }
        })
    }

    private fun syncFromController(controller: MediaController) {
        val currentId = controller.currentMediaItem?.mediaId
        lastObservedMediaId = currentId
        val queueIds = (0 until controller.mediaItemCount).map { controller.getMediaItemAt(it).mediaId }
        val resolvedQueue = queueIds.mapIndexedNotNull { idx, id ->
            trackMap[id] ?: controller.getMediaItemAt(idx).toFallbackTrack()
        }
        val currentTrack = currentId?.let { id ->
            trackMap[id] ?: controller.currentMediaItem?.toFallbackTrack()
        }
        val repeatOption = when (controller.repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatModeOption.ONE
            Player.REPEAT_MODE_ALL -> RepeatModeOption.ALL
            else -> RepeatModeOption.OFF
        }
        val duration = controller.duration.takeIf { it > 0L } ?: currentTrack?.durationMs ?: 0L

        _state.update { prev ->
            prev.copy(
                currentTrack = currentTrack,
                queue = resolvedQueue,
                currentIndex = controller.currentMediaItemIndex,
                isPlaying = controller.isPlaying,
                isBuffering = controller.playbackState == Player.STATE_BUFFERING,
                positionMs = controller.currentPosition.coerceAtLeast(0L),
                durationMs = duration,
                shuffleEnabled = controller.shuffleModeEnabled,
                repeatMode = repeatOption,
                playbackSpeed = controller.playbackParameters.speed
            )
        }
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val controller = mediaController
                if (controller != null && controller.mediaItemCount > 0) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val dur = controller.duration.takeIf { it > 0L }
                        ?: _state.value.currentTrack?.durationMs ?: 0L

                    // Smooth DJ mode volume fade-in (1.5s) and fade-out (2.5s) transitions
                    if (_state.value.isDjMode && controller.isPlaying && dur > 8_000L) {
                        val remaining = (dur - pos).coerceAtLeast(0L)
                        val vol = when {
                            pos < 1_500L -> (0.28f + 0.72f * (pos / 1_500f)).coerceIn(0.28f, 1.0f)
                            remaining < 2_500L -> (0.25f + 0.75f * (remaining / 2_500f)).coerceIn(0.25f, 1.0f)
                            else -> 1.0f
                        }
                        if (kotlin.math.abs(controller.volume - vol) > 0.02f) {
                            controller.volume = vol
                        }
                    } else if (controller.volume != 1.0f) {
                        controller.volume = 1.0f
                    }

                    _state.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = dur,
                            isPlaying = controller.isPlaying
                        )
                    }
                }
                delay(180L)
            }
        }
    }

    fun restoreSavedStateIfEmpty(allTracks: List<AudioTrack>) {
        if (allTracks.isEmpty()) return
        trackMap = allTracks.associateBy { it.id }

        if (_state.value.currentTrack != null || hasAttemptedRestore) {
            val activeId = _state.value.currentTrack?.id ?: return
            trackMap[activeId]?.let { updated ->
                _state.update { it.copy(currentTrack = updated) }
            }
            return
        }
        hasAttemptedRestore = true

        val saved = playbackStateStore.load()
        if (saved.queueTrackIds.isEmpty()) return

        val restoredQueue = saved.queueTrackIds.mapNotNull { trackMap[it] }
        if (restoredQueue.isEmpty()) return

        val targetIndex = saved.currentTrackId?.let { id ->
            restoredQueue.indexOfFirst { it.id == id }.takeIf { it >= 0 }
        } ?: saved.currentIndex.coerceIn(0, restoredQueue.lastIndex)
        val targetTrack = restoredQueue[targetIndex]
        val repeatOption = runCatching { RepeatModeOption.valueOf(saved.repeatModeName) }
            .getOrDefault(RepeatModeOption.OFF)

        _state.update {
            it.copy(
                currentTrack = targetTrack,
                queue = restoredQueue,
                currentIndex = targetIndex,
                positionMs = saved.positionMs,
                durationMs = targetTrack.durationMs,
                shuffleEnabled = saved.shuffleEnabled,
                repeatMode = repeatOption,
                playbackSpeed = saved.playbackSpeed
            )
        }

        val prepareController: (MediaController) -> Unit = { controller ->
            if (controller.mediaItemCount == 0) {
                scope.launch(Dispatchers.IO) {
                    val mediaItems = restoredQueue.mapIndexed { idx, track ->
                        track.toMedia3Item(context, includeArtworkBytes = idx == targetIndex)
                    }
                    scope.launch(Dispatchers.Main.immediate) {
                        if (controller.mediaItemCount == 0) {
                            controller.shuffleModeEnabled = saved.shuffleEnabled
                            controller.repeatMode = when (repeatOption) {
                                RepeatModeOption.ONE -> Player.REPEAT_MODE_ONE
                                RepeatModeOption.ALL -> Player.REPEAT_MODE_ALL
                                RepeatModeOption.OFF -> Player.REPEAT_MODE_OFF
                            }
                            controller.playbackParameters = PlaybackParameters(saved.playbackSpeed)
                            controller.setMediaItems(mediaItems, targetIndex, saved.positionMs)
                            controller.prepare()
                            controller.pause()
                        }
                    }
                }
            }
        }

        val controller = mediaController
        if (controller != null) {
            prepareController(controller)
        } else {
            controllerFuture?.addListener(
                { runCatching { controllerFuture?.get() }.getOrNull()?.let(prepareController) },
                MoreExecutors.directExecutor()
            )
        }
    }

    /**
     * Launches DJ Mode: builds a fresh randomized queue (avoiding immediate repeat of the
     * currently playing track), loops continuously, and enables smooth volume fade transitions.
     */
    fun startDjMode(tracks: List<AudioTrack>) {
        if (tracks.isEmpty()) return
        val currentId = _state.value.currentTrack?.id
        val shuffled = tracks.shuffled().toMutableList()
        if (shuffled.size > 1 && shuffled.first().id == currentId) {
            val swap = shuffled.removeAt(0)
            shuffled.add(swap)
        }
        _state.update { it.copy(isDjMode = true) }
        playQueue(
            tracks = shuffled,
            startIndex = 0,
            shuffle = false,
            repeatModeOverride = RepeatModeOption.ALL,
            keepDjMode = true
        )
    }

    fun stopDjMode() {
        _state.update { it.copy(isDjMode = false) }
        mediaController?.volume = 1.0f
    }

    fun playQueue(
        tracks: List<AudioTrack>,
        startIndex: Int = 0,
        shuffle: Boolean? = null,
        repeatModeOverride: RepeatModeOption? = null,
        keepDjMode: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        connect()
        trackMap = trackMap + tracks.associateBy { it.id }
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)

        if (!keepDjMode) {
            _state.update { it.copy(isDjMode = false) }
        }

        val execute: (MediaController) -> Unit = { controller ->
            scope.launch(Dispatchers.IO) {
                val mediaItems = tracks.mapIndexed { idx, track ->
                    track.toMedia3Item(context, includeArtworkBytes = idx == safeIndex)
                }
                scope.launch(Dispatchers.Main.immediate) {
                    if (shuffle != null) {
                        controller.shuffleModeEnabled = shuffle
                    }
                    if (repeatModeOverride != null) {
                        controller.repeatMode = when (repeatModeOverride) {
                            RepeatModeOption.OFF -> Player.REPEAT_MODE_OFF
                            RepeatModeOption.ALL -> Player.REPEAT_MODE_ALL
                            RepeatModeOption.ONE -> Player.REPEAT_MODE_ONE
                        }
                    }
                    controller.volume = if (keepDjMode) 0.35f else 1.0f
                    controller.setMediaItems(mediaItems, safeIndex, 0L)
                    controller.prepare()
                    controller.play()
                    syncFromController(controller)
                    persistSnapshot(
                        tracks,
                        safeIndex,
                        0L,
                        controller.shuffleModeEnabled,
                        controller.repeatMode,
                        controller.playbackParameters.speed
                    )
                }
            }
        }

        val current = mediaController
        if (current != null) {
            execute(current)
        } else {
            controllerFuture?.addListener(
                { runCatching { controllerFuture?.get() }.getOrNull()?.let(execute) },
                MoreExecutors.directExecutor()
            )
        }
    }

    fun updateTrackMetadataCache(tracks: List<AudioTrack>) {
        restoreSavedStateIfEmpty(tracks)
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
            playbackStateStore.updatePositionOnly(
                trackId = controller.currentMediaItem?.mediaId,
                index = controller.currentMediaItemIndex,
                positionMs = controller.currentPosition.coerceAtLeast(0L)
            )
        } else {
            if (controller.playbackState == Player.STATE_ENDED) {
                controller.seekToDefaultPosition(0)
            }
            controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        mediaController?.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
        playbackStateStore.updatePositionOnly(
            trackId = _state.value.currentTrack?.id,
            index = _state.value.currentIndex.coerceAtLeast(0),
            positionMs = clamped
        )
    }

    fun skipNext() {
        mediaController?.let {
            if (it.hasNextMediaItem()) it.seekToNextMediaItem()
            else if (it.mediaItemCount > 0) it.seekToDefaultPosition(0)
            it.play()
        }
    }

    fun skipPrevious() {
        mediaController?.let {
            if (it.currentPosition > 3_000L) {
                it.seekTo(0L)
            } else if (it.hasPreviousMediaItem()) {
                it.seekToPreviousMediaItem()
            } else if (it.mediaItemCount > 0) {
                it.seekToDefaultPosition(it.mediaItemCount - 1)
            }
            it.play()
        }
    }

    fun skipToQueueIndex(index: Int) {
        mediaController?.let {
            if (index in 0 until it.mediaItemCount) {
                it.seekToDefaultPosition(index)
                it.play()
            }
        }
    }

    fun setShuffle(enabled: Boolean) {
        mediaController?.shuffleModeEnabled = enabled
        _state.update { it.copy(shuffleEnabled = enabled) }
        persistCurrentState()
    }

    fun setRepeatMode(mode: RepeatModeOption) {
        val media3Mode = when (mode) {
            RepeatModeOption.OFF -> Player.REPEAT_MODE_OFF
            RepeatModeOption.ALL -> Player.REPEAT_MODE_ALL
            RepeatModeOption.ONE -> Player.REPEAT_MODE_ONE
        }
        mediaController?.repeatMode = media3Mode
        _state.update { it.copy(repeatMode = mode) }
        persistCurrentState()
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        mediaController?.playbackParameters = PlaybackParameters(clamped)
        _state.update { it.copy(playbackSpeed = clamped) }
        persistCurrentState()
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _state.update { it.copy(sleepTimerRemainingSec = 0, sleepAtEndOfTrack = false) }
            return
        }
        val totalSeconds = minutes * 60
        _state.update { it.copy(sleepTimerRemainingSec = totalSeconds, sleepAtEndOfTrack = false) }
        sleepTimerJob = scope.launch {
            var remaining = totalSeconds
            while (isActive && remaining > 0) {
                delay(1000L)
                remaining--
                _state.update { it.copy(sleepTimerRemainingSec = remaining) }
            }
            if (remaining <= 0) {
                mediaController?.pause()
            }
        }
    }

    fun setSleepAtEndOfTrack(enabled: Boolean) {
        sleepTimerJob?.cancel()
        _state.update { it.copy(sleepTimerRemainingSec = 0, sleepAtEndOfTrack = enabled) }
    }

    private fun persistSnapshot(
        tracks: List<AudioTrack>,
        index: Int,
        posMs: Long,
        shuffle: Boolean,
        media3Repeat: Int,
        speed: Float
    ) {
        val repeatName = when (media3Repeat) {
            Player.REPEAT_MODE_ONE -> RepeatModeOption.ONE.name
            Player.REPEAT_MODE_ALL -> RepeatModeOption.ALL.name
            else -> RepeatModeOption.OFF.name
        }
        playbackStateStore.save(
            SavedPlaybackSnapshot(
                queueTrackIds = tracks.map { it.id },
                currentTrackId = tracks.getOrNull(index)?.id,
                currentIndex = index,
                positionMs = posMs,
                shuffleEnabled = shuffle,
                repeatModeName = repeatName,
                playbackSpeed = speed
            )
        )
    }

    private fun persistCurrentState() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        playbackStateStore.save(
            SavedPlaybackSnapshot(
                queueTrackIds = st.queue.map { it.id },
                currentTrackId = st.currentTrack?.id,
                currentIndex = st.currentIndex.coerceAtLeast(0),
                positionMs = st.positionMs,
                shuffleEnabled = st.shuffleEnabled,
                repeatModeName = st.repeatMode.name,
                playbackSpeed = st.playbackSpeed
            )
        )
    }

    fun release() {
        progressJob?.cancel()
        sleepTimerJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
    }

    private fun MediaItem.toFallbackTrack(): AudioTrack {
        val meta = mediaMetadata
        return AudioTrack(
            id = mediaId,
            title = meta.title?.toString() ?: "Titre inconnu",
            artist = meta.artist?.toString() ?: "Artiste inconnu",
            album = meta.albumTitle?.toString() ?: "Album inconnu",
            durationMs = meta.extras?.getLong("duration_ms") ?: 0L,
            uri = localConfiguration?.uri?.toString() ?: "",
            artworkUri = meta.artworkUri?.toString()
        )
    }
}

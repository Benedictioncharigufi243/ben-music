package com.example.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.BenMusicApplication
import com.example.MainActivity
import com.example.R
import com.example.data.local.SavedPlaybackSnapshot
import com.example.data.model.AudioTrack
import com.example.data.model.RepeatModeOption
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class BenMusicPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var snapshotJob: Job? = null

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        // Explicit Media3 notification provider wired to our notification channel so
        // artwork + Previous / Play-Pause / Next always appear on lockscreen & shade.
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setChannelName(R.string.notification_channel_name)
            .build()
        notificationProvider.setSmallIcon(R.drawable.ic_stat_music_note)
        setMediaNotificationProvider(notificationProvider)

        val app = application as BenMusicApplication
        val effectsManager = app.container.audioEffectsManager
        val playbackStateStore = app.container.playbackStateStore

        // Support broad audio formats (MP3, AAC, M4A, FLAC, OGG, Opus, WAV, AMR, MKV audio, etc.)
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
        val mediaSourceFactory = DefaultMediaSourceFactory(this, extractorsFactory)

        // WAKE_MODE_LOCAL keeps CPU awake so music continues smoothly with the screen off.
        // handleAudioFocus = false by default so playback continues even when another app plays a video.
        player = ExoPlayer.Builder(this, mediaSourceFactory)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId > 0) {
                    effectsManager.attachToSession(audioSessionId)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                persistFullSnapshot(commitImmediately = false)
                enrichCurrentArtworkBytes()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                persistFullSnapshot(commitImmediately = !isPlaying)
                if (isPlaying) {
                    enrichCurrentArtworkBytes()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                    persistFullSnapshot(commitImmediately = false)
                }
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                persistFullSnapshot(commitImmediately = false)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                persistFullSnapshot(commitImmediately = false)
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                persistFullSnapshot(commitImmediately = false)
            }
        })

        if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET && player.audioSessionId > 0) {
            effectsManager.attachToSession(player.audioSessionId)
        }

        val sessionActivityIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            sessionActivityIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
                    .buildUpon()
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                    .add(Player.COMMAND_PLAY_PAUSE)
                    .build()

                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailablePlayerCommands(playerCommands)
                    .build()
            }

            override fun onPlaybackResumption(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
                serviceScope.launch {
                    val result = runCatching {
                        val saved = playbackStateStore.load()
                        val allTracks = app.container.repository.getAllTracksSnapshot()
                        val trackById = allTracks.associateBy { it.id }

                        val restoredTracks = saved.queueTrackIds.mapNotNull { trackById[it] }
                        if (restoredTracks.isEmpty()) {
                            return@runCatching null
                        }
                        val targetIndex = saved.currentTrackId?.let { id ->
                            restoredTracks.indexOfFirst { it.id == id }.takeIf { it >= 0 }
                        } ?: saved.currentIndex.coerceIn(0, restoredTracks.lastIndex)

                        // Restore shuffle/repeat/speed immediately before resuming
                        player.shuffleModeEnabled = saved.shuffleEnabled
                        player.repeatMode = when (runCatching { RepeatModeOption.valueOf(saved.repeatModeName) }.getOrNull()) {
                            RepeatModeOption.ONE -> Player.REPEAT_MODE_ONE
                            RepeatModeOption.ALL -> Player.REPEAT_MODE_ALL
                            else -> Player.REPEAT_MODE_OFF
                        }
                        player.playbackParameters = PlaybackParameters(saved.playbackSpeed)

                        val mediaItems = restoredTracks.mapIndexed { idx, track ->
                            track.toMedia3Item(
                                context = this@BenMusicPlaybackService,
                                includeArtworkBytes = idx == targetIndex
                            )
                        }
                        MediaSession.MediaItemsWithStartPosition(
                            mediaItems,
                            targetIndex,
                            saved.positionMs.coerceAtLeast(0L)
                        )
                    }.getOrNull()

                    if (result != null) {
                        future.set(result)
                    } else {
                        future.setException(IllegalStateException("Aucun morceau à reprendre"))
                    }
                }
                return future
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(pendingIntent)
            .setCallback(callback)
            .build()

        // Dynamically keep audio focus bypass, noisy pause, and playback speed in sync
        serviceScope.launch {
            app.container.settingsDataStore.settingsFlow
                .map { Triple(it.ignoreAudioFocus, it.pauseOnNoisy, it.playbackSpeed) }
                .distinctUntilChanged()
                .collect { (ignoreFocus, pauseOnNoisy, speed) ->
                    player.setAudioAttributes(audioAttributes, /* handleAudioFocus = */ !ignoreFocus)
                    player.setHandleAudioBecomingNoisy(pauseOnNoisy)
                    if (player.playbackParameters.speed != speed) {
                        player.playbackParameters = PlaybackParameters(speed)
                    }
                }
        }

        serviceScope.launch {
            app.container.settingsDataStore.settingsFlow
                .map { it.equalizer }
                .distinctUntilChanged()
                .collect { eqSettings ->
                    effectsManager.applySettings(eqSettings)
                }
        }

        // Save exact second periodically while playing so reboot/crash loses <2s at most
        snapshotJob = serviceScope.launch {
            while (isActive) {
                if (player.isPlaying && player.mediaItemCount > 0) {
                    val curId = player.currentMediaItem?.mediaId
                    playbackStateStore.updatePositionOnly(
                        trackId = curId,
                        index = player.currentMediaItemIndex,
                        positionMs = player.currentPosition.coerceAtLeast(0L)
                    )
                }
                delay(1500L)
            }
        }

        // Restore saved queue silently right away if service starts empty
        restoreQueueIfNeeded()
    }

    private fun restoreQueueIfNeeded() {
        if (player.mediaItemCount > 0) return
        val app = application as BenMusicApplication
        val store = app.container.playbackStateStore

        serviceScope.launch {
            val saved = store.load()
            if (saved.queueTrackIds.isEmpty()) return@launch
            val allTracks = app.container.repository.getAllTracksSnapshot()
            if (allTracks.isEmpty() || player.mediaItemCount > 0) return@launch

            val trackById = allTracks.associateBy { it.id }
            val restoredTracks = saved.queueTrackIds.mapNotNull { trackById[it] }
            if (restoredTracks.isEmpty()) return@launch

            val targetIndex = saved.currentTrackId?.let { id ->
                restoredTracks.indexOfFirst { it.id == id }.takeIf { it >= 0 }
            } ?: saved.currentIndex.coerceIn(0, restoredTracks.lastIndex)

            val mediaItems = restoredTracks.mapIndexed { idx, track ->
                track.toMedia3Item(
                    context = this@BenMusicPlaybackService,
                    includeArtworkBytes = idx == targetIndex
                )
            }

            player.shuffleModeEnabled = saved.shuffleEnabled
            player.repeatMode = when (runCatching { RepeatModeOption.valueOf(saved.repeatModeName) }.getOrNull()) {
                RepeatModeOption.ONE -> Player.REPEAT_MODE_ONE
                RepeatModeOption.ALL -> Player.REPEAT_MODE_ALL
                else -> Player.REPEAT_MODE_OFF
            }
            player.playbackParameters = PlaybackParameters(saved.playbackSpeed)
            player.setMediaItems(mediaItems, targetIndex, saved.positionMs.coerceAtLeast(0L))
            player.prepare()
            player.pause() // Prepare ready at exact second without unexpectedly blasting audio!
        }
    }

    @OptIn(UnstableApi::class)
    private fun enrichCurrentArtworkBytes() {
        val index = player.currentMediaItemIndex
        if (index !in 0 until player.mediaItemCount) return
        val item = player.getMediaItemAt(index)
        if (item.mediaMetadata.artworkData != null) return

        val app = application as BenMusicApplication
        serviceScope.launch(Dispatchers.IO) {
            val track = app.container.repository.getTrackById(item.mediaId) ?: return@launch
            val bytes = MediaArtworkLoader.loadArtworkBytes(this@BenMusicPlaybackService, track) ?: return@launch
            val updatedMeta = item.mediaMetadata.buildUpon()
                .setArtworkData(bytes, androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                .build()
            val updatedItem = item.buildUpon().setMediaMetadata(updatedMeta).build()
            serviceScope.launch(Dispatchers.Main.immediate) {
                if (index in 0 until player.mediaItemCount && player.getMediaItemAt(index).mediaId == item.mediaId) {
                    player.replaceMediaItem(index, updatedItem)
                }
            }
        }
    }

    private fun persistFullSnapshot(commitImmediately: Boolean) {
        if (!::player.isInitialized || player.mediaItemCount == 0) return
        val app = application as BenMusicApplication
        val ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        val repeatName = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatModeOption.ONE.name
            Player.REPEAT_MODE_ALL -> RepeatModeOption.ALL.name
            else -> RepeatModeOption.OFF.name
        }
        val snapshot = SavedPlaybackSnapshot(
            queueTrackIds = ids,
            currentTrackId = player.currentMediaItem?.mediaId,
            currentIndex = player.currentMediaItemIndex.coerceAtLeast(0),
            positionMs = player.currentPosition.coerceAtLeast(0L),
            shuffleEnabled = player.shuffleModeEnabled,
            repeatModeName = repeatName,
            playbackSpeed = player.playbackParameters.speed,
            savedAtMs = System.currentTimeMillis()
        )
        app.container.playbackStateStore.save(snapshot, commitImmediately = commitImmediately)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistFullSnapshot(commitImmediately = true)
        val currentPlayer = mediaSession?.player
        if (currentPlayer == null || !currentPlayer.playWhenReady || currentPlayer.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        persistFullSnapshot(commitImmediately = true)
        snapshotJob?.cancel()
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "ben_music_playback_channel"
    }
}

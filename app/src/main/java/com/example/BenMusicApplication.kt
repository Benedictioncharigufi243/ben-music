package com.example

import android.app.Application
import com.example.data.local.BenMusicDatabase
import com.example.data.local.LocalAudioScanner
import com.example.data.local.PlaybackStateStore
import com.example.data.local.SettingsDataStore
import com.example.data.repository.MusicRepository
import com.example.playback.AudioEffectsManager
import com.example.playback.PlaybackController
import com.example.playback.TestToneGenerator

class AppContainer(application: Application) {
    val database: BenMusicDatabase by lazy { BenMusicDatabase.getInstance(application) }
    val settingsDataStore: SettingsDataStore by lazy { SettingsDataStore(application) }
    val playbackStateStore: PlaybackStateStore by lazy { PlaybackStateStore(application) }
    val audioScanner: LocalAudioScanner by lazy { LocalAudioScanner(application) }
    val lyricsLoader: com.example.data.local.LyricsLoader by lazy {
        com.example.data.local.LyricsLoader(application)
    }
    val repository: MusicRepository by lazy {
        MusicRepository(
            dao = database.musicDao(),
            scanner = audioScanner,
            settingsDataStore = settingsDataStore
        )
    }
    val audioEffectsManager: AudioEffectsManager by lazy { AudioEffectsManager() }
    val testToneGenerator: TestToneGenerator by lazy { TestToneGenerator(audioEffectsManager) }
    val playbackController: PlaybackController by lazy {
        PlaybackController(application, playbackStateStore)
    }
}

class BenMusicApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Zero blocking I/O on startup for sub-second launch
        container = AppContainer(this)
    }
}

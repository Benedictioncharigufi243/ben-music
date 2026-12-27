package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.BenMusicApp
import com.example.ui.theme.BenMusicTheme
import com.example.ui.viewmodel.BenMusicViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: BenMusicViewModel by viewModels {
        BenMusicViewModel.Factory(application, (application as BenMusicApplication).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        handleIncomingAudioIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            BenMusicTheme(themeMode = settings.themeMode) {
                BenMusicApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingAudioIntent(intent)
    }

    private fun handleIncomingAudioIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri ->
                viewModel.importAudioFiles(listOf(uri), playImmediately = true)
            }
        }
    }
}

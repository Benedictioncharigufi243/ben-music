package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HeadsetOff
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.AppSettings
import com.example.data.model.ThemeMode

@Composable
fun SettingsScreen(
    settings: AppSettings,
    trackCount: Int,
    playlistCount: Int,
    sleepTimerRemainingSec: Int,
    sleepAtEndOfTrack: Boolean,
    bottomPaddingDp: Int,
    onThemeModeChange: (ThemeMode) -> Unit,
    onIgnoreAudioFocusChange: (Boolean) -> Unit,
    onPauseOnNoisyChange: (Boolean) -> Unit,
    onGaplessChange: (Boolean) -> Unit,
    onSkipShortChange: (Boolean) -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onScanClick: () -> Unit,
    onImportClick: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = (bottomPaddingDp + 28).dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "settings_header") {
            Column {
                Text(
                    text = "Paramètres",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Personnalisez Benediction Music",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Appearance: Day / Dark / System
        item(key = "appearance_card") {
            SettingsSectionCard(title = "Apparence") {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Thème d'affichage",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Choisissez entre le mode jour lumineux, le mode sombre ou le réglage du système.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { idx, mode ->
                            val icon = when (mode) {
                                ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                                ThemeMode.LIGHT -> Icons.Rounded.LightMode
                                ThemeMode.DARK -> Icons.Rounded.DarkMode
                            }
                            SegmentedButton(
                                selected = settings.themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = idx,
                                    count = ThemeMode.entries.size
                                ),
                                icon = {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}")
                            ) {
                                Text(
                                    text = when (mode) {
                                        ThemeMode.SYSTEM -> "Auto"
                                        ThemeMode.LIGHT -> "Jour"
                                        ThemeMode.DARK -> "Sombre"
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Playback & Audio Behavior
        item(key = "audio_card") {
            SettingsSectionCard(title = "Lecture & audio") {
                Column {
                    SettingsSwitchRow(
                        icon = Icons.Rounded.PlayCircleOutline,
                        title = "Continuer pendant une vidéo",
                        description = "La musique ne se met pas en pause lorsqu'une autre application lance une vidéo ou un son.",
                        checked = settings.ignoreAudioFocus,
                        onCheckedChange = onIgnoreAudioFocusChange,
                        highlightBadge = if (settings.ignoreAudioFocus) "Actif" else null,
                        testTag = "switch_ignore_audio_focus"
                    )
                    SettingsDivider()
                    val sleepDesc = when {
                        sleepAtEndOfTrack -> "Arrêt prévu à la fin du morceau"
                        sleepTimerRemainingSec > 0 -> "Actif • %d:%02d restant".format(
                            sleepTimerRemainingSec / 60,
                            sleepTimerRemainingSec % 60
                        )
                        else -> "Désactivé — touchez pour programmer l'arrêt"
                    }
                    SettingsActionRow(
                        icon = Icons.Rounded.Bedtime,
                        title = "Minuteur de sommeil",
                        description = sleepDesc,
                        onClick = onOpenSleepTimer,
                        testTag = "settings_sleep_timer_btn"
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.HeadsetOff,
                        title = "Pause au débranchement",
                        description = "Met en pause automatiquement si le casque ou le Bluetooth est déconnecté.",
                        checked = settings.pauseOnNoisy,
                        onCheckedChange = onPauseOnNoisyChange,
                        testTag = "switch_pause_noisy"
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.FastForward,
                        title = "Lecture sans coupure",
                        description = "Enchaînement fluide entre les morceaux de la file d'attente.",
                        checked = settings.gaplessPlayback,
                        onCheckedChange = onGaplessChange,
                        testTag = "switch_gapless"
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.FilterList,
                        title = "Ignorer les sons très courts",
                        description = "Masque les fichiers de moins de 10 secondes lors du scan.",
                        checked = settings.skipShortAudio,
                        onCheckedChange = onSkipShortChange,
                        testTag = "switch_skip_short"
                    )
                    SettingsDivider()
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Speed,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Text(
                                    text = "Vitesse de lecture",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "${"%.2f".format(settings.playbackSpeed).trimEnd('0').trimEnd('.')}x",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = settings.playbackSpeed,
                            onValueChange = { onPlaybackSpeedChange((it * 20).toInt() / 20f) },
                            valueRange = 0.5f..2.0f,
                            steps = 5,
                            modifier = Modifier.testTag("settings_speed_slider")
                        )
                    }
                }
            }
        }

        // Local Library Actions
        item(key = "library_card") {
            SettingsSectionCard(title = "Bibliothèque locale") {
                Column {
                    SettingsActionRow(
                        icon = Icons.Rounded.Refresh,
                        title = "Rescanner le téléphone",
                        description = "$trackCount titre${if (trackCount > 1) "s" else ""} • $playlistCount playlist${if (playlistCount > 1) "s" else ""}",
                        onClick = onScanClick,
                        testTag = "settings_rescan_btn"
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.FolderOpen,
                        title = "Importer des fichiers audio",
                        description = "MP3, FLAC, WAV, M4A, OGG — aucune permission requise",
                        onClick = onImportClick,
                        testTag = "settings_import_btn"
                    )
                }
            }
        }

        // About Brand Card
        item(key = "about_card") {
            SettingsSectionCard(title = "À propos") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Benediction Music",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Nom court : Ben Music • Version 1.0",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WifiOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Hors ligne",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 6.dp)
        )
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    highlightBadge: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (highlightBadge != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = highlightBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )
}

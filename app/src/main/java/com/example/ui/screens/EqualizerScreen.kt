package com.example.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.EqPreset
import com.example.data.model.EqualizerSettings
import com.example.playback.AudioEffectsHardwareInfo
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen(
    eqSettings: EqualizerSettings,
    hardwareInfo: AudioEffectsHardwareInfo,
    customPresets: List<EqPreset>,
    isTestTonePlaying: Boolean,
    bottomPaddingDp: Int,
    onToggleEnabled: (Boolean) -> Unit,
    onApplyPreset: (EqPreset) -> Unit,
    onUpdateBand: (Int, Int) -> Unit,
    onBassBoostChange: (Int) -> Unit,
    onVirtualizerChange: (Int) -> Unit,
    onLoudnessChange: (Int) -> Unit,
    onReset: () -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    onDeleteCustomPreset: (EqPreset) -> Unit,
    onToggleTestTone: () -> Unit
) {
    var showSaveDialog by remember { mutableStateOf(false) }

    val allPresets = remember(customPresets) { EqPreset.BUILT_IN + customPresets }
    val minMb = hardwareInfo.minBandLevelMb.toFloat()
    val maxMb = hardwareInfo.maxBandLevelMb.toFloat()
    val spanMb = (maxMb - minMb).coerceAtLeast(1f)
    val contentAlpha = if (eqSettings.enabled) 1f else 0.52f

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
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Master Toggle
        item(key = "eq_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Égaliseur",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (hardwareInfo.isAttached) {
                            "Moteur audio matériel actif"
                        } else {
                            "Prêt • s'applique à la lecture"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Switch(
                    checked = eqSettings.enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("eq_master_switch")
                )
            }
        }

        // Action row: Test Tone, Save Preset, Reset
        item(key = "eq_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onToggleTestTone,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("eq_test_tone_btn")
                ) {
                    Icon(
                        imageVector = if (isTestTonePlaying) Icons.Rounded.Stop else Icons.Rounded.Hearing,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isTestTonePlaying) "Arrêter" else "Tester le son")
                }
                OutlinedButton(
                    onClick = { showSaveDialog = true },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("eq_save_preset_btn")
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Sauvegarder", modifier = Modifier.size(18.dp))
                }
                OutlinedButton(
                    onClick = onReset,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("eq_reset_btn")
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = "Réinitialiser", modifier = Modifier.size(18.dp))
                }
            }
        }

        // Frequency Response Curve Card
        item(key = "eq_curve") {
            val primaryColor = MaterialTheme.colorScheme.primary
            val secondaryColor = MaterialTheme.colorScheme.secondary
            val gridColor = MaterialTheme.colorScheme.outlineVariant

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(contentAlpha)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Courbe acoustique",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val activeName = allPresets.firstOrNull { it.id == eqSettings.activePresetId }?.name
                            ?: "Personnalisé"
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = activeName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                    ) {
                        val midY = size.height / 2f
                        // Center 0dB reference line
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, midY),
                            end = Offset(size.width, midY),
                            strokeWidth = 2f
                        )
                        drawLine(
                            color = gridColor.copy(alpha = 0.4f),
                            start = Offset(0f, size.height * 0.2f),
                            end = Offset(size.width, size.height * 0.2f),
                            strokeWidth = 1.5f
                        )
                        drawLine(
                            color = gridColor.copy(alpha = 0.4f),
                            start = Offset(0f, size.height * 0.8f),
                            end = Offset(size.width, size.height * 0.8f),
                            strokeWidth = 1.5f
                        )

                        val bands = hardwareInfo.bands
                        val points = bands.mapIndexed { idx, _ ->
                            val x = if (bands.size > 1) {
                                size.width * (idx.toFloat() / (bands.size - 1))
                            } else size.width / 2f
                            val mb = eqSettings.bandLevelsMb.getOrElse(idx) { 0 }.toFloat().coerceIn(minMb, maxMb)
                            val norm = (mb - minMb) / spanMb
                            val y = size.height * (1f - (0.12f + norm * 0.76f))
                            Offset(x, y)
                        }

                        if (points.size >= 2) {
                            val strokePath = Path().apply {
                                moveTo(points.first().x, points.first().y)
                                for (i in 0 until points.lastIndex) {
                                    val p0 = points[i]
                                    val p1 = points[i + 1]
                                    val cx = (p0.x + p1.x) / 2f
                                    cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                                }
                            }
                            val fillPath = Path().apply {
                                addPath(strokePath)
                                lineTo(points.last().x, size.height)
                                lineTo(points.first().x, size.height)
                                close()
                            }
                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        primaryColor.copy(alpha = 0.34f),
                                        primaryColor.copy(alpha = 0.02f)
                                    )
                                )
                            )
                            drawPath(
                                path = strokePath,
                                brush = Brush.horizontalGradient(listOf(primaryColor, secondaryColor)),
                                style = Stroke(width = 6f, cap = StrokeCap.Round)
                            )
                        }

                        points.forEach { pt ->
                            drawCircle(
                                color = primaryColor,
                                radius = 9f,
                                center = pt
                            )
                            drawCircle(
                                color = Color_PureWhiteOrSurface,
                                radius = 4f,
                                center = pt
                            )
                        }
                    }
                }
            }
        }

        // Preset Chips
        item(key = "eq_presets") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Préréglages",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(allPresets, key = { it.id }) { preset ->
                        val selected = eqSettings.activePresetId == preset.id
                        FilterChip(
                            selected = selected,
                            onClick = { onApplyPreset(preset) },
                            label = {
                                Text(
                                    text = preset.name,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            },
                            trailingIcon = if (preset.isCustom) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Supprimer le préréglage",
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { onDeleteCustomPreset(preset) }
                                    )
                                }
                            } else null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier.testTag("eq_preset_${preset.id}")
                        )
                    }
                }
            }
        }

        // 5-Band Sliders Card
        item(key = "eq_sliders") {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(contentAlpha)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Bandes de fréquences",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    hardwareInfo.bands.forEachIndexed { idx, band ->
                        val levelMb = eqSettings.bandLevelsMb.getOrElse(idx) { 0 }.coerceIn(
                            hardwareInfo.minBandLevelMb,
                            hardwareInfo.maxBandLevelMb
                        )
                        val dbValue = levelMb / 100f
                        val dbFormatted = if (dbValue > 0f) "+%.1f dB".format(dbValue) else "%.1f dB".format(dbValue)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = band.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(62.dp)
                            )
                            Slider(
                                value = levelMb.toFloat(),
                                onValueChange = { onUpdateBand(idx, it.roundToInt()) },
                                valueRange = minMb..maxMb,
                                enabled = eqSettings.enabled,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("eq_band_slider_$idx")
                            )
                            Text(
                                text = dbFormatted,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (levelMb != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(58.dp)
                            )
                        }
                    }
                }
            }
        }

        // Spatial Effects: Bass Boost, Virtualizer, Loudness
        item(key = "eq_fx") {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(contentAlpha)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "Effets acoustiques",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    EffectSliderRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = "Amplification des basses",
                        valueLabel = "${eqSettings.bassBoostStrength / 10}%",
                        value = eqSettings.bassBoostStrength.toFloat(),
                        valueRange = 0f..1000f,
                        enabled = eqSettings.enabled,
                        onValueChange = { onBassBoostChange(it.roundToInt()) },
                        testTag = "eq_bass_slider"
                    )

                    EffectSliderRow(
                        icon = Icons.Rounded.SurroundSound,
                        title = "Spatialisation (3D)",
                        valueLabel = "${eqSettings.virtualizerStrength / 10}%",
                        value = eqSettings.virtualizerStrength.toFloat(),
                        valueRange = 0f..1000f,
                        enabled = eqSettings.enabled,
                        onValueChange = { onVirtualizerChange(it.roundToInt()) },
                        testTag = "eq_virtualizer_slider"
                    )

                    EffectSliderRow(
                        icon = Icons.Rounded.VolumeUp,
                        title = "Gain de volume",
                        valueLabel = "+%.1f dB".format(eqSettings.loudnessGainMb / 100f),
                        value = eqSettings.loudnessGainMb.toFloat(),
                        valueRange = 0f..1200f,
                        enabled = eqSettings.enabled,
                        onValueChange = { onLoudnessChange(it.roundToInt()) },
                        testTag = "eq_loudness_slider"
                    )
                }
            }
        }
    }

    if (showSaveDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Enregistrer le préréglage") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom du profil audio") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveCustomPreset(name)
                        showSaveDialog = false
                    },
                    enabled = name.isNotBlank()
                ) {
                    Text("Enregistrer")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text("Annuler")
                }
            }
        )
    }
}

private val Color_PureWhiteOrSurface = androidx.compose.ui.graphics.Color.White

@Composable
private fun EffectSliderRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.secondary,
                activeTrackColor = MaterialTheme.colorScheme.secondary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}

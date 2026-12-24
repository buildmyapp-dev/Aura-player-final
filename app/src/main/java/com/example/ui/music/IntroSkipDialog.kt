package com.example.ui.music

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MediaItem
import com.example.data.repository.AuraRepository
import com.example.player.AuraAudioPlayer
import com.example.player.SmartIntroSkipEngine
import com.example.ui.theme.LocalAuraPalette
import kotlinx.coroutines.launch

/**
 * Per-song Smart Intro Skip adjustment dialog.
 * Allows users to inspect auto-detected vocal entry, set a manual playback start position,
 * disable intro skip for this song only, reset back to auto-detection, or re-analyze offline.
 */
@Composable
fun IntroSkipAdjustDialog(
    track: MediaItem,
    repository: AuraRepository,
    player: AuraAudioPlayer,
    globalEnabled: Boolean = true,
    onFeedback: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalAuraPalette.current

    val durationMs = (track.duration * 1000L).coerceAtLeast(0L)
    val maxSliderMs = if (durationMs > 10_000L) {
        (durationMs - 10_000L).coerceAtMost(60_000L)
    } else {
        45_000L
    }

    var detectedStartMs by remember(track.id) { mutableLongStateOf(track.introDetectedStartMs) }
    var disabledForSong by remember(track.id) { mutableStateOf(track.introSkipDisabled) }
    var useManual by remember(track.id) { mutableStateOf(track.introManualStartMs >= 0L) }
    var manualStartMs by remember(track.id) {
        val initial = when {
            track.introManualStartMs >= 0L -> track.introManualStartMs
            track.introDetectedStartMs >= 0L -> SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
                detectedVocalStartMs = track.introDetectedStartMs,
                manualStartMs = -1L,
                disabledForSong = false,
                durationMs = durationMs
            )
            else -> 0L
        }
        mutableLongStateOf(initial.coerceIn(0L, maxSliderMs))
    }
    var isAnalyzing by remember { mutableStateOf(false) }
    var analysisNote by remember { mutableStateOf<String?>(null) }

    val effectivePreviewMs = SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
        detectedVocalStartMs = detectedStartMs,
        manualStartMs = if (useManual) manualStartMs else -1L,
        disabledForSong = disabledForSong,
        durationMs = durationMs
    )

    val modeLabel = when {
        disabledForSong -> "Disabled for this song"
        useManual -> "Manual start position"
        detectedStartMs >= 0L -> "Automatic detection"
        else -> "Not yet analyzed"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.FastForward,
                    contentDescription = null,
                    tint = palette.primaryAccent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Intro Skip Settings",
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    Text(
                        text = track.name.substringBeforeLast('.'),
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!globalEnabled) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.primaryAccent.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, palette.primaryAccent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Global Smart Intro Skip is OFF. Enable it in Music Settings → Playback Settings to auto-skip intros.",
                            color = palette.textSecondary,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Current Detection Summary Box
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Mode", color = palette.textSecondary, fontSize = 11.sp)
                            Text(modeLabel, color = palette.primaryAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Detected Vocal Start", color = palette.textSecondary, fontSize = 11.sp)
                            Text(
                                text = if (detectedStartMs >= 0L) SmartIntroSkipEngine.formatMsShort(detectedStartMs) else "—",
                                color = palette.textPrimary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Playback Start", color = palette.textSecondary, fontSize = 11.sp)
                            Text(
                                text = SmartIntroSkipEngine.formatMsShort(effectivePreviewMs),
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        if (analysisNote != null) {
                            Text(
                                text = analysisNote!!,
                                color = palette.primaryAccent,
                                fontSize = 10.sp
                            )
                        }
                    }
                }

                // Disable for this song toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Disable for This Song",
                            color = palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Always start from 00:00",
                            color = palette.textTertiary,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = disabledForSong,
                        onCheckedChange = { disabledForSong = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = palette.onAccent,
                            checkedTrackColor = palette.primaryAccent
                        )
                    )
                }

                // Manual start position slider + stepper
                if (!disabledForSong) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Manual Start Position",
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = SmartIntroSkipEngine.formatMsShort(manualStartMs),
                                color = palette.primaryAccent,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Slider(
                            value = manualStartMs.toFloat(),
                            onValueChange = {
                                manualStartMs = it.toLong().coerceIn(0L, maxSliderMs)
                                useManual = true
                            },
                            valueRange = 0f..maxSliderMs.toFloat().coerceAtLeast(1000f),
                            colors = SliderDefaults.colors(
                                thumbColor = palette.primaryAccent,
                                activeTrackColor = palette.primaryAccent,
                                inactiveTrackColor = palette.borderSubtle
                            )
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    manualStartMs = (manualStartMs - 1_000L).coerceAtLeast(0L)
                                    useManual = true
                                }
                            ) {
                                Icon(Icons.Default.Remove, contentDescription = "Minus 1 second", tint = palette.textPrimary)
                            }
                            Text("-1s / +1s fine tune", color = palette.textTertiary, fontSize = 11.sp)
                            IconButton(
                                onClick = {
                                    manualStartMs = (manualStartMs + 1_000L).coerceAtMost(maxSliderMs)
                                    useManual = true
                                }
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Plus 1 second", tint = palette.textPrimary)
                            }
                        }
                    }
                }

                // Action buttons: Re-analyze & Reset to Auto
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        enabled = !isAnalyzing,
                        onClick = {
                            isAnalyzing = true
                            analysisNote = "Analyzing audio opening…"
                            scope.launch {
                                val result = SmartIntroSkipEngine.analyzeTrack(context, track)
                                repository.updateDetectedIntroStart(track.id, result.detectedVocalStartMs)
                                detectedStartMs = result.detectedVocalStartMs
                                player.updateTrackMetadata(
                                    track.copy(
                                        introDetectedStartMs = result.detectedVocalStartMs,
                                        introManualStartMs = if (useManual) manualStartMs else -1L,
                                        introSkipDisabled = disabledForSong
                                    )
                                )
                                if (!useManual) {
                                    manualStartMs = SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
                                        detectedVocalStartMs = result.detectedVocalStartMs,
                                        manualStartMs = -1L,
                                        disabledForSong = false,
                                        durationMs = durationMs
                                    )
                                }
                                analysisNote = when (result.method) {
                                    "lyrics" -> "Detected via embedded lyrics timestamps"
                                    "audio_analysis" -> if (result.detectedVocalStartMs > 0L) {
                                        "Detected via audio energy analysis"
                                    } else {
                                        "Vocals start immediately (00:00)"
                                    }
                                    else -> "No clear intro detected; safe fallback 00:00"
                                }
                                isAnalyzing = false
                            }
                        },
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(
                                color = palette.primaryAccent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = palette.primaryAccent, modifier = Modifier.size(15.dp))
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Re-analyze", color = palette.textPrimary, fontSize = 11.sp, maxLines = 1)
                    }

                    OutlinedButton(
                        enabled = !isAnalyzing,
                        onClick = {
                            disabledForSong = false
                            useManual = false
                            scope.launch {
                                repository.resetIntroDetection(track.id)
                                detectedStartMs = -1L
                                manualStartMs = 0L
                                player.updateTrackMetadata(
                                    track.copy(
                                        introDetectedStartMs = -1L,
                                        introManualStartMs = -1L,
                                        introSkipDisabled = false
                                    )
                                )
                                analysisNote = "Reset to automatic detection"
                                onFeedback("Reset intro skip to automatic detection")
                            }
                        },
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset Auto", color = palette.textPrimary, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val savedManual = if (useManual && !disabledForSong) manualStartMs else -1L
                    scope.launch {
                        repository.updateManualIntroSetting(
                            id = track.id,
                            manualMs = savedManual,
                            disabled = disabledForSong
                        )
                        player.updateTrackMetadata(
                            track.copy(
                                introDetectedStartMs = detectedStartMs,
                                introManualStartMs = savedManual,
                                introSkipDisabled = disabledForSong
                            )
                        )
                    }
                    val msg = when {
                        disabledForSong -> "Intro skip disabled for this song"
                        savedManual >= 0L -> "Saved start position: ${SmartIntroSkipEngine.formatMsShort(savedManual)}"
                        else -> "Using automatic intro detection"
                    }
                    onFeedback(msg)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primaryAccent,
                    contentColor = palette.onAccent
                )
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textSecondary)
            }
        }
    )
}

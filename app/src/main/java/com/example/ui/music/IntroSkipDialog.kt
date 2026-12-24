package com.example.ui.music

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.example.player.SmartIntroCacheStore
import com.example.player.SmartIntroSkipEngine
import com.example.ui.theme.LocalAuraPalette
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Automatic Smart Intro Detection status & re-analyze dialog.
 * Displays the offline acoustic / embedded-lyrics analysis result, confidence score,
 * and effective playback start (detected start − 3s) without requiring any manual timestamps.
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
    val cacheStore = remember(context) { SmartIntroCacheStore(context) }
    val cachedEntry = remember(track.id, track.size, track.duration) {
        val fp = SmartIntroSkipEngine.fileFingerprint(track.size, track.duration)
        cacheStore.get(track.id)?.takeIf { it.fingerprint == fp }
    }

    val durationMs = (track.duration * 1000L).coerceAtLeast(0L)
    var detectedStartMs by remember(track.id) { mutableLongStateOf(track.introDetectedStartMs) }
    var confidence by remember(track.id) {
        mutableFloatStateOf(
            cachedEntry?.confidence ?: if (track.introDetectedStartMs >= 0L) 0.8f else 0f
        )
    }
    var methodLabel by remember(track.id) {
        mutableStateOf(
            when (cachedEntry?.method) {
                "lyrics" -> "Embedded lyrics timestamps"
                "audio_analysis" -> "Offline acoustic analysis"
                "fallback" -> "Safe fallback (start at 00:00)"
                else -> if (track.introDetectedStartMs >= 0L) "Offline automatic analysis" else "Pending automatic scan"
            }
        )
    }
    var disabledForSong by remember(track.id) { mutableStateOf(track.introSkipDisabled) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var analysisNote by remember { mutableStateOf<String?>(null) }

    val effectivePreviewMs = SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
        detectedVocalStartMs = detectedStartMs,
        manualStartMs = -1L,
        disabledForSong = disabledForSong,
        durationMs = durationMs,
        confidence = confidence
    )

    val statusText = when {
        disabledForSong -> "Disabled for this song"
        !globalEnabled -> "Global setting OFF"
        detectedStartMs >= SmartIntroSkipEngine.MIN_INTRO_TRIGGER_MS &&
            confidence >= SmartIntroSkipEngine.MIN_CONFIDENCE_TO_SKIP -> "Auto-skip active (-3s lead-in)"
        detectedStartMs >= 0L -> "No intro skip needed (starts at 00:00)"
        else -> "Will analyze automatically"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = palette.primaryAccent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Smart Auto Intro Skip",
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
                            text = "Smart Intro Skip is currently OFF. Enable it in Music Settings → Playback Settings to automatically skip spoken/silent intros.",
                            color = palette.textSecondary,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Automatic Analysis Summary Card
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Status", color = palette.textSecondary, fontSize = 11.sp)
                            Text(statusText, color = palette.primaryAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Method", color = palette.textSecondary, fontSize = 11.sp)
                            Text(methodLabel, color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Detected Song Start", color = palette.textSecondary, fontSize = 11.sp)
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
                            Text("Playback Start (-3s)", color = palette.textSecondary, fontSize = 11.sp)
                            Text(
                                text = SmartIntroSkipEngine.formatMsShort(effectivePreviewMs),
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Confidence", color = palette.textSecondary, fontSize = 11.sp)
                            Text(
                                text = if (detectedStartMs >= 0L) "${(confidence * 100f).roundToInt()}%" else "—",
                                color = if (confidence >= SmartIntroSkipEngine.MIN_CONFIDENCE_TO_SKIP) {
                                    palette.primaryAccent
                                } else {
                                    palette.textSecondary
                                },
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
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

                // Per-song disable switch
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
                            text = "Always play this track from 00:00",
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

                // Re-analyze offline button
                OutlinedButton(
                    enabled = !isAnalyzing,
                    onClick = {
                        isAnalyzing = true
                        analysisNote = "Analyzing song locally on device…"
                        scope.launch {
                            val result = SmartIntroSkipEngine.analyzeTrack(context, track)
                            val fp = SmartIntroSkipEngine.fileFingerprint(track.size, track.duration)
                            val safeStartMs = if (result.isConfidentSkip) result.detectedVocalStartMs else 0L
                            cacheStore.put(track.id, fp, result.copy(detectedVocalStartMs = safeStartMs))
                            repository.updateDetectedIntroStart(track.id, safeStartMs)
                            repository.updateManualIntroSetting(track.id, manualMs = -1L, disabled = disabledForSong)
                            detectedStartMs = safeStartMs
                            confidence = result.confidence
                            methodLabel = when (result.method) {
                                "lyrics" -> "Embedded lyrics timestamps"
                                "audio_analysis" -> "Offline acoustic analysis"
                                else -> "Safe fallback (start at 00:00)"
                            }
                            player.updateTrackMetadata(
                                track.copy(
                                    introDetectedStartMs = safeStartMs,
                                    introManualStartMs = -1L,
                                    introSkipDisabled = disabledForSong
                                )
                            )
                            analysisNote = when {
                                result.isConfidentSkip -> "Auto-start set to ${
                                    SmartIntroSkipEngine.formatMsShort(
                                        SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
                                            detectedVocalStartMs = safeStartMs,
                                            manualStartMs = -1L,
                                            disabledForSong = false,
                                            durationMs = durationMs,
                                            confidence = result.confidence
                                        )
                                    )
                                } (3s before singing/music)"
                                result.method == "audio_analysis" -> "Song starts cleanly — playing from 00:00"
                                else -> "Low confidence — safely playing from 00:00"
                            }
                            isAnalyzing = false
                        }
                    },
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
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
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Re-analyze Automatically", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    scope.launch {
                        repository.updateManualIntroSetting(
                            id = track.id,
                            manualMs = -1L,
                            disabled = disabledForSong
                        )
                        player.updateTrackMetadata(
                            track.copy(
                                introDetectedStartMs = detectedStartMs,
                                introManualStartMs = -1L,
                                introSkipDisabled = disabledForSong
                            )
                        )
                    }
                    val msg = if (disabledForSong) {
                        "Intro skip disabled for this song"
                    } else {
                        "Automatic intro detection active"
                    }
                    onFeedback(msg)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primaryAccent,
                    contentColor = palette.onAccent
                )
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = palette.textSecondary)
            }
        }
    )
}

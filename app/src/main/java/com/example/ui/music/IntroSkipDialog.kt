package com.example.ui.music

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.MediaItem
import com.example.data.repository.AuraRepository
import com.example.player.AuraAudioPlayer
import com.example.player.SmartIntroCacheStore
import com.example.player.SmartIntroSkipEngine
import com.example.ui.components.SongArtworkImage
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanNeon
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.VioletNeon
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Full Manual & Automatic Smart Skip Intro Editor.
 *
 * Includes:
 *  1. Song title & artwork
 *  2. Interactive waveform timeline scrubber highlighting the skipped intro region
 *  3. Play / Pause control
 *  4. Live playback timestamp + "Use Current Time" button
 *  5. Start Intro Skip Time with -1s / +1s fine tune buttons
 *  6. Preview button (seeks directly to selected timestamp and plays)
 *  7. Save button (persists permanent manual timestamp in Room DB)
 *  8. Reset to Automatic button + Re-analyze Automatically + Disable for This Song toggle
 */
@Composable
fun IntroSkipAdjustDialog(
    track: MediaItem,
    repository: AuraRepository,
    player: AuraAudioPlayer,
    globalEnabled: Boolean = true,
    manualActiveWhenGlobalOff: Boolean = true,
    onFeedback: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playerState by player.state.collectAsState()
    val cacheStore = remember(context) { SmartIntroCacheStore(context) }

    val cachedEntry = remember(track.id, track.size, track.duration) {
        val fp = SmartIntroSkipEngine.fileFingerprint(track.size, track.duration)
        cacheStore.get(track.id)?.takeIf { it.fingerprint == fp }
    }

    val durationMs = (track.duration * 1000L).coerceAtLeast(10_000L)
    val maxIntroMs = (durationMs - 10_000L).coerceAtLeast(0L)
        .coerceAtMost(maxOf(SmartIntroSkipEngine.MAX_ANALYSIS_WINDOW_MS, track.introManualStartMs.coerceAtLeast(0L) + 15_000L))

    var detectedStartMs by remember(track.id) { mutableLongStateOf(track.introDetectedStartMs) }
    var confidence by remember(track.id) {
        mutableFloatStateOf(
            cachedEntry?.confidence ?: if (track.introDetectedStartMs >= 0L) 0.8f else 0f
        )
    }
    var disabledForSong by remember(track.id) { mutableStateOf(track.introSkipDisabled) }
    var isManualMode by remember(track.id) { mutableStateOf(track.introManualStartMs >= 0L) }

    val initialSelectedMs = when {
        track.introManualStartMs >= 0L -> track.introManualStartMs.coerceIn(0L, maxIntroMs)
        track.introDetectedStartMs >= SmartIntroSkipEngine.MIN_INTRO_TRIGGER_MS -> {
            SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
                detectedVocalStartMs = track.introDetectedStartMs,
                manualStartMs = -1L,
                disabledForSong = false,
                durationMs = durationMs,
                confidence = confidence
            ).coerceIn(0L, maxIntroMs)
        }
        else -> 0L
    }
    var selectedIntroMs by remember(track.id) { mutableLongStateOf(initialSelectedMs) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var statusNote by remember { mutableStateOf<String?>(null) }

    val isCurrentTrackLoaded = playerState.currentTrack?.id == track.id
    val isPlayingThisTrack = isCurrentTrackLoaded && playerState.isPlaying
    val livePlaybackMs = if (isCurrentTrackLoaded) {
        (playerState.currentTime * 1000f).toLong().coerceIn(0L, durationMs)
    } else {
        0L
    }

    // Deterministic visual waveform bars representing the intro/song preview window
    val waveformBars = remember(track.id) {
        val seed = abs(track.id.hashCode())
        FloatArray(56) { idx ->
            val progress = idx / 55f
            val baseEnv = if (progress < 0.25f) 0.30f + progress * 1.4f else 0.72f
            val wave = abs(sin((idx * 0.62) + (seed % 17) * 0.35)).toFloat()
            (0.18f + wave * baseEnv * 0.80f).coerceIn(0.15f, 1f)
        }
    }

    val panelBgBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF0E1326),
            Color(0xFF141833),
            Color(0xFF0B1022)
        )
    )

    val modeBadgeText = when {
        disabledForSong -> "Disabled"
        isManualMode -> "Manual"
        detectedStartMs >= SmartIntroSkipEngine.MIN_INTRO_TRIGGER_MS &&
            confidence >= SmartIntroSkipEngine.MIN_CONFIDENCE_TO_SKIP -> "Automatic"
        else -> "Not configured"
    }
    val modeBadgeColor = when (modeBadgeText) {
        "Manual" -> CyanNeon
        "Automatic" -> EmeraldNeon
        "Disabled" -> Color(0xFFF59E0B)
        else -> Color(0xFF94A3B8)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color.Transparent,
            border = BorderStroke(
                1.dp,
                Brush.horizontalGradient(
                    listOf(
                        VioletNeon.copy(alpha = 0.6f),
                        CyanNeon.copy(alpha = 0.65f)
                    )
                )
            ),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(22.dp))
                .background(panelBgBrush)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header with artwork + title + close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(12.dp))
                    ) {
                        SongArtworkImage(
                            uri = track.uri,
                            contentDescription = track.name,
                            accentColor = CyanNeon,
                            targetSizePx = 160,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = CyanNeon,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Skip Intro Editor",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = modeBadgeColor.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, modeBadgeColor.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = modeBadgeText,
                                    color = modeBadgeColor,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = track.name.substringBeforeLast('.'),
                            color = Color(0xFFCBD5E1),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist",
                            color = Color(0xFF94A3B8),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFFCBD5E1))
                    }
                }

                // Waveform & Interactive Timeline Scrubber Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF0A0F22).copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, CyanNeon.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "INTRO TIMELINE",
                                color = CyanBright,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Skip until ${SmartIntroSkipEngine.formatMsShort(selectedIntroMs)} / ${SmartIntroSkipEngine.formatMsShort(maxIntroMs)}",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Visual Waveform Preview with skipped region shaded in purple/cyan
                        val skipFraction = if (maxIntroMs > 0L) (selectedIntroMs.toFloat() / maxIntroMs.toFloat()).coerceIn(0f, 1f) else 0f
                        val playheadFraction = if (maxIntroMs > 0L && isCurrentTrackLoaded) {
                            (livePlaybackMs.toFloat() / maxIntroMs.toFloat()).coerceIn(0f, 1f)
                        } else -1f

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(58.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF111831))
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val w = size.width
                                val h = size.height
                                val barCount = waveformBars.size
                                val step = w / barCount
                                val barW = (step * 0.58f).coerceAtLeast(2f)

                                // Subtle shaded skipped zone
                                if (skipFraction > 0f) {
                                    drawRect(
                                        color = VioletNeon.copy(alpha = 0.22f),
                                        topLeft = Offset.Zero,
                                        size = Size(w * skipFraction, h)
                                    )
                                }

                                for (i in 0 until barCount) {
                                    val barFrac = i.toFloat() / (barCount - 1).coerceAtLeast(1)
                                    val barH = (h * waveformBars[i]).coerceAtLeast(6f)
                                    val x = i * step + (step - barW) / 2f
                                    val y = (h - barH) / 2f
                                    val barColor = if (barFrac < skipFraction) {
                                        Color(0xFF6366F1).copy(alpha = 0.55f)
                                    } else {
                                        CyanNeon.copy(alpha = 0.88f)
                                    }
                                    drawRoundRect(
                                        color = barColor,
                                        topLeft = Offset(x, y),
                                        size = Size(barW, barH),
                                        cornerRadius = CornerRadius(4f, 4f)
                                    )
                                }

                                // Intro Skip Marker Line
                                val markerX = (w * skipFraction).coerceIn(1f, w - 1f)
                                drawLine(
                                    color = Color(0xFF22D3EE),
                                    start = Offset(markerX, 0f),
                                    end = Offset(markerX, h),
                                    strokeWidth = 4f
                                )

                                // Live playhead indicator
                                if (playheadFraction >= 0f) {
                                    val playX = (w * playheadFraction).coerceIn(1f, w - 1f)
                                    drawLine(
                                        color = Color.White,
                                        start = Offset(playX, 0f),
                                        end = Offset(playX, h),
                                        strokeWidth = 2.5f
                                    )
                                }
                            }
                        }

                        Slider(
                            value = selectedIntroMs.toFloat(),
                            onValueChange = { newVal ->
                                selectedIntroMs = newVal.toLong().coerceIn(0L, maxIntroMs)
                                isManualMode = true
                                disabledForSong = false
                            },
                            valueRange = 0f..maxIntroMs.coerceAtLeast(1_000L).toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = CyanNeon,
                                activeTrackColor = VioletNeon,
                                inactiveTrackColor = Color(0xFF334155)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("intro_editor_slider")
                        )

                        // Fine tune -1s / +1s & live current playback timestamp
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFF1E293B),
                                    border = BorderStroke(1.dp, CyanNeon.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            selectedIntroMs = (selectedIntroMs - 1_000L).coerceAtLeast(0L)
                                            isManualMode = true
                                            disabledForSong = false
                                        }
                                        .testTag("intro_minus_1s_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Remove, contentDescription = "-1s", tint = CyanBright, modifier = Modifier.size(14.dp))
                                        Text("1s", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Text(
                                    text = SmartIntroSkipEngine.formatMsShort(selectedIntroMs),
                                    color = CyanBright,
                                    fontSize = 18.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFF1E293B),
                                    border = BorderStroke(1.dp, CyanNeon.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            selectedIntroMs = (selectedIntroMs + 1_000L).coerceAtMost(maxIntroMs)
                                            isManualMode = true
                                            disabledForSong = false
                                        }
                                        .testTag("intro_plus_1s_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = "+1s", tint = CyanBright, modifier = Modifier.size(14.dp))
                                        Text("1s", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            Text(
                                text = "Now: ${SmartIntroSkipEngine.formatMsShort(livePlaybackMs)}",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }

                // Playback Control Row: Play/Pause + Use Current Time + Preview from selected timestamp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = CyanNeon,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (isCurrentTrackLoaded) {
                                    player.togglePlay()
                                } else {
                                    player.playTrack(track, startPosSec = 0f)
                                }
                            }
                            .testTag("intro_play_pause_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlayingThisTrack) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlayingThisTrack) "Pause" else "Play",
                                tint = ObsidianBg,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    OutlinedButton(
                        enabled = isCurrentTrackLoaded,
                        onClick = {
                            selectedIntroMs = livePlaybackMs.coerceIn(0L, maxIntroMs)
                            isManualMode = true
                            disabledForSong = false
                            statusNote = "Set to current playback position (${SmartIntroSkipEngine.formatMsShort(selectedIntroMs)})"
                        },
                        border = BorderStroke(1.dp, CyanNeon.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("intro_use_current_time_button")
                    ) {
                        Icon(Icons.Default.MyLocation, contentDescription = null, tint = CyanBright, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Use Current", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            val sec = selectedIntroMs / 1000f
                            if (isCurrentTrackLoaded) {
                                player.seekTo(sec)
                                if (!playerState.isPlaying) player.resume()
                            } else {
                                player.playTrack(track, startPosSec = sec)
                            }
                            statusNote = "Previewing from ${SmartIntroSkipEngine.formatMsShort(selectedIntroMs)}"
                        },
                        border = BorderStroke(1.dp, VioletNeon.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("intro_preview_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color(0xFFC4B5FD), modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Preview", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }

                // Helpful status info banner
                if (!globalEnabled) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF1E1B4B).copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, VioletNeon.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (manualActiveWhenGlobalOff) {
                                "Global Auto Skip Intro is OFF — your permanent manual timestamps remain ACTIVE."
                            } else {
                                "Global Auto Skip Intro is OFF — your manual timestamp is saved and preserved."
                            },
                            color = Color(0xFFDDD6FE),
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                statusNote?.let { note ->
                    Text(
                        text = note,
                        color = EmeraldNeon,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Disable toggle for this specific song
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF131B36),
                    border = BorderStroke(1.dp, Color(0xFF334155)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Disable Skip Intro for This Song",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Always play full track from 00:00",
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp
                            )
                        }
                        Switch(
                            checked = disabledForSong,
                            onCheckedChange = { disabledForSong = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianBg,
                                checkedTrackColor = CyanNeon
                            )
                        )
                    }
                }

                // Reset to Automatic & Re-analyze row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        enabled = !isAnalyzing,
                        onClick = {
                            scope.launch {
                                repository.updateManualIntroSetting(track.id, manualMs = -1L, disabled = false)
                                val autoStart = if (detectedStartMs >= SmartIntroSkipEngine.MIN_INTRO_TRIGGER_MS) {
                                    SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
                                        detectedVocalStartMs = detectedStartMs,
                                        manualStartMs = -1L,
                                        disabledForSong = false,
                                        durationMs = durationMs,
                                        confidence = confidence
                                    )
                                } else 0L
                                isManualMode = false
                                disabledForSong = false
                                selectedIntroMs = autoStart.coerceIn(0L, maxIntroMs)
                                player.updateTrackMetadata(
                                    track.copy(
                                        introDetectedStartMs = detectedStartMs,
                                        introManualStartMs = -1L,
                                        introSkipDisabled = false
                                    )
                                )
                                statusNote = "Reset to Automatic detection (${SmartIntroSkipEngine.formatMsShort(autoStart)})"
                                onFeedback("Reset to Automatic Skip Intro")
                            }
                        },
                        border = BorderStroke(1.dp, EmeraldNeon.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("intro_reset_auto_button")
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, tint = EmeraldNeon, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset Auto", color = EmeraldNeon, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }

                    OutlinedButton(
                        enabled = !isAnalyzing,
                        onClick = {
                            isAnalyzing = true
                            statusNote = "Analyzing audio locally..."
                            scope.launch {
                                val result = SmartIntroSkipEngine.analyzeTrack(context, track)
                                val fp = SmartIntroSkipEngine.fileFingerprint(track.size, track.duration)
                                val safeStartMs = if (result.isConfidentSkip) result.detectedVocalStartMs else 0L
                                cacheStore.put(track.id, fp, result.copy(detectedVocalStartMs = safeStartMs))
                                repository.updateDetectedIntroStart(track.id, safeStartMs)
                                detectedStartMs = safeStartMs
                                confidence = result.confidence
                                val autoPreviewMs = SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
                                    detectedVocalStartMs = safeStartMs,
                                    manualStartMs = -1L,
                                    disabledForSong = false,
                                    durationMs = durationMs,
                                    confidence = result.confidence
                                )
                                if (!isManualMode) {
                                    selectedIntroMs = autoPreviewMs.coerceIn(0L, maxIntroMs)
                                }
                                player.updateTrackMetadata(
                                    track.copy(
                                        introDetectedStartMs = safeStartMs,
                                        introManualStartMs = if (isManualMode) selectedIntroMs else -1L,
                                        introSkipDisabled = disabledForSong
                                    )
                                )
                                statusNote = if (result.isConfidentSkip) {
                                    "Detected start: ${SmartIntroSkipEngine.formatMsShort(autoPreviewMs)} (${(result.confidence * 100f).roundToInt()}% confidence)"
                                } else {
                                    "No reliable intro to skip — safe fallback 00:00"
                                }
                                isAnalyzing = false
                            }
                        },
                        border = BorderStroke(1.dp, Color(0xFF475569)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(color = CyanNeon, strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = CyanBright, modifier = Modifier.size(14.dp))
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Re-analyze", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }

                HorizontalDivider(color = Color(0xFF1E293B))

                // Footer Save & Cancel Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel", color = Color(0xFF94A3B8), fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            val persistedManualMs = if (isManualMode && !disabledForSong) selectedIntroMs else -1L
                            val feedback = when {
                                disabledForSong -> "Skip Intro disabled for this song"
                                persistedManualMs >= 0L -> "Saved permanent intro skip at ${SmartIntroSkipEngine.formatMsShort(persistedManualMs)}"
                                else -> "Automatic Skip Intro active"
                            }
                            scope.launch {
                                repository.updateManualIntroSetting(
                                    id = track.id,
                                    manualMs = persistedManualMs,
                                    disabled = disabledForSong
                                )
                                player.updateTrackMetadata(
                                    track.copy(
                                        introDetectedStartMs = detectedStartMs,
                                        introManualStartMs = persistedManualMs,
                                        introSkipDisabled = disabledForSong
                                    )
                                )
                                onFeedback(feedback)
                                onDismiss()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanNeon,
                            contentColor = ObsidianBg
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(44.dp)
                            .testTag("intro_save_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

package com.example.ui.music

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DEFAULT_EQUALIZER_PRESETS
import com.example.data.model.PlayerTemplate
import com.example.data.repository.AuraRepository
import com.example.player.AuraAudioPlayer
import com.example.ui.components.SongArtworkImage
import com.example.ui.theme.AmberNeon
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanNeon
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseNeon
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.data.model.MediaItem
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.VioletNeon
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun FullMusicPlayerDialog(
    player: AuraAudioPlayer,
    onClose: () -> Unit,
    repository: AuraRepository? = null,
    smartIntroSkipEnabled: Boolean = true,
    manualIntroActiveWhenGlobalOff: Boolean = true,
    onSwitchToVideo: ((MediaItem, List<MediaItem>, Long) -> Unit)? = null
) {
    val state by player.state.collectAsState()
    val track = state.currentTrack ?: return
    val palette = LocalAuraPalette.current
    val isVideoAudioMode = track.type == "video"

    var showTemplateModal by remember { mutableStateOf(false) }
    var showEqualizerModal by remember { mutableStateOf(false) }
    var showSleepModal by remember { mutableStateOf(false) }
    var showSpeedModal by remember { mutableStateOf(false) }
    var showQueueDrawer by remember { mutableStateOf(false) }
    var showIntroSkipDialog by remember { mutableStateOf(false) }

    // Vinyl & tape animations
    val infiniteTransition = rememberInfiniteTransition(label = "player_rot")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin_angle"
    )

    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    var isDraggingSeekBar by remember(track.id) { mutableStateOf(false) }
    var dragSeekTimeSec by remember(track.id) { mutableFloatStateOf(0f) }

    val formatTime = { sec: Float ->
        val total = sec.toInt().coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val rem = total % 60
        if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, rem)
        } else {
            String.format(Locale.US, "%02d:%02d", m, rem)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgBottom.copy(alpha = 0.99f))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Bar: Minimize button, Skin/Template selector, Queue button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Minimize Player",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                // Skin / Template Selector Button
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.primaryAccent.copy(alpha = 0.45f), CircleShape)
                        .clickable { showTemplateModal = true }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Palette,
                        contentDescription = "Skins",
                        tint = palette.primaryAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isVideoAudioMode) "Video Audio • ${state.currentTemplate.displayName.split(" ")[0]}" else "Skin: ${state.currentTemplate.displayName.split(" ")[0]}",
                        color = palette.textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                IconButton(onClick = { showQueueDrawer = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = "Queue",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // ==================================================================
            // CENTERPIECE: 6 FLAGSHIP PLAYER SKINS / TEMPLATES
            // ==================================================================
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                when (state.currentTemplate) {
                    // SKIN 1: CYBER NEON SPECTRUM BARS
                    PlayerTemplate.CYBER_NEON -> {
                        Box(
                            modifier = Modifier
                                .size(280.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.surface)
                                .border(2.dp, CyanNeon.copy(alpha = 0.5f), RoundedCornerShape(28.dp))
                                .padding(18.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        SongArtworkImage(
                                            uri = track.uri,
                                            contentDescription = "Album artwork for ${track.name}",
                                            accentColor = CyanNeon,
                                            targetSizePx = 144,
                                            fallbackIconSize = 18.dp,
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .border(1.dp, CyanNeon.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("CYBER HUD", color = CyanNeon, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                    }
                                    Text("HI-RES", color = VioletNeon, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                }

                                // Animated Spectrum Bars
                                Canvas(modifier = Modifier.fillMaxWidth().height(110.dp)) {
                                    val barCount = 18
                                    val barWidth = size.width / barCount - 6
                                    for (i in 0 until barCount) {
                                        val heightMultiplier = if (state.isPlaying) {
                                            (sin(wavePhase + i * 0.4f) * 0.4f + 0.6f).toFloat()
                                        } else {
                                            0.15f
                                        }
                                        val barHeight = size.height * heightMultiplier
                                        val x = i * (barWidth + 6)
                                        drawRoundRect(
                                            brush = Brush.verticalGradient(listOf(CyanBright, VioletNeon)),
                                            topLeft = Offset(x, size.height - barHeight),
                                            size = Size(barWidth, barHeight),
                                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("PRESET: ${state.activePreset.name}", color = Color.Gray, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                    Text("AURA AUDIO", color = CyanNeon, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // SKIN 2: VINYL TURNTABLE CLASSIC
                    PlayerTemplate.VINYL_RETRO -> {
                        Box(
                            modifier = Modifier
                                .size(280.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(Color(0xFF140D05))
                                .border(2.dp, AmberNeon.copy(alpha = 0.35f), RoundedCornerShape(28.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            // Grooved Vinyl Record
                            Box(
                                modifier = Modifier
                                    .size(230.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF0A0A0A))
                                    .border(4.dp, Color(0xFF1F1F1F), CircleShape)
                                    .rotate(if (state.isPlaying) spinAngle else 0f),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(170.dp)
                                        .border(1.dp, Color(0xFF262626), CircleShape)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(120.dp)
                                        .border(1.dp, Color(0xFF333333), CircleShape)
                                )
                                // Center Label with real embedded album art
                                SongArtworkImage(
                                    uri = track.uri,
                                    contentDescription = "Album artwork for ${track.name}",
                                    accentColor = AmberNeon,
                                    targetSizePx = 256,
                                    fallbackIconSize = 30.dp,
                                    modifier = Modifier
                                        .size(92.dp)
                                        .clip(CircleShape)
                                        .border(2.dp, AmberNeon, CircleShape)
                                )
                            }
                        }
                    }

                    // SKIN 3: GLASSMORPISHM AURORA
                    PlayerTemplate.GLASS_AURORA -> {
                        Box(
                            modifier = Modifier
                                .size(280.dp)
                                .clip(RoundedCornerShape(32.dp))
                                .background(
                                    Brush.radialGradient(
                                        listOf(RoseNeon.copy(alpha = 0.25f), VioletNeon.copy(alpha = 0.15f), Color.Transparent)
                                    )
                                )
                                .border(1.5.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(32.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                SongArtworkImage(
                                    uri = track.uri,
                                    contentDescription = "Album artwork for ${track.name}",
                                    accentColor = CyanNeon,
                                    targetSizePx = 512,
                                    fallbackIconSize = 52.dp,
                                    modifier = Modifier
                                        .size(164.dp)
                                        .clip(RoundedCornerShape(24.dp))
                                        .border(1.5.dp, Color.White.copy(alpha = 0.42f), RoundedCornerShape(24.dp))
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Text("Glassmorphism Aurora", color = RoseNeon, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(track.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    }

                    // SKIN 4: STUDIO CASSETTE DECK
                    PlayerTemplate.STUDIO_CASSETTE -> {
                        Box(
                            modifier = Modifier
                                .size(280.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color(0xFF0F172A))
                                .border(2.dp, EmeraldNeon.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                                .padding(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("AURA C-90", color = EmeraldNeon, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                    Text("CHROME BIAS", color = AmberNeon, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                }

                                // Dual Rotating Tape Spools
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(70.dp)
                                        .background(Color(0xFF050914), RoundedCornerShape(12.dp))
                                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 24.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Spool 1
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .rotate(if (state.isPlaying) spinAngle else 0f)
                                            .border(2.dp, EmeraldNeon, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(modifier = Modifier.size(14.dp).background(EmeraldNeon, CircleShape))
                                    }
                                    // Spool 2
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .rotate(if (state.isPlaying) spinAngle else 0f)
                                            .border(2.dp, EmeraldNeon, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(modifier = Modifier.size(14.dp).background(EmeraldNeon, CircleShape))
                                    }
                                }

                                Text(
                                    text = track.name.substringBeforeLast('.'),
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // SKIN 5: RADIAL PULSAR VISUALIZER
                    PlayerTemplate.PULSAR_RADIAL -> {
                        Box(
                            modifier = Modifier
                                .size(280.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(Color(0xFF0C081A))
                                .border(2.dp, VioletNeon.copy(alpha = 0.35f), RoundedCornerShape(28.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(240.dp)) {
                                val center = Offset(size.width / 2, size.height / 2)
                                val baseRadius = 55.dp.toPx()
                                val spikes = 36
                                for (i in 0 until spikes) {
                                    val angle = (i.toFloat() / spikes) * 6.283f + (if (state.isPlaying) wavePhase * 0.5f else 0f)
                                    val length = if (state.isPlaying) {
                                        (sin(wavePhase * 2f + i * 0.5f) * 18.dp.toPx() + 24.dp.toPx())
                                    } else 10.dp.toPx()
                                    val start = Offset(
                                        center.x + cos(angle) * baseRadius,
                                        center.y + sin(angle) * baseRadius
                                    )
                                    val end = Offset(
                                        center.x + cos(angle) * (baseRadius + length),
                                        center.y + sin(angle) * (baseRadius + length)
                                    )
                                    drawLine(
                                        color = if (i % 2 == 0) CyanNeon else VioletNeon,
                                        start = start,
                                        end = end,
                                        strokeWidth = 3.dp.toPx(),
                                        cap = StrokeCap.Round
                                    )
                                }
                                drawCircle(
                                    color = VioletNeon.copy(alpha = 0.3f),
                                    radius = baseRadius,
                                    center = center
                                )
                            }
                            SongArtworkImage(
                                uri = track.uri,
                                contentDescription = "Album artwork for ${track.name}",
                                accentColor = CyanNeon,
                                targetSizePx = 256,
                                fallbackIconSize = 28.dp,
                                modifier = Modifier
                                    .size(98.dp)
                                    .clip(CircleShape)
                                    .border(2.dp, CyanNeon.copy(alpha = 0.6f), CircleShape)
                            )
                        }
                    }

                    // SKIN 6: CINEMATIC ALBUM STAGE
                    PlayerTemplate.ALBUM_STAGE -> {
                        Box(
                            modifier = Modifier
                                .size(280.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.surface)
                                .border(2.dp, Color(0xFF38BDF8).copy(alpha = 0.45f), RoundedCornerShape(28.dp))
                                .padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            SongArtworkImage(
                                uri = track.uri,
                                contentDescription = "Album artwork for ${track.name}",
                                accentColor = CyanBright,
                                targetSizePx = 512,
                                fallbackIconSize = 64.dp,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(20.dp))
                                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
                            )
                        }
                    }
                }
            }

            // Track Information (Title & Artist)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = track.name.substringBeforeLast('.'),
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isVideoAudioMode) {
                        "Audio-Only Video Mode • ${track.folder}"
                    } else {
                        "${track.artist?.takeIf { it.isNotBlank() } ?: "Aura Artist"} • ${track.folder}"
                    },
                    color = if (isVideoAudioMode) palette.primaryAccent else palette.textSecondary,
                    fontSize = 12.sp
                )
                if (isVideoAudioMode && onSwitchToVideo != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.primaryAccent.copy(alpha = 0.16f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, palette.primaryAccent.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val resumeSec = state.currentTime.toLong().coerceAtLeast(0L)
                                val videoQueue = state.queue.filter { it.type == "video" }.ifEmpty { listOf(track) }
                                player.pause()
                                onClose()
                                onSwitchToVideo(track, videoQueue, resumeSec)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = "Switch to Video",
                                tint = palette.primaryAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Switch to Video Playback",
                                color = palette.primaryAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Scrubber Bar & Timestamps (Smooth drag-to-seek without ticker jitter)
            Column(modifier = Modifier.fillMaxWidth()) {
                val safeDuration = state.duration.coerceAtLeast(1f)
                val displayedTime = (if (isDraggingSeekBar) dragSeekTimeSec else state.currentTime)
                    .coerceIn(0f, safeDuration)
                Slider(
                    value = displayedTime,
                    onValueChange = { newPos ->
                        isDraggingSeekBar = true
                        dragSeekTimeSec = newPos.coerceIn(0f, safeDuration)
                    },
                    onValueChangeFinished = {
                        player.seekTo(dragSeekTimeSec)
                        isDraggingSeekBar = false
                    },
                    valueRange = 0f..safeDuration,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.primaryAccent,
                        activeTrackColor = palette.primaryAccent,
                        inactiveTrackColor = palette.borderSubtle.copy(alpha = 0.7f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTime(displayedTime),
                        color = if (isDraggingSeekBar) palette.primaryAccent else palette.textSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = formatTime(state.duration),
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Primary Playback Controls Row: Shuffle, Prev, Big Play/Pause, Next, Repeat
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { player.toggleShuffle() }) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (state.isShuffle) palette.primaryAccent else palette.textSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(onClick = { player.prevTrack() }) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = "Previous",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }

                // Big Glowing Play / Pause Circle
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(palette.primaryAccent, palette.secondaryAccent)))
                        .clickable { player.togglePlay() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        tint = palette.onAccent,
                        modifier = Modifier.size(36.dp)
                    )
                }

                IconButton(onClick = { player.nextTrack() }) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Next",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }

                IconButton(onClick = { player.cycleRepeat() }) {
                    Icon(
                        imageVector = if (state.repeatMode == com.example.player.RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                        contentDescription = "Repeat",
                        tint = if (state.repeatMode != com.example.player.RepeatMode.OFF) palette.primaryAccent else palette.textSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Quick Tool Triggers: Equalizer, Sleep Timer, Playback Speed
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // EQ Button
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
                        .clickable { showEqualizerModal = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Equalizer, null, tint = palette.primaryAccent, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(state.activePreset.name.split(" ")[0], color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                // Sleep Timer Button
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (state.sleepTimerMinutes != null) palette.primaryAccent.copy(alpha = 0.2f) else palette.surfaceElevated
                        )
                        .border(
                            1.dp,
                            if (state.sleepTimerMinutes != null) palette.primaryAccent.copy(alpha = 0.55f) else palette.borderSubtle,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { showSleepModal = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.NightlightRound, null, tint = if (state.sleepTimerMinutes != null) palette.primaryAccent else palette.textSecondary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    val sleepRemaining = state.sleepTimerRemainingSeconds
                    val sleepText = if (sleepRemaining != null) "${(sleepRemaining + 59) / 60}m" else "Sleep"
                    Text(
                        text = sleepText,
                        color = palette.textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Speed Button
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
                        .clickable { showSpeedModal = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Speed, null, tint = palette.tertiaryAccent, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("${state.playbackSpeed}x", color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                // Intro Skip Button (Audio tracks only)
                if (!isVideoAudioMode && repository != null) {
                    val hasCustomIntro = track.introManualStartMs >= 0L || track.introSkipDisabled || (smartIntroSkipEnabled && track.introDetectedStartMs >= 4000L)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (hasCustomIntro) palette.primaryAccent.copy(alpha = 0.18f) else palette.surfaceElevated)
                            .border(
                                1.dp,
                                if (hasCustomIntro) palette.primaryAccent.copy(alpha = 0.5f) else palette.borderSubtle,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { showIntroSkipDialog = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.FastForward,
                            null,
                            tint = if (hasCustomIntro) palette.primaryAccent else palette.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = when (
                                com.example.player.SmartIntroSkipEngine.skipModeLabel(
                                    track = track,
                                    globalAutoEnabled = smartIntroSkipEnabled,
                                    manualActiveWhenGlobalOff = manualIntroActiveWhenGlobalOff
                                )
                            ) {
                                "Manual" -> "Manual"
                                "Manual (Paused)" -> "Manual"
                                "Automatic" -> "Auto"
                                "Off" -> "Intro Off"
                                else -> "Intro"
                            },
                            color = palette.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // ======================================================================
        // MODAL 1: 6 PLAYER SKINS / TEMPLATES SELECTOR
        // ======================================================================
        if (showTemplateModal) {
            AlertDialog(
                onDismissRequest = { showTemplateModal = false },
                containerColor = palette.surfaceElevated,
                title = { Text("Player Skins (6 Designs)", color = palette.textPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (tmpl in PlayerTemplate.entries) {
                            val isSelected = state.currentTemplate == tmpl
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) palette.primaryAccent.copy(alpha = 0.18f) else palette.surface)
                                    .border(
                                        1.dp,
                                        if (isSelected) palette.primaryAccent else palette.borderSubtle,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        player.setTemplate(tmpl)
                                        showTemplateModal = false
                                    }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tmpl.displayName, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(tmpl.desc, color = palette.textSecondary, fontSize = 11.sp)
                                }
                                if (isSelected) {
                                    Icon(Icons.Default.Check, null, tint = palette.primaryAccent, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showTemplateModal = false }) {
                        Text("Close", color = palette.primaryAccent)
                    }
                }
            )
        }

        // ======================================================================
        // MODAL 2: EQUALIZER PRESETS
        // ======================================================================
        if (showEqualizerModal) {
            AlertDialog(
                onDismissRequest = { showEqualizerModal = false },
                containerColor = palette.surfaceElevated,
                title = { Text("Equalizer Presets", color = palette.textPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (preset in DEFAULT_EQUALIZER_PRESETS) {
                            val isSelected = state.activePreset.id == preset.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) palette.primaryAccent.copy(alpha = 0.18f) else palette.surface)
                                    .border(
                                        1.dp,
                                        if (isSelected) palette.primaryAccent else palette.borderSubtle,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        player.setEqualizerPreset(preset)
                                        showEqualizerModal = false
                                    }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(preset.name, color = palette.textPrimary, fontSize = 13.sp)
                                if (isSelected) {
                                    Icon(Icons.Default.Check, null, tint = palette.primaryAccent, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showEqualizerModal = false }) { Text("Done", color = palette.primaryAccent) }
                }
            )
        }

        // ======================================================================
        // MODAL 3: SLEEP TIMER
        // ======================================================================
        if (showSleepModal) {
            AlertDialog(
                onDismissRequest = { showSleepModal = false },
                containerColor = palette.surfaceElevated,
                title = { Text("Sleep Timer", color = palette.textPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15, 30, 45, 60, 90).forEach { min ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (state.sleepTimerMinutes == min) palette.primaryAccent.copy(alpha = 0.18f) else palette.surface)
                                    .border(
                                        1.dp,
                                        if (state.sleepTimerMinutes == min) palette.primaryAccent else palette.borderSubtle,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        player.setSleepTimer(min)
                                        showSleepModal = false
                                    }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("$min Minutes", color = palette.textPrimary, fontSize = 13.sp)
                                if (state.sleepTimerMinutes == min) {
                                    Icon(Icons.Default.Check, null, tint = palette.primaryAccent, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        // Turn Off option
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.surface)
                                .border(1.dp, palette.borderSubtle, RoundedCornerShape(10.dp))
                                .clickable {
                                    player.setSleepTimer(null)
                                    showSleepModal = false
                                }
                                .padding(12.dp)
                        ) {
                            Text("Turn Off Sleep Timer", color = palette.error, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSleepModal = false }) { Text("Close", color = palette.primaryAccent) }
                }
            )
        }

        // ======================================================================
        // MODAL 4: PLAYBACK SPEED
        // ======================================================================
        if (showSpeedModal) {
            AlertDialog(
                onDismissRequest = { showSpeedModal = false },
                containerColor = palette.surfaceElevated,
                title = { Text("Playback Speed", color = palette.textPrimary) },
                text = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                            val isSelected = state.playbackSpeed == spd
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) palette.primaryAccent else palette.surface)
                                    .border(1.dp, if (isSelected) palette.primaryAccent else palette.borderSubtle, RoundedCornerShape(12.dp))
                                    .clickable {
                                        player.setPlaybackSpeed(spd)
                                        showSpeedModal = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "${spd}x",
                                    color = if (isSelected) palette.onAccent else palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSpeedModal = false }) { Text("Close", color = palette.primaryAccent) }
                }
            )
        }

        // ======================================================================
        // DRAWER 5: CURRENT QUEUE
        // ======================================================================
        if (showQueueDrawer) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f))
                    .clickable { showQueueDrawer = false }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                        .align(Alignment.BottomCenter)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(palette.surface)
                        .padding(16.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Playing Queue (${state.queue.size})",
                                color = palette.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = { showQueueDrawer = false }) {
                                Icon(Icons.Default.Close, null, tint = palette.textPrimary)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(state.queue) { idx, item ->
                                val isCurrent = state.currentTrack?.id == item.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isCurrent) palette.primaryAccent.copy(alpha = 0.16f) else palette.surfaceElevated)
                                        .clickable {
                                            player.playTrack(item)
                                            showQueueDrawer = false
                                        }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        color = if (isCurrent) palette.primaryAccent else palette.textTertiary,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.width(24.dp)
                                    )
                                    Column {
                                        Text(
                                            text = item.name.substringBeforeLast('.'),
                                            color = if (isCurrent) palette.primaryAccent else palette.textPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = if (item.type == "video") "Video Audio • ${item.folder}" else (item.artist ?: "Unknown"),
                                            color = palette.textSecondary,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showIntroSkipDialog && repository != null) {
            IntroSkipAdjustDialog(
                track = track,
                repository = repository,
                player = player,
                globalEnabled = smartIntroSkipEnabled,
                manualActiveWhenGlobalOff = manualIntroActiveWhenGlobalOff,
                onDismiss = { showIntroSkipDialog = false }
            )
        }
    }
}

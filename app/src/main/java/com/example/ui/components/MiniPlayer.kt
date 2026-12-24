package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.AuraAudioPlayer
import com.example.ui.theme.LocalAuraPalette
import com.example.util.formatMediaDuration
import kotlin.math.roundToInt

/**
 * Upgraded compact Mini-Player positioned above the bottom navigation bar.
 * Displays:
 *  - Real embedded album artwork (fallback icon only when missing)
 *  - Song title & artist name
 *  - Previous, Play/Pause, and Next controls
 *  - Centrally positioned, clearly visible interactive seek/progress bar
 *    with draggable thumb, current playback time, and total song duration
 */
@Composable
fun MiniPlayer(
    player: AuraAudioPlayer,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val state by player.state.collectAsState()
    val track = state.currentTrack ?: return
    val palette = LocalAuraPalette.current

    var isScrubbing by remember(track.id) { mutableStateOf(false) }
    var scrubFraction by remember(track.id) { mutableFloatStateOf(0f) }

    val safeDuration = state.duration.coerceAtLeast(track.duration.toFloat()).coerceAtLeast(0f)
    val liveProgressFraction = if (safeDuration > 0f) {
        (state.currentTime / safeDuration).coerceIn(0f, 1f)
    } else {
        0f
    }
    val displayedProgress = if (isScrubbing) scrubFraction else liveProgressFraction
    val displayedTimeSec = if (isScrubbing) scrubFraction * safeDuration else state.currentTime

    val shape = RoundedCornerShape(18.dp)
    val glowPrimary = palette.miniPlayerBorder
    val glowSecondary = palette.secondaryAccent
    val baseGlassAlpha = if (palette.isLight) 0.96f else if (palette.isGlass) 0.80f else 0.94f

    val bgBrush = if (palette.isLight) {
        Brush.horizontalGradient(
            listOf(
                palette.miniPlayerBg.copy(alpha = 0.98f),
                palette.surfaceElevated.copy(alpha = 0.98f),
                glowPrimary.copy(alpha = 0.08f)
            )
        )
    } else {
        Brush.horizontalGradient(
            listOf(
                palette.miniPlayerBg.copy(alpha = baseGlassAlpha),
                palette.surfaceElevated.copy(alpha = (baseGlassAlpha + 0.06f).coerceAtMost(0.98f)),
                glowPrimary.copy(alpha = if (palette.isGlass) 0.24f else 0.18f)
            )
        )
    }

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            glowPrimary.copy(alpha = if (palette.isLight) 0.72f else 0.92f),
            glowSecondary.copy(alpha = if (palette.isLight) 0.50f else 0.74f),
            glowPrimary.copy(alpha = if (palette.isLight) 0.62f else 0.84f)
        )
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .shadow(
                elevation = if (palette.isLight) 7.dp else 14.dp,
                shape = shape,
                ambientColor = glowPrimary.copy(alpha = if (palette.isLight) 0.22f else 0.42f),
                spotColor = glowSecondary.copy(alpha = if (palette.isLight) 0.20f else 0.38f)
            )
            .clip(shape)
            .background(bgBrush)
            .border(
                width = if (palette.isLight) 1.25.dp else 1.4.dp,
                brush = borderBrush,
                shape = shape
            )
            .testTag("mini_player_bar")
    ) {
        // Subtle top glass specular highlight line (keeps text crisp and legible)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            glowPrimary.copy(alpha = 0f),
                            (if (palette.isLight) palette.surface else glowPrimary).copy(alpha = if (palette.isLight) 0.9f else 0.55f),
                            glowSecondary.copy(alpha = 0f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 6.dp)
        ) {
            // Top Row: Album Artwork + Title/Artist (tap opens full player) + Prev / Play-Pause / Next
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { player.setFullPlayerOpen(true) }
                        .padding(end = 6.dp)
                ) {
                    SongArtworkImage(
                        uri = track.uri,
                        contentDescription = "Album artwork for ${track.name}",
                        accentColor = palette.primaryAccent,
                        targetSizePx = 192,
                        fallbackIconSize = 20.dp,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .border(
                                width = 1.2.dp,
                                brush = Brush.linearGradient(
                                    listOf(palette.primaryAccent.copy(alpha = 0.85f), palette.secondaryAccent.copy(alpha = 0.65f))
                                ),
                                shape = RoundedCornerShape(11.dp)
                            )
                    )

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.name,
                            color = palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = if (track.type == "video") {
                                "Video Audio • ${track.folder}"
                            } else {
                                track.artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
                            },
                            color = if (track.type == "video") palette.primaryAccent else palette.textSecondary,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Controls: Previous | Prominent Play/Pause | Next
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = { player.prevTrack() },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("mini_player_prev_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = "Previous song",
                            tint = palette.iconColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = { player.togglePlay() },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("mini_player_toggle_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .shadow(
                                    elevation = if (palette.isLight) 3.dp else 8.dp,
                                    shape = CircleShape,
                                    ambientColor = palette.primaryAccent.copy(alpha = 0.5f),
                                    spotColor = palette.secondaryAccent.copy(alpha = 0.5f)
                                )
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(palette.primaryAccent, palette.secondaryAccent)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = palette.onAccent,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = { player.nextTrack() },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("mini_player_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Next song",
                            tint = palette.iconColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Central Interactive Seekbar Row: Current Time | Prominent Draggable Timeline | Total Duration
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = formatMediaDuration(displayedTimeSec.toLong().coerceAtLeast(0L)),
                    color = if (isScrubbing) palette.primaryAccent else palette.textSecondary,
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (isScrubbing) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier
                        .width(34.dp)
                        .testTag("mini_player_current_time")
                )

                val thumbSize = if (isScrubbing) 14.dp else 11.dp
                val trackHeight = if (isScrubbing) 5.dp else 3.8.dp
                val density = LocalDensity.current

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .height(24.dp)
                        .pointerInput(track.id, safeDuration) {
                            detectTapGestures { offset ->
                                if (safeDuration > 0f && size.width > 0) {
                                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    player.seekTo(frac * safeDuration)
                                }
                            }
                        }
                        .pointerInput(track.id, safeDuration) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    if (size.width > 0 && safeDuration > 0f) {
                                        isScrubbing = true
                                        scrubFraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    }
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    if (size.width > 0 && safeDuration > 0f) {
                                        val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        scrubFraction = frac
                                    }
                                },
                                onDragEnd = {
                                    if (safeDuration > 0f) {
                                        player.seekTo(scrubFraction * safeDuration)
                                    }
                                    isScrubbing = false
                                },
                                onDragCancel = {
                                    isScrubbing = false
                                }
                            )
                        }
                        .testTag("mini_player_seek_bar"),
                    contentAlignment = Alignment.CenterStart
                ) {
                    val widthPx = with(density) { maxWidth.toPx() }
                    val thumbPx = with(density) { thumbSize.toPx() }
                    val thumbOffsetX = ((widthPx - thumbPx).coerceAtLeast(0f) * displayedProgress).roundToInt()

                    // Inactive Track
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(trackHeight)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(palette.borderSubtle.copy(alpha = if (palette.isLight) 0.85f else 0.72f))
                    ) {
                        // Active Progress Track
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(displayedProgress)
                                .height(trackHeight)
                                .clip(RoundedCornerShape(percent = 50))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(palette.primaryAccent, palette.secondaryAccent)
                                    )
                                )
                        )
                    }

                    // Draggable Thumb with glowing ring
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(x = thumbOffsetX, y = 0) }
                            .size(thumbSize)
                            .clip(CircleShape)
                            .background(palette.primaryAccent)
                            .border(1.5.dp, palette.surface, CircleShape)
                    )
                }

                Text(
                    text = formatMediaDuration(safeDuration.toLong().coerceAtLeast(0L)),
                    color = palette.textSecondary,
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.testTag("mini_player_total_time")
                )
            }
        }
    }
}

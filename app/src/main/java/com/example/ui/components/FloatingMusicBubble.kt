package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.BubbleSizeOption
import com.example.player.AuraAudioPlayer
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.RoseNeon
import com.example.util.AudioArtworkLoader
import com.example.util.AuraHaptics
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure screen-clamping and drag-to-dismiss geometry math for the Floating Music Bubble.
 * Guarantees the bubble remains inside usable insets and accurately detects the bottom-center dismiss target.
 */
object FloatingBubbleBoundsHelper {
    data class ClampedBubblePos(
        val xPx: Float,
        val yPx: Float,
        val xFraction: Float,
        val yFraction: Float
    )

    fun clampPosition(
        rawX: Float,
        rawY: Float,
        containerWidth: Float,
        containerHeight: Float,
        bubbleWidth: Float,
        bubbleHeight: Float,
        minLeft: Float,
        minTop: Float,
        marginRight: Float,
        marginBottom: Float
    ): ClampedBubblePos {
        val maxX = (containerWidth - bubbleWidth - marginRight).coerceAtLeast(minLeft)
        val maxY = (containerHeight - bubbleHeight - marginBottom).coerceAtLeast(minTop)
        val clampedX = rawX.coerceIn(minLeft, maxX)
        val clampedY = rawY.coerceIn(minTop, maxY)
        val spanX = (maxX - minLeft).coerceAtLeast(1f)
        val spanY = (maxY - minTop).coerceAtLeast(1f)
        return ClampedBubblePos(
            xPx = clampedX,
            yPx = clampedY,
            xFraction = ((clampedX - minLeft) / spanX).coerceIn(0f, 1f),
            yFraction = ((clampedY - minTop) / spanY).coerceIn(0f, 1f)
        )
    }

    fun fromFractions(
        xFraction: Float,
        yFraction: Float,
        containerWidth: Float,
        containerHeight: Float,
        bubbleWidth: Float,
        bubbleHeight: Float,
        minLeft: Float,
        minTop: Float,
        marginRight: Float,
        marginBottom: Float
    ): ClampedBubblePos {
        val maxX = (containerWidth - bubbleWidth - marginRight).coerceAtLeast(minLeft)
        val maxY = (containerHeight - bubbleHeight - marginBottom).coerceAtLeast(minTop)
        val rawX = minLeft + xFraction.coerceIn(0f, 1f) * (maxX - minLeft)
        val rawY = minTop + yFraction.coerceIn(0f, 1f) * (maxY - minTop)
        return clampPosition(
            rawX, rawY, containerWidth, containerHeight,
            bubbleWidth, bubbleHeight, minLeft, minTop, marginRight, marginBottom
        )
    }

    /**
     * Returns true when the dragged bubble's center enters the bottom-center dismiss target radius.
     */
    fun isInsideDismissZone(
        bubbleCenterX: Float,
        bubbleCenterY: Float,
        containerWidth: Float,
        containerHeight: Float,
        dismissCenterFromBottomPx: Float,
        dismissCaptureRadiusPx: Float
    ): Boolean {
        if (containerWidth <= 0f || containerHeight <= 0f || dismissCaptureRadiusPx <= 0f) return false
        val targetCenterX = containerWidth * 0.5f
        val targetCenterY = (containerHeight - dismissCenterFromBottomPx).coerceIn(0f, containerHeight)
        val distance = hypot(bubbleCenterX - targetCenterX, bubbleCenterY - targetCenterY)
        return distance <= dismissCaptureRadiusPx
    }
}

/**
 * Circular, freely draggable Floating Music Bubble with modern Android Drag-to-Dismiss:
 * - No permanent X close button (prevents accidental taps).
 * - Tapping the bubble opens the full music player cleanly.
 * - Dragging reveals a bottom-center circular X Dismiss Target Zone.
 * - Dragging into the target highlights it + fires a subtle haptic tick.
 * - Releasing inside the dismiss target hides the bubble (WITHOUT stopping music).
 * - Releasing outside smoothly snaps to a clamped floating position and saves coordinates.
 */
@Composable
fun FloatingMusicBubbleOverlay(
    player: AuraAudioPlayer,
    sizeOption: BubbleSizeOption,
    animateBubble: Boolean,
    reducedMotion: Boolean,
    savedXFraction: Float,
    savedYFraction: Float,
    hapticEnabled: Boolean = true,
    onPositionSaved: (Float, Float) -> Unit,
    onHideBubble: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by player.state.collectAsState()
    val track = state.currentTrack ?: return
    val context = LocalContext.current
    val view = LocalView.current
    val palette = LocalAuraPalette.current
    val density = LocalDensity.current

    var albumArt by remember(track.uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(track.uri) {
        albumArt = AudioArtworkLoader.loadAlbumArt(context, track.uri, targetSizePx = 180)
    }

    val bubbleDiameter = sizeOption.diameterDp.dp
    val wrapperSize = bubbleDiameter + 14.dp
    val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val navBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val sideMarginPx = with(density) { 12.dp.toPx() }
    val restBottomSafePaddingPx = navBottomPx + with(density) { 108.dp.toPx() }
    val dragBottomLimitPx = navBottomPx + with(density) { 14.dp.toPx() }
    val topSafePaddingPx = statusTopPx + with(density) { 12.dp.toPx() }

    val dismissTargetFromBottomPx = navBottomPx + with(density) { 64.dp.toPx() }
    val dismissCaptureRadiusPx = with(density) { 74.dp.toPx() }

    val shouldAnimate = state.isPlaying && animateBubble && !reducedMotion
    val wavePhase: Float
    val pulseScale: Float
    if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "floating_bubble_anim")
        val wPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 6.2831855f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_phase"
        )
        val pScale by transition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.05f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_scale"
        )
        wavePhase = wPhase
        pulseScale = pScale
    } else {
        wavePhase = 0f
        pulseScale = 1f
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerW = constraints.maxWidth.toFloat()
        val containerH = constraints.maxHeight.toFloat()
        val wrapperPx = with(density) { wrapperSize.toPx() }

        val initialPos = remember(
            savedXFraction,
            savedYFraction,
            containerW,
            containerH,
            wrapperPx,
            topSafePaddingPx,
            restBottomSafePaddingPx
        ) {
            FloatingBubbleBoundsHelper.fromFractions(
                xFraction = savedXFraction,
                yFraction = savedYFraction,
                containerWidth = containerW,
                containerHeight = containerH,
                bubbleWidth = wrapperPx,
                bubbleHeight = wrapperPx,
                minLeft = sideMarginPx,
                minTop = topSafePaddingPx,
                marginRight = sideMarginPx,
                marginBottom = restBottomSafePaddingPx
            )
        }

        var offsetX by remember(containerW, containerH, wrapperPx) { mutableFloatStateOf(initialPos.xPx) }
        var offsetY by remember(containerW, containerH, wrapperPx) { mutableFloatStateOf(initialPos.yPx) }
        var isDragging by remember { mutableStateOf(false) }
        var isOverDismissZone by remember { mutableStateOf(false) }

        val displayX by animateFloatAsState(
            targetValue = offsetX,
            animationSpec = tween(durationMillis = if (isDragging || reducedMotion) 0 else 180),
            label = "bubble_snap_x"
        )
        val displayY by animateFloatAsState(
            targetValue = offsetY,
            animationSpec = tween(durationMillis = if (isDragging || reducedMotion) 0 else 180),
            label = "bubble_snap_y"
        )

        LaunchedEffect(savedXFraction, savedYFraction) {
            if (!isDragging) {
                val synced = FloatingBubbleBoundsHelper.fromFractions(
                    xFraction = savedXFraction,
                    yFraction = savedYFraction,
                    containerWidth = containerW,
                    containerHeight = containerH,
                    bubbleWidth = wrapperPx,
                    bubbleHeight = wrapperPx,
                    minLeft = sideMarginPx,
                    minTop = topSafePaddingPx,
                    marginRight = sideMarginPx,
                    marginBottom = restBottomSafePaddingPx
                )
                offsetX = synced.xPx
                offsetY = synced.yPx
            }
        }

        // Bottom-Center Drag-to-Dismiss Target Zone (visible ONLY while dragging)
        AnimatedVisibility(
            visible = isDragging,
            enter = fadeIn(tween(150)) + slideInVertically(initialOffsetY = { it / 2 }) + scaleIn(initialScale = 0.8f),
            exit = fadeOut(tween(150)) + slideOutVertically(targetOffsetY = { it / 2 }) + scaleOut(targetScale = 0.8f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 26.dp)
                .testTag("floating_bubble_dismiss_zone")
        ) {
            val targetScale by animateFloatAsState(
                targetValue = if (isOverDismissZone) 1.22f else 1.0f,
                animationSpec = tween(140),
                label = "dismiss_target_scale"
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .scale(targetScale)
                        .shadow(if (isOverDismissZone) 14.dp else 6.dp, CircleShape)
                        .clip(CircleShape)
                        .background(
                            if (isOverDismissZone) RoseNeon else Color.Black.copy(alpha = 0.78f)
                        )
                        .border(
                            width = if (isOverDismissZone) 2.5.dp else 1.5.dp,
                            color = if (isOverDismissZone) Color.White else Color.White.copy(alpha = 0.72f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Drop here to dismiss floating music player",
                        tint = Color.White,
                        modifier = Modifier.size(if (isOverDismissZone) 30.dp else 26.dp)
                    )
                }
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = if (isOverDismissZone) "Release to hide" else "Drag here to hide",
                    color = if (isOverDismissZone) RoseNeon else Color.White.copy(alpha = 0.88f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Draggable Floating Music Bubble (NO permanent X button)
        Box(
            modifier = Modifier
                .offset { IntOffset(displayX.roundToInt(), displayY.roundToInt()) }
                .size(wrapperSize)
                .pointerInput(
                    containerW, containerH, wrapperPx,
                    topSafePaddingPx, restBottomSafePaddingPx, dragBottomLimitPx,
                    dismissTargetFromBottomPx, dismissCaptureRadiusPx, hapticEnabled
                ) {
                    detectDragGestures(
                        onDragStart = {
                            isDragging = true
                            isOverDismissZone = false
                        },
                        onDragEnd = {
                            val centerX = offsetX + wrapperPx * 0.5f
                            val centerY = offsetY + wrapperPx * 0.5f
                            val shouldDismiss = FloatingBubbleBoundsHelper.isInsideDismissZone(
                                bubbleCenterX = centerX,
                                bubbleCenterY = centerY,
                                containerWidth = containerW,
                                containerHeight = containerH,
                                dismissCenterFromBottomPx = dismissTargetFromBottomPx,
                                dismissCaptureRadiusPx = dismissCaptureRadiusPx
                            )
                            isDragging = false
                            isOverDismissZone = false
                            if (shouldDismiss) {
                                AuraHaptics.performDismissSuccess(view, context, hapticEnabled)
                                onHideBubble()
                            } else {
                                val finalClamped = FloatingBubbleBoundsHelper.clampPosition(
                                    rawX = offsetX,
                                    rawY = offsetY,
                                    containerWidth = containerW,
                                    containerHeight = containerH,
                                    bubbleWidth = wrapperPx,
                                    bubbleHeight = wrapperPx,
                                    minLeft = sideMarginPx,
                                    minTop = topSafePaddingPx,
                                    marginRight = sideMarginPx,
                                    marginBottom = restBottomSafePaddingPx
                                )
                                offsetX = finalClamped.xPx
                                offsetY = finalClamped.yPx
                                onPositionSaved(finalClamped.xFraction, finalClamped.yFraction)
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                            isOverDismissZone = false
                            val safe = FloatingBubbleBoundsHelper.clampPosition(
                                rawX = offsetX,
                                rawY = offsetY,
                                containerWidth = containerW,
                                containerHeight = containerH,
                                bubbleWidth = wrapperPx,
                                bubbleHeight = wrapperPx,
                                minLeft = sideMarginPx,
                                minTop = topSafePaddingPx,
                                marginRight = sideMarginPx,
                                marginBottom = restBottomSafePaddingPx
                            )
                            offsetX = safe.xPx
                            offsetY = safe.yPx
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val next = FloatingBubbleBoundsHelper.clampPosition(
                                rawX = offsetX + dragAmount.x,
                                rawY = offsetY + dragAmount.y,
                                containerWidth = containerW,
                                containerHeight = containerH,
                                bubbleWidth = wrapperPx,
                                bubbleHeight = wrapperPx,
                                minLeft = sideMarginPx,
                                minTop = topSafePaddingPx,
                                marginRight = sideMarginPx,
                                marginBottom = dragBottomLimitPx
                            )
                            offsetX = next.xPx
                            offsetY = next.yPx

                            val nowInside = FloatingBubbleBoundsHelper.isInsideDismissZone(
                                bubbleCenterX = next.xPx + wrapperPx * 0.5f,
                                bubbleCenterY = next.yPx + wrapperPx * 0.5f,
                                containerWidth = containerW,
                                containerHeight = containerH,
                                dismissCenterFromBottomPx = dismissTargetFromBottomPx,
                                dismissCaptureRadiusPx = dismissCaptureRadiusPx
                            )
                            if (nowInside && !isOverDismissZone) {
                                AuraHaptics.performDismissZoneEnter(view, context, hapticEnabled)
                            }
                            isOverDismissZone = nowInside
                        }
                    )
                }
                .testTag("floating_music_bubble_container")
        ) {
            val ringColor = when {
                isOverDismissZone -> RoseNeon
                state.isPlaying -> palette.primaryAccent
                else -> palette.textSecondary
            }
            val secondaryRingColor = when {
                isOverDismissZone -> RoseNeon
                state.isPlaying -> palette.secondaryAccent
                else -> palette.borderSubtle
            }

            if (state.isPlaying && !isOverDismissZone) {
                Canvas(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(bubbleDiameter + 12.dp)
                        .scale(pulseScale)
                ) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                palette.primaryAccent.copy(alpha = 0.36f),
                                palette.secondaryAccent.copy(alpha = 0.14f),
                                Color.Transparent
                            )
                        )
                    )
                }
            }

            // Main Circular Bubble — tap opens full Music Player (never dismisses on tap)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(bubbleDiameter)
                    .scale(
                        when {
                            isOverDismissZone -> 0.88f
                            isDragging -> 1.07f
                            else -> pulseScale
                        }
                    )
                    .shadow(
                        elevation = if (state.isPlaying) 12.dp else 6.dp,
                        shape = CircleShape,
                        ambientColor = ringColor.copy(alpha = 0.45f),
                        spotColor = secondaryRingColor.copy(alpha = 0.45f)
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                palette.surfaceElevated,
                                palette.surface,
                                ringColor.copy(alpha = if (state.isPlaying) 0.30f else 0.14f)
                            )
                        )
                    )
                    .border(
                        width = if (state.isPlaying || isOverDismissZone) 2.2.dp else 1.5.dp,
                        brush = Brush.sweepGradient(
                            listOf(ringColor, secondaryRingColor, palette.tertiaryAccent, ringColor)
                        ),
                        shape = CircleShape
                    )
                    .clickable {
                        AuraHaptics.performTapConfirm(view, context, hapticEnabled)
                        player.setFullPlayerOpen(true)
                    }
                    .testTag("floating_music_bubble"),
                contentAlignment = Alignment.Center
            ) {
                val bmp = albumArt
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Now playing: ${track.name}",
                        contentScale = ContentScale.Crop,
                        alpha = if (state.isPlaying) 0.48f else 0.32f,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Color.Black.copy(alpha = if (state.isPlaying) 0.32f else 0.52f)
                        )
                )

                if (state.isPlaying) {
                    Canvas(
                        modifier = Modifier.size(bubbleDiameter * 0.54f)
                    ) {
                        val barCount = 5
                        val gap = size.width * 0.10f
                        val barW = (size.width - gap * (barCount - 1)) / barCount
                        val maxH = size.height * 0.92f
                        val minH = size.height * 0.22f
                        val staticPattern = floatArrayOf(0.45f, 0.85f, 0.65f, 0.95f, 0.52f)

                        for (i in 0 until barCount) {
                            val norm = if (shouldAnimate) {
                                val wave = (sin(wavePhase + i * 1.15f) + 1f) * 0.5f
                                val harmonics = (sin(wavePhase * 1.8f + i * 2.1f) + 1f) * 0.5f
                                (wave * 0.68f + harmonics * 0.32f).coerceIn(0.15f, 1f)
                            } else {
                                staticPattern[i]
                            }
                            val h = minH + (maxH - minH) * norm
                            val left = i * (barW + gap)
                            val top = (size.height - h) * 0.5f
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    listOf(palette.primaryAccent, palette.secondaryAccent)
                                ),
                                topLeft = Offset(left, top),
                                size = Size(barW, h),
                                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                            )
                        }
                    }
                } else {
                    Icon(
                        imageVector = Icons.Default.Pause,
                        contentDescription = "Music paused — tap to open Now Playing",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(bubbleDiameter * 0.38f)
                    )
                }
            }
        }
    }
}

package com.example.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import android.os.Build
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.example.data.model.AppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders distinct, GPU-friendly ambient backdrops for all Aura Player themes,
 * including a user-uploaded custom photo with crop/fit/center scaling, pan offset, and dimming scrim.
 * Automatically freezes ambient drift when [animate] is false (reduced motion or static preview).
 */
@Composable
fun ThemeBackdrop(
    theme: AppTheme,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    customBgImagePath: String? = null,
    customBgDimOpacity: Float = CustomBackgroundStorage.DEFAULT_DIM_OPACITY,
    customBgScaleMode: String = "FILL",
    customBgOffsetX: Float = 0.5f,
    customBgOffsetY: Float = 0.5f,
    customBgRevision: Long = 0L,
    customBgImageOpacity: Float = CustomBackgroundStorage.DEFAULT_IMAGE_OPACITY,
    customBgBlurRadiusDp: Float = CustomBackgroundStorage.DEFAULT_BLUR_RADIUS_DP
) {
    val palette = AuraThemePalettes.paletteFor(theme)

    if (theme == AppTheme.CUSTOM_PHOTO) {
        val customBitmap by produceState<ImageBitmap?>(
            initialValue = null,
            key1 = customBgImagePath,
            key2 = customBgRevision
        ) {
            value = withContext(Dispatchers.IO) {
                CustomBackgroundStorage.loadBitmap(customBgImagePath)?.asImageBitmap()
            }
        }
        val clampedDim = CustomBackgroundStorage.clampDimOpacity(customBgDimOpacity)
        val clampedImageOpacity = CustomBackgroundStorage.clampImageOpacity(customBgImageOpacity)
        val clampedBlur = CustomBackgroundStorage.clampBlurRadiusDp(customBgBlurRadiusDp)
        val clampedX = CustomBackgroundStorage.clampOffset(customBgOffsetX)
        val clampedY = CustomBackgroundStorage.clampOffset(customBgOffsetY)
        val contentScale = when (CustomBgScaleMode.fromStored(customBgScaleMode)) {
            CustomBgScaleMode.FILL -> ContentScale.Crop
            CustomBgScaleMode.FIT -> ContentScale.Fit
            CustomBgScaleMode.CENTER -> ContentScale.Inside
        }
        val alignment = BiasAlignment(
            horizontalBias = (clampedX * 2f - 1f).coerceIn(-1f, 1f),
            verticalBias = (clampedY * 2f - 1f).coerceIn(-1f, 1f)
        )

        Box(
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(palette.bgTop, palette.bgMid, palette.bgBottom))
                )
        ) {
            val loaded = customBitmap
            if (loaded != null) {
                val imageModifier = Modifier
                    .fillMaxSize()
                    .alpha(clampedImageOpacity)
                    .then(
                        if (clampedBlur > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.blur(clampedBlur.dp)
                        } else {
                            Modifier
                        }
                    )
                Image(
                    bitmap = loaded,
                    contentDescription = "Custom background photo",
                    contentScale = contentScale,
                    alignment = alignment,
                    modifier = imageModifier
                )
                // Soft fallback haze on Android <12 when user requests blur
                if (clampedBlur > 0f && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    val fallbackAlpha = (clampedBlur / CustomBackgroundStorage.MAX_BLUR_RADIUS_DP) * 0.28f
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.bgMid.copy(alpha = fallbackAlpha))
                    )
                }
                if (clampedDim > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = clampedDim))
                    )
                }
            } else {
                // Fallback subtle ambient glow if no custom image has been uploaded yet
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(palette.primaryAccent.copy(alpha = 0.14f), Color.Transparent),
                            center = Offset(size.width * 0.5f, size.height * 0.35f),
                            radius = size.width * 0.7f
                        ),
                        radius = size.width * 0.7f,
                        center = Offset(size.width * 0.5f, size.height * 0.35f)
                    )
                }
            }
        }
        return
    }

    val phase = if (animate) {
        val transition = rememberInfiniteTransition(label = "backdrop_anim")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 6.2831855f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "phase"
        )
        value
    } else {
        1.1f
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Base multi-stop theme gradient
        drawRect(
            brush = Brush.verticalGradient(
                listOf(palette.bgTop, palette.bgMid, palette.bgBottom)
            )
        )

        when (theme) {
            // Simple Professional Presets: crisp solid/minimal surface with zero distracting waves
            AppTheme.AMOLED_BLACK_CYAN,
            AppTheme.BLACK_WHITE,
            AppTheme.WHITE_BLACK,
            AppTheme.ORANGE_WHITE,
            AppTheme.NAVY_BLUE_WHITE,
            AppTheme.DARK_GREY_ORANGE,
            AppTheme.PURPLE_WHITE -> {
                // Clean minimal top accent hairline glow (very subtle, lightweight)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            palette.primaryAccent.copy(alpha = if (palette.isLight) 0.05f else 0.04f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = h * 0.22f
                    )
                )
            }

            AppTheme.AURORA_GLOW -> {
                for (band in 0 until 3) {
                    val path = Path()
                    val baseY = h * (0.24f + band * 0.18f)
                    path.moveTo(0f, baseY)
                    var x = 0f
                    while (x <= w) {
                        val y = baseY + sin(x * 0.007f + phase + band * 1.1f) * 32.dp.toPx()
                        path.lineTo(x, y)
                        x += 18f
                    }
                    drawPath(
                        path = path,
                        color = if (band == 0) palette.primaryAccent.copy(alpha = 0.24f)
                        else if (band == 1) palette.secondaryAccent.copy(alpha = 0.18f)
                        else palette.tertiaryAccent.copy(alpha = 0.14f),
                        style = Stroke(width = 3.dp.toPx())
                    )
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.primaryAccent.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(w * 0.78f, h * 0.18f),
                        radius = w * 0.55f
                    ),
                    radius = w * 0.55f,
                    center = Offset(w * 0.78f, h * 0.18f)
                )
            }

            AppTheme.CYBERPUNK_NEON -> {
                val cx = w * 0.5f
                val cy = h * 0.34f
                for (r in 1..3) {
                    val radius = (55 + r * 42).dp.toPx() + sin(phase + r) * 5.dp.toPx()
                    drawCircle(
                        color = palette.primaryAccent.copy(alpha = 0.10f),
                        radius = radius,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                }
                for (wave in 0 until 2) {
                    val path = Path()
                    val baseY = h * 0.68f + wave * 28.dp.toPx()
                    path.moveTo(0f, baseY)
                    var x = 0f
                    while (x <= w) {
                        val y = baseY + sin(x * 0.008f + phase * 1.5f + wave) * 28.dp.toPx()
                        path.lineTo(x, y)
                        x += 18f
                    }
                    drawPath(
                        path = path,
                        color = if (wave == 0) palette.primaryAccent.copy(alpha = 0.28f) else palette.secondaryAccent.copy(alpha = 0.22f),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            AppTheme.AMOLED_BLACK -> {
                // True OLED dark minimalism with single ultra-subtle ice rim glow
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.primaryAccent.copy(alpha = 0.06f), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.12f),
                        radius = w * 0.65f
                    ),
                    radius = w * 0.65f,
                    center = Offset(w * 0.5f, h * 0.12f)
                )
            }

            AppTheme.OCEAN_BLUE -> {
                for (r in 0 until 3) {
                    val path = Path()
                    val midY = h * (0.48f + r * 0.14f)
                    path.moveTo(0f, midY)
                    var x = 0f
                    while (x <= w) {
                        val y = midY + sin(x * 0.006f + phase + r * 0.9f) * 24.dp.toPx()
                        path.lineTo(x, y)
                        x += 18f
                    }
                    drawPath(
                        path = path,
                        color = if (r == 0) palette.primaryAccent.copy(alpha = 0.24f) else palette.tertiaryAccent.copy(alpha = 0.16f),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            AppTheme.PURPLE_GALAXY -> {
                for (orb in 0 until 3) {
                    val ox = w * (0.2f + orb * 0.3f) + cos(phase + orb) * 22.dp.toPx()
                    val oy = h * (0.22f + orb * 0.24f) + sin(phase + orb) * 22.dp.toPx()
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(
                                (if (orb % 2 == 0) palette.primaryAccent else palette.secondaryAccent).copy(alpha = 0.16f),
                                Color.Transparent
                            ),
                            center = Offset(ox, oy),
                            radius = 110.dp.toPx()
                        ),
                        radius = 110.dp.toPx(),
                        center = Offset(ox, oy)
                    )
                }
            }

            AppTheme.SUNSET_GRADIENT -> {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.primaryAccent.copy(alpha = 0.22f), palette.secondaryAccent.copy(alpha = 0.08f), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.22f),
                        radius = w * 0.72f
                    ),
                    radius = w * 0.72f,
                    center = Offset(w * 0.5f, h * 0.22f)
                )
                for (line in 0 until 4) {
                    val y = h * (0.58f + line * 0.07f)
                    drawLine(
                        color = palette.primaryAccent.copy(alpha = 0.12f - line * 0.02f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.5.dp.toPx()
                    )
                }
            }

            AppTheme.EMERALD_GLASS -> {
                for (i in 0 until 2) {
                    val ox = w * (0.25f + i * 0.5f) + sin(phase + i) * 18.dp.toPx()
                    val oy = h * (0.26f + i * 0.4f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(palette.primaryAccent.copy(alpha = 0.16f), Color.Transparent),
                            center = Offset(ox, oy),
                            radius = 120.dp.toPx()
                        ),
                        radius = 120.dp.toPx(),
                        center = Offset(ox, oy)
                    )
                }
            }

            AppTheme.CRIMSON_NEON -> {
                val barsY = h * 0.56f
                val numBars = 14
                val barGap = w / (numBars + 1)
                for (b in 0 until numBars) {
                    val bx = (b + 1) * barGap
                    val bHeight = 18.dp.toPx() + sin(phase * 2f + b * 0.75f) * 26.dp.toPx()
                    drawLine(
                        color = palette.primaryAccent.copy(alpha = 0.22f),
                        start = Offset(bx, barsY - bHeight / 2f),
                        end = Offset(bx, barsY + bHeight / 2f),
                        strokeWidth = 2.dp.toPx()
                    )
                }
            }

            AppTheme.ARCTIC_FROST -> {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.primaryAccent.copy(alpha = 0.15f), Color.Transparent),
                        center = Offset(w * 0.2f, h * 0.18f),
                        radius = w * 0.6f
                    ),
                    radius = w * 0.6f,
                    center = Offset(w * 0.2f, h * 0.18f)
                )
                for (i in 0 until 8) {
                    val px = ((i * 89 + phase * 18.dp.toPx()) % w)
                    val py = ((i * 127 + phase * 24.dp.toPx()) % h)
                    drawCircle(
                        color = palette.secondaryAccent.copy(alpha = 0.18f),
                        radius = (3 + (i % 3) * 1.5f).dp.toPx(),
                        center = Offset(px, py)
                    )
                }
            }

            AppTheme.MIDNIGHT_LUXURY -> {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.primaryAccent.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(w * 0.82f, h * 0.16f),
                        radius = w * 0.55f
                    ),
                    radius = w * 0.55f,
                    center = Offset(w * 0.82f, h * 0.16f)
                )
                drawCircle(
                    color = palette.primaryAccent.copy(alpha = 0.12f),
                    radius = w * 0.42f,
                    center = Offset(w * 0.5f, h * 0.46f),
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            AppTheme.ELECTRIC_VIOLET -> {
                for (r in 0 until 2) {
                    val path = Path()
                    val midY = h * (0.44f + r * 0.22f)
                    path.moveTo(0f, midY)
                    var x = 0f
                    while (x <= w) {
                        val y = midY + sin(x * 0.009f + phase * 2f + r * 1.6f) * 32.dp.toPx()
                        path.lineTo(x, y)
                        x += 16f
                    }
                    drawPath(
                        path = path,
                        color = if (r == 0) palette.primaryAccent.copy(alpha = 0.30f) else palette.secondaryAccent.copy(alpha = 0.22f),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            AppTheme.MATRIX_GREEN -> {
                val cols = 12
                val colStep = w / (cols + 1)
                for (c in 0 until cols) {
                    val x = (c + 1) * colStep
                    val topY = ((c * 137 + phase * 70.dp.toPx()) % (h + 120.dp.toPx())) - 60.dp.toPx()
                    drawLine(
                        brush = Brush.verticalGradient(
                            listOf(Color.Transparent, palette.primaryAccent.copy(alpha = 0.24f), Color.Transparent),
                            startY = topY,
                            endY = topY + 90.dp.toPx()
                        ),
                        start = Offset(x, topY),
                        end = Offset(x, topY + 90.dp.toPx()),
                        strokeWidth = 2.dp.toPx()
                    )
                }
            }

            AppTheme.ROSE_GOLD -> {
                for (p in 0 until 10) {
                    val px = ((p * 83 + phase * 24.dp.toPx()) % w)
                    val py = ((p * 119 + phase * 34.dp.toPx()) % h)
                    drawCircle(
                        color = palette.primaryAccent.copy(alpha = 0.16f),
                        radius = (5 + (p % 3) * 2).dp.toPx(),
                        center = Offset(px, py)
                    )
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.secondaryAccent.copy(alpha = 0.13f), Color.Transparent),
                        center = Offset(w * 0.72f, h * 0.24f),
                        radius = w * 0.55f
                    ),
                    radius = w * 0.55f,
                    center = Offset(w * 0.72f, h * 0.24f)
                )
            }

            AppTheme.HOLOGRAPHIC -> {
                val cx1 = w * 0.3f + cos(phase) * 26.dp.toPx()
                val cy1 = h * 0.25f + sin(phase) * 20.dp.toPx()
                val cx2 = w * 0.74f + sin(phase) * 26.dp.toPx()
                val cy2 = h * 0.65f + cos(phase) * 20.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.primaryAccent.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(cx1, cy1),
                        radius = 135.dp.toPx()
                    ),
                    radius = 135.dp.toPx(),
                    center = Offset(cx1, cy1)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.secondaryAccent.copy(alpha = 0.15f), Color.Transparent),
                        center = Offset(cx2, cy2),
                        radius = 135.dp.toPx()
                    ),
                    radius = 135.dp.toPx(),
                    center = Offset(cx2, cy2)
                )
            }

            AppTheme.DEEP_SPACE -> {
                drawCircle(
                    color = palette.primaryAccent.copy(alpha = 0.10f),
                    radius = (w * 0.36f) + sin(phase) * 8.dp.toPx(),
                    center = Offset(w * 0.5f, h * 0.38f),
                    style = Stroke(width = 1.2.dp.toPx())
                )
                for (s in 0 until 18) {
                    val sx = ((s * 67 + 29) % 100) / 100f * w
                    val sy = ((s * 43 + 17) % 100) / 100f * h
                    val twinkle = 0.12f + 0.14f * ((sin(phase * 2f + s) + 1f) / 2f)
                    drawCircle(
                        color = palette.tertiaryAccent.copy(alpha = twinkle),
                        radius = (1.5f + (s % 2)).dp.toPx(),
                        center = Offset(sx, sy)
                    )
                }
            }

            AppTheme.FROSTED_GLASS,
            AppTheme.ARCTIC_GLASS,
            AppTheme.PRISM_GLASS,
            AppTheme.OBSIDIAN_GLASS -> {
                // Soft glassmorphism caustic orbs & diagonal specular sheen
                val orb1X = w * 0.20f + cos(phase) * 18.dp.toPx()
                val orb1Y = h * 0.22f + sin(phase) * 14.dp.toPx()
                val orb2X = w * 0.82f + sin(phase) * 20.dp.toPx()
                val orb2Y = h * 0.62f + cos(phase) * 16.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.primaryAccent.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(orb1X, orb1Y),
                        radius = w * 0.62f
                    ),
                    radius = w * 0.62f,
                    center = Offset(orb1X, orb1Y)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.secondaryAccent.copy(alpha = 0.18f), Color.Transparent),
                        center = Offset(orb2X, orb2Y),
                        radius = w * 0.56f
                    ),
                    radius = w * 0.56f,
                    center = Offset(orb2X, orb2Y)
                )
                drawLine(
                    brush = Brush.linearGradient(
                        listOf(Color.Transparent, palette.tertiaryAccent.copy(alpha = 0.14f), Color.Transparent),
                        start = Offset(0f, h * 0.15f),
                        end = Offset(w, h * 0.52f)
                    ),
                    start = Offset(0f, h * 0.15f),
                    end = Offset(w, h * 0.52f),
                    strokeWidth = 72.dp.toPx()
                )
            }

            AppTheme.ANIME_NEON_CITY,
            AppTheme.CYBERPUNK_ANIME -> {
                // Atmospheric twilight skyline glow + perspective neon horizon beam (original geometric art)
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            palette.secondaryAccent.copy(alpha = 0.14f),
                            palette.primaryAccent.copy(alpha = 0.12f),
                            Color.Transparent
                        ),
                        startY = h * 0.35f,
                        endY = h * 0.92f
                    )
                )
                val barCount = 9
                val barW = w / barCount
                for (i in 0 until barCount) {
                    val heightFrac = 0.12f + ((i * 37 + 13) % 10) * 0.024f
                    val topY = h - h * heightFrac
                    drawRect(
                        color = palette.primaryAccent.copy(alpha = 0.055f),
                        topLeft = Offset(i * barW + 3.dp.toPx(), topY),
                        size = androidx.compose.ui.geometry.Size(barW - 6.dp.toPx(), h * heightFrac)
                    )
                    drawLine(
                        color = (if (i % 2 == 0) palette.primaryAccent else palette.secondaryAccent).copy(alpha = 0.22f),
                        start = Offset(i * barW + 3.dp.toPx(), topY),
                        end = Offset((i + 1) * barW - 3.dp.toPx(), topY),
                        strokeWidth = 1.5.dp.toPx()
                    )
                }
                for (s in 0 until 12) {
                    val sx = ((s * 73 + 19) % 100) / 100f * w
                    val sy = ((s * 41 + 11) % 45) / 100f * h
                    val alpha = 0.10f + 0.14f * ((sin(phase * 1.5f + s) + 1f) / 2f)
                    drawCircle(
                        color = palette.tertiaryAccent.copy(alpha = alpha),
                        radius = (1.3f + (s % 2)).dp.toPx(),
                        center = Offset(sx, sy)
                    )
                }
            }

            AppTheme.SAKURA_PINK -> {
                // Soft blossom bokeh & floating petal silhouettes over light daylight sakura gradient
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.secondaryAccent.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(w * 0.80f, h * 0.18f),
                        radius = w * 0.58f
                    ),
                    radius = w * 0.58f,
                    center = Offset(w * 0.80f, h * 0.18f)
                )
                for (p in 0 until 11) {
                    val driftX = (sin(phase + p * 0.9f) * 14.dp.toPx())
                    val driftY = (cos(phase * 0.8f + p * 0.7f) * 12.dp.toPx())
                    val px = ((p * 61 + 13) % 100) / 100f * w + driftX
                    val py = ((p * 47 + 9) % 88) / 100f * h + driftY
                    drawCircle(
                        color = palette.secondaryAccent.copy(alpha = 0.13f + (p % 3) * 0.03f),
                        radius = (4.5f + (p % 3) * 2.5f).dp.toPx(),
                        center = Offset(px, py)
                    )
                }
            }

            AppTheme.DARK_ANIME_NIGHT,
            AppTheme.ELECTRIC_BLUE_ANIME,
            AppTheme.PURPLE_FANTASY_ANIME -> {
                // Moonlit atmospheric glow & diagonal aurora shimmer
                val glowX = w * 0.76f + cos(phase * 0.7f) * 10.dp.toPx()
                val glowY = h * 0.20f + sin(phase * 0.7f) * 8.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(
                            palette.primaryAccent.copy(alpha = 0.22f),
                            palette.secondaryAccent.copy(alpha = 0.10f),
                            Color.Transparent
                        ),
                        center = Offset(glowX, glowY),
                        radius = w * 0.54f
                    ),
                    radius = w * 0.54f,
                    center = Offset(glowX, glowY)
                )
                drawCircle(
                    color = palette.tertiaryAccent.copy(alpha = 0.12f),
                    radius = 28.dp.toPx(),
                    center = Offset(glowX, glowY),
                    style = Stroke(width = 1.2.dp.toPx())
                )
                for (s in 0 until 16) {
                    val sx = ((s * 67 + 23) % 100) / 100f * w
                    val sy = ((s * 39 + 13) % 72) / 100f * h
                    val twinkle = 0.11f + 0.16f * ((sin(phase * 1.8f + s) + 1f) / 2f)
                    drawCircle(
                        color = palette.tertiaryAccent.copy(alpha = twinkle),
                        radius = (1.2f + (s % 2) * 0.9f).dp.toPx(),
                        center = Offset(sx, sy)
                    )
                }
            }

            AppTheme.CUSTOM_PHOTO -> {
                // Handled above before Canvas fallback
            }
        }
    }
}

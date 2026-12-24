package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BlueNeon
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanNeon
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.VioletNeon

/**
 * Reusable Aura Player clean card that adapts cleanly across both dark themes
 * and crisp light themes (such as White + Black, Orange + White, Navy Blue + White, Purple + White).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AuraPremiumCard(
    modifier: Modifier = Modifier,
    accentColor: Color = CyanNeon,
    isHighlighted: Boolean = false,
    showBottomAccentStrip: Boolean = false,
    trackCursorTarget: Boolean = true,
    cornerRadius: Dp = 16.dp,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalAuraPalette.current
    val resolvedAccent = if (accentColor == CyanNeon) palette.primaryAccent else accentColor
    val shape = RoundedCornerShape(cornerRadius)

    val bgBrush = when {
        palette.isLight -> Brush.linearGradient(
            colors = if (isHighlighted) {
                listOf(palette.surface, palette.surfaceElevated)
            } else {
                listOf(palette.surface, palette.surface)
            }
        )
        palette.isGlass -> Brush.linearGradient(
            colors = if (isHighlighted) {
                listOf(
                    resolvedAccent.copy(alpha = 0.22f),
                    palette.surfaceElevated.copy(alpha = (palette.glassAlpha + 0.08f).coerceAtMost(0.95f)),
                    palette.cardBg.copy(alpha = palette.glassAlpha)
                )
            } else {
                listOf(
                    palette.surfaceElevated.copy(alpha = (palette.glassAlpha + 0.04f).coerceAtMost(0.92f)),
                    palette.cardBg.copy(alpha = palette.glassAlpha)
                )
            }
        )
        else -> Brush.linearGradient(
            colors = if (isHighlighted) {
                listOf(
                    resolvedAccent.copy(alpha = 0.18f),
                    palette.surfaceElevated.copy(alpha = 0.96f),
                    palette.surface.copy(alpha = 0.98f)
                )
            } else {
                listOf(
                    palette.surfaceElevated.copy(alpha = 0.92f),
                    palette.surface.copy(alpha = 0.96f)
                )
            }
        )
    }

    val borderColor = when {
        isHighlighted -> resolvedAccent.copy(alpha = if (palette.isGlass) 0.80f else 0.65f)
        palette.isLight -> palette.borderSubtle
        palette.isGlass -> palette.borderSubtle.copy(alpha = 0.55f)
        else -> resolvedAccent.copy(alpha = 0.24f)
    }

    val interactionModifier = when {
        onClick != null && onLongClick != null -> Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        )
        onClick != null -> Modifier.clickable(onClick = onClick)
        onLongClick != null -> Modifier.combinedClickable(
            onClick = {},
            onLongClick = onLongClick
        )
        else -> Modifier
    }

    Box(
        modifier = modifier
            .then(
                if (trackCursorTarget) Modifier.registerCursorTraceTarget(cornerRadiusDp = cornerRadius)
                else Modifier
            )
            .shadow(
                elevation = if (palette.isLight) 2.dp else if (isHighlighted) 6.dp else 3.dp,
                shape = shape,
                ambientColor = if (palette.isLight) Color.Black.copy(alpha = 0.08f) else resolvedAccent.copy(alpha = 0.22f),
                spotColor = if (palette.isLight) Color.Black.copy(alpha = 0.08f) else resolvedAccent.copy(alpha = 0.22f)
            )
            .clip(shape)
            .background(bgBrush)
            .border(width = if (isHighlighted) 1.3.dp else 1.dp, color = borderColor, shape = shape)
            .then(interactionModifier)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                content = content
            )
            if (showBottomAccentStrip) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(resolvedAccent, resolvedAccent.copy(alpha = 0.18f))
                            )
                        )
                )
            }
        }
    }
}

/**
 * Small vertical accent indicator strip placed beside key titles or headers.
 */
@Composable
fun AuraAccentStrip(
    color: Color = CyanNeon,
    height: Dp = 20.dp,
    width: Dp = 4.dp
) {
    val palette = LocalAuraPalette.current
    val resolved = if (color == CyanNeon) palette.primaryAccent else color
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(percent = 50))
            .background(
                Brush.verticalGradient(
                    listOf(resolved, resolved.copy(alpha = 0.45f))
                )
            )
    )
}

/**
 * Section header with colored accent strip and subtitle/count badge.
 */
@Composable
fun AuraSectionHeader(
    title: String,
    subtitle: String? = null,
    accentColor: Color = CyanNeon,
    trailing: (@Composable () -> Unit)? = null
) {
    val palette = LocalAuraPalette.current
    val resolved = if (accentColor == CyanNeon) palette.primaryAccent else accentColor
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            AuraAccentStrip(color = resolved, height = 22.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = title,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        }
        trailing?.invoke()
    }
}

/**
 * Reusable permission guidance card shown when media permissions are missing or partially granted.
 */
@Composable
fun MediaPermissionBannerCard(
    title: String,
    description: String,
    primaryLabel: String = "Grant Permission",
    accentColor: Color = CyanNeon,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val resolvedAccent = if (accentColor == CyanNeon) palette.primaryAccent else accentColor
    AuraPremiumCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("media_permission_banner"),
        accentColor = resolvedAccent,
        isHighlighted = true,
        showBottomAccentStrip = true,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = resolvedAccent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, resolvedAccent.copy(alpha = 0.35f)),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.LockOpen,
                        contentDescription = title,
                        tint = resolvedAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onRequestPermission,
                colors = ButtonDefaults.buttonColors(
                    containerColor = resolvedAccent,
                    contentColor = palette.onAccent
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("grant_media_permission_button")
            ) {
                Text(
                    text = primaryLabel,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1
                )
            }
            OutlinedButton(
                onClick = onOpenSettings,
                border = BorderStroke(1.dp, palette.borderSubtle),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("open_app_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Open App Settings",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Settings", color = palette.textPrimary, fontSize = 13.sp)
            }
        }
    }
}

/**
 * Clean card for empty states across Music, Favorites, Videos, Vault, and Notebook.
 */
@Composable
fun AuraEmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentColor: Color = CyanNeon,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val resolvedAccent = if (accentColor == CyanNeon) palette.primaryAccent else accentColor
    AuraPremiumCard(
        modifier = modifier.fillMaxWidth(),
        accentColor = resolvedAccent,
        showBottomAccentStrip = true,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = resolvedAccent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, resolvedAccent.copy(alpha = 0.35f)),
                modifier = Modifier.size(60.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = resolvedAccent,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = palette.textSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = resolvedAccent,
                        contentColor = palette.onAccent
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(actionLabel, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

/**
 * Palette helper cycling cleanly across Aura Player's cyan, blue, and purple accents for cards.
 */
fun auraAccentForIndex(index: Int): Color {
    return when (index % 3) {
        0 -> CyanNeon
        1 -> BlueNeon
        else -> VioletNeon
    }
}

@Composable
fun AuraStatBadge(
    text: String,
    accentColor: Color = CyanBright
) {
    val palette = LocalAuraPalette.current
    val resolved = if (accentColor == CyanBright || accentColor == CyanNeon) palette.primaryAccent else accentColor
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = resolved.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, resolved.copy(alpha = 0.3f))
    ) {
        Text(
            text = text,
            color = resolved,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

package com.example.ui.more

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AppTheme
import com.example.util.AuraHaptics
import com.example.data.preferences.AuraPreferencesManager
import com.example.data.preferences.AuraUiSettings
import com.example.data.preferences.BubbleSizeOption
import com.example.data.preferences.CursorIntensity
import com.example.ui.components.AuraPremiumCard
import com.example.ui.components.AuraSectionHeader
import com.example.ui.components.AuraStatBadge
import com.example.ui.theme.AuraThemePalettes
import com.example.ui.theme.LocalAuraPalette

/**
 * Clean, well-organized settings section covering:
 * - 15-Theme Studio Launcher
 * - Animated UI-Drawing Cursor (Toggle, Intensity: Low/Medium/High, Reduced Motion)
 * - Smart Mini Player & Draggable Floating Music Bubble (Toggles, Size, Animation, Reset Position)
 */
@Composable
fun AppearanceAndControlsSettingsSection(
    uiSettings: AuraUiSettings,
    preferences: AuraPreferencesManager,
    onOpenThemeChanger: () -> Unit,
    onRestoreHiddenBubble: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val palette = LocalAuraPalette.current
    val currentThemePalette = AuraThemePalettes.paletteFor(uiSettings.selectedTheme)
    var showResetBubbleConfirm by remember { mutableStateOf(false) }

    fun fireHaptic() {
        AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
    }

    // 1. ADVANCED THEME STUDIO CARD
    AuraSectionHeader(
        title = "Themes, Photo & Motion",
        subtitle = "${AppTheme.entries.size} themes, custom photo background & UI cursor",
        accentColor = palette.primaryAccent
    )
    Spacer(modifier = Modifier.height(6.dp))

    AuraPremiumCard(
        accentColor = palette.primaryAccent,
        showBottomAccentStrip = true,
        contentPadding = PaddingValues(16.dp),
        onClick = onOpenThemeChanger,
        modifier = Modifier.testTag("more_theme_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(currentThemePalette.primaryAccent.copy(alpha = 0.2f))
                        .border(1.dp, currentThemePalette.primaryAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Palette,
                        contentDescription = "Open Theme Studio",
                        tint = currentThemePalette.primaryAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Theme Studio (${AppTheme.entries.size} Themes)",
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${uiSettings.selectedTheme.displayName} • Live Preview",
                        color = currentThemePalette.primaryAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(currentThemePalette.primaryAccent))
                Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(currentThemePalette.secondaryAccent))
                Spacer(modifier = Modifier.width(4.dp))
                AuraStatBadge(text = "Browse", accentColor = currentThemePalette.primaryAccent)
            }
        }
    }

    Spacer(modifier = Modifier.height(12.dp))

    // 2. ANIMATED CURSOR & REDUCED MOTION CARD
    AuraPremiumCard(
        accentColor = palette.secondaryAccent,
        showBottomAccentStrip = true,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.testTag("settings_cursor_card")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.secondaryAccent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = palette.secondaryAccent, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "Animated UI Drawing Cursor",
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Traces real cards & controls when opening sections",
                    color = palette.textSecondary,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        SettingSwitchRow(
            title = "Enable Animated Cursor",
            subtitle = "Visual-only light trace around section cards",
            checked = uiSettings.cursorEffectEnabled && !uiSettings.reducedMotion,
            enabled = !uiSettings.reducedMotion,
            onCheckedChange = {
                preferences.setCursorEffectEnabled(it)
                fireHaptic()
            },
            testTag = "setting_cursor_enabled_switch"
        )

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Cursor Animation Intensity",
            color = palette.textSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (option in CursorIntensity.entries) {
                val selected = uiSettings.cursorIntensity == option
                SegmentedOptionChip(
                    label = option.label,
                    selected = selected,
                    enabled = uiSettings.cursorEffectEnabled && !uiSettings.reducedMotion,
                    onClick = {
                        preferences.setCursorIntensity(option)
                        fireHaptic()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("setting_cursor_intensity_${option.name.lowercase()}")
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = palette.borderSubtle.copy(alpha = 0.65f))
        Spacer(modifier = Modifier.height(8.dp))

        SettingSwitchRow(
            title = "Reduced Motion",
            subtitle = "Pauses cursor trace, ambient waves & bubble pulse",
            checked = uiSettings.reducedMotion,
            onCheckedChange = {
                preferences.setReducedMotion(it)
                fireHaptic()
            },
            testTag = "setting_reduced_motion_switch"
        )
    }

    Spacer(modifier = Modifier.height(12.dp))

    // 3. MINI PLAYER & FLOATING MUSIC BUBBLE CARD
    AuraPremiumCard(
        accentColor = palette.tertiaryAccent,
        showBottomAccentStrip = true,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.testTag("settings_floating_player_card")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.tertiaryAccent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.BubbleChart, contentDescription = null, tint = palette.tertiaryAccent, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "Mini Player & Floating Bubble",
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Seamless bottom bar in Music & floating orb elsewhere",
                    color = palette.textSecondary,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        SettingSwitchRow(
            title = "Enable Mini Player Bar",
            subtitle = "Show glass Mini Player at bottom of Music section",
            checked = uiSettings.miniPlayerEnabled,
            onCheckedChange = {
                preferences.setMiniPlayerEnabled(it)
                fireHaptic()
            },
            testTag = "setting_mini_player_switch"
        )

        Spacer(modifier = Modifier.height(6.dp))

        SettingSwitchRow(
            title = "Enable Floating Music Bubble",
            subtitle = "Transform into draggable bubble in other sections",
            checked = uiSettings.floatingBubbleEnabled,
            onCheckedChange = {
                preferences.setFloatingBubbleEnabled(it)
                if (it) onRestoreHiddenBubble()
                fireHaptic()
            },
            testTag = "setting_floating_bubble_switch"
        )

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Floating Bubble Size",
            color = palette.textSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (sizeOpt in BubbleSizeOption.entries) {
                SegmentedOptionChip(
                    label = sizeOpt.label,
                    selected = uiSettings.floatingBubbleSize == sizeOpt,
                    enabled = uiSettings.floatingBubbleEnabled,
                    onClick = {
                        preferences.setFloatingBubbleSize(sizeOpt)
                        fireHaptic()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("setting_bubble_size_${sizeOpt.name.lowercase()}")
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        SettingSwitchRow(
            title = "Floating Bubble Animation",
            subtitle = "Animated waveform & neon pulse while playing",
            checked = uiSettings.floatingBubbleAnimationEnabled && !uiSettings.reducedMotion,
            enabled = uiSettings.floatingBubbleEnabled && !uiSettings.reducedMotion,
            onCheckedChange = {
                preferences.setFloatingBubbleAnimationEnabled(it)
                fireHaptic()
            },
            testTag = "setting_bubble_anim_switch"
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedButton(
            onClick = { showResetBubbleConfirm = true },
            border = BorderStroke(1.dp, palette.borderSubtle),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("setting_reset_bubble_position_button")
        ) {
            Icon(Icons.Default.RestartAlt, contentDescription = null, tint = palette.primaryAccent, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Reset & Show Floating Bubble", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }

    if (showResetBubbleConfirm) {
        AlertDialog(
            onDismissRequest = { showResetBubbleConfirm = false },
            title = { Text("Reset Floating Bubble Position?") },
            text = { Text("Move the Floating Music Bubble back to its default side position and make it visible?") },
            confirmButton = {
                Button(
                    onClick = {
                        preferences.resetBubblePosition()
                        onRestoreHiddenBubble()
                        fireHaptic()
                        showResetBubbleConfirm = false
                    }
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetBubbleConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val palette = LocalAuraPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                color = if (enabled) palette.textPrimary else palette.textSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = palette.textSecondary,
                fontSize = 11.sp,
                lineHeight = 14.sp
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.primaryAccent,
                uncheckedThumbColor = palette.textSecondary,
                uncheckedTrackColor = palette.surface,
                uncheckedBorderColor = palette.borderSubtle
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SegmentedOptionChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val alpha = if (enabled) 1f else 0.45f
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) palette.primaryAccent.copy(alpha = 0.22f * alpha) else palette.surface.copy(alpha = 0.8f * alpha),
        border = BorderStroke(
            width = if (selected) 1.3.dp else 1.dp,
            color = if (selected) palette.primaryAccent.copy(alpha = alpha) else palette.borderSubtle.copy(alpha = alpha)
        ),
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = if (selected) palette.primaryAccent.copy(alpha = alpha) else palette.textSecondary.copy(alpha = alpha),
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

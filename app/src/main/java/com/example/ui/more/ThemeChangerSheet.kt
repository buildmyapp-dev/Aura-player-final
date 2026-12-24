package com.example.ui.more

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AppTheme
import com.example.ui.theme.AuraThemePalettes
import com.example.ui.theme.CustomBackgroundStorage
import com.example.ui.theme.CustomBgScaleMode
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.ThemeBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Full Aura Theme Studio dialog with real-time interactive Live Preview card,
 * simple/signature filters, and personal gallery custom photo background controls.
 */
@Composable
fun ThemeChangerDialog(
    currentTheme: AppTheme,
    reducedMotion: Boolean,
    customBgImagePath: String? = null,
    customBgDimOpacity: Float = CustomBackgroundStorage.DEFAULT_DIM_OPACITY,
    customBgScaleMode: String = "FILL",
    customBgOffsetX: Float = 0.5f,
    customBgOffsetY: Float = 0.5f,
    customBgRevision: Long = 0L,
    customBgImageOpacity: Float = CustomBackgroundStorage.DEFAULT_IMAGE_OPACITY,
    customBgBlurRadiusDp: Float = CustomBackgroundStorage.DEFAULT_BLUR_RADIUS_DP,
    onCustomBgSaved: (String) -> Unit = {},
    onCustomBgDimChange: (Float) -> Unit = {},
    onCustomBgImageOpacityChange: (Float) -> Unit = {},
    onCustomBgBlurRadiusChange: (Float) -> Unit = {},
    onCustomBgScaleModeChange: (String) -> Unit = {},
    onCustomBgOffsetChange: (Float, Float) -> Unit = { _, _ -> },
    onCustomBgRemove: () -> Unit = {},
    onPreviewThemeChanged: (AppTheme?) -> Unit,
    onApplyTheme: (AppTheme) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedCandidate by remember(currentTheme) { mutableStateOf(currentTheme) }
    var isSavingPhoto by remember { mutableStateOf(false) }
    var photoStatusMessage by remember { mutableStateOf<String?>(null) }
    val activePalette = LocalAuraPalette.current
    val previewPalette = AuraThemePalettes.paletteFor(selectedCandidate)
    val hasCustomPhoto = remember(customBgImagePath, customBgRevision) {
        CustomBackgroundStorage.hasValidFile(customBgImagePath)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { pickedUri ->
        if (pickedUri == null) return@rememberLauncherForActivityResult
        isSavingPhoto = true
        photoStatusMessage = null
        scope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                CustomBackgroundStorage.savePickedImage(context, pickedUri)
            }
            isSavingPhoto = false
            if (savedPath != null) {
                onCustomBgSaved(savedPath)
                selectedCandidate = AppTheme.CUSTOM_PHOTO
                onPreviewThemeChanged(AppTheme.CUSTOM_PHOTO)
                photoStatusMessage = "Photo saved safely on device"
            } else {
                photoStatusMessage = "Could not load selected image"
            }
        }
    }

    Dialog(
        onDismissRequest = {
            onPreviewThemeChanged(null)
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = activePalette.dialogBg,
            border = BorderStroke(1.dp, activePalette.primaryAccent.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 760.dp)
                .padding(vertical = 20.dp)
                .testTag("theme_changer_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(previewPalette.primaryAccent.copy(alpha = 0.2f))
                                .border(1.dp, previewPalette.primaryAccent.copy(alpha = 0.55f), RoundedCornerShape(11.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Palette,
                                contentDescription = null,
                                tint = previewPalette.primaryAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Aura Theme Studio",
                                color = activePalette.textPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "${AppTheme.entries.size} Premium Themes • Live Preview",
                                color = previewPalette.primaryAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            onPreviewThemeChanged(null)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("theme_changer_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Theme Changer",
                            tint = activePalette.textSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // LIVE PREVIEW CARD (Shows candidate theme before user taps Apply)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(1.3.dp, previewPalette.primaryAccent.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
                        .testTag("theme_live_preview_card")
                ) {
                    ThemeBackdrop(
                        theme = selectedCandidate,
                        animate = !reducedMotion,
                        customBgImagePath = customBgImagePath,
                        customBgDimOpacity = customBgDimOpacity,
                        customBgScaleMode = customBgScaleMode,
                        customBgOffsetX = customBgOffsetX,
                        customBgOffsetY = customBgOffsetY,
                        customBgRevision = customBgRevision,
                        customBgImageOpacity = customBgImageOpacity,
                        customBgBlurRadiusDp = customBgBlurRadiusDp,
                        modifier = Modifier.fillMaxSize()
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = selectedCandidate.displayName,
                                    color = previewPalette.textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = selectedCandidate.subtitle,
                                    color = previewPalette.textSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = previewPalette.primaryAccent.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, previewPalette.primaryAccent.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = if (selectedCandidate == currentTheme) "ACTIVE" else "LIVE PREVIEW",
                                    color = previewPalette.primaryAccent,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        // Mini simulated music bar inside Live Preview
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            previewPalette.surfaceElevated.copy(alpha = 0.92f),
                                            previewPalette.primaryAccent.copy(alpha = 0.28f),
                                            previewPalette.secondaryAccent.copy(alpha = 0.22f)
                                        )
                                    )
                                )
                                .border(1.dp, previewPalette.primaryAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(previewPalette.primaryAccent.copy(alpha = 0.22f))
                                        .border(1.dp, previewPalette.primaryAccent, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.MusicNote, null, tint = previewPalette.primaryAccent, modifier = Modifier.size(16.dp))
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text("Aura Now Playing", color = previewPalette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text("Contrast & Accent Preview", color = previewPalette.textSecondary, fontSize = 10.sp)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(previewPalette.primaryAccent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.PlayArrow, null, tint = previewPalette.onAccent, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Quick Upload Custom Background Action (Android Photo Picker — zero storage permission)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !isSavingPhoto,
                        border = BorderStroke(1.dp, previewPalette.primaryAccent.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("theme_upload_custom_bg_button")
                    ) {
                        if (isSavingPhoto) {
                            CircularProgressIndicator(
                                color = previewPalette.primaryAccent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Saving...", color = activePalette.textPrimary, fontSize = 12.sp)
                        } else {
                            Icon(
                                imageVector = Icons.Default.AddPhotoAlternate,
                                contentDescription = null,
                                tint = previewPalette.primaryAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (hasCustomPhoto) "Replace Custom Photo" else "Upload Custom Background",
                                color = activePalette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (hasCustomPhoto) {
                        OutlinedButton(
                            onClick = {
                                CustomBackgroundStorage.removeCustomBackground(context, customBgImagePath)
                                onCustomBgRemove()
                                photoStatusMessage = "Custom background removed"
                            },
                            border = BorderStroke(1.dp, activePalette.error.copy(alpha = 0.65f)),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("theme_remove_custom_bg_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Remove Custom Background",
                                tint = activePalette.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (photoStatusMessage != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = photoStatusMessage!!,
                        color = previewPalette.primaryAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Custom Background Adjustment Panel (Crop/Fit/Center, Dimming Overlay, Position)
                if (selectedCandidate == AppTheme.CUSTOM_PHOTO) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = activePalette.surface,
                        border = BorderStroke(1.dp, previewPalette.primaryAccent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (hasCustomPhoto) "Custom Photo Controls" else "Tap 'Upload Custom Background' above to pick a photo",
                                color = activePalette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )

                            // Scale Mode: Fill | Fit | Center
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CustomBgScaleMode.entries.forEach { mode ->
                                    val active = CustomBgScaleMode.fromStored(customBgScaleMode) == mode
                                    Surface(
                                        shape = RoundedCornerShape(9.dp),
                                        color = if (active) previewPalette.primaryAccent.copy(alpha = 0.2f) else activePalette.surfaceElevated,
                                        border = BorderStroke(1.dp, if (active) previewPalette.primaryAccent else activePalette.borderSubtle),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .clickable { onCustomBgScaleModeChange(mode.name) }
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = mode.label,
                                                color = if (active) previewPalette.primaryAccent else activePalette.textSecondary,
                                                fontSize = 11.sp,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }

                            // Background Opacity Slider (controls image alpha over base theme gradient)
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Background Opacity", color = activePalette.textSecondary, fontSize = 11.sp)
                                    Text("${(customBgImageOpacity * 100f).roundToInt()}%", color = previewPalette.primaryAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Slider(
                                    value = customBgImageOpacity.coerceIn(
                                        CustomBackgroundStorage.MIN_IMAGE_OPACITY,
                                        CustomBackgroundStorage.MAX_IMAGE_OPACITY
                                    ),
                                    onValueChange = { onCustomBgImageOpacityChange(it) },
                                    valueRange = CustomBackgroundStorage.MIN_IMAGE_OPACITY..CustomBackgroundStorage.MAX_IMAGE_OPACITY,
                                    colors = SliderDefaults.colors(
                                        thumbColor = previewPalette.primaryAccent,
                                        activeTrackColor = previewPalette.primaryAccent,
                                        inactiveTrackColor = activePalette.borderSubtle
                                    )
                                )
                            }

                            // Background Darkness / Dimming Overlay Slider (ensures UI text remains crisp & readable)
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Background Darkness", color = activePalette.textSecondary, fontSize = 11.sp)
                                    Text("${(customBgDimOpacity * 100f).roundToInt()}%", color = previewPalette.primaryAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Slider(
                                    value = customBgDimOpacity.coerceIn(0f, CustomBackgroundStorage.MAX_DIM_OPACITY),
                                    onValueChange = { onCustomBgDimChange(it) },
                                    valueRange = 0f..CustomBackgroundStorage.MAX_DIM_OPACITY,
                                    colors = SliderDefaults.colors(
                                        thumbColor = previewPalette.primaryAccent,
                                        activeTrackColor = previewPalette.primaryAccent,
                                        inactiveTrackColor = activePalette.borderSubtle
                                    )
                                )
                            }

                            // Background Blur Slider (API 31+ native blur, soft haze fallback on older Android)
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Background Blur", color = activePalette.textSecondary, fontSize = 11.sp)
                                    Text("${customBgBlurRadiusDp.roundToInt()} dp", color = previewPalette.primaryAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Slider(
                                    value = customBgBlurRadiusDp.coerceIn(
                                        CustomBackgroundStorage.MIN_BLUR_RADIUS_DP,
                                        CustomBackgroundStorage.MAX_BLUR_RADIUS_DP
                                    ),
                                    onValueChange = { onCustomBgBlurRadiusChange(it) },
                                    valueRange = CustomBackgroundStorage.MIN_BLUR_RADIUS_DP..CustomBackgroundStorage.MAX_BLUR_RADIUS_DP,
                                    colors = SliderDefaults.colors(
                                        thumbColor = previewPalette.primaryAccent,
                                        activeTrackColor = previewPalette.primaryAccent,
                                        inactiveTrackColor = activePalette.borderSubtle
                                    )
                                )
                            }

                            // Horizontal & Vertical Pan Position (visible when photo is present)
                            if (hasCustomPhoto) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Pan X", color = activePalette.textSecondary, fontSize = 10.sp)
                                            Text("${(customBgOffsetX * 100f).roundToInt()}%", color = activePalette.textSecondary, fontSize = 10.sp)
                                        }
                                        Slider(
                                            value = customBgOffsetX.coerceIn(0f, 1f),
                                            onValueChange = { onCustomBgOffsetChange(it, customBgOffsetY) },
                                            valueRange = 0f..1f,
                                            colors = SliderDefaults.colors(
                                                thumbColor = previewPalette.primaryAccent,
                                                activeTrackColor = previewPalette.primaryAccent,
                                                inactiveTrackColor = activePalette.borderSubtle
                                            )
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Pan Y", color = activePalette.textSecondary, fontSize = 10.sp)
                                            Text("${(customBgOffsetY * 100f).roundToInt()}%", color = activePalette.textSecondary, fontSize = 10.sp)
                                        }
                                        Slider(
                                            value = customBgOffsetY.coerceIn(0f, 1f),
                                            onValueChange = { onCustomBgOffsetChange(customBgOffsetX, it) },
                                            valueRange = 0f..1f,
                                            colors = SliderDefaults.colors(
                                                thumbColor = previewPalette.primaryAccent,
                                                activeTrackColor = previewPalette.primaryAccent,
                                                inactiveTrackColor = activePalette.borderSubtle
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                var themeFilter by remember { mutableStateOf("all") }
                val displayedThemes = remember(themeFilter) {
                    when (themeFilter) {
                        "simple" -> AppTheme.simplePresets
                        "glass" -> AppTheme.glassThemes
                        "anime" -> AppTheme.animeThemes
                        "signature" -> AppTheme.signatureThemes
                        else -> AppTheme.entries
                    }
                }

                // Horizontally scrollable filter bar: All | Simple | Glass | Anime | Signature
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "all" to "All (${AppTheme.entries.size})",
                        "simple" to "Simple (${AppTheme.simplePresets.size})",
                        "glass" to "Glass (${AppTheme.glassThemes.size})",
                        "anime" to "Anime (${AppTheme.animeThemes.size})",
                        "signature" to "Signature (${AppTheme.signatureThemes.size})"
                    ).forEach { (id, label) ->
                        val active = themeFilter == id
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) previewPalette.primaryAccent.copy(alpha = 0.18f) else activePalette.surface,
                            border = BorderStroke(1.dp, if (active) previewPalette.primaryAccent else activePalette.borderSubtle),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { themeFilter = id }
                                .testTag("theme_filter_$id")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (active) previewPalette.primaryAccent else activePalette.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // THEME PREVIEW GRID (Shows background, mini card, mini player bar, accent dots, text color & selection)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(276.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(displayedThemes, key = { it.name }) { theme ->
                        val p = AuraThemePalettes.paletteFor(theme)
                        val isSelected = selectedCandidate == theme
                        val isApplied = currentTheme == theme

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(104.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(
                                    Brush.linearGradient(listOf(p.bgTop, p.bgMid, p.bgBottom))
                                )
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) p.primaryAccent else p.borderSubtle,
                                    shape = RoundedCornerShape(15.dp)
                                )
                                .clickable {
                                    selectedCandidate = theme
                                    onPreviewThemeChanged(theme)
                                }
                                .padding(9.dp)
                                .testTag("theme_card_${theme.name}")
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
                                    // Accent color dots
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .size(11.dp)
                                                .clip(CircleShape)
                                                .background(p.primaryAccent)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(11.dp)
                                                .clip(CircleShape)
                                                .background(p.secondaryAccent)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(11.dp)
                                                .clip(CircleShape)
                                                .background(p.tertiaryAccent)
                                        )
                                    }

                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .size(19.dp)
                                                .clip(CircleShape)
                                                .background(p.primaryAccent),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Selected",
                                                tint = p.onAccent,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    } else if (isApplied) {
                                        Text(
                                            text = "Active",
                                            color = p.primaryAccent,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    } else {
                                        Text(
                                            text = theme.badgeTag,
                                            color = p.textTertiary,
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                // Mini simulated card + mini player preview thumbnail
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(14.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(p.cardBg.copy(alpha = if (p.isGlass) 0.78f else 0.94f))
                                            .border(0.6.dp, p.borderSubtle, RoundedCornerShape(5.dp))
                                            .padding(horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(p.primaryAccent)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(p.textPrimary.copy(alpha = 0.72f))
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(11.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(p.miniPlayerBg.copy(alpha = if (p.isGlass) 0.85f else 0.96f))
                                            .border(0.7.dp, p.miniPlayerBorder.copy(alpha = 0.78f), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(34.dp)
                                                .height(3.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(p.primaryAccent)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(p.secondaryAccent)
                                        )
                                    }
                                }

                                Column {
                                    Text(
                                        text = theme.displayName,
                                        color = p.textPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = theme.subtitle,
                                        color = p.textSecondary,
                                        fontSize = 8.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Apply / Cancel Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onPreviewThemeChanged(null)
                            onDismiss()
                        },
                        border = BorderStroke(1.dp, activePalette.borderSubtle),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("theme_changer_cancel_button")
                    ) {
                        Text("Cancel", color = activePalette.textPrimary, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            onApplyTheme(selectedCandidate)
                            onPreviewThemeChanged(null)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = previewPalette.primaryAccent,
                            contentColor = previewPalette.onAccent
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                            .testTag("theme_changer_apply_button")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Apply Theme", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

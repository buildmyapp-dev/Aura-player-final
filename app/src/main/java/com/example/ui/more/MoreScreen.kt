package com.example.ui.more

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.GeminiAssistantEngine
import com.example.data.model.AppTheme
import com.example.data.preferences.AuraPreferencesManager
import com.example.data.preferences.AuraUiSettings
import com.example.data.repository.AuraRepository
import com.example.data.repository.LocalStorageSummary
import com.example.drive.AuraBackupManager
import com.example.drive.GoogleDriveClient
import com.example.hisab.HisabReminderScheduler
import com.example.hisab.HisabShareHelper
import com.example.security.SecureCredentialStore
import com.example.ui.components.AuraPremiumCard
import com.example.ui.components.AuraStatBadge
import com.example.ui.theme.AmberNeon
import com.example.ui.theme.BlueNeon
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanNeon
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseNeon
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VioletNeon
import com.example.util.AuraHaptics
import com.example.util.MediaPermissionState
import com.example.util.RefreshRateStatus
import com.example.util.formatMediaSize
import com.example.voice.VoiceControlManager
import com.example.voice.VoiceControlStatus
import com.example.voice.VoiceNavTarget
import kotlinx.coroutines.launch

enum class MoreDetailSection(val title: String) {
    BACKUP_RESTORE("Local Backup & Restore"),
    GOOGLE_DRIVE("Google Drive Backup"),
    GEMINI_ASSISTANT("Intelligent App Assistant"),
    VOICE_CONTROL("Hey Jarvis Voice Control"),
    PERFORMANCE_HAPTICS("Performance, 90 FPS & Haptics"),
    APPEARANCE_CONTROLS("Appearance, Themes & Bubble"),
    LIBRARY_PERMISSIONS("Media Library & Permissions"),
    NOTEBOOK_HISAB("Notebook & My Hisaab Settings"),
    NOTIFICATIONS_STORAGE("Notifications, Storage & Info"),
    P2P_TRANSFER("P2P Transfer & Audio Tools")
}

@Composable
fun MoreScreen(
    repository: AuraRepository,
    voiceControlManager: VoiceControlManager,
    preferences: AuraPreferencesManager,
    uiSettings: AuraUiSettings,
    refreshRateStatus: RefreshRateStatus,
    permissionState: MediaPermissionState,
    hasMicPermission: Boolean,
    googleDriveClient: GoogleDriveClient,
    backupManager: AuraBackupManager,
    geminiAssistantEngine: GeminiAssistantEngine,
    credentialStore: SecureCredentialStore,
    activeDetailSection: MoreDetailSection?,
    onSelectDetailSection: (MoreDetailSection?) -> Unit,
    onHighRefreshRateChanged: (Boolean) -> Unit,
    onPreviewThemeChanged: (AppTheme?) -> Unit,
    onSelectTheme: (AppTheme) -> Unit,
    onRestoreHiddenBubble: () -> Unit,
    onRequestMediaPermissions: () -> Unit,
    onRequestMicPermission: (afterGrantAction: () -> Unit) -> Unit,
    onRequestNotificationPermission: (onResult: (Boolean) -> Unit) -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenSidebar: () -> Unit,
    onOpenQrStudio: () -> Unit,
    onNavigateToNotebook: () -> Unit,
    onNavigateToMyHisab: () -> Unit,
    onNavigateToVideo: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val driveState by googleDriveClient.state.collectAsState()
    val voiceState by voiceControlManager.uiState.collectAsState()
    var showThemeModal by remember { mutableStateOf(false) }

    // If a dedicated detail screen is open, render it full-screen
    if (activeDetailSection != null) {
        when (activeDetailSection) {
            MoreDetailSection.BACKUP_RESTORE -> {
                BackupRestoreScreen(
                    repository = repository,
                    backupManager = backupManager,
                    uiSettings = uiSettings,
                    onOpenGoogleDrive = { onSelectDetailSection(MoreDetailSection.GOOGLE_DRIVE) },
                    onBack = { onSelectDetailSection(null) }
                )
            }
            MoreDetailSection.GOOGLE_DRIVE -> {
                GoogleDriveScreen(
                    driveClient = googleDriveClient,
                    backupManager = backupManager,
                    preferences = preferences,
                    uiSettings = uiSettings,
                    onBack = { onSelectDetailSection(null) }
                )
            }
            MoreDetailSection.GEMINI_ASSISTANT -> {
                GeminiAssistantScreen(
                    assistantEngine = geminiAssistantEngine,
                    credentialStore = credentialStore,
                    preferences = preferences,
                    uiSettings = uiSettings,
                    onNavigate = { target ->
                        onSelectDetailSection(null)
                        when (target) {
                            VoiceNavTarget.NOTEBOOK -> onNavigateToNotebook()
                            VoiceNavTarget.MY_HISAB -> onNavigateToMyHisab()
                        }
                    },
                    onBack = { onSelectDetailSection(null) }
                )
            }
            MoreDetailSection.VOICE_CONTROL -> {
                MoreDetailScaffold(
                    title = "Hey Jarvis Voice Control",
                    subtitle = "Offline wake word, foreground mic & song query",
                    onBack = { onSelectDetailSection(null) }
                ) {
                    VoiceControlSettingsSection(
                        voiceControlManager = voiceControlManager,
                        hasMicPermission = hasMicPermission,
                        onRequestMicPermission = onRequestMicPermission,
                        onOpenAppSettings = onOpenAppSettings
                    )
                }
            }
            MoreDetailSection.PERFORMANCE_HAPTICS -> {
                PerformanceAndHapticsDetailScreen(
                    preferences = preferences,
                    uiSettings = uiSettings,
                    refreshRateStatus = refreshRateStatus,
                    onHighRefreshRateChanged = onHighRefreshRateChanged,
                    onBack = { onSelectDetailSection(null) }
                )
            }
            MoreDetailSection.APPEARANCE_CONTROLS -> {
                MoreDetailScaffold(
                    title = "Appearance, Themes & Bubble",
                    subtitle = "${AppTheme.entries.size} themes, custom photo & floating music orb",
                    onBack = { onSelectDetailSection(null) }
                ) {
                    AppearanceAndControlsSettingsSection(
                        uiSettings = uiSettings,
                        preferences = preferences,
                        onOpenThemeChanger = { showThemeModal = true },
                        onRestoreHiddenBubble = onRestoreHiddenBubble
                    )
                }
            }
            MoreDetailSection.LIBRARY_PERMISSIONS -> {
                LibraryAndPermissionsDetailScreen(
                    repository = repository,
                    permissionState = permissionState,
                    hapticEnabled = uiSettings.hapticFeedbackEnabled,
                    onRequestMediaPermissions = onRequestMediaPermissions,
                    onOpenAppSettings = onOpenAppSettings,
                    onBack = { onSelectDetailSection(null) }
                )
            }
            MoreDetailSection.NOTEBOOK_HISAB -> {
                NotebookAndHisabDetailScreen(
                    repository = repository,
                    preferences = preferences,
                    uiSettings = uiSettings,
                    onNavigateToNotebook = {
                        onSelectDetailSection(null)
                        onNavigateToNotebook()
                    },
                    onNavigateToMyHisab = {
                        onSelectDetailSection(null)
                        onNavigateToMyHisab()
                    },
                    onOpenGoogleDrive = { onSelectDetailSection(MoreDetailSection.GOOGLE_DRIVE) },
                    onOpenBackupRestore = { onSelectDetailSection(MoreDetailSection.BACKUP_RESTORE) },
                    onBack = { onSelectDetailSection(null) }
                )
            }
            MoreDetailSection.NOTIFICATIONS_STORAGE -> {
                NotificationsAndStorageDetailScreen(
                    repository = repository,
                    hapticEnabled = uiSettings.hapticFeedbackEnabled,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onOpenAppSettings = onOpenAppSettings,
                    onBack = { onSelectDetailSection(null) }
                )
            }
            MoreDetailSection.P2P_TRANSFER -> {
                P2PAndToolsDetailScreen(
                    hapticEnabled = uiSettings.hapticFeedbackEnabled,
                    onOpenSidebar = {
                        onSelectDetailSection(null)
                        onOpenSidebar()
                    },
                    onOpenVideo = {
                        onSelectDetailSection(null)
                        onNavigateToVideo()
                    },
                    onBack = { onSelectDetailSection(null) }
                )
            }
        }
    } else {
        // ======================================================================
        // CLEAN REDESIGNED MORE SETTINGS DASHBOARD (Compact Horizontal Cards)
        // ======================================================================
        val voiceStatusBadge = when {
            !hasMicPermission && !voiceState.isServiceRunning -> "Mic Needed"
            voiceState.status == VoiceControlStatus.LISTENING_WAKE_WORD -> "Listening"
            voiceState.status == VoiceControlStatus.LISTENING_COMMAND -> "Active"
            else -> "Off"
        }

        val driveStatusBadge = when {
            driveState.isConnected -> driveState.accountEmail?.substringBefore("@") ?: "Connected"
            driveState.clientIdConfigured -> "Ready"
            else -> "Local Only"
        }

        val geminiStatusBadge = when {
            uiSettings.geminiLocalOnlyMode -> "Local Mode"
            credentialStore.hasGeminiApiKey() -> "Gemini Ready"
            else -> "Local Fallback"
        }

        val mediaStatusBadge = if (permissionState.hasAllFullMediaAccess) "Full Access" else "Action Needed"

        val palette = LocalAuraPalette.current
        var resetConfirmTitle by remember { mutableStateOf<String?>(null) }
        var resetConfirmMessage by remember { mutableStateOf("") }
        var pendingResetAction by remember { mutableStateOf<(() -> Unit)?>(null) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp)
        ) {
            // Top Header (reserves end space for permanent top-right QR shortcut)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp, end = 52.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenSidebar,
                        modifier = Modifier.testTag("more_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Menu,
                            contentDescription = "Open Sidebar",
                            tint = palette.textPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column {
                        Text(
                            text = "Settings & Services",
                            color = palette.textPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Backup, transfer, assistant & app preferences",
                            color = palette.primaryAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(9.dp),
                contentPadding = PaddingValues(bottom = 116.dp)
            ) {
                // 1. PRIORITY SERVICES AT TOP: Local Backup, File/Video Transfer, Assistant & Voice
                item(key = "section_services_top") {
                    DashboardGroupLabel("SERVICES, BACKUP & TRANSFER", palette.primaryAccent)
                }

                item(key = "card_backup_restore") {
                    SettingsDashboardCard(
                        icon = Icons.Default.Backup,
                        title = "Local Backup & Restore",
                        description = "My Hisab & My Notes local backups (.aura) on device storage",
                        currentValue = "Local Ready",
                        accent = palette.primaryAccent,
                        testTag = "more_card_backup_restore",
                        onOpenDetail = {
                            AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                            onSelectDetailSection(MoreDetailSection.BACKUP_RESTORE)
                        }
                    )
                }

                item(key = "card_p2p") {
                    SettingsDashboardCard(
                        icon = Icons.Default.FlashOn,
                        title = "File & Video Transfer (P2P)",
                        description = "Offline direct file/video sharing, 200% boost & audio tools",
                        currentValue = "Offline Transfer Ready",
                        accent = AmberNeon,
                        testTag = "more_card_p2p",
                        onOpenDetail = {
                            AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                            onSelectDetailSection(MoreDetailSection.P2P_TRANSFER)
                        }
                    )
                }

                item(key = "card_gemini") {
                    SettingsDashboardCard(
                        icon = Icons.Default.AutoAwesome,
                        title = "Intelligent App Assistant",
                        description = "Optional personal Gemini API key + safe offline fallback",
                        currentValue = geminiStatusBadge,
                        accent = VioletNeon,
                        testTag = "more_card_gemini",
                        onOpenDetail = {
                            AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                            onSelectDetailSection(MoreDetailSection.GEMINI_ASSISTANT)
                        },
                        onReset = {
                            resetConfirmTitle = "Reset Assistant Mode?"
                            resetConfirmMessage = "Switch Intelligent App Assistant back to Local-Only mode without deleting your saved notes."
                            pendingResetAction = {
                                preferences.setGeminiLocalOnlyMode(true)
                                AuraHaptics.performConfirmAction(view, context, uiSettings.hapticFeedbackEnabled)
                                Toast.makeText(context, "Assistant set to Local-Only mode", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }

                item(key = "card_voice") {
                    SettingsDashboardCard(
                        icon = Icons.Default.Mic,
                        title = "Hey Jarvis Voice Control",
                        description = "Offline Sherpa wake word, mic status & manual speech",
                        currentValue = voiceStatusBadge,
                        accent = BlueNeon,
                        testTag = "more_card_voice",
                        onOpenDetail = {
                            AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                            onSelectDetailSection(MoreDetailSection.VOICE_CONTROL)
                        }
                    )
                }

                // 2. APPEARANCE & APP SETTINGS BELOW
                item(key = "section_personalization") {
                    Spacer(modifier = Modifier.height(4.dp))
                    DashboardGroupLabel("APPEARANCE & APP SETTINGS", palette.secondaryAccent)
                }

                item(key = "card_appearance") {
                    SettingsDashboardCard(
                        icon = Icons.Default.Palette,
                        title = "Themes, Cursor & Music Bubble",
                        description = "${AppTheme.entries.size} simple & neon themes, UI cursor & floating orb",
                        currentValue = uiSettings.selectedTheme.displayName,
                        accent = palette.primaryAccent,
                        testTag = "more_card_appearance",
                        onOpenDetail = {
                            AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                            onSelectDetailSection(MoreDetailSection.APPEARANCE_CONTROLS)
                        },
                        onReset = {
                            resetConfirmTitle = "Reset Theme & Visuals?"
                            resetConfirmMessage = "Restore the default Cyberpunk Neon theme and reset floating bubble visibility."
                            pendingResetAction = {
                                onSelectTheme(AppTheme.CYBERPUNK_NEON)
                                onRestoreHiddenBubble()
                                AuraHaptics.performConfirmAction(view, context, uiSettings.hapticFeedbackEnabled)
                                Toast.makeText(context, "Appearance reset to default", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }

                item(key = "card_performance_haptics") {
                    SettingsDashboardCard(
                        icon = Icons.Default.Speed,
                        title = "Playback, 90 FPS & Haptics",
                        description = "Smart Intro Skip, playback speed, refresh rate & haptics",
                        currentValue = "Intro ${if (uiSettings.smartIntroSkipEnabled) "On" else "Off"} • ${refreshRateStatus.appliedTargetHz.toInt()} Hz",
                        accent = CyanNeon,
                        testTag = "more_card_performance",
                        onOpenDetail = {
                            AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                            onSelectDetailSection(MoreDetailSection.PERFORMANCE_HAPTICS)
                        },
                        onReset = {
                            resetConfirmTitle = "Reset Performance Settings?"
                            resetConfirmMessage = "Restore default playback speed (1.0x), adaptive refresh rate, and haptic feedback."
                            pendingResetAction = {
                                preferences.setPlaybackDefaultSpeed(1.0f)
                                preferences.setHapticFeedbackEnabled(true)
                                preferences.setHighRefreshRateEnabled(true)
                                onHighRefreshRateChanged(true)
                                AuraHaptics.performConfirmAction(view, context, true)
                                Toast.makeText(context, "Performance settings restored", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }

                item(key = "card_notebook_hisab") {
                    SettingsDashboardCard(
                        icon = Icons.Default.AccountBalanceWallet,
                        title = "Notebook & My Hisaab Settings",
                        description = "Draft recovery, sort order, reminder language & export",
                        currentValue = if (uiSettings.hisabReminderLang == "hi") "Hindi • Auto-Draft" else "English • Auto-Draft",
                        accent = EmeraldNeon,
                        testTag = "more_card_notebook_hisab",
                        onOpenDetail = {
                            AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                            onSelectDetailSection(MoreDetailSection.NOTEBOOK_HISAB)
                        }
                    )
                }

                item(key = "card_qr_studio") {
                    SettingsDashboardCard(
                        icon = Icons.Default.QrCode2,
                        title = "QR Code Studio",
                        description = "Templates, custom colors, center logo & offline scanner",
                        currentValue = "Top-Right Pin",
                        accent = palette.primaryAccent,
                        testTag = "more_card_qr",
                        onOpenDetail = {
                            AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                            onOpenQrStudio()
                        }
                    )
                }

                item(key = "card_library") {
                    SettingsDashboardCard(
                        icon = Icons.Default.Security,
                        title = "Media Library & Permissions",
                        description = "Audio/Video MediaStore access & library rescan",
                        currentValue = mediaStatusBadge,
                        accent = BlueNeon,
                        testTag = "more_card_library",
                        onOpenDetail = {
                            AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                            onSelectDetailSection(MoreDetailSection.LIBRARY_PERMISSIONS)
                        }
                    )
                }

                item(key = "card_storage_info") {
                    SettingsDashboardCard(
                        icon = Icons.Default.Storage,
                        title = "Notifications, Storage & Privacy",
                        description = "Room database usage, notification alerts & app info",
                        currentValue = "100% Local",
                        accent = BlueNeon,
                        testTag = "more_card_storage",
                        onOpenDetail = {
                            AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                            onSelectDetailSection(MoreDetailSection.NOTIFICATIONS_STORAGE)
                        }
                    )
                }
            }
        }

        // Reset Confirmation Dialog triggered from three-dot overflow menu
        resetConfirmTitle?.let { title ->
            AlertDialog(
                onDismissRequest = {
                    resetConfirmTitle = null
                    pendingResetAction = null
                },
                containerColor = palette.surface,
                title = { Text(title, color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                text = { Text(resetConfirmMessage, color = palette.textSecondary, fontSize = 13.sp) },
                confirmButton = {
                    Button(
                        onClick = {
                            pendingResetAction?.invoke()
                            resetConfirmTitle = null
                            pendingResetAction = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primaryAccent,
                            contentColor = palette.onAccent
                        )
                    ) {
                        Text("Confirm Reset", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            resetConfirmTitle = null
                            pendingResetAction = null
                        }
                    ) {
                        Text("Cancel", color = palette.textSecondary)
                    }
                }
            )
        }
    }

    // Full Theme Studio Live Preview Dialog
    if (showThemeModal) {
        ThemeChangerDialog(
            currentTheme = uiSettings.selectedTheme,
            reducedMotion = uiSettings.reducedMotion,
            customBgImagePath = uiSettings.customBgImagePath,
            customBgDimOpacity = uiSettings.customBgDimOpacity,
            customBgScaleMode = uiSettings.customBgScaleMode,
            customBgOffsetX = uiSettings.customBgOffsetX,
            customBgOffsetY = uiSettings.customBgOffsetY,
            customBgRevision = uiSettings.customBgRevision,
            customBgImageOpacity = uiSettings.customBgImageOpacity,
            customBgBlurRadiusDp = uiSettings.customBgBlurRadiusDp,
            onCustomBgSaved = { savedPath ->
                preferences.setCustomBgImagePath(savedPath)
                AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
            },
            onCustomBgDimChange = { opacity -> preferences.setCustomBgDimOpacity(opacity) },
            onCustomBgImageOpacityChange = { opacity -> preferences.setCustomBgImageOpacity(opacity) },
            onCustomBgBlurRadiusChange = { radius -> preferences.setCustomBgBlurRadiusDp(radius) },
            onCustomBgScaleModeChange = { mode -> preferences.setCustomBgScaleMode(mode) },
            onCustomBgOffsetChange = { x, y -> preferences.setCustomBgOffset(x, y) },
            onCustomBgRemove = {
                preferences.clearCustomBackground()
                if (uiSettings.selectedTheme == AppTheme.CUSTOM_PHOTO) {
                    onSelectTheme(AppTheme.CYBERPUNK_NEON)
                }
            },
            onPreviewThemeChanged = onPreviewThemeChanged,
            onApplyTheme = { newTheme ->
                onSelectTheme(newTheme)
                AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
            },
            onDismiss = { showThemeModal = false }
        )
    }
}

@Composable
private fun DashboardGroupLabel(title: String, accent: Color) {
    Text(
        text = title,
        color = accent,
        fontSize = 11.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(start = 4.dp, top = 2.dp)
    )
}

@Composable
private fun SettingsDashboardCard(
    icon: ImageVector,
    title: String,
    description: String,
    currentValue: String,
    accent: Color,
    testTag: String,
    onOpenDetail: () -> Unit,
    onReset: (() -> Unit)? = null
) {
    val palette = LocalAuraPalette.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (palette.isLight) palette.borderSubtle else accent.copy(alpha = 0.28f)
        ),
        shadowElevation = if (palette.isLight) 1.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenDetail)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(accent.copy(alpha = if (palette.isLight) 0.12f else 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(19.dp)
                )
            }

            Spacer(modifier = Modifier.width(11.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = description,
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = currentValue,
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            // Clean Three-Dot Overflow Menu ONLY (no permanently visible Edit button clutter)
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("${testTag}_overflow")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Options for $title",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(palette.surfaceElevated)
                ) {
                    DropdownMenuItem(
                        text = { Text("Edit", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium) },
                        leadingIcon = { Icon(Icons.Default.Edit, null, tint = accent, modifier = Modifier.size(16.dp)) },
                        onClick = {
                            menuExpanded = false
                            onOpenDetail()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Open Details", color = palette.textPrimary, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Info, null, tint = palette.textSecondary, modifier = Modifier.size(16.dp)) },
                        onClick = {
                            menuExpanded = false
                            onOpenDetail()
                        }
                    )
                    if (onReset != null) {
                        DropdownMenuItem(
                            text = { Text("Reset to Default", color = RoseNeon, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Default.Refresh, null, tint = RoseNeon, modifier = Modifier.size(16.dp)) },
                            onClick = {
                                menuExpanded = false
                                onReset()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MoreDetailScaffold(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    val palette = LocalAuraPalette.current
    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgBottom)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("more_detail_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.textPrimary)
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = palette.textSecondary, fontSize = 11.sp)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            content()
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PerformanceAndHapticsDetailScreen(
    preferences: AuraPreferencesManager,
    uiSettings: AuraUiSettings,
    refreshRateStatus: RefreshRateStatus,
    onHighRefreshRateChanged: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val view = LocalView.current

    var showRefreshEditDialog by remember { mutableStateOf(false) }
    var showSpeedEditDialog by remember { mutableStateOf(false) }
    var showAutoScanConfirmDialog by remember { mutableStateOf(false) }

    MoreDetailScaffold(
        title = "Performance, 90 FPS & Haptics",
        subtitle = "Explicit Edit controls prevent accidental changes",
        onBack = onBack
    ) {
        // Adaptive 90 FPS Display Mode Card
        EditableSettingDetailRow(
            icon = Icons.Default.Speed,
            title = "Adaptive 90 FPS Display Mode",
            description = refreshRateStatus.summaryLabel,
            currentValue = if (uiSettings.highRefreshRateEnabled) "Enabled (Target 90 Hz)" else "Standard 60 Hz",
            accent = CyanNeon,
            testTag = "edit_90fps_button",
            onEdit = { showRefreshEditDialog = true }
        )

        // Haptic Feedback Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, VioletNeon.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Vibration, contentDescription = null, tint = VioletNeon, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Haptic Feedback on Setting Changes", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Short confirmation vibration whenever a setting is saved (never continuous)",
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Switch(
                        checked = uiSettings.hapticFeedbackEnabled,
                        onCheckedChange = { enabled ->
                            preferences.setHapticFeedbackEnabled(enabled)
                            if (enabled) {
                                AuraHaptics.performSettingChanged(view, context, true)
                            }
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = VioletNeon, checkedThumbColor = ObsidianBg),
                        modifier = Modifier.testTag("settings_haptics_switch")
                    )
                }

                OutlinedButton(
                    onClick = {
                        if (uiSettings.hapticFeedbackEnabled) {
                            AuraHaptics.performSettingChanged(view, context, true)
                            Toast.makeText(context, "Short haptic pulse triggered", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Enable Haptic Feedback above to test", Toast.LENGTH_SHORT).show()
                        }
                    },
                    border = BorderStroke(1.dp, VioletNeon.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Test Short Haptic Pulse", color = VioletNeon, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Music Settings → Playback Settings: Smart Intro Skip (Default OFF)
        val detailPalette = LocalAuraPalette.current
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = detailPalette.surfaceElevated,
            border = BorderStroke(1.dp, detailPalette.primaryAccent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "PLAYBACK SETTINGS",
                            color = detailPalette.primaryAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Smart Skip Intro",
                            color = detailPalette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Automatically skips silent/spoken intros (~3s before singing) using offline analysis. Default: ON. Manual timestamps always take priority and are never deleted.",
                            color = detailPalette.textSecondary,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                    Switch(
                        checked = uiSettings.smartIntroSkipEnabled,
                        onCheckedChange = { enabled ->
                            preferences.setSmartIntroSkipEnabled(enabled)
                            AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                            Toast.makeText(
                                context,
                                if (enabled) "Smart Skip Intro enabled" else "Auto Skip Intro paused (manual points preserved)",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = detailPalette.primaryAccent,
                            checkedThumbColor = detailPalette.onAccent
                        ),
                        modifier = Modifier.testTag("settings_smart_intro_skip_switch")
                    )
                }

                HorizontalDivider(
                    color = detailPalette.borderSubtle,
                    modifier = Modifier.padding(vertical = 10.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Keep Manual Timestamps Active When Auto Is OFF",
                            color = detailPalette.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Your custom per-song intro times stay active even if Automatic Skip Intro is turned OFF.",
                            color = detailPalette.textTertiary,
                            fontSize = 10.sp,
                            lineHeight = 14.sp
                        )
                    }
                    Switch(
                        checked = uiSettings.manualIntroActiveWhenGlobalOff,
                        onCheckedChange = { enabled ->
                            preferences.setManualIntroActiveWhenGlobalOff(enabled)
                            AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                        },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = detailPalette.primaryAccent,
                            checkedThumbColor = detailPalette.onAccent
                        ),
                        modifier = Modifier.testTag("settings_manual_intro_when_off_switch")
                    )
                }
            }
        }

        // Default Playback Speed Card
        EditableSettingDetailRow(
            icon = Icons.Default.Equalizer,
            title = "Default Playback Speed",
            description = "Preferred starting speed for local audio playback",
            currentValue = "${uiSettings.playbackDefaultSpeed}x",
            accent = BlueNeon,
            testTag = "edit_playback_speed_button",
            onEdit = { showSpeedEditDialog = true }
        )

        // Auto-Scan on Launch Card
        EditableSettingDetailRow(
            icon = Icons.Default.Refresh,
            title = "Auto-Scan Media on App Launch",
            description = "Refresh device MediaStore audio & video library in background on start",
            currentValue = if (uiSettings.autoScanOnLaunch) "Enabled" else "Manual Only",
            accent = EmeraldNeon,
            testTag = "edit_autoscan_button",
            onEdit = { showAutoScanConfirmDialog = true }
        )
    }

    if (showRefreshEditDialog) {
        AlertDialog(
            onDismissRequest = { showRefreshEditDialog = false },
            containerColor = palette.surfaceElevated,
            title = { Text("Edit Display Refresh Mode", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Hardware detected: max ${refreshRateStatus.maxSupportedHz.toInt()} Hz. Aura Player safely respects your display's supported refresh modes and never forces unsupported rates.",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                    listOf(
                        true to "Adaptive up to 90 FPS (Smooth)",
                        false to "Standard 60 Hz (Battery Saver)"
                    ).forEach { (enabledOption, label) ->
                        val selected = uiSettings.highRefreshRateEnabled == enabledOption
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) CyanNeon.copy(alpha = 0.2f) else palette.surface,
                            border = BorderStroke(1.dp, if (selected) CyanNeon else palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    preferences.setHighRefreshRateEnabled(enabledOption)
                                    onHighRefreshRateChanged(enabledOption)
                                    AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                    showRefreshEditDialog = false
                                }
                        ) {
                            Text(
                                text = label,
                                color = if (selected) CyanNeon else palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRefreshEditDialog = false }) {
                    Text("Close", color = CyanBright)
                }
            }
        )
    }

    if (showSpeedEditDialog) {
        AlertDialog(
            onDismissRequest = { showSpeedEditDialog = false },
            containerColor = palette.surfaceElevated,
            title = { Text("Select Default Playback Speed", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.75f to "0.75x (Slower)", 1.0f to "1.0x (Normal)", 1.25f to "1.25x (Faster)", 1.5f to "1.5x (Fast)")
                        .forEach { (spd, label) ->
                            val selected = kotlin.math.abs(uiSettings.playbackDefaultSpeed - spd) < 0.05f
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) BlueNeon.copy(alpha = 0.2f) else palette.surface,
                                border = BorderStroke(1.dp, if (selected) BlueNeon else palette.borderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        preferences.setPlaybackDefaultSpeed(spd)
                                        AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                        showSpeedEditDialog = false
                                    }
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) BlueNeon else palette.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeedEditDialog = false }) {
                    Text("Close", color = CyanBright)
                }
            }
        )
    }

    if (showAutoScanConfirmDialog) {
        val nextValue = !uiSettings.autoScanOnLaunch
        AlertDialog(
            onDismissRequest = { showAutoScanConfirmDialog = false },
            containerColor = palette.surfaceElevated,
            title = { Text("Change Auto-Scan Setting?", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = if (nextValue) {
                        "Enable automatic background MediaStore scanning whenever Aura Player launches?"
                    } else {
                        "Disable automatic scan on launch? You can still rescan anytime from Library settings."
                    },
                    color = palette.textSecondary,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        preferences.setAutoScanOnLaunch(nextValue)
                        AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                        showAutoScanConfirmDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldNeon, contentColor = ObsidianBg)
                ) {
                    Text("Confirm", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAutoScanConfirmDialog = false }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun LibraryAndPermissionsDetailScreen(
    repository: AuraRepository,
    permissionState: MediaPermissionState,
    hapticEnabled: Boolean,
    onRequestMediaPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val scanStatus by repository.scanStatus.collectAsState()
    var lastScanBanner by remember { mutableStateOf<String?>(null) }

    MoreDetailScaffold(
        title = "Media Library & Permissions",
        subtitle = "Local Android MediaStore access & rescan",
        onBack = onBack
    ) {
        AuraPremiumCard(
            accentColor = BlueNeon,
            showBottomAccentStrip = true,
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier.testTag("more_settings_card")
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Security, null, tint = BlueNeon, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Media Access Permissions", color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Music: ${if (permissionState.hasAudioPermission) "Granted" else "Not Granted"}  •  Video: ${
                            when {
                                permissionState.hasFullVideoPermission -> "Full"
                                permissionState.hasPartialVideoPermission -> "Partial"
                                else -> "Not Granted"
                            }
                        }",
                        color = if (permissionState.hasAllFullMediaAccess) EmeraldNeon else AmberNeon,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (!permissionState.hasAnyMediaAccess) {
                            onRequestMediaPermissions()
                        } else {
                            scope.launch {
                                repository.scanDeviceMedia()
                                val s = repository.scanStatus.value
                                AuraHaptics.performSettingChanged(view, context, hapticEnabled)
                                lastScanBanner = "Scanned ${s.lastScannedAudioCount} songs & ${s.lastScannedVideoCount} videos"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanNeon, contentColor = ObsidianBg),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("settings_rescan_button")
                ) {
                    if (scanStatus.isScanning) {
                        CircularProgressIndicator(color = ObsidianBg, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (permissionState.hasAnyMediaAccess) "Rescan Media" else "Grant Access",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }

                OutlinedButton(
                    onClick = onOpenAppSettings,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("settings_open_android_settings")
                ) {
                    Icon(Icons.Default.Settings, null, tint = palette.textPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("App Settings", color = palette.textPrimary, fontSize = 12.sp)
                }
            }

            lastScanBanner?.let { msg ->
                Spacer(modifier = Modifier.height(10.dp))
                Text(text = msg, color = CyanBright, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun NotebookAndHisabDetailScreen(
    repository: AuraRepository,
    preferences: AuraPreferencesManager,
    uiSettings: AuraUiSettings,
    onNavigateToNotebook: () -> Unit,
    onNavigateToMyHisab: () -> Unit,
    onOpenGoogleDrive: () -> Unit,
    onOpenBackupRestore: () -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var showSortEditDialog by remember { mutableStateOf(false) }
    var showLangEditDialog by remember { mutableStateOf(false) }
    var showDraftConfirmDialog by remember { mutableStateOf(false) }

    val sortLabel = when (uiSettings.notebookSortOrder) {
        "title" -> "Title (A–Z)"
        "created" -> "Newest Created"
        else -> "Last Edited"
    }

    MoreDetailScaffold(
        title = "Notebook & My Hisaab Settings",
        subtitle = "Separate full-screen workspaces • Local Room DB first",
        onBack = onBack
    ) {
        EditableSettingDetailRow(
            icon = Icons.AutoMirrored.Filled.Notes,
            title = "Automatic Note Draft Recovery",
            description = "Auto-save unsaved note drafts if the editor closes unexpectedly",
            currentValue = if (uiSettings.notebookAutoDraftEnabled) "Enabled" else "Disabled",
            accent = CyanNeon,
            testTag = "edit_autodraft_button",
            onEdit = { showDraftConfirmDialog = true }
        )

        EditableSettingDetailRow(
            icon = Icons.AutoMirrored.Filled.Notes,
            title = "Notebook Default Sort Order",
            description = "How saved notes are ordered inside the Notebook screen",
            currentValue = sortLabel,
            accent = BlueNeon,
            testTag = "edit_note_sort_button",
            onEdit = { showSortEditDialog = true }
        )

        EditableSettingDetailRow(
            icon = Icons.Default.AccountBalanceWallet,
            title = "My Hisaab Reminder Language",
            description = "Default WhatsApp/PDF reminder template language",
            currentValue = if (uiSettings.hisabReminderLang == "hi") "Hindi (हिन्दी)" else "English",
            accent = EmeraldNeon,
            testTag = "edit_hisab_lang_button",
            onEdit = { showLangEditDialog = true }
        )

        // Quick Actions Card
        AuraPremiumCard(
            accentColor = EmeraldNeon,
            contentPadding = PaddingValues(14.dp)
        ) {
            Text("Quick Workspace & Backup Actions", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onNavigateToNotebook,
                    colors = ButtonDefaults.buttonColors(containerColor = CyanNeon, contentColor = ObsidianBg),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text("Open Notebook", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onNavigateToMyHisab,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldNeon, contentColor = ObsidianBg),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text("Open My Hisaab", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onOpenBackupRestore,
                colors = ButtonDefaults.buttonColors(containerColor = LocalAuraPalette.current.primaryAccent, contentColor = LocalAuraPalette.current.onAccent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                Icon(Icons.Default.Backup, null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Open Local Backup & Restore (.aura)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            try {
                                val jsonFile = repository.exportNotebookAndHisabBackupJson()
                                AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                HisabShareHelper.shareFile(
                                    context,
                                    jsonFile,
                                    "application/json",
                                    "Export Aura Player Backup (JSON)"
                                )
                            } catch (_: Exception) {
                                Toast.makeText(context, "Could not export backup", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    border = BorderStroke(1.dp, VioletNeon.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("settings_export_backup_button")
                ) {
                    Icon(Icons.Default.Backup, null, tint = VioletNeon, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Local JSON", color = VioletNeon, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showSortEditDialog) {
        AlertDialog(
            onDismissRequest = { showSortEditDialog = false },
            containerColor = palette.surfaceElevated,
            title = { Text("Notebook Sort Order", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("updated" to "Last Edited (Newest)", "created" to "Date Created", "title" to "Title (A–Z)")
                        .forEach { (code, label) ->
                            val selected = uiSettings.notebookSortOrder == code
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) BlueNeon.copy(alpha = 0.2f) else palette.surface,
                                border = BorderStroke(1.dp, if (selected) BlueNeon else palette.borderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        preferences.setNotebookSortOrder(code)
                                        AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                        showSortEditDialog = false
                                    }
                            ) {
                                Text(label, color = if (selected) BlueNeon else palette.textPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
                            }
                        }
                }
            },
            confirmButton = { TextButton(onClick = { showSortEditDialog = false }) { Text("Close", color = CyanBright) } }
        )
    }

    if (showLangEditDialog) {
        AlertDialog(
            onDismissRequest = { showLangEditDialog = false },
            containerColor = palette.surfaceElevated,
            title = { Text("Default Reminder Language", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("hi" to "Hindi (हिन्दी)", "en" to "English").forEach { (code, label) ->
                        val selected = uiSettings.hisabReminderLang == code
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) EmeraldNeon.copy(alpha = 0.2f) else palette.surface,
                            border = BorderStroke(1.dp, if (selected) EmeraldNeon else palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    preferences.setHisabReminderLang(code)
                                    AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                    showLangEditDialog = false
                                }
                        ) {
                            Text(label, color = if (selected) EmeraldNeon else palette.textPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLangEditDialog = false }) { Text("Close", color = CyanBright) } }
        )
    }

    if (showDraftConfirmDialog) {
        val nextVal = !uiSettings.notebookAutoDraftEnabled
        AlertDialog(
            onDismissRequest = { showDraftConfirmDialog = false },
            containerColor = palette.surfaceElevated,
            title = { Text("Change Auto-Draft Recovery?", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = if (nextVal) {
                        "Turn ON automatic draft recovery so unsaved notes are preserved if the editor closes?"
                    } else {
                        "Turn OFF automatic draft recovery? Unsaved notes will still prompt before discarding."
                    },
                    color = palette.textSecondary,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        preferences.setNotebookAutoDraftEnabled(nextVal)
                        AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                        showDraftConfirmDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanNeon, contentColor = ObsidianBg)
                ) { Text("Confirm", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showDraftConfirmDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun NotificationsAndStorageDetailScreen(
    repository: AuraRepository,
    hapticEnabled: Boolean,
    onRequestNotificationPermission: (onResult: (Boolean) -> Unit) -> Unit,
    onOpenAppSettings: () -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    var storageSummary by remember { mutableStateOf<LocalStorageSummary?>(null) }
    var notifGranted by remember { mutableStateOf(HisabReminderScheduler.hasNotificationPermission(context)) }

    LaunchedEffect(Unit) {
        storageSummary = repository.getLocalStorageSummary()
    }

    MoreDetailScaffold(
        title = "Notifications, Storage & Privacy",
        subtitle = "100% local Room database • Zero ads, tracking, or mandatory cloud",
        onBack = onBack
    ) {
        AuraPremiumCard(
            accentColor = AmberNeon,
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier.testTag("settings_notifications_card")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Notifications, null, tint = AmberNeon, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text("Notification Permission", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (notifGranted) "Granted — Playback, Jarvis & My Hisaab alerts active" else "Not granted — tap Allow",
                            color = if (notifGranted) EmeraldNeon else AmberNeon,
                            fontSize = 11.sp
                        )
                    }
                }
                if (!notifGranted) {
                    Button(
                        onClick = {
                            onRequestNotificationPermission { granted ->
                                notifGranted = granted
                                if (granted) AuraHaptics.performSettingChanged(view, context, hapticEnabled)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AmberNeon, contentColor = ObsidianBg),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Allow", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    AuraStatBadge(text = "Active", accentColor = EmeraldNeon)
                }
            }
        }

        AuraPremiumCard(
            accentColor = BlueNeon,
            showBottomAccentStrip = true,
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier.testTag("settings_storage_info_card")
        ) {
            val summary = storageSummary
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Storage, null, tint = CyanBright, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Local Database Storage", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (summary != null) {
                StorageStatRow("Local DB Size", formatMediaSize(summary.databaseBytes.coerceAtLeast(1024L)))
                StorageStatRow("Music & Videos Indexed", "${summary.audioCount} songs • ${summary.videoCount} videos")
                StorageStatRow("Notebook & Vault", "${summary.noteCount} notes • ${summary.vaultCount} vault items")
                StorageStatRow("My Hisaab Ledger", "${summary.customerCount} parties • ${summary.transactionCount} entries")
            } else {
                Text("Calculating local storage...", color = palette.textTertiary, fontSize = 12.sp)
            }

            HorizontalDivider(color = palette.borderSubtle.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 10.dp))

            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Default.Info, null, tint = BlueNeon, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Aura Player — Personal Edition", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Private single-device app. Notebook, Vault, and My Hisaab live locally in Room DB with safe migrations. Google Drive & Gemini API are strictly optional and user-configured. No Firebase, no ads, no subscriptions.",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onOpenAppSettings,
                border = BorderStroke(1.dp, palette.borderSubtle),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Manage Android Permissions & Battery", color = palette.textPrimary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun P2PAndToolsDetailScreen(
    hapticEnabled: Boolean,
    onOpenSidebar: () -> Unit,
    onOpenVideo: () -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    var transferRole by remember { mutableStateOf<String?>(null) }
    var pinInput by remember { mutableStateOf("") }
    var generatedPin by remember { mutableStateOf("${(100000..999999).random()}") }

    MoreDetailScaffold(
        title = "P2P Transfer & Audio Tools",
        subtitle = "Offline PIN file sharing & equalizer controls",
        onBack = onBack
    ) {
        AuraPremiumCard(
            accentColor = EmeraldNeon,
            showBottomAccentStrip = true,
            contentPadding = PaddingValues(16.dp)
        ) {
            Text("P2P Video & File Transfer", color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Share songs and videos offline via Wi-Fi Direct / PIN pairing.",
                color = palette.textSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FeatureBadgeChip(Icons.Default.QrCodeScanner, "QR Pair", CyanNeon)
                FeatureBadgeChip(Icons.Default.Wifi, "Wi-Fi Direct", EmeraldNeon)
                FeatureBadgeChip(Icons.Default.Bluetooth, "Nearby", AmberNeon)
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        generatedPin = "${(100000..999999).random()}"
                        transferRole = "send"
                        AuraHaptics.performTapConfirm(view, context, hapticEnabled)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldNeon, contentColor = ObsidianBg),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text("Send Files", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        transferRole = "receive"
                        AuraHaptics.performTapConfirm(view, context, hapticEnabled)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanNeon, contentColor = ObsidianBg),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text("Receive", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (transferRole == "send") {
                Spacer(modifier = Modifier.height(14.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text("Receiver connection PIN:", fontSize = 12.sp, color = palette.textSecondary)
                    Text(
                        text = generatedPin,
                        color = EmeraldNeon,
                        fontSize = 30.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            } else if (transferRole == "receive") {
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 6) pinInput = it },
                    label = { Text("Enter 6-digit sender PIN") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        AuraPremiumCard(
            accentColor = AmberNeon,
            contentPadding = PaddingValues(16.dp),
            onClick = onOpenSidebar
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Equalizer, null, tint = AmberNeon, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Open Audio Equalizer & Quick Drawer", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("5-band presets, 200% volume booster & sleep timer", color = palette.textSecondary, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun EditableSettingDetailRow(
    icon: ImageVector,
    title: String,
    description: String,
    currentValue: String,
    accent: Color,
    testTag: String,
    onEdit: () -> Unit
) {
    val palette = LocalAuraPalette.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(description, color = palette.textSecondary, fontSize = 11.sp, lineHeight = 14.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Current: $currentValue", color = accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onEdit,
                colors = ButtonDefaults.buttonColors(containerColor = accent.copy(alpha = 0.2f), contentColor = accent),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag(testTag)
            ) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Edit", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StorageStatRow(label: String, value: String) {
    val palette = LocalAuraPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = palette.textSecondary, fontSize = 12.sp)
        Text(value, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun FeatureBadgeChip(
    icon: ImageVector,
    label: String,
    accent: Color
) {
    val palette = LocalAuraPalette.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(12.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(label, color = palette.textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        }
    }
}

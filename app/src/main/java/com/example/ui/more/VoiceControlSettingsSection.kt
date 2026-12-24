package com.example.ui.more

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.AuraPremiumCard
import com.example.ui.components.AuraSectionHeader
import com.example.ui.components.AuraStatBadge
import com.example.ui.theme.AmberNeon
import com.example.ui.theme.BlueNeon
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanNeon
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseNeon
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletNeon
import com.example.voice.VoiceCommand
import com.example.voice.VoiceControlManager
import com.example.voice.VoiceControlStatus
import com.example.ui.theme.LocalAuraPalette

@Composable
fun VoiceControlSettingsSection(
    voiceControlManager: VoiceControlManager,
    hasMicPermission: Boolean,
    onRequestMicPermission: (afterGrantAction: () -> Unit) -> Unit,
    onOpenAppSettings: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val voiceState by voiceControlManager.uiState.collectAsState()
    var showSongQueryFallbackDialog by remember { mutableStateOf(false) }
    var manualSongQuery by remember { mutableStateOf("") }

    val speechSongLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK) {
            val spoken = activityResult.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                voiceControlManager.executeSpokenSongQuery(spoken)
            }
        }
    }

    val effectiveStatus = if (!hasMicPermission && !voiceState.isServiceRunning) {
        VoiceControlStatus.PERMISSION_REQUIRED
    } else {
        voiceState.status
    }

    val statusLabel: String
    val statusColor: Color
    when (effectiveStatus) {
        VoiceControlStatus.LISTENING_WAKE_WORD -> {
            statusLabel = if (voiceState.isTestMode) "Test Listening" else "Listening"
            statusColor = EmeraldNeon
        }
        VoiceControlStatus.LISTENING_COMMAND -> {
            val secLeft = ((voiceState.commandWindowRemainingMs + 999L) / 1000L).coerceAtLeast(1L)
            statusLabel = "Command (${secLeft}s)"
            statusColor = CyanNeon
        }
        VoiceControlStatus.STARTING -> {
            statusLabel = "Starting..."
            statusColor = BlueNeon
        }
        VoiceControlStatus.PERMISSION_REQUIRED -> {
            statusLabel = "Permission Required"
            statusColor = AmberNeon
        }
        VoiceControlStatus.ERROR -> {
            statusLabel = "Error"
            statusColor = RoseNeon
        }
        VoiceControlStatus.DISABLED -> {
            statusLabel = "Disabled"
            statusColor = palette.textSecondary
        }
    }

    val isActiveOrStarting = voiceState.isServiceRunning ||
        voiceState.status == VoiceControlStatus.STARTING ||
        voiceState.isEnabled

    AuraSectionHeader(
        title = "Hey Jarvis Voice Control",
        subtitle = "100% offline wake-word music control",
        accentColor = CyanNeon
    )
    Spacer(modifier = Modifier.height(6.dp))

    AuraPremiumCard(
        accentColor = CyanNeon,
        showBottomAccentStrip = true,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.testTag("voice_control_settings_card")
    ) {
        // Header Row: Icon + Title + Status Badge + Enable Switch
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
                        .background(statusColor.copy(alpha = 0.18f))
                        .border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isActiveOrStarting) Icons.Default.Mic else Icons.Default.MicOff,
                        contentDescription = "Voice Control Status",
                        tint = statusColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Enable Voice Control",
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = statusLabel,
                            color = statusColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("voice_control_status_text")
                        )
                    }
                }
            }

            Switch(
                checked = voiceState.isEnabled && hasMicPermission,
                onCheckedChange = { shouldEnable ->
                    if (shouldEnable) {
                        if (hasMicPermission) {
                            voiceControlManager.enableVoiceControl(testMode = false)
                        } else {
                            onRequestMicPermission {
                                voiceControlManager.enableVoiceControl(testMode = false)
                            }
                        }
                    } else {
                        voiceControlManager.disableVoiceControl()
                    }
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = ObsidianBg,
                    checkedTrackColor = CyanNeon,
                    uncheckedThumbColor = palette.textSecondary,
                    uncheckedTrackColor = palette.surface,
                    uncheckedBorderColor = palette.borderSubtle
                ),
                modifier = Modifier.testTag("voice_control_enable_switch")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Offline & Engine Chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AuraStatBadge(text = "100% Offline", accentColor = EmeraldNeon)
            AuraStatBadge(
                text = if (voiceState.modelReady) "Model Ready" else "Checking Model",
                accentColor = if (voiceState.modelReady) BlueNeon else AmberNeon
            )
            AuraStatBadge(text = "Wake: Hey Jarvis", accentColor = VioletNeon)
        }

        // Live Feedback / Command / Error Banner
        val feedbackText = voiceState.errorMessage ?: voiceState.lastFeedbackMessage
        if (!feedbackText.isNullOrBlank()) {
            val isError = voiceState.errorMessage != null
            val bannerAccent = when {
                isError -> RoseNeon
                effectiveStatus == VoiceControlStatus.LISTENING_COMMAND -> CyanNeon
                voiceState.isTestMode && voiceState.lastWakeDetectedAtMs > 0L -> EmeraldNeon
                else -> BlueNeon
            }
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = bannerAccent.copy(alpha = 0.13f),
                border = BorderStroke(1.dp, bannerAccent.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("voice_control_feedback_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when {
                            isError -> Icons.Default.Warning
                            voiceState.isTestMode && voiceState.lastWakeDetectedAtMs > 0L -> Icons.Default.CheckCircle
                            else -> Icons.Default.GraphicEq
                        },
                        contentDescription = null,
                        tint = bannerAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = feedbackText,
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Microphone Permission Explanation Box
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.surface.copy(alpha = 0.78f),
            border = BorderStroke(1.dp, palette.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = if (hasMicPermission) EmeraldNeon else AmberNeon,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (hasMicPermission) {
                            "Microphone Permission Granted (Local Only)"
                        } else {
                            "Microphone Permission Explanation"
                        },
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Aura Player uses the microphone only locally on your device while Voice Control is enabled to detect \"Hey Jarvis\" and run music commands. Audio is never saved, recorded, or uploaded online, and normal conversation is ignored.",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )

                if (!hasMicPermission) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onRequestMicPermission {
                                    voiceControlManager.refreshStatus()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmberNeon,
                                contentColor = ObsidianBg
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("voice_grant_mic_button")
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Grant Mic Access", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = onOpenAppSettings,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("voice_open_settings_button")
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Settings", color = palette.textPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Action Buttons: Test Wake Word & Stop Voice Control
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    if (hasMicPermission) {
                        voiceControlManager.toggleTestMode()
                    } else {
                        onRequestMicPermission {
                            voiceControlManager.enableVoiceControl(testMode = true)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (voiceState.isTestMode) VioletNeon else CyanNeon,
                    contentColor = if (voiceState.isTestMode) palette.textPrimary else ObsidianBg
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("voice_test_wake_word_button")
            ) {
                Icon(
                    imageVector = Icons.Default.RecordVoiceOver,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (voiceState.isTestMode) "Exit Test Mode" else "Test Wake Word",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            OutlinedButton(
                onClick = { voiceControlManager.disableVoiceControl() },
                enabled = isActiveOrStarting,
                border = BorderStroke(
                    1.dp,
                    if (isActiveOrStarting) RoseNeon.copy(alpha = 0.7f) else palette.borderSubtle
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = RoseNeon,
                    disabledContentColor = palette.textSecondary.copy(alpha = 0.5f)
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("voice_stop_button")
            ) {
                Icon(
                    imageVector = Icons.Default.StopCircle,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Stop Voice Control",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Play Song by Name (Offline-preferred speech recognizer + instant text fallback)
        OutlinedButton(
            onClick = {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a song title (e.g. Play Kesariya)")
                }
                try {
                    speechSongLauncher.launch(intent)
                } catch (_: Exception) {
                    manualSongQuery = ""
                    showSongQueryFallbackDialog = true
                }
            },
            border = BorderStroke(1.dp, CyanNeon.copy(alpha = 0.55f)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("voice_play_song_by_name_button")
        ) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = CyanBright,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Say \"Play [Song Name]\" (Fuzzy Local Match)",
                color = CyanBright,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = palette.borderSubtle.copy(alpha = 0.7f))
        Spacer(modifier = Modifier.height(12.dp))

        // Supported Commands List (English + Hindi Offline KWS)
        Text(
            text = "Supported Offline Commands (English & Hindi)",
            color = palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Always say \"Hey Jarvis\" first, then speak an English or Hindi command within 5 seconds.",
            color = CyanBright,
            fontSize = 11.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (cmd in VoiceCommand.entries) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surface.copy(alpha = 0.75f))
                        .border(1.dp, palette.borderSubtle.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "\"${cmd.examplePhrase}\"",
                            color = CyanBright,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Hindi: \"${cmd.hindiPhrase}\"",
                            color = VioletNeon,
                            fontSize = 10.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = cmd.actionDescription,
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Honest Android 14+ / OEM Background & Force-Stop Limitation Note
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(BlueNeon.copy(alpha = 0.08f))
                .border(1.dp, BlueNeon.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                .padding(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = BlueNeon,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(15.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Android background & battery note: Jarvis uses an Android 14+ foreground microphone service with RMS silence gating and a partial wake lock while active. Android shows a persistent notification with a Stop button. For reliable screen-off listening on MIUI/ColorOS/OneUI, set Aura Player battery mode to Unrestricted in App Settings. If you Force Stop Aura Player, Android permanently terminates all listeners until you open the app and tap Enable again.",
                color = palette.textSecondary,
                fontSize = 10.sp,
                lineHeight = 14.sp
            )
        }
    }

    if (showSongQueryFallbackDialog) {
        AlertDialog(
            onDismissRequest = { showSongQueryFallbackDialog = false },
            title = { Text("Play Song by Name") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "On-device speech recognizer is unavailable on this device. Enter part of a song or artist name to fuzzy-match and play immediately:",
                        fontSize = 12.sp,
                        color = palette.textSecondary
                    )
                    OutlinedTextField(
                        value = manualSongQuery,
                        onValueChange = { manualSongQuery = it },
                        label = { Text("Song or Artist Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voice_manual_song_query_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (manualSongQuery.isNotBlank()) {
                            voiceControlManager.executeSpokenSongQuery(manualSongQuery)
                        }
                        showSongQueryFallbackDialog = false
                    }
                ) {
                    Text("Find & Play")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSongQueryFallbackDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

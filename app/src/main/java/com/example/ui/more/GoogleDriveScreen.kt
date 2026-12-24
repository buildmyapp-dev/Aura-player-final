package com.example.ui.more

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.drive.AuraBackupManager
import com.example.drive.BackupCategory
import com.example.drive.BackupPreviewInfo
import com.example.drive.DriveBackupFile
import com.example.drive.GoogleDriveClient
import com.example.data.preferences.AuraPreferencesManager
import com.example.data.preferences.AuraUiSettings
import com.example.hisab.HisabLedgerCalculator
import com.example.hisab.HisabShareHelper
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
import com.example.ui.theme.VioletNeon
import com.example.util.AuraHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GoogleDriveScreen(
    driveClient: GoogleDriveClient,
    backupManager: AuraBackupManager,
    preferences: AuraPreferencesManager,
    uiSettings: AuraUiSettings,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val palette = LocalAuraPalette.current
    val driveState by driveClient.state.collectAsState()

    BackHandler { onBack() }

    var selectedCategories by remember { mutableStateOf(BackupCategory.entries.toSet()) }
    var showClientIdDialog by remember { mutableStateOf(false) }
    var clientIdInput by remember { mutableStateOf(driveClient.getRawClientId()) }
    var showDisconnectConfirm by remember { mutableStateOf(false) }
    var overwriteCandidate by remember { mutableStateOf<DriveBackupFile?>(null) }

    // Selective restore modal state
    var pendingRestoreJson by remember { mutableStateOf<String?>(null) }
    var pendingRestorePreview by remember { mutableStateOf<BackupPreviewInfo?>(null) }
    var restoreCategories by remember { mutableStateOf(BackupCategory.entries.toSet()) }
    var localStatusBanner by remember { mutableStateOf<String?>(null) }

    // Local JSON restore file picker
    val localImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val content = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                } catch (_: Exception) {
                    null
                }
            }
            if (content.isNullOrBlank()) {
                localStatusBanner = "Could not read selected backup file."
                return@launch
            }
            AuraBackupManager.inspectBackupJson(content).onSuccess { preview ->
                pendingRestoreJson = content
                pendingRestorePreview = preview
                restoreCategories = preview.availableCategories
            }.onFailure { err ->
                localStatusBanner = "Invalid Aura backup JSON: ${err.message}"
            }
        }
    }

    // Optional Media Upload picker (Audio / Video / Image / Document)
    val mediaUploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val (name, mime) = withContext(Dispatchers.IO) {
                var displayName = "aura_media_${System.currentTimeMillis()}"
                try {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c ->
                            if (c.moveToFirst()) {
                                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                if (idx != -1) displayName = c.getString(idx) ?: displayName
                            }
                        }
                } catch (_: Exception) {}
                val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
                displayName to mimeType
            }
            driveClient.uploadMediaFileFromUri(uri, name, mime).onSuccess { uploaded ->
                AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                localStatusBanner = "Uploaded to Google Drive: $uploaded"
            }.onFailure { err ->
                localStatusBanner = err.message
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgBottom)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("drive_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.textPrimary)
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Google Drive Backup & Sync", color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Personal OAuth 2.0 PKCE • Zero Firebase required", color = palette.textSecondary, fontSize = 11.sp)
            }
            if (driveState.isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = CyanNeon, strokeWidth = 2.dp)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Account Connection Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(
                    1.dp,
                    if (driveState.isConnected) EmeraldNeon.copy(alpha = 0.55f) else CyanNeon.copy(alpha = 0.35f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (driveState.isConnected) Icons.Default.CloudDone else Icons.Default.CloudOff,
                            contentDescription = null,
                            tint = if (driveState.isConnected) EmeraldNeon else AmberNeon,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (driveState.isConnected) "Google Drive Connected" else "Not Connected",
                                color = palette.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = driveState.accountEmail
                                    ?: if (driveState.isConnected) "Authenticated personal Google account"
                                    else "Local-first storage active. Connect Drive anytime for cloud backup.",
                                color = if (driveState.isConnected) EmeraldNeon else palette.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    // OAuth Client ID row with explicit Edit button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.surfaceElevated, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Google Cloud OAuth Client ID", color = palette.textSecondary, fontSize = 10.sp)
                            Text(
                                text = driveClient.getMaskedClientId(),
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(
                            onClick = {
                                clientIdInput = driveClient.getRawClientId()
                                showClientIdDialog = true
                            },
                            modifier = Modifier.testTag("drive_edit_client_id_button")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, tint = CyanBright, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Edit", color = CyanBright, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Optional media upload scope toggle (minimum appDataFolder by default)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Include Media Upload Permission (drive.file)", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Off = minimum appDataFolder scope only (Notebook & My Hisaab). On = also allow uploading Audio/Video/Photos/Docs.",
                                color = palette.textSecondary,
                                fontSize = 10.sp,
                                lineHeight = 14.sp
                            )
                        }
                        Switch(
                            checked = uiSettings.driveIncludeMediaScope,
                            onCheckedChange = { enabled ->
                                preferences.setDriveIncludeMediaScope(enabled)
                                AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = CyanNeon)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                driveClient.buildOAuthLaunchIntent(uiSettings.driveIncludeMediaScope)
                                    .onSuccess { intent ->
                                        try {
                                            context.startActivity(intent)
                                        } catch (_: Exception) {
                                            Toast.makeText(context, "No browser available for OAuth sign-in", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                    .onFailure { err ->
                                        Toast.makeText(context, err.message, Toast.LENGTH_LONG).show()
                                    }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CyanNeon, contentColor = ObsidianBg),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("drive_connect_button")
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (driveState.isConnected) "Reconnect" else "Connect Google Drive",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }

                        if (driveState.isConnected) {
                            OutlinedButton(
                                onClick = { showDisconnectConfirm = true },
                                border = BorderStroke(1.dp, RoseNeon.copy(alpha = 0.7f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("drive_disconnect_button")
                            ) {
                                Text("Disconnect", color = RoseNeon, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }

                    if (uiSettings.driveLastBackupAtMs > 0L) {
                        Text(
                            text = "Last backup: ${HisabLedgerCalculator.formatDateTime(uiSettings.driveLastBackupAtMs)}",
                            color = CyanBright,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // Live Progress / Error Banner
            val bannerMsg = driveState.lastError ?: localStatusBanner ?: driveState.progressMessage
            if (!bannerMsg.isNullOrBlank()) {
                val isErr = driveState.lastError != null
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = (if (isErr) RoseNeon else BlueNeon).copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, (if (isErr) RoseNeon else BlueNeon).copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = bannerMsg,
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // 2. Six Backup Categories Selection
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Backup Categories (6 Separate Options)", color = CyanBright, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Choose exactly what to include in structured JSON backups. Notebook & My Hisaab IDs, dates, amounts, and notes are preserved.",
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    BackupCategory.entries.forEach { cat ->
                        val checked = cat in selectedCategories
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedCategories = if (checked) {
                                        selectedCategories - cat
                                    } else {
                                        selectedCategories + cat
                                    }
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedCategories = if (isChecked) selectedCategories + cat else selectedCategories - cat
                                },
                                colors = CheckboxDefaults.colors(checkedColor = CyanNeon, checkmarkColor = ObsidianBg)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cat.label, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(cat.description, color = palette.textSecondary, fontSize = 10.sp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Auto Backup toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Automatic Backup Preference", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("Keep local safety snapshot & remind to sync changes to Drive", color = palette.textSecondary, fontSize = 10.sp)
                        }
                        Switch(
                            checked = uiSettings.driveAutoBackupEnabled,
                            onCheckedChange = { enabled ->
                                preferences.setDriveAutoBackupEnabled(enabled)
                                AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = EmeraldNeon)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Backup / Sync / Local Export Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (selectedCategories.isEmpty()) {
                                    Toast.makeText(context, "Select at least one category", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                scope.launch {
                                    val json = backupManager.createBackupJson(selectedCategories)
                                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                    val fileName = "aura_player_backup_$stamp.json"
                                    driveClient.uploadBackupJson(fileName, json, overwriteFileId = null)
                                        .onSuccess {
                                            preferences.setDriveLastBackupAtMs(System.currentTimeMillis())
                                            AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                            localStatusBanner = "New Google Drive backup created: ${it.name}"
                                        }
                                        .onFailure { err ->
                                            localStatusBanner = err.message
                                        }
                                }
                            },
                            enabled = driveState.isConnected && !driveState.isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldNeon, contentColor = ObsidianBg),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("drive_backup_now_button")
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Backup to Drive", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    driveClient.listBackupFiles()
                                }
                            },
                            enabled = driveState.isConnected && !driveState.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("drive_sync_list_button")
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, tint = CyanBright, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sync", color = CyanBright, fontSize = 12.sp)
                        }
                    }

                    // Local Offline Backup & Restore (always available even without Google Drive!)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (selectedCategories.isEmpty()) {
                                    Toast.makeText(context, "Select at least one category", Toast.LENGTH_SHORT).show()
                                    return@OutlinedButton
                                }
                                scope.launch {
                                    val json = backupManager.createBackupJson(selectedCategories)
                                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                    val outFile = withContext(Dispatchers.IO) {
                                        val dir = File(context.cacheDir, "hisab_pdfs").apply { mkdirs() }
                                        File(dir, "aura_local_backup_$stamp.json").apply { writeText(json) }
                                    }
                                    preferences.setDriveLastBackupAtMs(System.currentTimeMillis())
                                    AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                    HisabShareHelper.shareFile(context, outFile, "application/json", "Export Aura Player Backup")
                                    localStatusBanner = "Exported local structured backup (${outFile.name})"
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("drive_export_local_json_button")
                        ) {
                            Text("Local JSON Export", color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }

                        OutlinedButton(
                            onClick = { localImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("drive_import_local_json_button")
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = VioletNeon, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Restore Local File", color = VioletNeon, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // 3. Existing Google Drive Backups (Download / Restore / Confirm Overwrite)
            if (driveState.isConnected) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Cloud Backups on Google Drive", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            IconButton(onClick = { scope.launch { driveClient.listBackupFiles() } }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh Backups", tint = CyanBright)
                            }
                        }
                        if (driveState.backups.isEmpty()) {
                            Text(
                                text = "No cloud backups found yet. Tap \"Backup to Drive\" above to create your first structured backup.",
                                color = palette.textSecondary,
                                fontSize = 12.sp
                            )
                        } else {
                            driveState.backups.forEach { file ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = palette.surfaceElevated,
                                    border = BorderStroke(1.dp, palette.borderSubtle),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(file.name, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "Modified: ${file.modifiedTime.ifBlank { "Recently" }} • ${file.sizeBytes / 1024} KB",
                                            color = palette.textSecondary,
                                            fontSize = 10.sp
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = {
                                                    scope.launch {
                                                        driveClient.downloadBackupJson(file.id).onSuccess { json ->
                                                            AuraBackupManager.inspectBackupJson(json).onSuccess { preview ->
                                                                pendingRestoreJson = json
                                                                pendingRestorePreview = preview
                                                                restoreCategories = preview.availableCategories
                                                            }.onFailure { err ->
                                                                localStatusBanner = "Backup JSON invalid: ${err.message}"
                                                            }
                                                        }
                                                    }
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = CyanNeon, contentColor = ObsidianBg),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Restore", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                            OutlinedButton(
                                                onClick = { overwriteCandidate = file },
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text("Overwrite", color = AmberNeon, fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Optional Media Uploads Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Optional Media & Document Uploads", color = VioletNeon, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Upload selected Audio, Videos, Images, or Documents to your personal Google Drive. Requires enabling \"Include Media Upload Permission (drive.file)\" above (max 25 MB per file). Never affects Notebook or My Hisaab backups.",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { mediaUploadLauncher.launch(arrayOf("audio/*")) },
                            enabled = driveState.isConnected && !driveState.isBusy,
                            modifier = Modifier.weight(1f)
                        ) { Text("Audio", fontSize = 11.sp) }
                        OutlinedButton(
                            onClick = { mediaUploadLauncher.launch(arrayOf("video/*")) },
                            enabled = driveState.isConnected && !driveState.isBusy,
                            modifier = Modifier.weight(1f)
                        ) { Text("Video", fontSize = 11.sp) }
                        OutlinedButton(
                            onClick = { mediaUploadLauncher.launch(arrayOf("image/*")) },
                            enabled = driveState.isConnected && !driveState.isBusy,
                            modifier = Modifier.weight(1f)
                        ) { Text("Image", fontSize = 11.sp) }
                        OutlinedButton(
                            onClick = { mediaUploadLauncher.launch(arrayOf("application/pdf", "text/*", "application/*")) },
                            enabled = driveState.isConnected && !driveState.isBusy,
                            modifier = Modifier.weight(1f)
                        ) { Text("Docs", fontSize = 11.sp) }
                    }
                }
            }

            // 5. Google Cloud OAuth Setup Instructions (Transparent, No Hardcoded Secrets)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, BlueNeon.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = BlueNeon, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Google Cloud OAuth Setup Guide (No Firebase Needed)", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = """
                            1. Open Google Cloud Console → Create/select your personal project.
                            2. Enable "Google Drive API".
                            3. Configure OAuth Consent Screen (External → Testing) and add your personal Gmail as a Test User.
                            4. Create OAuth 2.0 Client ID → Application type: Android.
                            5. Package name: com.example
                            6. Redirect URI handled automatically: com.example:/oauth2redirect (PKCE S256 — no client secret needed or stored).
                            7. Copy your Android Client ID and paste it via the "Edit" button above. Tokens are encrypted with Android Keystore AES-256-GCM.
                        """.trimIndent(),
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // Edit OAuth Client ID Dialog
    if (showClientIdDialog) {
        AlertDialog(
            onDismissRequest = { showClientIdDialog = false },
            title = { Text("Configure Google Cloud OAuth Client ID") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your personal Android OAuth 2.0 Client ID (ends with .apps.googleusercontent.com). No OAuth client secret is required because Aura Player uses PKCE S256.",
                        fontSize = 12.sp,
                        color = palette.textSecondary
                    )
                    OutlinedTextField(
                        value = clientIdInput,
                        onValueChange = { clientIdInput = it },
                        label = { Text("Android OAuth Client ID") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("drive_client_id_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        driveClient.saveClientId(clientIdInput.trim())
                        AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                        showClientIdDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showClientIdDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Confirm Disconnect Dialog
    if (showDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            title = { Text("Disconnect Google Drive?") },
            text = { Text("Your local Notebook and My Hisaab data will remain safe on this device. OAuth tokens will be revoked and cleared from Android Keystore.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectConfirm = false
                        scope.launch {
                            driveClient.disconnect()
                            AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseNeon)
                ) { Text("Disconnect") }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectConfirm = false }) { Text("Cancel") }
            }
        )
    }

    // Confirm Overwrite Existing Drive Backup Dialog
    overwriteCandidate?.let { targetFile ->
        AlertDialog(
            onDismissRequest = { overwriteCandidate = null },
            title = { Text("Overwrite Existing Backup?") },
            text = { Text("This will replace \"${targetFile.name}\" on Google Drive with your currently selected backup categories. Are you sure?") },
            confirmButton = {
                Button(
                    onClick = {
                        overwriteCandidate = null
                        scope.launch {
                            val json = backupManager.createBackupJson(selectedCategories)
                            driveClient.uploadBackupJson(targetFile.name, json, overwriteFileId = targetFile.id)
                                .onSuccess {
                                    preferences.setDriveLastBackupAtMs(System.currentTimeMillis())
                                    AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                    localStatusBanner = "Updated existing backup: ${it.name}"
                                }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberNeon, contentColor = ObsidianBg)
                ) { Text("Overwrite") }
            },
            dismissButton = {
                TextButton(onClick = { overwriteCandidate = null }) { Text("Cancel") }
            }
        )
    }

    // Selective Category Restore Dialog (with automatic pre-restore safety backup)
    val restoreJson = pendingRestoreJson
    val restorePreview = pendingRestorePreview
    if (restoreJson != null && restorePreview != null) {
        AlertDialog(
            onDismissRequest = {
                pendingRestoreJson = null
                pendingRestorePreview = null
            },
            title = { Text("Select Categories to Restore") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Backup v${restorePreview.schemaVersion} • Notes: ${restorePreview.noteCount}, Customers: ${restorePreview.customerCount}, Transactions: ${restorePreview.transactionCount}. A local safety backup will be created automatically before restoring, and duplicate records are prevented.",
                        fontSize = 11.sp,
                        color = palette.textSecondary
                    )
                    BackupCategory.entries.forEach { cat ->
                        val available = cat in restorePreview.availableCategories
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(
                                checked = available && cat in restoreCategories,
                                enabled = available,
                                onCheckedChange = { checked ->
                                    restoreCategories = if (checked) restoreCategories + cat else restoreCategories - cat
                                }
                            )
                            Text(
                                text = cat.label + if (!available) " (not in file)" else "",
                                fontSize = 12.sp,
                                color = if (available) palette.textPrimary else palette.textSecondary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chosen = restoreCategories
                        val payload = restoreJson
                        pendingRestoreJson = null
                        pendingRestorePreview = null
                        scope.launch {
                            backupManager.restoreFromBackupJson(payload, chosen)
                                .onSuccess { sum ->
                                    AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                    localStatusBanner = "Restore complete (Notes: ${sum.restoredNotes}, Customers: ${sum.restoredCustomers}, Transactions: ${sum.restoredTransactions}). Local safety backup saved automatically."
                                }
                                .onFailure { err ->
                                    localStatusBanner = "Restore failed: ${err.message}"
                                }
                        }
                    },
                    enabled = restoreCategories.isNotEmpty()
                ) { Text("Create Safety Backup & Restore") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingRestoreJson = null
                        pendingRestorePreview = null
                    }
                ) { Text("Cancel") }
            }
        )
    }
}

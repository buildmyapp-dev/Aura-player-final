package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.AuraPreferencesManager
import com.example.data.preferences.AuraUiSettings
import com.example.drive.AuraArchiveCodec
import com.example.drive.AuraBackupManager
import com.example.drive.BackupCategory
import com.example.drive.BackupPreviewInfo
import com.example.drive.DriveUploadVerifier
import com.example.drive.GoogleDriveClient
import com.example.drive.RestoreMode
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanNeon
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseNeon
import com.example.ui.theme.VioletNeon
import com.example.util.AuraHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Compact, direct Google Drive Smart Backup card embedded inside BOTH Notebook and My Hisab.
 *
 * Guarantees:
 *  - Permanent single file per section (`Aura_Player_Notebook_Backup`, `Aura_Player_My_Hisab_Backup`).
 *  - Reuses the existing Google Drive file ID on every update (never creates duplicate files).
 *  - Updates backup version & timestamp metadata on every successful upload.
 *  - Shows honest progress, error, or reconnection prompts — never fakes success.
 *  - Requires explicit Merge vs Replace confirmation before restoring local records.
 */
@Composable
fun CompactDriveBackupStrip(
    backupScope: String, // "notebook" or "hisab"
    driveClient: GoogleDriveClient,
    backupManager: AuraBackupManager,
    preferences: AuraPreferencesManager,
    uiSettings: AuraUiSettings,
    onOpenDriveSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val palette = LocalAuraPalette.current
    val driveState by driveClient.state.collectAsState()

    val isHisab = backupScope.trim().lowercase() == "hisab"
    val sectionTitle = if (isHisab) "My Hisab" else "Notebook"
    val permanentName = DriveUploadVerifier.permanentFileNameForScope(backupScope)
        ?: return
    val accent = if (isHisab) EmeraldNeon else CyanNeon

    val lastBackupAtMs = if (isHisab) uiSettings.driveHisabLastBackupAtMs else uiSettings.driveNotebookLastBackupAtMs
    val savedVersion = if (isHisab) uiSettings.driveHisabBackupVersion else uiSettings.driveNotebookBackupVersion
    val savedFileId = if (isHisab) uiSettings.driveHisabFileId else uiSettings.driveNotebookFileId

    var localBusyAction by remember { mutableStateOf<String?>(null) } // "upload" | "restore"
    var statusMessage by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // text to isSuccess
    var pendingRestoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingRestorePreview by remember { mutableStateOf<BackupPreviewInfo?>(null) }
    var selectedRestoreMode by remember { mutableStateOf(RestoreMode.MERGE) }

    val cardBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF0E1328).copy(alpha = if (palette.isLight) 0.08f else 0.96f),
            Color(0xFF1A1638).copy(alpha = if (palette.isLight) 0.06f else 0.94f),
            accent.copy(alpha = if (palette.isLight) 0.08f else 0.14f)
        )
    )

    fun startUpload() {
        val categories = DriveUploadVerifier.allowedDriveBackupCategories(backupScope)
        if (categories.isEmpty()) return
        localBusyAction = "upload"
        statusMessage = null
        scope.launch {
            try {
                val archive = backupManager.createBackupArchiveFile(
                    selectedCategories = categories,
                    customFileName = "$permanentName.aura",
                    recordInHistory = true
                )
                val bytes = withContext(Dispatchers.IO) { archive.file.readBytes() }
                if (bytes.isEmpty()) {
                    statusMessage = "Local backup file was empty (0 bytes)." to false
                    localBusyAction = null
                    return@launch
                }
                val nowMs = System.currentTimeMillis()
                val nextVersion = DriveUploadVerifier.nextBackupVersion(savedVersion)
                val matchingExistingId = savedFileId ?: driveState.backups.firstOrNull {
                    DriveUploadVerifier.isDuplicateFileMatch(backupScope, permanentName, it.backupScope, it.name)
                }?.id

                driveClient.uploadBackupBytes(
                    fileName = permanentName,
                    content = bytes,
                    mimeType = AuraArchiveCodec.MIME_TYPE_AURA,
                    overwriteFileId = matchingExistingId,
                    backupScope = backupScope,
                    originalCreatedAtMs = archive.manifest.createdAtMs.takeIf { it > 0L } ?: nowMs,
                    backupVersion = nextVersion,
                    dataUpdatedAtMs = nowMs
                ).onSuccess { verified ->
                    preferences.saveDriveBackupSlot(
                        scope = backupScope,
                        fileId = verified.id,
                        timestampMs = nowMs,
                        version = nextVersion
                    )
                    AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                    statusMessage = "Backup updated (v$nextVersion) • ${DriveUploadVerifier.formatBackupDateTime(nowMs)}" to true
                }.onFailure { err ->
                    statusMessage = (err.message ?: "Upload failed. Check connection or reconnect.") to false
                }
            } catch (e: Exception) {
                statusMessage = "Backup error: ${e.message ?: "unexpected error"}" to false
            } finally {
                localBusyAction = null
            }
        }
    }

    fun startRestore() {
        localBusyAction = "restore"
        statusMessage = null
        scope.launch {
            try {
                val fileList = if (driveState.backups.isNotEmpty()) {
                    driveState.backups
                } else {
                    driveClient.listBackupFiles().getOrElse { err ->
                        statusMessage = (err.message ?: "Could not check Google Drive backups.") to false
                        localBusyAction = null
                        return@launch
                    }
                }
                val matchedFile = fileList.firstOrNull {
                    it.id == savedFileId ||
                        DriveUploadVerifier.isDuplicateFileMatch(backupScope, permanentName, it.backupScope, it.name)
                }
                if (matchedFile == null) {
                    statusMessage = "No $sectionTitle backup found in Google Drive yet." to false
                    localBusyAction = null
                    return@launch
                }
                driveClient.downloadBackupBytes(matchedFile.id).onSuccess { bytes ->
                    AuraBackupManager.inspectBackupBytes(bytes, matchedFile.name)
                        .onSuccess { preview ->
                            pendingRestoreBytes = bytes
                            pendingRestorePreview = preview
                            selectedRestoreMode = RestoreMode.MERGE
                        }
                        .onFailure { err ->
                            statusMessage = "Backup could not be verified: ${err.message}" to false
                        }
                }.onFailure { err ->
                    statusMessage = (err.message ?: "Download failed.") to false
                }
            } finally {
                localBusyAction = null
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(15.dp),
        color = if (palette.isLight) palette.surfaceElevated else Color.Transparent,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.horizontalGradient(
                listOf(
                    VioletNeon.copy(alpha = 0.45f),
                    accent.copy(alpha = 0.55f)
                )
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("compact_drive_strip_$backupScope")
    ) {
        Column(
            modifier = Modifier
                .then(if (palette.isLight) Modifier else Modifier.background(cardBrush))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .background(accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (driveState.isConnected) Icons.Default.CloudDone else Icons.Default.CloudOff,
                            contentDescription = "Google Drive Backup",
                            tint = if (driveState.isConnected) accent else palette.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(9.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Google Drive Backup",
                            color = palette.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                !driveState.isConnected -> "Not connected • Tap Connect"
                                lastBackupAtMs > 0L -> "Last: ${DriveUploadVerifier.formatBackupDateTime(lastBackupAtMs)}${if (savedVersion > 0) " • v$savedVersion" else ""}"
                                else -> permanentName
                            },
                            color = if (driveState.isConnected && lastBackupAtMs > 0L) accent else palette.textSecondary,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (driveState.isBusy || localBusyAction != null) {
                    CircularProgressIndicator(
                        color = accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (driveState.isConnected) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        enabled = !driveState.isBusy && localBusyAction == null,
                        onClick = { startUpload() },
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = ObsidianBg),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .testTag("drive_upload_$backupScope")
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Upload Backup", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    OutlinedButton(
                        enabled = !driveState.isBusy && localBusyAction == null,
                        onClick = { startRestore() },
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .testTag("drive_restore_$backupScope")
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Restore", color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            } else {
                Button(
                    onClick = onOpenDriveSettings,
                    colors = ButtonDefaults.buttonColors(containerColor = CyanNeon, contentColor = ObsidianBg),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .testTag("drive_connect_shortcut_$backupScope")
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Connect Google Drive", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            AnimatedVisibility(visible = driveState.isBusy && localBusyAction != null) {
                val progress = driveState.transferProgress
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        color = accent,
                        trackColor = palette.borderSubtle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                    )
                } else {
                    LinearProgressIndicator(
                        color = accent,
                        trackColor = palette.borderSubtle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                    )
                }
            }

            statusMessage?.let { (msg, isOk) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            (if (isOk) EmeraldNeon else RoseNeon).copy(alpha = 0.14f),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = msg,
                        color = if (isOk) EmeraldNeon else RoseNeon,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    if (!isOk && msg.contains("reconnect", ignoreCase = true)) {
                        Text(
                            text = "Connect",
                            color = CyanBright,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .clickable { onOpenDriveSettings() }
                        )
                    }
                }
            }
        }
    }

    // Explicit Pre-Restore Confirmation Dialog (Merge vs Replace)
    pendingRestorePreview?.let { preview ->
        val allowedCategories = preview.availableCategories.filter {
            if (isHisab) {
                it == BackupCategory.HISAB_CUSTOMERS ||
                    it == BackupCategory.HISAB_TRANSACTIONS ||
                    it == BackupCategory.HISAB_BALANCES_HISTORY
            } else {
                it == BackupCategory.NOTEBOOK_NOTES
            }
        }.toSet()

        AlertDialog(
            onDismissRequest = {
                pendingRestorePreview = null
                pendingRestoreBytes = null
            },
            containerColor = palette.surfaceElevated,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Restore, contentDescription = null, tint = accent)
                    Text("Restore $sectionTitle Backup", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = permanentName,
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Backup Date: ${DriveUploadVerifier.formatBackupDateTime(preview.createdAtMs)}",
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                    Text(
                        text = if (isHisab) {
                            "${preview.customerCount} parties • ${preview.transactionCount} entries"
                        } else {
                            "${preview.noteCount} saved notes"
                        },
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    HorizontalDivider(color = palette.borderSubtle)
                    RestoreMode.entries.forEach { mode ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedRestoreMode = mode }
                        ) {
                            RadioButton(
                                selected = selectedRestoreMode == mode,
                                onClick = { selectedRestoreMode = mode },
                                colors = RadioButtonDefaults.colors(selectedColor = accent)
                            )
                            Column {
                                Text(
                                    text = if (mode == RestoreMode.MERGE) "Merge (Recommended)" else "Replace Local $sectionTitle",
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (mode == RestoreMode.MERGE) {
                                        "Adds missing items while preserving current local records."
                                    } else {
                                        "Creates a safety snapshot first, then replaces local $sectionTitle data."
                                    },
                                    color = palette.textSecondary,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = allowedCategories.isNotEmpty(),
                    onClick = {
                        val bytes = pendingRestoreBytes ?: return@Button
                        val mode = selectedRestoreMode
                        pendingRestorePreview = null
                        pendingRestoreBytes = null
                        localBusyAction = "restore"
                        scope.launch {
                            backupManager.restoreFromBackupBytes(bytes, allowedCategories, mode)
                                .onSuccess { summary ->
                                    AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                    statusMessage = if (isHisab) {
                                        "Restored ${summary.restoredCustomers} parties & ${summary.restoredTransactions} entries." to true
                                    } else {
                                        "Restored ${summary.restoredNotes} notes successfully." to true
                                    }
                                }
                                .onFailure { err ->
                                    statusMessage = "Restore failed: ${err.message}" to false
                                }
                            localBusyAction = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = ObsidianBg)
                ) {
                    Text("Restore Now", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingRestorePreview = null
                        pendingRestoreBytes = null
                    }
                ) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }
}

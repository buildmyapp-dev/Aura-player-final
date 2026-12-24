package com.example.ui.more

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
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
import com.example.drive.DriveBackupFile
import com.example.drive.DriveUploadVerifier
import com.example.drive.GoogleDriveClient
import com.example.drive.RestoreMode
import com.example.hisab.HisabLedgerCalculator
import com.example.ui.theme.AmberNeon
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanNeon
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseNeon
import com.example.util.AuraHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Verified Google Drive Backup & Restore screen.
 * Strictly scoped to personal **Notebook** and **My Hisab** records ONLY.
 * Music, videos, vault items, and other device files are never uploaded.
 *
 * Uses Google Drive Resumable Upload + mandatory remote byte-size verification
 * so 0-byte or partial uploads can never be reported as successful.
 */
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

    var showClientIdDialog by remember { mutableStateOf(false) }
    var clientIdInput by remember { mutableStateOf(driveClient.getRawClientId()) }
    var showDisconnectConfirm by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<DriveBackupFile?>(null) }
    var lastFailedScope by remember { mutableStateOf<String?>(null) }
    var localStatusBanner by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    // Restore preview & Merge vs Replace confirmation state
    var pendingRestoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingRestorePreview by remember { mutableStateOf<BackupPreviewInfo?>(null) }
    var selectedRestoreMode by remember { mutableStateOf(RestoreMode.MERGE) }

    LaunchedEffect(driveState.isConnected) {
        if (driveState.isConnected && driveState.backups.isEmpty() && !driveState.isBusy) {
            driveClient.listBackupFiles()
        }
    }

    fun formatByteSize(bytes: Long): String = when {
        bytes <= 0L -> "0 B"
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB (%d B)", bytes / 1024f, bytes)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024f * 1024f))
    }

    fun runScopedBackup(backupScope: String) {
        val categories = DriveUploadVerifier.allowedDriveBackupCategories(backupScope)
        if (categories.isEmpty()) return
        val label = if (backupScope == "notebook") "Notebook" else "My Hisab"
        val fileName = DriveUploadVerifier.permanentFileNameForScope(backupScope) ?: return
        val existingFileId = preferences.getDriveBackupSlotFileId(backupScope)
            ?: driveState.backups.firstOrNull {
                DriveUploadVerifier.isDuplicateFileMatch(
                    expectedScope = backupScope,
                    expectedName = fileName,
                    fileScope = it.backupScope,
                    fileName = it.name
                )
            }?.id
        val previousVersion = maxOf(
            preferences.getDriveBackupSlotVersion(backupScope),
            driveState.backups.firstOrNull {
                DriveUploadVerifier.isDuplicateFileMatch(backupScope, fileName, it.backupScope, it.name)
            }?.backupVersion ?: 0
        )
        val nextVersion = DriveUploadVerifier.nextBackupVersion(previousVersion)

        scope.launch {
            localStatusBanner = null
            lastFailedScope = null
            try {
                val archiveResult = backupManager.createBackupArchiveFile(
                    selectedCategories = categories,
                    customFileName = "$fileName.aura",
                    recordInHistory = true
                )
                val bytes = withContext(Dispatchers.IO) { archiveResult.file.readBytes() }
                if (bytes.isEmpty()) {
                    lastFailedScope = backupScope
                    localStatusBanner = "Local $label archive was empty (0 bytes). Upload aborted." to false
                    return@launch
                }
                val nowMs = System.currentTimeMillis()
                val originalCreatedAt = archiveResult.manifest.createdAtMs.takeIf { it > 0L } ?: nowMs
                driveClient.uploadBackupBytes(
                    fileName = fileName,
                    content = bytes,
                    mimeType = AuraArchiveCodec.MIME_TYPE_AURA,
                    overwriteFileId = existingFileId,
                    backupScope = backupScope,
                    originalCreatedAtMs = originalCreatedAt,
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
                    lastFailedScope = null
                    localStatusBanner = "$label backed up & verified (v$nextVersion) • ${formatByteSize(verified.sizeBytes)}" to true
                }.onFailure { err ->
                    lastFailedScope = backupScope
                    localStatusBanner = "$label upload failed: ${err.message ?: "network error"}" to false
                }
            } catch (e: Exception) {
                lastFailedScope = backupScope
                localStatusBanner = "Could not prepare $label backup: ${e.message ?: "unexpected error"}" to false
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
                Text(
                    text = "Google Drive Backup",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Notebook & My Hisab only • Verified uploads",
                    color = palette.textSecondary,
                    fontSize = 11.sp
                )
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
            // 1. Account Connection Card (minimum appDataFolder scope ONLY)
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
                                    ?: if (driveState.isConnected) "Private appDataFolder access active"
                                    else "Connect to back up Notebook & My Hisab securely.",
                                color = if (driveState.isConnected) EmeraldNeon else palette.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    // OAuth Client ID Setup Row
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                // Strictly request minimum appDataFolder scope ONLY — never device media files
                                driveClient.buildOAuthLaunchIntent(includeMediaUploadScope = false)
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
                                .height(46.dp)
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
                                    .height(46.dp)
                                    .testTag("drive_disconnect_button")
                            ) {
                                Text("Disconnect", color = RoseNeon, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }

                    val lastBackupAt = maxOf(driveState.lastSuccessfulBackupAtMs, uiSettings.driveLastBackupAtMs)
                    if (lastBackupAt > 0L) {
                        val sizeSuffix = if (driveState.lastVerifiedUploadBytes > 0L) {
                            " • ${formatByteSize(driveState.lastVerifiedUploadBytes)}"
                        } else ""
                        Text(
                            text = "Last verified backup: ${HisabLedgerCalculator.formatDateTime(lastBackupAt)}$sizeSuffix",
                            color = CyanBright,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // Live Progress, Cancel & Retry Banner
            if (driveState.isBusy || driveState.lastError != null || localStatusBanner != null) {
                val isError = driveState.lastError != null || localStatusBanner?.second == false
                val isSuccess = !driveState.isBusy && !isError && localStatusBanner?.second == true
                val accent = when {
                    isError -> RoseNeon
                    isSuccess -> EmeraldNeon
                    else -> CyanNeon
                }
                val message = when {
                    driveState.isBusy -> driveState.progressMessage ?: "Uploading & verifying..."
                    driveState.lastError != null -> driveState.lastError!!
                    else -> localStatusBanner?.first.orEmpty()
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = message,
                            color = palette.textPrimary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                        if (driveState.isBusy) {
                            val progress = driveState.transferProgress
                            if (progress != null) {
                                LinearProgressIndicator(
                                    progress = { progress.coerceIn(0f, 1f) },
                                    color = CyanNeon,
                                    trackColor = palette.borderSubtle,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = CyanNeon,
                                    trackColor = palette.borderSubtle,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = { driveClient.cancelActiveTransfer() }) {
                                    Icon(Icons.Default.Close, contentDescription = null, tint = RoseNeon, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Cancel", color = RoseNeon, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        } else if (isError && lastFailedScope != null && driveState.isConnected) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Button(
                                    onClick = { runScopedBackup(lastFailedScope!!) },
                                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = ObsidianBg),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Retry Upload", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // 2. Scope Notice
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.surfaceElevated.copy(alpha = 0.8f),
                border = BorderStroke(1.dp, palette.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Verified, contentDescription = null, tint = EmeraldNeon, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Only Notebook and My Hisab are backed up to Google Drive. Music, videos, and Vault files are never uploaded. Original dates are always preserved.",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }

            // 3. Separate Permanent Single-File Backup Cards: Notebook & My Hisab
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val nbTime = uiSettings.driveNotebookLastBackupAtMs
                val hisabTime = uiSettings.driveHisabLastBackupAtMs
                ScopedDriveBackupCard(
                    title = "Notebook",
                    subtitle = if (nbTime > 0L) "v${uiSettings.driveNotebookBackupVersion} • ${SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date(nbTime))}" else "Permanent single file",
                    icon = Icons.AutoMirrored.Filled.Notes,
                    accent = CyanNeon,
                    enabled = driveState.isConnected && !driveState.isBusy,
                    onClick = { runScopedBackup("notebook") },
                    modifier = Modifier.weight(1f)
                )
                ScopedDriveBackupCard(
                    title = "My Hisab",
                    subtitle = if (hisabTime > 0L) "v${uiSettings.driveHisabBackupVersion} • ${SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date(hisabTime))}" else "Permanent single file",
                    icon = Icons.Default.AccountBalanceWallet,
                    accent = EmeraldNeon,
                    enabled = driveState.isConnected && !driveState.isBusy,
                    onClick = { runScopedBackup("hisab") },
                    modifier = Modifier.weight(1f)
                )
            }

            // 4. Verified Cloud Backups List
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
                            Text(
                                text = "Verified Cloud Backups",
                                color = palette.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                enabled = !driveState.isBusy,
                                onClick = { scope.launch { driveClient.listBackupFiles() } }
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = CyanBright)
                            }
                        }

                        if (driveState.backups.isEmpty()) {
                            Text(
                                text = "No backups uploaded yet. Tap Notebook or My Hisab above to create a verified backup.",
                                color = palette.textSecondary,
                                fontSize = 12.sp
                            )
                        } else {
                            driveState.backups.forEach { file ->
                                val isZeroByte = file.sizeBytes <= 0L
                                val scopeBadge = when {
                                    file.backupScope.equals("notebook", ignoreCase = true) ||
                                        file.name.contains("notebook", ignoreCase = true) ||
                                        file.name.contains("notes", ignoreCase = true) -> "Notebook"
                                    file.backupScope.equals("hisab", ignoreCase = true) ||
                                        file.name.contains("hisab", ignoreCase = true) -> "My Hisab"
                                    else -> "Backup"
                                }
                                val preservedDate = if (file.originalCreatedAtMs > 0L) {
                                    SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date(file.originalCreatedAtMs))
                                } else {
                                    file.modifiedTime.ifBlank { "Unknown date" }
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = palette.surfaceElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isZeroByte) RoseNeon.copy(alpha = 0.6f) else palette.borderSubtle
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = file.name,
                                                color = palette.textPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = scopeBadge,
                                                color = if (scopeBadge == "My Hisab") EmeraldNeon else CyanBright,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        val updatedMs = if (file.dataUpdatedAtMs > 0L) file.dataUpdatedAtMs else file.originalCreatedAtMs
                                        val updatedLabel = if (updatedMs > 0L) {
                                            DriveUploadVerifier.formatBackupDateTime(updatedMs)
                                        } else {
                                            preservedDate
                                        }
                                        Text(
                                            text = "Last Updated: $updatedLabel • v${file.backupVersion}",
                                            color = palette.textSecondary,
                                            fontSize = 10.sp
                                        )
                                        Text(
                                            text = if (isZeroByte) {
                                                "Warning: 0 bytes on Drive — please re-upload"
                                            } else {
                                                "Verified size: ${formatByteSize(file.sizeBytes)}"
                                            },
                                            color = if (isZeroByte) RoseNeon else EmeraldNeon,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                enabled = !driveState.isBusy && !isZeroByte,
                                                onClick = {
                                                    scope.launch {
                                                        driveClient.downloadBackupBytes(file.id).onSuccess { bytes ->
                                                            AuraBackupManager.inspectBackupBytes(bytes, file.name)
                                                                .onSuccess { preview ->
                                                                    pendingRestoreBytes = bytes
                                                                    pendingRestorePreview = preview
                                                                    selectedRestoreMode = RestoreMode.MERGE
                                                                }
                                                                .onFailure { err ->
                                                                    localStatusBanner = "Backup file could not be verified: ${err.message}" to false
                                                                }
                                                        }.onFailure { err ->
                                                            localStatusBanner = "Download failed: ${err.message}" to false
                                                        }
                                                    }
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = CyanNeon, contentColor = ObsidianBg),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Restore", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                            OutlinedButton(
                                                enabled = !driveState.isBusy,
                                                onClick = { deleteCandidate = file },
                                                border = BorderStroke(1.dp, RoseNeon.copy(alpha = 0.5f)),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = RoseNeon, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // OAuth Client ID Dialog
    if (showClientIdDialog) {
        AlertDialog(
            onDismissRequest = { showClientIdDialog = false },
            containerColor = palette.surfaceElevated,
            title = { Text("Google Cloud OAuth Client ID", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your personal Android OAuth 2.0 Client ID (package: com.example, PKCE enabled).",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = clientIdInput,
                        onValueChange = { clientIdInput = it },
                        label = { Text("Client ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        driveClient.saveClientId(clientIdInput.trim().ifBlank { null })
                        showClientIdDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanNeon, contentColor = ObsidianBg)
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClientIdDialog = false }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }

    // Disconnect Confirmation Dialog
    if (showDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            containerColor = palette.surfaceElevated,
            title = { Text("Disconnect Google Drive?", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Your local Notebook notes and My Hisab records remain untouched on this device. Existing cloud backups will remain in your Google Drive.",
                    color = palette.textSecondary,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectConfirm = false
                        scope.launch { driveClient.disconnect() }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseNeon, contentColor = ObsidianBg)
                ) {
                    Text("Disconnect", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectConfirm = false }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }

    // Delete Cloud Backup Confirmation Dialog
    deleteCandidate?.let { file ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = palette.surfaceElevated,
            title = { Text("Delete Cloud Backup?", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Delete \"${file.name}\" from Google Drive? Your local Notebook and My Hisab records will NOT be deleted.",
                    color = palette.textSecondary,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteCandidate = null
                        scope.launch {
                            driveClient.deleteBackupFile(file.id)
                                .onSuccess {
                                    val scopeToClear = when {
                                        file.backupScope.equals("notebook", ignoreCase = true) ||
                                            file.name.equals(DriveUploadVerifier.PERMANENT_NOTEBOOK_BACKUP_NAME, ignoreCase = true) -> "notebook"
                                        file.backupScope.equals("hisab", ignoreCase = true) ||
                                            file.name.equals(DriveUploadVerifier.PERMANENT_HISAB_BACKUP_NAME, ignoreCase = true) -> "hisab"
                                        else -> null
                                    }
                                    if (scopeToClear != null) {
                                        preferences.clearDriveBackupSlot(scopeToClear)
                                    }
                                    localStatusBanner = "Deleted ${file.name} from Google Drive" to true
                                }
                                .onFailure { err -> localStatusBanner = "Delete failed: ${err.message}" to false }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseNeon, contentColor = ObsidianBg)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }

    // Pre-Restore Merge vs Replace Confirmation Dialog
    pendingRestorePreview?.let { preview ->
        val backupDate = if (preview.createdAtMs > 0L) {
            SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date(preview.createdAtMs))
        } else "Original date preserved"
        val allowedCategories = preview.availableCategories.filter {
            it == BackupCategory.NOTEBOOK_NOTES ||
                it == BackupCategory.HISAB_CUSTOMERS ||
                it == BackupCategory.HISAB_TRANSACTIONS ||
                it == BackupCategory.HISAB_BALANCES_HISTORY
        }.toSet()

        AlertDialog(
            onDismissRequest = {
                pendingRestorePreview = null
                pendingRestoreBytes = null
            },
            containerColor = palette.surfaceElevated,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Restore, contentDescription = null, tint = CyanBright)
                    Text("Confirm Cloud Restore", color = palette.textPrimary, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = preview.fileName.ifBlank { "Google Drive Backup" },
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text("Backup Date: $backupDate", color = palette.textSecondary, fontSize = 11.sp)
                    Text(
                        text = "Contains: ${preview.noteCount} notes • ${preview.customerCount} parties • ${preview.transactionCount} entries",
                        color = CyanBright,
                        fontSize = 11.sp
                    )
                    HorizontalDivider(color = palette.borderSubtle)
                    Text("Choose Restore Mode:", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                                colors = RadioButtonDefaults.colors(selectedColor = CyanNeon)
                            )
                            Column {
                                Text(
                                    text = if (mode == RestoreMode.MERGE) "Merge (Recommended)" else "Replace Existing",
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (mode == RestoreMode.MERGE) {
                                        "Adds missing records and keeps your existing local data intact."
                                    } else {
                                        "Creates a safety snapshot first, then replaces matching Notebook/Hisab records."
                                    },
                                    color = palette.textSecondary,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp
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
                        scope.launch {
                            backupManager.restoreFromBackupBytes(bytes, allowedCategories, mode)
                                .onSuccess { summary ->
                                    AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                    localStatusBanner = "Restored ${summary.restoredNotes} notes, ${summary.restoredCustomers} parties, ${summary.restoredTransactions} entries." to true
                                }
                                .onFailure { err ->
                                    localStatusBanner = "Restore failed: ${err.message}" to false
                                }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanNeon, contentColor = ObsidianBg)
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

@Composable
private fun ScopedDriveBackupCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, if (enabled) accent.copy(alpha = 0.55f) else palette.borderSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = palette.textSecondary, fontSize = 10.sp)
            Button(
                enabled = enabled,
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = ObsidianBg),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Backup", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

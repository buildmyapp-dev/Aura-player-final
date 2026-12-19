package com.example.ui.more

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.NoteItem
import com.example.data.preferences.AuraUiSettings
import com.example.data.repository.AuraRepository
import com.example.drive.AuraArchiveCodec
import com.example.drive.AuraBackupManager
import com.example.drive.BackupCategory
import com.example.drive.BackupHistoryEntry
import com.example.drive.BackupLocationType
import com.example.drive.BackupPreviewInfo
import com.example.drive.DriveBackupFile
import com.example.drive.GoogleDriveClient
import com.example.drive.RestoreMode
import com.example.hisab.HisabShareHelper
import com.example.ui.theme.LocalAuraPalette
import com.example.util.AuraHaptics
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class PendingRestorePayload(
    val bytes: ByteArray,
    val fileName: String,
    val preview: BackupPreviewInfo
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupRestoreScreen(
    repository: AuraRepository,
    backupManager: AuraBackupManager,
    driveClient: GoogleDriveClient,
    uiSettings: AuraUiSettings,
    onOpenDriveSettings: () -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val driveState by driveClient.state.collectAsState()
    val notes by repository.allNotes.collectAsState(initial = emptyList())

    var selectedCategories by remember {
        mutableStateOf(
            setOf(
                BackupCategory.NOTEBOOK_NOTES,
                BackupCategory.HISAB_CUSTOMERS,
                BackupCategory.HISAB_TRANSACTIONS,
                BackupCategory.HISAB_BALANCES_HISTORY
            )
        )
    }

    var history by remember { mutableStateOf(backupManager.historyStore.loadHistory()) }
    var lastSafFolderLabel by remember {
        mutableStateOf(backupManager.historyStore.getLastSafTreeUri()?.let { extractReadableUriLabel(it) })
    }

    var isBusy by remember { mutableStateOf(false) }
    var busyMessage by remember { mutableStateOf<String?>(null) }
    var uploadProgress by remember { mutableFloatStateOf(0f) }
    var statusBannerText by remember { mutableStateOf<String?>(null) }
    var statusBannerIsError by remember { mutableStateOf(false) }

    var pendingSafExportBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingSafExportName by remember { mutableStateOf("") }
    var pendingSafExportPreviewCounts by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var pendingSafExportRemCount by remember { mutableStateOf(0) }
    var pendingSafExportSections by remember { mutableStateOf<List<String>>(emptyList()) }

    var pendingRestore by remember { mutableStateOf<PendingRestorePayload?>(null) }
    var restoreCategories by remember { mutableStateOf<Set<BackupCategory>>(emptySet()) }
    var restoreMode by remember { mutableStateOf(RestoreMode.MERGE) }

    var showDriveBackupsDialog by remember { mutableStateOf(false) }
    var showSingleNoteExportDialog by remember { mutableStateOf(false) }
    var deleteLocalConfirmTarget by remember { mutableStateOf<BackupHistoryEntry?>(null) }
    var deleteDriveConfirmTarget by remember { mutableStateOf<DriveBackupFile?>(null) }

    fun showStatus(message: String, isError: Boolean = false) {
        statusBannerText = message
        statusBannerIsError = isError
    }

    fun prepareRestorePreview(bytes: ByteArray, fileName: String) {
        val previewResult = AuraBackupManager.inspectBackupBytes(bytes, fileName)
        previewResult.onSuccess { preview ->
            pendingRestore = PendingRestorePayload(bytes = bytes, fileName = fileName, preview = preview)
            restoreCategories = preview.availableCategories
            restoreMode = RestoreMode.MERGE
        }.onFailure { err ->
            showStatus(err.message ?: "Backup file is invalid or corrupted.", isError = true)
        }
    }

    // SAF CreateDocument launcher for Local Backup (saves .aura to user-chosen folder/provider)
    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(AuraArchiveCodec.MIME_TYPE_AURA)
    ) { uri: Uri? ->
        val bytes = pendingSafExportBytes
        val fileName = pendingSafExportName.ifBlank { "Aura_Backup.aura" }
        val counts = pendingSafExportPreviewCounts
        val remCount = pendingSafExportRemCount
        val sections = pendingSafExportSections
        pendingSafExportBytes = null
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult

        scope.launch {
            isBusy = true
            busyMessage = "Saving $fileName to device..."
            backupManager.writeBytesToUri(uri, bytes).onSuccess {
                val entry = BackupHistoryEntry(
                    fileName = fileName,
                    createdAtMs = System.currentTimeMillis(),
                    locationType = BackupLocationType.LOCAL_SAF,
                    locationLabel = "Device Storage",
                    uriOrPath = uri.toString(),
                    sizeBytes = bytes.size.toLong(),
                    sections = sections,
                    status = BackupHistoryEntry.STATUS_EXPORTED,
                    noteCount = counts?.first ?: 0,
                    customerCount = counts?.second ?: 0,
                    transactionCount = counts?.third ?: 0,
                    reminderCount = remCount
                )
                history = backupManager.historyStore.addEntry(entry)
                AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                showStatus("Saved $fileName (${formatBackupBytes(bytes.size.toLong())}) successfully.")
            }.onFailure { err ->
                showStatus(err.message ?: "Could not save backup file.", isError = true)
            }
            isBusy = false
            busyMessage = null
        }
    }

    // SAF OpenDocumentTree for selecting a preferred backup folder with persisted permission
    val pickFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            } catch (_: Exception) {
                // Provider may only allow temporary grant; still record URI label
            }
            backupManager.historyStore.saveLastSafTreeUri(treeUri.toString())
            lastSafFolderLabel = extractReadableUriLabel(treeUri.toString())
            showStatus("Preferred backup folder selected.")
        }
    }

    // SAF OpenDocument launcher for Restore / Import (.aura or legacy .json)
    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            busyMessage = "Validating backup file..."
            val name = queryDisplayName(context.contentResolver, uri) ?: "Selected_Backup.aura"
            backupManager.readBytesFromUri(uri).onSuccess { bytes ->
                prepareRestorePreview(bytes, name)
            }.onFailure { err ->
                showStatus(err.message ?: "Could not read selected backup file.", isError = true)
            }
            isBusy = false
            busyMessage = null
        }
    }

    fun launchLocalSafBackup() {
        if (selectedCategories.isEmpty()) {
            showStatus("Select at least one section to back up.", isError = true)
            return
        }
        scope.launch {
            isBusy = true
            busyMessage = "Preparing .aura archive..."
            try {
                val created = backupManager.createBackupArchiveFile(
                    selectedCategories = selectedCategories,
                    recordInHistory = true
                )
                history = backupManager.historyStore.loadHistory()
                val bytes = created.file.readBytes()
                pendingSafExportBytes = bytes
                pendingSafExportName = created.file.name
                pendingSafExportPreviewCounts = Triple(
                    created.manifest.noteCount,
                    created.manifest.customerCount,
                    created.manifest.transactionCount
                )
                pendingSafExportRemCount = created.manifest.reminderCount
                pendingSafExportSections = AuraBackupManager.buildSectionLabels(selectedCategories)
                saveDocumentLauncher.launch(created.file.name)
            } catch (e: Exception) {
                showStatus("Backup creation failed: ${e.message}", isError = true)
            }
            isBusy = false
            busyMessage = null
        }
    }

    fun createLocalHistoryBackup() {
        if (selectedCategories.isEmpty()) {
            showStatus("Select at least one section to back up.", isError = true)
            return
        }
        scope.launch {
            isBusy = true
            busyMessage = "Creating backup archive..."
            try {
                val created = backupManager.createBackupArchiveFile(selectedCategories = selectedCategories)
                history = backupManager.historyStore.loadHistory()
                AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                showStatus(
                    "Created ${created.file.name} (${formatBackupBytes(created.file.length())}) • " +
                        "${created.manifest.noteCount} notes, ${created.manifest.customerCount} customers, " +
                        "${created.manifest.transactionCount} entries."
                )
            } catch (e: Exception) {
                showStatus("Backup failed: ${e.message}", isError = true)
            }
            isBusy = false
            busyMessage = null
        }
    }

    fun uploadBackupToDrive(existingEntry: BackupHistoryEntry? = null) {
        if (!driveState.isConnected) {
            showStatus("Connect Google Drive first to upload backups directly.", isError = true)
            onOpenDriveSettings()
            return
        }
        scope.launch {
            isBusy = true
            uploadProgress = 0.05f
            busyMessage = "Preparing backup for Google Drive..."
            try {
                val targetFile: File
                val targetEntry: BackupHistoryEntry
                if (existingEntry != null) {
                    val f = File(existingEntry.uriOrPath)
                    if (!f.exists()) {
                        showStatus("Local backup file is missing.", isError = true)
                        isBusy = false
                        busyMessage = null
                        return@launch
                    }
                    targetFile = f
                    targetEntry = existingEntry
                } else {
                    if (selectedCategories.isEmpty()) {
                        showStatus("Select at least one section to back up.", isError = true)
                        isBusy = false
                        busyMessage = null
                        return@launch
                    }
                    val created = backupManager.createBackupArchiveFile(selectedCategories = selectedCategories)
                    targetFile = created.file
                    targetEntry = created.historyEntry
                    history = backupManager.historyStore.loadHistory()
                }

                val bytes = targetFile.readBytes()
                val uploadResult = driveClient.uploadBackupBytes(
                    fileName = targetFile.name,
                    content = bytes,
                    mimeType = AuraArchiveCodec.MIME_TYPE_AURA,
                    onProgress = { uploadProgress = it }
                )
                uploadResult.onSuccess { remote ->
                    history = backupManager.historyStore.updateEntry(
                        entryId = targetEntry.id,
                        status = BackupHistoryEntry.STATUS_UPLOADED,
                        driveFileId = remote.id,
                        locationLabel = "Local + Google Drive"
                    )
                    AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                    showStatus("Uploaded ${remote.name} to Google Drive.")
                }.onFailure { err ->
                    showStatus(err.message ?: "Google Drive upload failed.", isError = true)
                }
            } catch (e: Exception) {
                showStatus("Upload error: ${e.message}", isError = true)
            }
            uploadProgress = 0f
            isBusy = false
            busyMessage = null
        }
    }

    fun exportAndShareBackup() {
        if (selectedCategories.isEmpty()) {
            showStatus("Select at least one section to export.", isError = true)
            return
        }
        scope.launch {
            isBusy = true
            busyMessage = "Creating export archive..."
            try {
                val created = backupManager.createBackupArchiveFile(selectedCategories = selectedCategories)
                history = backupManager.historyStore.loadHistory()
                HisabShareHelper.shareFile(
                    context,
                    created.file,
                    AuraArchiveCodec.MIME_TYPE_AURA,
                    "Export Aura Player Backup (.aura)"
                )
                showStatus("Ready to share ${created.file.name}.")
            } catch (e: Exception) {
                showStatus("Export failed: ${e.message}", isError = true)
            }
            isBusy = false
            busyMessage = null
        }
    }

    LaunchedEffect(driveState.isConnected) {
        if (driveState.isConnected && driveState.backups.isEmpty()) {
            driveClient.listBackupFiles()
        }
    }

    BackHandler { onBack() }

    val nextSuggestedName = remember(selectedCategories) {
        if (selectedCategories.isEmpty()) "Select at least one section"
        else AuraArchiveCodec.formatBackupFileName(selectedCategories)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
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
            IconButton(
                onClick = {
                    AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                    onBack()
                },
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.textPrimary)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Backup & Restore",
                    color = palette.textPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Notebook & Hisab • Local Storage & Google Drive",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isBusy) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        color = palette.primaryAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        busyMessage ?: "Processing...",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                }
                if (uploadProgress > 0f) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { uploadProgress.coerceIn(0f, 1f) },
                        color = palette.primaryAccent,
                        trackColor = palette.surfaceElevated,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        statusBannerText?.let { banner ->
            val accent = if (statusBannerIsError) palette.error else palette.success
            Surface(
                color = accent.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (statusBannerIsError) Icons.Default.Warning else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        banner,
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { statusBannerText = null },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("OK", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Selective Backup Section Picker
            item(key = "section_picker") {
                Surface(
                    color = palette.cardBg,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            "Select Data to Back Up",
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "File name: $nextSuggestedName",
                            color = palette.primaryAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        // Quick Preset Buttons: Notebook Only / Hisab Only / Both
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuickPresetButton(
                                label = "Notebook Only",
                                selected = selectedCategories == setOf(BackupCategory.NOTEBOOK_NOTES),
                                onClick = { selectedCategories = setOf(BackupCategory.NOTEBOOK_NOTES) }
                            )
                            QuickPresetButton(
                                label = "Hisab Only",
                                selected = selectedCategories == setOf(
                                    BackupCategory.HISAB_CUSTOMERS,
                                    BackupCategory.HISAB_TRANSACTIONS,
                                    BackupCategory.HISAB_BALANCES_HISTORY
                                ),
                                onClick = {
                                    selectedCategories = setOf(
                                        BackupCategory.HISAB_CUSTOMERS,
                                        BackupCategory.HISAB_TRANSACTIONS,
                                        BackupCategory.HISAB_BALANCES_HISTORY
                                    )
                                }
                            )
                            QuickPresetButton(
                                label = "Both",
                                selected = selectedCategories == setOf(
                                    BackupCategory.NOTEBOOK_NOTES,
                                    BackupCategory.HISAB_CUSTOMERS,
                                    BackupCategory.HISAB_TRANSACTIONS,
                                    BackupCategory.HISAB_BALANCES_HISTORY
                                ),
                                onClick = {
                                    selectedCategories = setOf(
                                        BackupCategory.NOTEBOOK_NOTES,
                                        BackupCategory.HISAB_CUSTOMERS,
                                        BackupCategory.HISAB_TRANSACTIONS,
                                        BackupCategory.HISAB_BALANCES_HISTORY
                                    )
                                }
                            )
                            QuickPresetButton(
                                label = "Everything",
                                selected = selectedCategories.size == BackupCategory.entries.size,
                                onClick = { selectedCategories = BackupCategory.entries.toSet() }
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = palette.divider)
                        Spacer(modifier = Modifier.height(6.dp))

                        BackupCategory.entries.forEach { category ->
                            val checked = category in selectedCategories
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        selectedCategories = if (checked) {
                                            selectedCategories - category
                                        } else {
                                            selectedCategories + category
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedCategories = if (isChecked) {
                                            selectedCategories + category
                                        } else {
                                            selectedCategories - category
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = palette.primaryAccent,
                                        uncheckedColor = palette.textTertiary,
                                        checkmarkColor = palette.onAccent
                                    )
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        category.label,
                                        color = palette.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        category.description,
                                        color = palette.textSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Core Actions Grid (Create, Restore, Local, Drive, Export, Import)
            item(key = "actions_card") {
                Surface(
                    color = palette.cardBg,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Backup & Restore Actions",
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { createLocalHistoryBackup() },
                                enabled = !isBusy,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.primaryAccent,
                                    contentColor = palette.onAccent
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(46.dp)
                            ) {
                                Icon(Icons.Default.Backup, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Create Backup", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    openDocumentLauncher.launch(arrayOf("application/octet-stream", "application/zip", "application/json", "*/*"))
                                },
                                enabled = !isBusy,
                                border = BorderStroke(1.dp, palette.primaryAccent.copy(alpha = 0.6f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(46.dp)
                            ) {
                                Icon(Icons.Default.Restore, null, tint = palette.primaryAccent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Restore Backup", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }

                        ActionListRow(
                            icon = Icons.Default.Save,
                            title = "Local Backup (Save to Device / Folder)",
                            subtitle = lastSafFolderLabel?.let { "Last folder: $it" } ?: "Save .aura file using Android storage picker",
                            accent = palette.primaryAccent,
                            enabled = !isBusy,
                            onClick = { launchLocalSafBackup() }
                        )

                        ActionListRow(
                            icon = Icons.Default.FolderOpen,
                            title = "Choose Preferred Backup Folder",
                            subtitle = lastSafFolderLabel ?: "Select a folder with persistent SAF access",
                            accent = palette.secondaryAccent,
                            enabled = !isBusy,
                            onClick = { pickFolderLauncher.launch(null) }
                        )

                        ActionListRow(
                            icon = Icons.Default.CloudUpload,
                            title = "Upload to Google Drive",
                            subtitle = if (driveState.isConnected) {
                                "Connected: ${driveState.accountEmail ?: "Google Drive"}"
                            } else {
                                "Tap to connect Google Drive (OAuth 2.0 + PKCE)"
                            },
                            accent = if (driveState.isConnected) palette.success else palette.primaryAccent,
                            enabled = !isBusy,
                            onClick = { uploadBackupToDrive(null) }
                        )

                        ActionListRow(
                            icon = Icons.Default.CloudDownload,
                            title = "Download from Google Drive",
                            subtitle = if (driveState.isConnected) {
                                "${driveState.backups.size} cloud backup(s) available"
                            } else {
                                "Connect Drive or pick via Files app"
                            },
                            accent = palette.secondaryAccent,
                            enabled = !isBusy,
                            onClick = {
                                if (driveState.isConnected) {
                                    showDriveBackupsDialog = true
                                    scope.launch { driveClient.listBackupFiles() }
                                } else {
                                    onOpenDriveSettings()
                                }
                            }
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { exportAndShareBackup() },
                                enabled = !isBusy,
                                border = BorderStroke(1.dp, palette.borderSubtle),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(44.dp)
                            ) {
                                Icon(Icons.Default.FileUpload, null, tint = palette.textPrimary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export Data", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = {
                                    openDocumentLauncher.launch(arrayOf("application/octet-stream", "application/zip", "application/json", "*/*"))
                                },
                                enabled = !isBusy,
                                border = BorderStroke(1.dp, palette.borderSubtle),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(44.dp)
                            ) {
                                Icon(Icons.Default.FileDownload, null, tint = palette.textPrimary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Import Data", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        ActionListRow(
                            icon = Icons.AutoMirrored.Filled.Notes,
                            title = "Export Individual Note",
                            subtitle = "${notes.size} note(s) available • Named with title & date",
                            accent = palette.primaryAccent,
                            enabled = !isBusy && notes.isNotEmpty(),
                            onClick = { showSingleNoteExportDialog = true }
                        )
                    }
                }
            }

            // 3. Google Drive Account Quick Status
            item(key = "drive_link_card") {
                Surface(
                    color = palette.cardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDriveSettings() }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (driveState.isConnected) Icons.Default.CloudDone else Icons.Default.CloudQueue,
                            contentDescription = null,
                            tint = if (driveState.isConnected) palette.success else palette.primaryAccent,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (driveState.isConnected) "Google Drive Connected" else "Google Drive Account Setup",
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                if (driveState.isConnected) {
                                    "Private appDataFolder • Manual uploads only"
                                } else {
                                    "Configure OAuth 2.0 to enable direct cloud backups"
                                },
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Text(
                            "Open",
                            color = palette.primaryAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 4. Backup History Header
            item(key = "history_header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.History, null, tint = palette.primaryAccent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Backup History (${history.size})",
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (history.isEmpty()) {
                item(key = "history_empty") {
                    Surface(
                        color = palette.cardBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Default.Security, null, tint = palette.textTertiary, modifier = Modifier.size(28.dp))
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "No backups created yet",
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Tap Create Backup above to save your Notebook and Hisab safely.",
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            } else {
                items(history, key = { it.id }) { entry ->
                    BackupHistoryCard(
                        entry = entry,
                        enabled = !isBusy,
                        onRestore = {
                            scope.launch {
                                isBusy = true
                                busyMessage = "Reading ${entry.fileName}..."
                                val bytesResult = when (entry.locationType) {
                                    BackupLocationType.LOCAL_APP -> runCatching {
                                        val f = File(entry.uriOrPath)
                                        if (!f.exists()) error("Backup file no longer exists on device.")
                                        f.readBytes()
                                    }
                                    BackupLocationType.LOCAL_SAF -> backupManager.readBytesFromUri(Uri.parse(entry.uriOrPath))
                                    BackupLocationType.GOOGLE_DRIVE -> {
                                        val id = entry.driveFileId
                                        if (id.isNullOrBlank()) Result.failure(IllegalStateException("Missing Drive file ID."))
                                        else driveClient.downloadBackupBytes(id)
                                    }
                                }
                                bytesResult.onSuccess { bytes ->
                                    prepareRestorePreview(bytes, entry.fileName)
                                }.onFailure { err ->
                                    showStatus(err.message ?: "Unable to read backup.", isError = true)
                                }
                                isBusy = false
                                busyMessage = null
                            }
                        },
                        onShare = {
                            val file = File(entry.uriOrPath)
                            if (entry.locationType == BackupLocationType.LOCAL_APP && file.exists()) {
                                HisabShareHelper.shareFile(
                                    context,
                                    file,
                                    AuraArchiveCodec.MIME_TYPE_AURA,
                                    "Share ${entry.fileName}"
                                )
                            } else {
                                showStatus("Share is available for backups stored in Local History.", isError = true)
                            }
                        },
                        onUpload = {
                            if (entry.locationType == BackupLocationType.LOCAL_APP) {
                                uploadBackupToDrive(entry)
                            } else {
                                showStatus("Only local archive backups can be uploaded directly.", isError = true)
                            }
                        },
                        onDelete = { deleteLocalConfirmTarget = entry }
                    )
                }
            }
        }
    }

    // Single Note Export Dialog
    if (showSingleNoteExportDialog) {
        AlertDialog(
            onDismissRequest = { showSingleNoteExportDialog = false },
            containerColor = palette.surfaceElevated,
            titleContentColor = palette.textPrimary,
            title = { Text("Export Individual Note", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Each note is exported as a verified .aura file named with its title and original date.",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                    notes.forEach { note: NoteItem ->
                        Surface(
                            color = palette.cardBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showSingleNoteExportDialog = false
                                    scope.launch {
                                        isBusy = true
                                        busyMessage = "Exporting note..."
                                        try {
                                            val created = backupManager.exportSingleNoteArchiveFile(note)
                                            history = backupManager.historyStore.loadHistory()
                                            HisabShareHelper.shareFile(
                                                context,
                                                created.file,
                                                AuraArchiveCodec.MIME_TYPE_AURA,
                                                "Export Note: ${note.title.ifBlank { "Untitled" }}"
                                            )
                                            showStatus("Exported ${created.file.name}.")
                                        } catch (e: Exception) {
                                            showStatus("Could not export note: ${e.message}", isError = true)
                                        }
                                        isBusy = false
                                        busyMessage = null
                                    }
                                }
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    note.title.ifBlank { "Untitled Note" },
                                    color = palette.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    formatDisplayDateTime(note.createdAt),
                                    color = palette.textSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSingleNoteExportDialog = false }) {
                    Text("Close", color = palette.primaryAccent)
                }
            }
        )
    }

    // Google Drive Backups Picker Dialog
    if (showDriveBackupsDialog) {
        AlertDialog(
            onDismissRequest = { showDriveBackupsDialog = false },
            containerColor = palette.surfaceElevated,
            titleContentColor = palette.textPrimary,
            title = { Text("Google Drive Backups", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (driveState.isBusy) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = palette.primaryAccent, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Refreshing Drive list...", color = palette.textSecondary, fontSize = 12.sp)
                        }
                    }
                    if (driveState.backups.isEmpty() && !driveState.isBusy) {
                        Text(
                            "No backups found in your Google Drive app folder yet.",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                    } else {
                        driveState.backups.forEach { file ->
                            Surface(
                                color = palette.cardBg,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, palette.borderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        file.name,
                                        color = palette.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${formatBackupBytes(file.sizeBytes)} • ${file.modifiedTime.take(19).replace('T', ' ')}",
                                        color = palette.textSecondary,
                                        fontSize = 11.sp
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                showDriveBackupsDialog = false
                                                scope.launch {
                                                    isBusy = true
                                                    busyMessage = "Downloading ${file.name}..."
                                                    driveClient.downloadBackupBytes(file.id).onSuccess { bytes ->
                                                        prepareRestorePreview(bytes, file.name)
                                                    }.onFailure { err ->
                                                        showStatus(err.message ?: "Download failed.", isError = true)
                                                    }
                                                    isBusy = false
                                                    busyMessage = null
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = palette.primaryAccent,
                                                contentColor = palette.onAccent
                                            ),
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                        ) {
                                            Text("Restore", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                        TextButton(onClick = { deleteDriveConfirmTarget = file }) {
                                            Text("Delete", color = palette.error, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDriveBackupsDialog = false }) {
                    Text("Close", color = palette.primaryAccent)
                }
            }
        )
    }

    // Pre-Restore Confirmation Preview Dialog (with Merge vs Replace selector & integrity badge)
    pendingRestore?.let { payload ->
        val p = payload.preview
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            containerColor = palette.surfaceElevated,
            titleContentColor = palette.textPrimary,
            title = { Text("Confirm Backup Restore", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        payload.fileName,
                        color = palette.primaryAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        buildString {
                            if (p.createdAtMs > 0L) append("Date: ${formatDisplayDateTime(p.createdAtMs)}\n")
                            append("Format: ${if (p.isZipArchive) "Aura Archive v${p.formatVersion}" else "Legacy JSON v${p.formatVersion}"}\n")
                            append("Integrity: ${if (p.integrityVerified) "SHA-256 Verified" else "Legacy JSON (parsed)"}")
                        },
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                    Surface(
                        color = palette.cardBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Notes: ${p.noteCount}", color = palette.textPrimary, fontSize = 12.sp)
                            Text("Hisab Customers: ${p.customerCount}", color = palette.textPrimary, fontSize = 12.sp)
                            Text("Hisab Transactions: ${p.transactionCount}", color = palette.textPrimary, fontSize = 12.sp)
                            if (p.reminderCount > 0) {
                                Text("Reminders: ${p.reminderCount}", color = palette.textPrimary, fontSize = 12.sp)
                            }
                            if (p.otherItemsCount > 0) {
                                Text("Playlists & Labels: ${p.otherItemsCount}", color = palette.textPrimary, fontSize = 12.sp)
                            }
                            if (p.hasSettings) {
                                Text("App Settings: Included", color = palette.textPrimary, fontSize = 12.sp)
                            }
                        }
                    }

                    Text("Sections to Restore", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    p.availableCategories.forEach { cat ->
                        val checked = cat in restoreCategories
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    restoreCategories = if (checked) restoreCategories - cat else restoreCategories + cat
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    restoreCategories = if (isChecked) restoreCategories + cat else restoreCategories - cat
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = palette.primaryAccent,
                                    checkmarkColor = palette.onAccent
                                )
                            )
                            Text(cat.label, color = palette.textPrimary, fontSize = 12.sp)
                        }
                    }

                    Text("Restore Mode", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    RestoreMode.entries.forEach { mode ->
                        val selected = restoreMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    1.dp,
                                    if (selected) palette.primaryAccent else palette.borderSubtle,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { restoreMode = mode }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (selected) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (selected) palette.primaryAccent else palette.textTertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(mode.label, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(mode.description, color = palette.textSecondary, fontSize = 10.sp)
                            }
                        }
                    }

                    Text(
                        "Safety backup: Your current Notebook & Hisab data is backed up automatically before restoring.",
                        color = palette.success,
                        fontSize = 11.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toRestore = payload
                        val cats = restoreCategories
                        val mode = restoreMode
                        pendingRestore = null
                        scope.launch {
                            isBusy = true
                            busyMessage = "Creating safety backup & restoring..."
                            backupManager.restoreFromBackupBytes(toRestore.bytes, cats, mode).onSuccess { summary ->
                                AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                val dupText = if (summary.skippedDuplicates > 0) {
                                    " (${summary.skippedDuplicates} duplicates skipped)"
                                } else ""
                                showStatus(
                                    "Restored (${mode.label}): ${summary.restoredNotes} notes, " +
                                        "${summary.restoredCustomers} customers, ${summary.restoredTransactions} entries$dupText."
                                )
                            }.onFailure { err ->
                                showStatus(err.message ?: "Restore failed safely with no data lost.", isError = true)
                            }
                            isBusy = false
                            busyMessage = null
                        }
                    },
                    enabled = restoreCategories.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (restoreMode == RestoreMode.REPLACE) palette.error else palette.primaryAccent,
                        contentColor = Color.White
                    )
                ) {
                    Text(if (restoreMode == RestoreMode.REPLACE) "Replace & Restore" else "Merge & Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }

    // Delete Local Backup Confirmation Dialog
    deleteLocalConfirmTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteLocalConfirmTarget = null },
            containerColor = palette.surfaceElevated,
            titleContentColor = palette.textPrimary,
            title = { Text("Delete Backup?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove \"${entry.fileName}\" from Backup History? This deletes the local archive copy if stored inside Aura Player.",
                    color = palette.textSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        history = backupManager.historyStore.removeEntry(entry.id, deleteLocalFile = true)
                        deleteLocalConfirmTarget = null
                        showStatus("Deleted ${entry.fileName}.")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.error, contentColor = Color.White)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteLocalConfirmTarget = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }

    // Delete Google Drive Backup Confirmation Dialog
    deleteDriveConfirmTarget?.let { file ->
        AlertDialog(
            onDismissRequest = { deleteDriveConfirmTarget = null },
            containerColor = palette.surfaceElevated,
            titleContentColor = palette.textPrimary,
            title = { Text("Delete Cloud Backup?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Permanently delete \"${file.name}\" from Google Drive?",
                    color = palette.textSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteDriveConfirmTarget = null
                        scope.launch {
                            isBusy = true
                            busyMessage = "Deleting from Google Drive..."
                            driveClient.deleteBackupFile(file.id).onSuccess {
                                showStatus("Deleted ${file.name} from Google Drive.")
                            }.onFailure { err ->
                                showStatus(err.message ?: "Could not delete Drive backup.", isError = true)
                            }
                            isBusy = false
                            busyMessage = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.error, contentColor = Color.White)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteDriveConfirmTarget = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun QuickPresetButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalAuraPalette.current
    Surface(
        color = if (selected) palette.primaryAccent.copy(alpha = 0.2f) else palette.surfaceElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) palette.primaryAccent else palette.borderSubtle),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            label,
            color = if (selected) palette.primaryAccent else palette.textPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun ActionListRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalAuraPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = if (enabled) accent else palette.textTertiary, modifier = Modifier.size(18.dp))
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                color = if (enabled) palette.textPrimary else palette.textTertiary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                color = palette.textSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BackupHistoryCard(
    entry: BackupHistoryEntry,
    enabled: Boolean,
    onRestore: () -> Unit,
    onShare: () -> Unit,
    onUpload: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalAuraPalette.current
    Surface(
        color = palette.cardBg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, palette.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.fileName,
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    entry.status,
                    color = if (entry.status.contains("Uploaded", ignoreCase = true)) palette.success else palette.primaryAccent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "${formatDisplayDateTime(entry.createdAtMs)} • ${entry.locationLabel} • ${formatBackupBytes(entry.sizeBytes)}",
                color = palette.textSecondary,
                fontSize = 11.sp
            )
            if (entry.sections.isNotEmpty() || entry.noteCount > 0 || entry.customerCount > 0 || entry.transactionCount > 0) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    buildString {
                        if (entry.sections.isNotEmpty()) append(entry.sections.joinToString(", "))
                        val parts = buildList {
                            if (entry.noteCount > 0) add("${entry.noteCount} notes")
                            if (entry.customerCount > 0) add("${entry.customerCount} customers")
                            if (entry.transactionCount > 0) add("${entry.transactionCount} entries")
                        }
                        if (parts.isNotEmpty()) {
                            if (isNotEmpty()) append(" • ")
                            append(parts.joinToString(", "))
                        }
                    },
                    color = palette.textTertiary,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = onRestore,
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Icon(Icons.Default.Restore, null, tint = palette.primaryAccent, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Restore", color = palette.primaryAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                if (entry.locationType == BackupLocationType.LOCAL_APP) {
                    TextButton(
                        onClick = onShare,
                        enabled = enabled,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Default.Share, null, tint = palette.textPrimary, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Share", color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        onClick = onUpload,
                        enabled = enabled,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Default.CloudUpload, null, tint = palette.secondaryAccent, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Drive", color = palette.secondaryAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = onDelete,
                    enabled = enabled,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete backup", tint = palette.error, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

private fun formatDisplayDateTime(ms: Long): String {
    if (ms <= 0L) return "Unknown date"
    return SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date(ms))
}

private fun formatBackupBytes(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}

private fun queryDisplayName(contentResolver: android.content.ContentResolver, uri: Uri): String? {
    return try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else null
        }
    } catch (_: Exception) {
        null
    }
}

private fun extractReadableUriLabel(uriString: String): String {
    return try {
        Uri.parse(uriString).lastPathSegment?.substringAfter(':')?.ifBlank { uriString } ?: uriString
    } catch (_: Exception) {
        uriString
    }
}

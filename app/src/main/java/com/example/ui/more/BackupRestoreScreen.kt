package com.example.ui.more

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.AuraUiSettings
import com.example.data.repository.AuraRepository
import com.example.drive.AuraArchiveCodec
import com.example.drive.AuraBackupManager
import com.example.drive.BackupCategory
import com.example.drive.BackupHistoryEntry
import com.example.drive.BackupPreviewInfo
import com.example.drive.RestoreMode
import com.example.hisab.HisabShareHelper
import com.example.ui.theme.CyanNeon
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.RoseNeon
import com.example.util.AuraHaptics
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val HISAB_CATEGORIES = setOf(
    BackupCategory.HISAB_CUSTOMERS,
    BackupCategory.HISAB_TRANSACTIONS,
    BackupCategory.HISAB_BALANCES_HISTORY
)

private val NOTES_CATEGORIES = setOf(
    BackupCategory.NOTEBOOK_NOTES
)

private val BOTH_CATEGORIES = HISAB_CATEGORIES + NOTES_CATEGORIES

/**
 * Simplified 100% Local Backup & Restore screen supporting strictly:
 *  - Card 1: My Hisab (`My_Hisab_YYYY-MM-DD_HH-mm-ss.aura`)
 *  - Card 2: My Notes (`My_Notes_YYYY-MM-DD_HH-mm-ss.aura`)
 *  - Combined Bar: Backup Both / Restore Both (`Aura_Complete_Backup_YYYY-MM-DD_HH-mm-ss.aura`)
 *  - Backup History (local device only)
 *
 * Uses Android Storage Access Framework (SAF) — zero cloud accounts or storage permissions required.
 */
@Composable
fun BackupRestoreScreen(
    repository: AuraRepository,
    backupManager: AuraBackupManager,
    uiSettings: AuraUiSettings,
    onOpenGoogleDrive: (() -> Unit)? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val palette = LocalAuraPalette.current

    var isBusy by remember { mutableStateOf(false) }
    var busyMessage by remember { mutableStateOf("") }
    var statusBanner by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var historyEntries by remember { mutableStateOf<List<BackupHistoryEntry>>(emptyList()) }

    var pendingSaveCategories by remember { mutableStateOf<Set<BackupCategory>>(BOTH_CATEGORIES) }
    var pendingRestoreExpectedLabel by remember { mutableStateOf<String?>(null) }
    var deleteHistoryTarget by remember { mutableStateOf<BackupHistoryEntry?>(null) }

    // Pre-restore verification & confirmation dialog state
    var pendingRestoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingRestorePreview by remember { mutableStateOf<BackupPreviewInfo?>(null) }
    var restoreHisabChecked by remember { mutableStateOf(true) }
    var restoreNotesChecked by remember { mutableStateOf(true) }
    var selectedRestoreMode by remember { mutableStateOf(RestoreMode.MERGE) }

    // Live record counts
    var noteCount by remember { mutableStateOf(0) }
    var customerCount by remember { mutableStateOf(0) }
    var txCount by remember { mutableStateOf(0) }

    fun reloadSummaryAndHistory() {
        scope.launch {
            historyEntries = backupManager.historyStore.loadHistory()
            val stats = repository.getLocalStorageSummary()
            noteCount = stats.noteCount
            customerCount = stats.customerCount
            txCount = stats.transactionCount
        }
    }

    LaunchedEffect(Unit) { reloadSummaryAndHistory() }

    fun resolveDisplayName(uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: (uri.lastPathSegment?.substringAfterLast('/') ?: "backup.aura")
    }

    fun prepareRestorePreview(bytes: ByteArray, fileName: String) {
        val inspect = AuraBackupManager.inspectBackupBytes(bytes, fileName)
        inspect.onSuccess { info ->
            val hasHisab = info.availableCategories.any { it in HISAB_CATEGORIES }
            val hasNotes = BackupCategory.NOTEBOOK_NOTES in info.availableCategories
            if (!hasHisab && !hasNotes) {
                statusBanner = "This backup does not contain My Hisab or My Notes records." to false
                return@onSuccess
            }
            pendingRestoreBytes = bytes
            pendingRestorePreview = info
            restoreHisabChecked = hasHisab
            restoreNotesChecked = hasNotes
            selectedRestoreMode = RestoreMode.MERGE
        }.onFailure { err ->
            statusBanner = (err.message ?: "Selected file is not a valid .aura backup.") to false
        }
    }

    // SAF Save Backup launcher
    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(AuraArchiveCodec.MIME_TYPE_AURA)
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val categories = pendingSaveCategories
        scope.launch {
            isBusy = true
            busyMessage = "Creating local backup…"
            runCatching {
                val created = backupManager.createBackupArchiveFile(
                    selectedCategories = categories,
                    recordInHistory = true
                )
                val bytes = created.file.readBytes()
                backupManager.writeBytesToUri(uri, bytes).getOrThrow()
                created.file.name
            }.onSuccess { savedName ->
                AuraHaptics.performConfirmAction(view, context, uiSettings.hapticFeedbackEnabled)
                statusBanner = "Backup saved: $savedName" to true
                Toast.makeText(context, "Backup saved successfully", Toast.LENGTH_SHORT).show()
                reloadSummaryAndHistory()
            }.onFailure { err ->
                statusBanner = "Backup failed: ${err.message ?: "unknown error"}" to false
            }
            isBusy = false
            busyMessage = ""
        }
    }

    // SAF Open Backup launcher
    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            busyMessage = "Verifying backup file…"
            val fileName = resolveDisplayName(uri)
            val bytesRes = backupManager.readBytesFromUri(uri)
            bytesRes.onSuccess { bytes ->
                prepareRestorePreview(bytes, fileName)
            }.onFailure { err ->
                statusBanner = (err.message ?: "Failed to read backup file.") to false
            }
            isBusy = false
            busyMessage = ""
        }
    }

    fun startCreateLocalBackup(categories: Set<BackupCategory>) {
        pendingSaveCategories = categories
        val fileName = AuraArchiveCodec.formatBackupFileName(categories)
        createDocumentLauncher.launch(fileName)
    }

    fun startExportShare(categories: Set<BackupCategory>, title: String) {
        scope.launch {
            isBusy = true
            busyMessage = "Preparing export file…"
            runCatching {
                val created = backupManager.createBackupArchiveFile(
                    selectedCategories = categories,
                    recordInHistory = true
                )
                created.file
            }.onSuccess { file ->
                AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                statusBanner = "Export ready: ${file.name}" to true
                reloadSummaryAndHistory()
                HisabShareHelper.shareFile(
                    context = context,
                    file = file,
                    mimeType = AuraArchiveCodec.MIME_TYPE_AURA,
                    chooserTitle = title
                )
            }.onFailure { err ->
                statusBanner = "Export failed: ${err.message ?: "unknown error"}" to false
            }
            isBusy = false
            busyMessage = ""
        }
    }

    fun startRestorePicker(expectedLabel: String?) {
        pendingRestoreExpectedLabel = expectedLabel
        openDocumentLauncher.launch(arrayOf("*/*"))
    }

    MoreDetailScaffold(
        title = "Local Backup & Restore",
        subtitle = "My Hisab & My Notes • Device storage only (.aura)",
        onBack = onBack
    ) {
        if (isBusy) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.primaryAccent.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = palette.primaryAccent,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(busyMessage.ifBlank { "Working…" }, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        statusBanner?.let { (message, isSuccess) ->
            val accent = if (isSuccess) EmeraldNeon else RoseNeon
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isSuccess) Icons.Default.CheckCircle else Icons.Default.Shield,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(message, color = palette.textPrimary, fontSize = 12.sp)
                    }
                    TextButton(onClick = { statusBanner = null }) {
                        Text("OK", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (onOpenGoogleDrive != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.surfaceElevated.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, CyanNeon.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenGoogleDrive)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Backup, contentDescription = null, tint = CyanNeon, modifier = Modifier.size(20.dp))
                        Column {
                            Text(
                                text = "Google Drive Cloud Backup",
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Notebook & My Hisab only • Verified byte-size uploads",
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Text("Open", color = CyanNeon, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Offline Safety Notice
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.surfaceElevated.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, palette.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = EmeraldNeon, modifier = Modifier.size(20.dp))
                Text(
                    text = "Backups stay completely offline on your device as integrity-checked .aura files. An automatic safety backup is always saved before restoring.",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }
        }

        // CARD 1: MY HISAB
        LocalBackupCategoryCard(
            icon = Icons.Default.AccountBalanceWallet,
            title = "My Hisab",
            subtitle = "$customerCount customers • $txCount transactions • reminders & reference codes",
            accent = EmeraldNeon,
            enabled = !isBusy,
            onCreateBackup = { startCreateLocalBackup(HISAB_CATEGORIES) },
            onExportFile = { startExportShare(HISAB_CATEGORIES, "Export My Hisab Backup") },
            onRestoreBackup = { startRestorePicker("My Hisab") }
        )

        // CARD 2: MY NOTES
        LocalBackupCategoryCard(
            icon = Icons.AutoMirrored.Filled.Notes,
            title = "My Notes",
            subtitle = "$noteCount saved notes • titles, exact text, timestamps & pinned states",
            accent = CyanNeon,
            enabled = !isBusy,
            onCreateBackup = { startCreateLocalBackup(NOTES_CATEGORIES) },
            onExportFile = { startExportShare(NOTES_CATEGORIES, "Export My Notes Backup") },
            onRestoreBackup = { startRestorePicker("My Notes") }
        )

        // COMBINED BAR: BACKUP BOTH / RESTORE BOTH
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = palette.surfaceElevated,
            border = BorderStroke(1.dp, palette.primaryAccent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Backup, contentDescription = null, tint = palette.primaryAccent, modifier = Modifier.size(20.dp))
                    Column {
                        Text(
                            text = "Complete Local Backup",
                            color = palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Save or restore both My Hisab and My Notes together",
                            color = palette.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        enabled = !isBusy,
                        onClick = { startCreateLocalBackup(BOTH_CATEGORIES) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primaryAccent,
                            contentColor = palette.onAccent
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Backup Both", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = { startRestorePicker(null) },
                        border = BorderStroke(1.dp, palette.primaryAccent.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, tint = palette.primaryAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restore Both", color = palette.primaryAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // BACKUP HISTORY (Local Only)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.History, contentDescription = null, tint = palette.primaryAccent, modifier = Modifier.size(18.dp))
            Text(
                text = "Local Backup History (${historyEntries.size})",
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (historyEntries.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.surfaceElevated.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, palette.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "No backups created yet. Tap Create Backup on My Hisab, My Notes, or Backup Both above.",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                historyEntries.forEach { entry ->
                    val fileExists = File(entry.uriOrPath).exists()
                    val dateStr = remember(entry.createdAtMs) {
                        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date(entry.createdAtMs))
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.fileName,
                                        color = palette.textPrimary,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$dateStr • ${entry.sizeBytes / 1024} KB",
                                        color = palette.textTertiary,
                                        fontSize = 10.sp
                                    )
                                }
                                Row {
                                    if (fileExists) {
                                        IconButton(
                                            enabled = !isBusy,
                                            onClick = {
                                                scope.launch {
                                                    runCatching { File(entry.uriOrPath).readBytes() }
                                                        .onSuccess { prepareRestorePreview(it, entry.fileName) }
                                                        .onFailure { statusBanner = "Could not open backup file." to false }
                                                }
                                            },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(Icons.Default.Restore, contentDescription = "Restore", tint = EmeraldNeon, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(
                                            onClick = {
                                                HisabShareHelper.shareFile(
                                                    context = context,
                                                    file = File(entry.uriOrPath),
                                                    mimeType = AuraArchiveCodec.MIME_TYPE_AURA,
                                                    chooserTitle = "Share ${entry.fileName}"
                                                )
                                            },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(Icons.Default.Share, contentDescription = "Share", tint = palette.primaryAccent, modifier = Modifier.size(17.dp))
                                        }
                                    }
                                    IconButton(
                                        onClick = { deleteHistoryTarget = entry },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = RoseNeon, modifier = Modifier.size(17.dp))
                                    }
                                }
                            }
                            Text(
                                text = "Notes: ${entry.noteCount} • Customers: ${entry.customerCount} • Entries: ${entry.transactionCount}",
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }

    // PRE-RESTORE CONFIRMATION DIALOG
    pendingRestorePreview?.let { preview ->
        val hasHisab = preview.availableCategories.any { it in HISAB_CATEGORIES }
        val hasNotes = BackupCategory.NOTEBOOK_NOTES in preview.availableCategories
        val formattedDate = remember(preview.createdAtMs) {
            if (preview.createdAtMs > 0L) {
                SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date(preview.createdAtMs))
            } else {
                "Unknown date"
            }
        }
        val canConfirm = (hasHisab && restoreHisabChecked) || (hasNotes && restoreNotesChecked)

        AlertDialog(
            onDismissRequest = {
                pendingRestorePreview = null
                pendingRestoreBytes = null
            },
            containerColor = palette.surfaceElevated,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Restore, contentDescription = null, tint = palette.primaryAccent)
                    Text("Confirm Restore", color = palette.textPrimary, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = preview.fileName.ifBlank { "Selected Backup" },
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Backup Date: $formattedDate",
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                    if (preview.integrityVerified) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.Verified, contentDescription = null, tint = EmeraldNeon, modifier = Modifier.size(14.dp))
                            Text("SHA-256 checksum verified (.aura v${preview.formatVersion})", color = EmeraldNeon, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    HorizontalDivider(color = palette.borderSubtle)

                    if (hasHisab) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { restoreHisabChecked = !restoreHisabChecked }
                        ) {
                            Checkbox(
                                checked = restoreHisabChecked,
                                onCheckedChange = { restoreHisabChecked = it },
                                colors = CheckboxDefaults.colors(checkedColor = EmeraldNeon)
                            )
                            Column {
                                Text("My Hisab", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${preview.customerCount} customers • ${preview.transactionCount} entries • ${preview.reminderCount} reminders",
                                    color = palette.textSecondary,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }

                    if (hasNotes) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { restoreNotesChecked = !restoreNotesChecked }
                        ) {
                            Checkbox(
                                checked = restoreNotesChecked,
                                onCheckedChange = { restoreNotesChecked = it },
                                colors = CheckboxDefaults.colors(checkedColor = CyanNeon)
                            )
                            Column {
                                Text("My Notes", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("${preview.noteCount} saved notes", color = palette.textSecondary, fontSize = 10.sp)
                            }
                        }
                    }

                    HorizontalDivider(color = palette.borderSubtle)

                    Text("Restore Mode", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                                colors = RadioButtonDefaults.colors(selectedColor = palette.primaryAccent)
                            )
                            Column {
                                Text(mode.label, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(mode.description, color = palette.textTertiary, fontSize = 10.sp, lineHeight = 14.sp)
                            }
                        }
                    }

                    Text(
                        text = "Safety backup of your current data will be saved automatically before restoring.",
                        color = EmeraldNeon,
                        fontSize = 10.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = canConfirm,
                    onClick = {
                        val rawBytes = pendingRestoreBytes ?: return@Button
                        val chosenCategories = buildSet {
                            if (hasHisab && restoreHisabChecked) addAll(HISAB_CATEGORIES.intersect(preview.availableCategories))
                            if (hasNotes && restoreNotesChecked) add(BackupCategory.NOTEBOOK_NOTES)
                        }
                        val chosenMode = selectedRestoreMode
                        pendingRestorePreview = null
                        pendingRestoreBytes = null
                        scope.launch {
                            isBusy = true
                            busyMessage = "Restoring safely…"
                            backupManager.restoreFromBackupBytes(rawBytes, chosenCategories, chosenMode)
                                .onSuccess { summary ->
                                    AuraHaptics.performConfirmAction(view, context, uiSettings.hapticFeedbackEnabled)
                                    val skippedNote = if (summary.skippedDuplicates > 0) {
                                        " • ${summary.skippedDuplicates} duplicates skipped"
                                    } else ""
                                    statusBanner = ("Restored ${summary.restoredNotes} notes, ${summary.restoredCustomers} customers, " +
                                        "${summary.restoredTransactions} transactions$skippedNote") to true
                                    reloadSummaryAndHistory()
                                }
                                .onFailure { err ->
                                    statusBanner = (err.message ?: "Restore failed and rolled back safely.") to false
                                }
                            isBusy = false
                            busyMessage = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selectedRestoreMode == RestoreMode.REPLACE) RoseNeon else palette.primaryAccent,
                        contentColor = if (selectedRestoreMode == RestoreMode.REPLACE) Color.White else palette.onAccent
                    )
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

    // DELETE BACKUP CONFIRMATION DIALOG
    deleteHistoryTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteHistoryTarget = null },
            containerColor = palette.surfaceElevated,
            title = { Text("Delete Local Backup?", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove \"${target.fileName}\" from Backup History and delete the local file? Your active My Hisab and My Notes data will NOT be affected.",
                    color = palette.textSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteHistoryTarget = null
                        scope.launch {
                            backupManager.historyStore.removeEntry(target.id, deleteLocalFile = true)
                            reloadSummaryAndHistory()
                            statusBanner = "Deleted backup ${target.fileName}" to true
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseNeon, contentColor = Color.White)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteHistoryTarget = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun LocalBackupCategoryCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    enabled: Boolean,
    onCreateBackup: () -> Unit,
    onExportFile: () -> Unit,
    onRestoreBackup: () -> Unit
) {
    val palette = LocalAuraPalette.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text(subtitle, color = palette.textSecondary, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    enabled = enabled,
                    onClick = onCreateBackup,
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF061116)),
                    shape = RoundedCornerShape(11.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Create Backup", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                OutlinedButton(
                    enabled = enabled,
                    onClick = onExportFile,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(11.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Export File", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }

            OutlinedButton(
                enabled = enabled,
                onClick = onRestoreBackup,
                border = BorderStroke(1.dp, palette.borderSubtle),
                shape = RoundedCornerShape(11.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Restore Backup", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

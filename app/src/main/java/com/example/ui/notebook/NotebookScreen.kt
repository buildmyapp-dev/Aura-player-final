package com.example.ui.notebook

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.NoteItem
import com.example.data.preferences.AuraPreferencesManager
import com.example.data.preferences.AuraUiSettings
import com.example.data.preferences.NoteDraft
import com.example.data.repository.AuraRepository
import com.example.drive.AuraBackupManager
import com.example.drive.GoogleDriveClient
import com.example.hisab.HisabShareHelper
import com.example.ui.components.AuraAccentStrip
import com.example.ui.components.AuraEmptyStateCard
import com.example.ui.components.AuraPremiumCard
import com.example.ui.components.AuraStatBadge
import com.example.ui.components.CompactDriveBackupStrip
import com.example.ui.components.auraAccentForIndex
import com.example.ui.components.registerCursorTraceTarget
import com.example.ui.theme.AmberNeon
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
import com.example.util.formatShortDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Copies the complete note text to the system clipboard preserving exact newlines,
 * paragraph spacing, Hindi, English, Urdu, emojis, and special characters.
 */
private fun copyNoteTextToClipboard(context: Context, title: String, content: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val clip = ClipData.newPlainText(title.ifBlank { "Aura Note" }, content)
    clipboard.setPrimaryClip(clip)
    Toast.makeText(context, "Note text copied", Toast.LENGTH_SHORT).show()
}

@Composable
fun NotebookScreen(
    notes: List<NoteItem>,
    repository: AuraRepository,
    preferences: AuraPreferencesManager,
    uiSettings: AuraUiSettings,
    onCreateNewNote: () -> Unit,
    onOpenNote: (NoteItem) -> Unit,
    onRestoreDraft: () -> Unit,
    googleDriveClient: GoogleDriveClient? = null,
    backupManager: AuraBackupManager? = null,
    onOpenDriveSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalAuraPalette.current
    var searchQuery by remember { mutableStateOf("") }
    var noteToDelete by remember { mutableStateOf<NoteItem?>(null) }
    var recoverableDraft by remember { mutableStateOf(preferences.loadNoteDraft()) }

    val filteredNotes = remember(notes, searchQuery, uiSettings.notebookSortOrder) {
        val q = searchQuery.trim()
        val matched = if (q.isEmpty()) {
            notes
        } else {
            notes.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.content.contains(q, ignoreCase = true)
            }
        }
        val comparator = when (uiSettings.notebookSortOrder) {
            "title" -> compareByDescending<NoteItem> { it.isPinned }.thenBy { it.title.lowercase() }
            "created" -> compareByDescending<NoteItem> { it.isPinned }.thenByDescending { it.createdAt }
            else -> compareByDescending<NoteItem> { it.isPinned }.thenByDescending { it.updatedAt }
        }
        matched.sortedWith(comparator)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp)
        ) {
            // Search & Sort Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text("Search notes by title or text...", color = palette.textTertiary, fontSize = 13.sp)
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = "Search notes", tint = CyanNeon)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search", tint = palette.textSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = palette.surfaceElevated.copy(alpha = 0.85f),
                        unfocusedContainerColor = palette.surface.copy(alpha = 0.85f),
                        focusedBorderColor = CyanNeon,
                        unfocusedBorderColor = palette.borderSubtle,
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary,
                        cursorColor = CyanNeon
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("notebook_search_input")
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surfaceElevated.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.size(52.dp)
                ) {
                    IconButton(
                        onClick = {
                            val next = when (uiSettings.notebookSortOrder) {
                                "updated" -> "title"
                                "title" -> "created"
                                else -> "updated"
                            }
                            preferences.setNotebookSortOrder(next)
                            val label = when (next) {
                                "title" -> "Title (A–Z)"
                                "created" -> "Newest Created"
                                else -> "Last Edited"
                            }
                            Toast.makeText(context, "Notes sorted by $label", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("notebook_sort_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort notes", tint = CyanNeon)
                    }
                }
            }

            // Direct Google Drive Smart Backup Strip (Single permanent file: Aura_Player_Notebook_Backup)
            if (googleDriveClient != null && backupManager != null) {
                CompactDriveBackupStrip(
                    backupScope = "notebook",
                    driveClient = googleDriveClient,
                    backupManager = backupManager,
                    preferences = preferences,
                    uiSettings = uiSettings,
                    onOpenDriveSettings = onOpenDriveSettings,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
            }

            // Automatic Draft Recovery Banner (if an unsaved draft exists)
            recoverableDraft?.let { draft ->
                AuraPremiumCard(
                    accentColor = AmberNeon,
                    isHighlighted = true,
                    contentPadding = PaddingValues(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .testTag("notebook_draft_recovery_banner")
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
                            Icon(
                                imageVector = Icons.Default.Restore,
                                contentDescription = "Recovered Draft",
                                tint = AmberNeon,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Unsaved Draft Recovered",
                                    color = palette.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = draft.title.ifBlank { draft.content.take(40) },
                                    color = palette.textSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = {
                                    preferences.clearNoteDraft()
                                    recoverableDraft = null
                                }
                            ) {
                                Text("Discard", color = RoseNeon, fontSize = 11.sp)
                            }
                            Button(
                                onClick = {
                                    recoverableDraft = null
                                    onRestoreDraft()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmberNeon,
                                    contentColor = ObsidianBg
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Restore", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (filteredNotes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    AuraEmptyStateCard(
                        icon = Icons.AutoMirrored.Filled.Notes,
                        title = if (searchQuery.isBlank()) "Your Notebook is Empty" else "No Matching Notes",
                        subtitle = if (searchQuery.isBlank()) {
                            "Tap the + New Note button below to write full-screen notes, checklists, and ideas with automatic draft recovery."
                        } else {
                            "No notes matched \"$searchQuery\". Try a different keyword."
                        },
                        accentColor = VioletNeon,
                        actionLabel = if (searchQuery.isBlank()) "Create First Note" else "Clear Search",
                        onAction = {
                            if (searchQuery.isBlank()) onCreateNewNote() else searchQuery = ""
                        }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 140.dp)
                ) {
                    itemsIndexed(filteredNotes, key = { _, item -> item.id }) { index, note ->
                        var showMenu by remember { mutableStateOf(false) }
                        val accent = if (note.isPinned) AmberNeon else auraAccentForIndex(index)
                        val previewText = remember(note.content) {
                            note.content
                                .trim()
                                .replace(Regex("\\s+"), " ")
                                .ifEmpty { "No additional text yet. Tap to start writing..." }
                        }
                        val wordCount = remember(note.content) {
                            note.content.trim().split(Regex("\\s+")).count { it.isNotBlank() }
                        }

                        AuraPremiumCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("note_card_${note.id}"),
                            accentColor = accent,
                            isHighlighted = note.isPinned,
                            showBottomAccentStrip = true,
                            contentPadding = PaddingValues(14.dp),
                            onClick = { onOpenNote(note) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                AuraAccentStrip(color = accent, height = 38.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (note.isPinned) {
                                            Icon(
                                                imageVector = Icons.Default.PushPin,
                                                contentDescription = "Pinned",
                                                tint = AmberNeon,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        Text(
                                            text = note.title.ifBlank { "Untitled Note" },
                                            color = palette.primaryAccent,
                                            fontFamily = FontFamily.Serif,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 16.sp,
                                            lineHeight = 22.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    HorizontalDivider(
                                        color = palette.primaryAccent.copy(alpha = 0.2f),
                                        thickness = 0.8.dp
                                    )
                                    Spacer(modifier = Modifier.height(7.dp))
                                    Text(
                                        text = previewText,
                                        color = palette.textPrimary.copy(alpha = 0.88f),
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 14.sp,
                                        lineHeight = 21.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Edited ${formatShortDate(note.updatedAt)}",
                                            color = palette.textTertiary,
                                            fontSize = 11.sp
                                        )
                                        AuraStatBadge(
                                            text = if (wordCount == 1) "1 word" else "$wordCount words",
                                            accentColor = accent
                                        )
                                    }
                                }

                                Box {
                                    IconButton(
                                        onClick = { showMenu = true },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("note_menu_${note.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.MoreVert,
                                            contentDescription = "Note options",
                                            tint = palette.textSecondary
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showMenu,
                                        onDismissRequest = { showMenu = false },
                                        modifier = Modifier.background(palette.surfaceElevated)
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Edit Note", color = palette.textPrimary) },
                                            leadingIcon = { Icon(Icons.Default.Edit, null, tint = palette.primaryAccent) },
                                            onClick = {
                                                showMenu = false
                                                onOpenNote(note)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Copy Text", color = palette.textPrimary) },
                                            leadingIcon = { Icon(Icons.Default.ContentCopy, null, tint = CyanNeon) },
                                            onClick = {
                                                showMenu = false
                                                copyNoteTextToClipboard(context, note.title, note.content)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Share Note", color = palette.textPrimary) },
                                            leadingIcon = { Icon(Icons.Default.Share, null, tint = EmeraldNeon) },
                                            onClick = {
                                                showMenu = false
                                                val shareBody = buildString {
                                                    appendLine(note.title.ifBlank { "Untitled Note" })
                                                    appendLine()
                                                    append(note.content)
                                                }
                                                HisabShareHelper.sharePlainText(
                                                    context,
                                                    note.title.ifBlank { "Aura Player Note" },
                                                    shareBody
                                                )
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    if (note.isPinned) "Unpin Note" else "Pin to Top",
                                                    color = palette.textPrimary
                                                )
                                            },
                                            leadingIcon = { Icon(Icons.Default.PushPin, null, tint = AmberNeon) },
                                            onClick = {
                                                showMenu = false
                                                scope.launch { repository.toggleNotePin(note) }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete Note", color = RoseNeon) },
                                            leadingIcon = { Icon(Icons.Default.Delete, null, tint = RoseNeon) },
                                            onClick = {
                                                showMenu = false
                                                noteToDelete = note
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom-Right Floating Action Button — exclusively inside Notebook (never in My Hisab)
        ExtendedFloatingActionButton(
            onClick = onCreateNewNote,
            containerColor = CyanNeon,
            contentColor = ObsidianBg,
            shape = RoundedCornerShape(16.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Create New Note",
                    modifier = Modifier.size(20.dp)
                )
            },
            text = {
                Text("New Note", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 92.dp)
                .testTag("notebook_fab_new_note")
        )
    }

    noteToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { noteToDelete = null },
            containerColor = palette.surfaceElevated,
            title = { Text("Delete Note?", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "\"${target.title.ifBlank { "Untitled Note" }}\" will be permanently removed from your Notebook.",
                    color = palette.textSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch { repository.deleteNote(target.id) }
                        Toast.makeText(context, "Note deleted", Toast.LENGTH_SHORT).show()
                        noteToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseNeon, contentColor = Color.White)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { noteToDelete = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }
}

/**
 * Dedicated full-screen Note Editor with Title field, full-height scrollable multiline body,
 * IME/keyboard safe insets, automatic draft recovery, Share, Pin, Save & Back controls.
 */
@Composable
fun NoteEditorScreen(
    existingNote: NoteItem?,
    initialDraft: NoteDraft? = null,
    repository: AuraRepository,
    preferences: AuraPreferencesManager,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val effectiveNoteId = existingNote?.id ?: initialDraft?.noteId
    val initialTitle = remember(effectiveNoteId, initialDraft?.savedAt) {
        initialDraft?.title ?: existingNote?.title ?: ""
    }
    val initialContent = remember(effectiveNoteId, initialDraft?.savedAt) {
        initialDraft?.content ?: existingNote?.content ?: ""
    }
    val initialPinned = remember(effectiveNoteId, initialDraft?.savedAt) {
        initialDraft?.isPinned ?: existingNote?.isPinned ?: false
    }

    var title by remember(effectiveNoteId, initialDraft?.savedAt) { mutableStateOf(initialTitle) }
    var content by remember(effectiveNoteId, initialDraft?.savedAt) { mutableStateOf(initialContent) }
    var isPinned by remember(effectiveNoteId, initialDraft?.savedAt) { mutableStateOf(initialPinned) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    val hasUnsavedChanges = initialDraft != null ||
        title != (existingNote?.title ?: "") ||
        content != (existingNote?.content ?: "") ||
        isPinned != (existingNote?.isPinned ?: false)

    // Automatic local draft recovery (debounced so typing stays ultra smooth at 90 FPS)
    LaunchedEffect(title, content, isPinned) {
        if (hasUnsavedChanges && (title.isNotBlank() || content.isNotBlank())) {
            delay(450)
            preferences.saveNoteDraft(
                noteId = effectiveNoteId,
                title = title,
                content = content,
                isPinned = isPinned
            )
        }
    }

    fun saveAndExit() {
        if (title.isBlank() && content.isBlank()) {
            preferences.clearNoteDraft()
            Toast.makeText(context, "Empty note discarded", Toast.LENGTH_SHORT).show()
            onClose()
            return
        }
        scope.launch {
            repository.saveNote(
                existingId = effectiveNoteId,
                title = title,
                content = content,
                isPinned = isPinned
            )
            preferences.clearNoteDraft()
            Toast.makeText(context, "Note saved", Toast.LENGTH_SHORT).show()
            onClose()
        }
    }

    fun requestBack() {
        if (hasUnsavedChanges) {
            showDiscardDialog = true
        } else {
            preferences.clearNoteDraft()
            onClose()
        }
    }

    BackHandler {
        requestBack()
    }

    val palette = LocalAuraPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(palette.bgTop, palette.bgBottom, palette.bgTop)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            // Editor Top Bar
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceElevated.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, palette.primaryAccent.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .registerCursorTraceTarget(id = "note_editor_header", cornerRadiusDp = 16.dp, priority = 0)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(
                            onClick = { requestBack() },
                            modifier = Modifier.testTag("note_editor_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Notebook",
                                tint = palette.textPrimary
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column {
                            Text(
                                text = if (effectiveNoteId == null) "New Note" else "Edit Note",
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = when {
                                    hasUnsavedChanges -> "Auto-draft active"
                                    existingNote != null -> "Edited ${formatShortDate(existingNote.updatedAt)}"
                                    else -> "Full-screen Notebook Editor"
                                },
                                color = if (hasUnsavedChanges) AmberNeon else palette.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { copyNoteTextToClipboard(context, title, content) },
                            modifier = Modifier.testTag("note_editor_copy_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy text",
                                tint = palette.primaryAccent
                            )
                        }
                        IconButton(
                            onClick = {
                                val text = buildString {
                                    appendLine(title.ifBlank { "Untitled Note" })
                                    appendLine()
                                    append(content)
                                }
                                HisabShareHelper.sharePlainText(context, title.ifBlank { "Aura Note" }, text)
                            },
                            modifier = Modifier.testTag("note_editor_share_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share note",
                                tint = CyanBright
                            )
                        }
                        IconButton(
                            onClick = { isPinned = !isPinned },
                            modifier = Modifier.testTag("note_editor_pin_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = if (isPinned) "Unpin note" else "Pin note",
                                tint = if (isPinned) AmberNeon else palette.textSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                        Button(
                            onClick = { saveAndExit() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldNeon,
                                contentColor = ObsidianBg
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .height(44.dp)
                                .testTag("note_editor_save_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Save note",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Save", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // High-Contrast Upgraded Title Field
            Text(
                text = "TITLE",
                color = palette.primaryAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.4.sp,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
            )
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = {
                    Text(
                        "Enter note title (defaults to Untitled Note)...",
                        color = palette.textTertiary,
                        fontFamily = FontFamily.Serif,
                        fontSize = 18.sp
                    )
                },
                singleLine = true,
                textStyle = TextStyle(
                    color = palette.primaryAccent,
                    fontFamily = FontFamily.Serif,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.ExtraBold
                ),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = palette.surfaceElevated,
                    unfocusedContainerColor = palette.surface,
                    focusedBorderColor = palette.primaryAccent,
                    unfocusedBorderColor = palette.primaryAccent.copy(alpha = 0.4f),
                    focusedTextColor = palette.primaryAccent,
                    unfocusedTextColor = palette.primaryAccent,
                    cursorColor = palette.primaryAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .registerCursorTraceTarget(id = "note_editor_title", cornerRadiusDp = 14.dp, priority = 1)
                    .testTag("note_editor_title_input")
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(
                color = palette.primaryAccent.copy(alpha = 0.25f),
                thickness = 1.dp
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NOTE CONTENT",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                val charCount = content.length
                val wordCount = remember(content) {
                    content.trim().split(Regex("\\s+")).count { it.isNotBlank() }
                }
                Text(
                    text = "$wordCount words • $charCount chars",
                    color = palette.textTertiary,
                    fontSize = 11.sp
                )
            }

            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                placeholder = {
                    Text(
                        "Start writing your note here...",
                        color = palette.textTertiary,
                        fontSize = 15.sp
                    )
                },
                textStyle = TextStyle(
                    color = palette.textPrimary,
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 15.sp,
                    lineHeight = 24.sp
                ),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = palette.surface,
                    unfocusedContainerColor = palette.surface.copy(alpha = 0.92f),
                    focusedBorderColor = palette.secondaryAccent,
                    unfocusedBorderColor = palette.borderSubtle,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary,
                    cursorColor = palette.primaryAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = 6.dp)
                    .registerCursorTraceTarget(id = "note_editor_body", cornerRadiusDp = 16.dp, priority = 2)
                    .testTag("note_editor_body_input")
            )
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            containerColor = palette.surfaceElevated,
            title = {
                Text("Discard Unsaved Changes?", color = palette.textPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "You have unsaved edits in this note. Would you like to save before leaving?",
                    color = palette.textSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardDialog = false
                        saveAndExit()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldNeon, contentColor = ObsidianBg)
                ) {
                    Text("Save & Exit", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { showDiscardDialog = false }) {
                        Text("Keep Editing", color = palette.textSecondary)
                    }
                    TextButton(
                        onClick = {
                            showDiscardDialog = false
                            preferences.clearNoteDraft()
                            onClose()
                        }
                    ) {
                        Text("Discard", color = RoseNeon, fontWeight = FontWeight.Bold)
                    }
                }
            }
        )
    }
}

package com.example.ui.video

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.data.model.MediaItem
import com.example.data.repository.AuraRepository
import com.example.ui.components.AuraAccentStrip
import com.example.ui.components.AuraEmptyStateCard
import com.example.ui.components.AuraPremiumCard
import com.example.ui.components.AuraStatBadge
import com.example.ui.components.EditCustomLabelDialog
import com.example.ui.components.GroupDetailsDialog
import com.example.ui.components.MediaDeleteChoiceDialog
import com.example.ui.components.MediaPermissionBannerCard
import com.example.ui.components.VideoThumbnailView
import com.example.ui.components.auraAccentForIndex
import com.example.ui.theme.AmberNeon
import com.example.ui.theme.BlueNeon
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanNeon
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.RoseNeon
import com.example.ui.theme.VioletNeon
import com.example.util.MediaDeleteManager
import com.example.util.MediaPermissionState
import com.example.util.PermanentDeleteOutcome
import com.example.util.formatMediaDuration
import com.example.util.formatMediaSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun VideoScreen(
    repository: AuraRepository,
    permissionState: MediaPermissionState,
    onRequestVideoPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenSidebar: () -> Unit,
    onPlayVideo: (MediaItem, List<MediaItem>) -> Unit,
    onPlayVideoAsAudio: (MediaItem, List<MediaItem>) -> Unit = { _, _ -> },
    onNavigateToVault: () -> Unit,
    onSectionKeyChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalAuraPalette.current
    val allVideos by repository.videos.collectAsState(initial = emptyList())
    val customLabelsList by repository.allCustomLabels.collectAsState(initial = emptyList())
    val customLabels = remember(customLabelsList) { customLabelsList.associateBy { it.targetKey } }
    val scanStatus by repository.scanStatus.collectAsState()

    // Sub-Tabs: "folders" (DEFAULT) | "all"
    var activeSubTab by remember { mutableStateOf("folders") }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var sortOrder by remember { mutableStateOf("date") } // "date", "name", "size"
    val videoTabs = remember { listOf("folders", "all") }
    val videoPagerState = rememberPagerState(initialPage = 0, pageCount = { videoTabs.size })

    LaunchedEffect(videoPagerState) {
        snapshotFlow { videoPagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                if (selectedFolder == null) {
                    val tabId = videoTabs[page]
                    if (activeSubTab != tabId) {
                        activeSubTab = tabId
                        onSectionKeyChanged("video:$tabId")
                    }
                }
            }
    }

    // Dialog states
    var lockTargetVideo by remember { mutableStateOf<MediaItem?>(null) }
    var lockPinInput by remember { mutableStateOf("") }
    var lockPinConfirm by remember { mutableStateOf("") }
    var lockPinError by remember { mutableStateOf<String?>(null) }
    var showPinText by remember { mutableStateOf(false) }

    var deleteTargetVideo by remember { mutableStateOf<MediaItem?>(null) }
    var pendingConsentDelete by remember { mutableStateOf<Pair<MediaItem, String>?>(null) }
    var infoTargetVideo by remember { mutableStateOf<MediaItem?>(null) }
    var editLabelTarget by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var folderDetailsTarget by remember { mutableStateOf<Pair<String, List<Pair<String, String>>>?>(null) }
    var videoToast by remember { mutableStateOf<String?>(null) }

    fun displayTitle(targetKey: String, original: String): String =
        customLabels[targetKey]?.customTitle?.takeIf { it.isNotBlank() } ?: original

    fun showToast(message: String) {
        videoToast = message
        scope.launch {
            delay(2800)
            if (videoToast == message) videoToast = null
        }
    }

    val deleteConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val pending = pendingConsentDelete
        pendingConsentDelete = null
        if (pending == null) return@rememberLauncherForActivityResult
        val (item, exactName) = pending
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                repository.deleteMedia(item.id)
                repository.scanDeviceMedia()
                showToast("Permanently deleted \"$exactName\" from device")
            }
        } else {
            showToast("Deletion cancelled — \"$exactName\" was kept on device")
        }
    }

    fun shareVideo(video: MediaItem) {
        try {
            val shareUri: Uri? = when {
                video.uri.startsWith("content://") -> Uri.parse(video.uri)
                else -> {
                    val file = File(video.uri)
                    if (file.exists()) {
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    } else null
                }
            }
            if (shareUri != null) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "video/*"
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Share Video"))
            } else {
                showToast("Could not locate video file to share")
            }
        } catch (_: Exception) {
            showToast("Unable to share this video")
        }
    }

    val foldersMap = remember(allVideos) {
        allVideos.groupBy { it.folder.ifBlank { "Movies" } }
            .entries.sortedBy { it.key.lowercase() }
    }

    val displayedVideos = remember(allVideos, selectedFolder, searchQuery, sortOrder) {
        val q = searchQuery.trim()
        allVideos.filter { v ->
            val matchFolder = selectedFolder == null || v.folder.ifBlank { "Movies" } == selectedFolder
            val matchSearch = q.isEmpty() ||
                v.name.contains(q, ignoreCase = true) ||
                v.folder.contains(q, ignoreCase = true)
            matchFolder && matchSearch
        }.let { list ->
            when (sortOrder) {
                "name" -> list.sortedBy { it.name.lowercase() }
                "size" -> list.sortedByDescending { it.size }
                else -> list.sortedByDescending { it.addedAt }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp)
        ) {
            // Top Header (No Camera Record button)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 10.dp, end = 52.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenSidebar,
                        modifier = Modifier.testTag("video_menu_button")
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
                            text = "Video Player",
                            color = palette.textPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (scanStatus.isScanning) {
                                "Scanning phone videos..."
                            } else {
                                "${allVideos.size} videos • ${foldersMap.size} folders"
                            },
                            color = palette.primaryAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                IconButton(
                    onClick = {
                        if (!permissionState.hasVideoAccess) {
                            onRequestVideoPermission()
                        } else {
                            scope.launch {
                                showToast("Rescanning device videos...")
                                repository.scanDeviceMedia()
                                val count = repository.scanStatus.value.lastScannedVideoCount
                                showToast("Videos updated ($count videos found)")
                            }
                        }
                    },
                    modifier = Modifier.testTag("video_refresh_button")
                ) {
                    if (scanStatus.isScanning) {
                        CircularProgressIndicator(
                            color = CyanNeon,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Rescan Videos",
                            tint = CyanNeon
                        )
                    }
                }
            }

            // Sub-tabs: Folders | All Videos
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                listOf(
                    Triple("folders", "Folders (${foldersMap.size})", CyanNeon),
                    Triple("all", "All Videos (${allVideos.size})", VioletNeon)
                ).forEach { (tabId, label, accent) ->
                    val isSelected = activeSubTab == tabId && selectedFolder == null
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) accent.copy(alpha = 0.2f) else palette.surface.copy(alpha = 0.85f),
                        border = BorderStroke(
                            width = if (isSelected) 1.2.dp else 1.dp,
                            color = if (isSelected) accent else palette.borderSubtle
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                activeSubTab = tabId
                                selectedFolder = null
                                onSectionKeyChanged("video:$tabId")
                                val targetIdx = videoTabs.indexOf(tabId).coerceAtLeast(0)
                                scope.launch { videoPagerState.animateScrollToPage(targetIdx) }
                            }
                            .testTag("video_tab_$tabId")
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) accent else palette.textSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Permission Banner (Denied or Partial Access on Android 14+)
            if (!permissionState.hasVideoAccess) {
                MediaPermissionBannerCard(
                    title = "Allow Video Library Access",
                    description = "Grant video permission so Aura Player can automatically scan your phone's video folders and display thumbnails.",
                    primaryLabel = "Grant Video Access",
                    accentColor = VioletNeon,
                    onRequestPermission = onRequestVideoPermission,
                    onOpenSettings = onOpenAppSettings,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
            } else if (permissionState.hasPartialVideoPermission && !permissionState.hasFullVideoPermission) {
                MediaPermissionBannerCard(
                    title = "Limited Video Access Selected",
                    description = "You granted access to selected videos only. Grant full video access to browse all folders automatically.",
                    primaryLabel = "Select / Allow More",
                    accentColor = BlueNeon,
                    onRequestPermission = onRequestVideoPermission,
                    onOpenSettings = onOpenAppSettings,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
            }

            // Search & Sort Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = if (selectedFolder != null) "Search in $selectedFolder..." else "Search videos or folders...",
                            fontSize = 13.sp,
                            color = palette.textTertiary
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, tint = palette.primaryAccent, modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.primaryAccent,
                        unfocusedBorderColor = palette.borderSubtle,
                        focusedContainerColor = palette.surfaceElevated.copy(alpha = 0.9f),
                        unfocusedContainerColor = palette.surface.copy(alpha = 0.9f),
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary,
                        cursorColor = palette.primaryAccent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("video_search_input")
                )

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surfaceElevated.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            sortOrder = when (sortOrder) {
                                "date" -> "name"
                                "name" -> "size"
                                else -> "date"
                            }
                            showToast(
                                "Sorted by " + when (sortOrder) {
                                    "name" -> "Title (A–Z)"
                                    "size" -> "File Size"
                                    else -> "Newest First"
                                }
                            )
                        }
                        .testTag("video_sort_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort videos", tint = palette.primaryAccent, modifier = Modifier.size(20.dp))
                    }
                }
            }

            // Folder Breadcrumb Header
            selectedFolder?.let { folder ->
                AuraPremiumCard(
                    accentColor = CyanNeon,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selectedFolder = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to folders", tint = palette.textPrimary)
                        }
                        Column {
                            Text(
                                text = folder,
                                color = palette.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${displayedVideos.size} videos in this folder",
                                color = palette.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // Smooth HorizontalPager between Folders (0) and All Videos (1); swipe pauses during folder drill-down
            HorizontalPager(
                state = videoPagerState,
                userScrollEnabled = selectedFolder == null,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { pageIndex ->
                Column(modifier = Modifier.fillMaxSize()) {
            // ==================================================================
            // VIEW 1: VIDEO FOLDERS (DEFAULT)
            // ==================================================================
            if (pageIndex == 0 && selectedFolder == null) {
                if (foldersMap.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        AuraEmptyStateCard(
                            icon = Icons.Default.Videocam,
                            title = if (scanStatus.isScanning) "Scanning Videos..." else "No Video Folders Found",
                            subtitle = if (!permissionState.hasVideoAccess) {
                                "Grant video permission above to automatically load folders from your phone."
                            } else {
                                "Videos saved on your device will appear organized by folder here. Tap Refresh after adding new videos."
                            },
                            accentColor = CyanNeon,
                            actionLabel = if (permissionState.hasVideoAccess) "Rescan Videos" else "Grant Permission",
                            onAction = {
                                if (permissionState.hasVideoAccess) {
                                    scope.launch { repository.scanDeviceMedia() }
                                } else {
                                    onRequestVideoPermission()
                                }
                            }
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 110.dp)
                    ) {
                        itemsIndexed(foldersMap, key = { _, e -> e.key }) { index, entry ->
                            val folderName = entry.key
                            val labelKey = "video_folder:$folderName"
                            val shownFolderName = displayTitle(labelKey, folderName)
                            val folderVideos = entry.value
                            val totalBytes = folderVideos.sumOf { it.size }
                            val accent = auraAccentForIndex(index)
                            val coverVideo = folderVideos.firstOrNull()
                            var folderMenuOpen by remember { mutableStateOf(false) }

                            AuraPremiumCard(
                                accentColor = accent,
                                showBottomAccentStrip = true,
                                contentPadding = PaddingValues(12.dp),
                                onClick = {
                                    selectedFolder = folderName
                                    onSectionKeyChanged("video:folder:$folderName")
                                },
                                modifier = Modifier.testTag("video_folder_$folderName")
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
                                        AuraAccentStrip(color = accent, height = 44.dp)
                                        Spacer(modifier = Modifier.width(10.dp))
                                        if (coverVideo != null) {
                                            VideoThumbnailView(
                                                uriString = coverVideo.uri,
                                                contentDescription = shownFolderName,
                                                showPlayOverlay = false,
                                                cornerRadius = 12.dp,
                                                modifier = Modifier
                                                    .width(68.dp)
                                                    .height(48.dp)
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(accent.copy(alpha = 0.16f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Default.Folder, null, tint = accent, modifier = Modifier.size(24.dp))
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = shownFolderName,
                                                color = palette.textPrimary,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(3.dp))
                                            Text(
                                                text = "${folderVideos.size} videos • ${formatMediaSize(totalBytes)}",
                                                color = palette.textSecondary,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                    }
                                    Box {
                                        IconButton(onClick = { folderMenuOpen = true }, modifier = Modifier.size(40.dp)) {
                                            Icon(Icons.Default.MoreVert, contentDescription = "Folder options", tint = palette.textSecondary)
                                        }
                                        DropdownMenu(
                                            expanded = folderMenuOpen,
                                            onDismissRequest = { folderMenuOpen = false },
                                            modifier = Modifier.background(palette.surfaceElevated)
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Open Folder", color = palette.textPrimary) },
                                                leadingIcon = { Icon(Icons.Default.FolderOpen, null, tint = CyanNeon) },
                                                onClick = {
                                                    folderMenuOpen = false
                                                    selectedFolder = folderName
                                                    onSectionKeyChanged("video:folder:$folderName")
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Edit Folder Label", color = palette.textPrimary) },
                                                leadingIcon = { Icon(Icons.Default.Edit, null, tint = VioletNeon) },
                                                onClick = {
                                                    folderMenuOpen = false
                                                    editLabelTarget = Triple(labelKey, "Video Folder", folderName)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Folder Details", color = palette.textPrimary) },
                                                leadingIcon = { Icon(Icons.Default.Info, null, tint = BlueNeon) },
                                                onClick = {
                                                    folderMenuOpen = false
                                                    folderDetailsTarget = "Video Folder Details" to listOf(
                                                        "Original Folder" to folderName,
                                                        "Display Label" to shownFolderName,
                                                        "Videos" to "${folderVideos.size}",
                                                        "Total Size" to formatMediaSize(totalBytes)
                                                    )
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

            // ==================================================================
            // VIEW 2: ALL VIDEOS / FOLDER CONTENTS GRID
            // ==================================================================
            if (pageIndex == 1 || selectedFolder != null) {
                if (displayedVideos.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        AuraEmptyStateCard(
                            icon = Icons.Default.FolderOpen,
                            title = if (searchQuery.isNotBlank()) "No Matching Videos" else "No Videos Found",
                            subtitle = if (searchQuery.isNotBlank()) {
                                "No videos matched \"$searchQuery\"."
                            } else {
                                "Tap Refresh to scan newly added videos on your device."
                            },
                            accentColor = VioletNeon,
                            actionLabel = if (searchQuery.isNotBlank()) "Clear Search" else "Rescan Videos",
                            onAction = {
                                if (searchQuery.isNotBlank()) {
                                    searchQuery = ""
                                } else {
                                    scope.launch { repository.scanDeviceMedia() }
                                }
                            }
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 110.dp)
                    ) {
                        itemsIndexed(displayedVideos, key = { _, v -> v.id }) { index, video ->
                            var isMenuOpen by remember { mutableStateOf(false) }
                            val accent = auraAccentForIndex(index)

                            AuraPremiumCard(
                                accentColor = accent,
                                showBottomAccentStrip = true,
                                contentPadding = PaddingValues(0.dp),
                                onClick = { onPlayVideo(video, displayedVideos) },
                                modifier = Modifier.testTag("video_card_${video.id}")
                            ) {
                                // Video Thumbnail + Badges
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 10f)
                                ) {
                                    VideoThumbnailView(
                                        uriString = video.uri,
                                        contentDescription = video.name,
                                        cornerRadius = 0.dp,
                                        showPlayOverlay = true,
                                        modifier = Modifier.fillMaxSize()
                                    )

                                    // Resolution / Format Badge (Top-Left)
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(6.dp)
                                            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = video.bitrate ?: video.format,
                                            color = CyanBright,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    // Duration Badge (Bottom-Right)
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(6.dp)
                                            .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = formatMediaDuration(video.duration),
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                // Video Details + Menu
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = displayTitle("media:${video.id}", video.name),
                                            color = palette.textPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = "${formatMediaSize(video.size)} • ${video.folder}",
                                            color = palette.textSecondary,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Box {
                                        IconButton(
                                            onClick = { isMenuOpen = true },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.MoreVert,
                                                contentDescription = "Video options",
                                                tint = palette.textSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        DropdownMenu(
                                            expanded = isMenuOpen,
                                            onDismissRequest = { isMenuOpen = false },
                                            modifier = Modifier.background(palette.surfaceElevated)
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Play Video", color = palette.textPrimary) },
                                                leadingIcon = { Icon(Icons.Default.PlayArrow, null, tint = palette.primaryAccent) },
                                                onClick = {
                                                    isMenuOpen = false
                                                    onPlayVideo(video, displayedVideos)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Play as Audio", color = palette.textPrimary) },
                                                leadingIcon = { Icon(Icons.Default.Headphones, null, tint = palette.secondaryAccent) },
                                                onClick = {
                                                    isMenuOpen = false
                                                    onPlayVideoAsAudio(video, displayedVideos)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Edit Display Title", color = palette.textPrimary) },
                                                leadingIcon = { Icon(Icons.Default.Edit, null, tint = VioletNeon) },
                                                onClick = {
                                                    isMenuOpen = false
                                                    editLabelTarget = Triple("media:${video.id}", "Video", video.name)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Video Information", color = palette.textPrimary) },
                                                leadingIcon = { Icon(Icons.Default.Info, null, tint = BlueNeon) },
                                                onClick = {
                                                    isMenuOpen = false
                                                    infoTargetVideo = video
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Share Video", color = palette.textPrimary) },
                                                leadingIcon = { Icon(Icons.Default.Share, null, tint = EmeraldNeon) },
                                                onClick = {
                                                    isMenuOpen = false
                                                    shareVideo(video)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Lock Video to Vault", color = palette.textPrimary) },
                                                leadingIcon = { Icon(Icons.Default.Lock, null, tint = AmberNeon) },
                                                onClick = {
                                                    isMenuOpen = false
                                                    lockTargetVideo = video
                                                    lockPinInput = ""
                                                    lockPinConfirm = ""
                                                    lockPinError = null
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Delete Video", color = palette.error) },
                                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = palette.error) },
                                                onClick = {
                                                    isMenuOpen = false
                                                    deleteTargetVideo = video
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
                }
            }
        }

        // Lock Video into Vault Dialog
        lockTargetVideo?.let { vid ->
            AlertDialog(
                onDismissRequest = { lockTargetVideo = null },
                containerColor = palette.surfaceElevated,
                title = { Text("Lock Video into Vault", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        Text(
                            text = "Set a PIN (at least 4 characters) to lock \"${vid.name}\" into your Private Vault.",
                            fontSize = 12.sp,
                            color = palette.textSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = lockPinInput,
                            onValueChange = {
                                lockPinInput = it
                                lockPinError = null
                            },
                            label = { Text("Set PIN / Password") },
                            singleLine = true,
                            visualTransformation = if (showPinText) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPinText = !showPinText }) {
                                    Icon(
                                        imageVector = if (showPinText) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = "Toggle PIN visibility"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = lockPinConfirm,
                            onValueChange = {
                                lockPinConfirm = it
                                lockPinError = null
                            },
                            label = { Text("Confirm PIN") },
                            singleLine = true,
                            visualTransformation = if (showPinText) VisualTransformation.None else PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (lockPinError != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(text = lockPinError!!, color = RoseNeon, fontSize = 11.sp)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            when {
                                lockPinInput.length < 4 -> lockPinError = "PIN must be at least 4 characters"
                                lockPinInput != lockPinConfirm -> lockPinError = "PINs do not match"
                                else -> {
                                    scope.launch {
                                        repository.lockVideoToVault(vid, lockPinInput)
                                        lockTargetVideo = null
                                        showToast("Video locked into Private Vault")
                                        onNavigateToVault()
                                    }
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primaryAccent, contentColor = palette.onAccent)
                    ) {
                        Text("Lock Video", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { lockTargetVideo = null }) {
                        Text("Cancel", color = palette.textSecondary)
                    }
                }
            )
        }

        // Video Info Dialog
        infoTargetVideo?.let { vid ->
            AlertDialog(
                onDismissRequest = { infoTargetVideo = null },
                containerColor = palette.surfaceElevated,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AuraAccentStrip(color = palette.secondaryAccent, height = 20.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Video Information", color = palette.textPrimary, fontWeight = FontWeight.Bold)
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        VideoInfoRow("Title", vid.name)
                        VideoInfoRow("Folder", vid.folder)
                        VideoInfoRow("Duration", formatMediaDuration(vid.duration))
                        VideoInfoRow("File Size", formatMediaSize(vid.size))
                        VideoInfoRow("Format", vid.format)
                        if (!vid.bitrate.isNullOrBlank()) {
                            VideoInfoRow("Quality", vid.bitrate)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { infoTargetVideo = null }) {
                        Text("Close", color = palette.primaryAccent, fontWeight = FontWeight.Bold)
                    }
                }
            )
        }

        // Two-Step Delete Choice & Permanent Device Deletion Dialog
        deleteTargetVideo?.let { vid ->
            MediaDeleteChoiceDialog(
                item = vid,
                mediaLabel = "Video",
                onRemoveFromAppOnly = { target ->
                    scope.launch {
                        repository.deleteMedia(target.id)
                        deleteTargetVideo = null
                        showToast("Removed \"${target.name}\" from Aura Player (file kept on device)")
                    }
                },
                onConfirmPermanentDelete = { target, exactFileName ->
                    deleteTargetVideo = null
                    scope.launch {
                        when (val outcome = MediaDeleteManager.requestPermanentDeviceDelete(context, target, exactFileName)) {
                            is PermanentDeleteOutcome.DeletedFromStorage -> {
                                repository.deleteMedia(target.id)
                                repository.scanDeviceMedia()
                                showToast("Permanently deleted \"${outcome.exactFileName}\" from device")
                            }
                            is PermanentDeleteOutcome.RequiresUserConsent -> {
                                pendingConsentDelete = outcome.item to outcome.exactFileName
                                try {
                                    deleteConsentLauncher.launch(
                                        IntentSenderRequest.Builder(outcome.intentSender).build()
                                    )
                                } catch (e: Exception) {
                                    pendingConsentDelete = null
                                    showToast("Could not open Android delete confirmation: ${e.message ?: "error"}")
                                }
                            }
                            is PermanentDeleteOutcome.Failed -> {
                                showToast(outcome.reason)
                            }
                        }
                    }
                },
                onDismiss = { deleteTargetVideo = null }
            )
        }

        editLabelTarget?.let { (key, entityType, original) ->
            val current = customLabels[key]
            EditCustomLabelDialog(
                entityTypeLabel = entityType,
                originalTitle = original,
                currentCustomTitle = current?.customTitle,
                currentNote = current?.note ?: "",
                onSave = { newTitle, newNote ->
                    scope.launch { repository.saveCustomLabel(key, newTitle, newNote) }
                    editLabelTarget = null
                    showToast("$entityType label updated")
                },
                onResetToDefault = {
                    scope.launch { repository.clearCustomLabel(key) }
                    editLabelTarget = null
                    showToast("Restored original $entityType title")
                },
                onDismiss = { editLabelTarget = null }
            )
        }

        folderDetailsTarget?.let { (title, rows) ->
            GroupDetailsDialog(
                title = title,
                accent = palette.secondaryAccent,
                rows = rows,
                onDismiss = { folderDetailsTarget = null }
            )
        }

        // Floating In-App Toast
        AnimatedVisibility(
            visible = videoToast != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 84.dp)
        ) {
            videoToast?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.primaryAccent.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = msg,
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoInfoRow(label: String, value: String) {
    val palette = LocalAuraPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = palette.textSecondary, fontSize = 12.sp)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            color = palette.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

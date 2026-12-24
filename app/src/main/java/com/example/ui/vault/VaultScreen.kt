package com.example.ui.vault

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.MediaItem
import com.example.data.model.VaultItem
import com.example.data.repository.AuraRepository
import com.example.ui.components.AuraAccentStrip
import com.example.ui.components.AuraEmptyStateCard
import com.example.ui.components.AuraPremiumCard
import com.example.ui.components.VideoThumbnailView
import com.example.ui.theme.AmberNeon
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanNeon
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseNeon
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VioletNeon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import com.example.ui.theme.LocalAuraPalette

@Composable
fun VaultScreen(
    repository: AuraRepository,
    onOpenSidebar: () -> Unit = {},
    onNavigateToVideo: () -> Unit = {},
    onPlayRestoredVideo: (MediaItem) -> Unit = {},
    onSectionKeyChanged: (String) -> Unit = {}
) {
    val palette = LocalAuraPalette.current
    val scope = rememberCoroutineScope()
    val allVaultItems by repository.allVaultItems.collectAsState(initial = emptyList())

    // 3 Distinct Lock Tabs: "video", "photo", "text"
    var activeTab by remember { mutableStateOf("video") }
    var searchQuery by remember { mutableStateOf("") }

    // Dialog States
    var showAddTextModal by remember { mutableStateOf(false) }
    var newTextTitle by remember { mutableStateOf("") }
    var newTextContent by remember { mutableStateOf("") }
    var newTextPin by remember { mutableStateOf("") }
    var newTextIsPinned by remember { mutableStateOf(false) }

    // Lock Photo PIN dialog (after picking via zero-permission Android Photo Picker)
    var pendingPhotoUri by remember { mutableStateOf<String?>(null) }
    var pendingPhotoTitle by remember { mutableStateOf("") }
    var pendingPhotoPin by remember { mutableStateOf("") }

    // Unlock Password Dialog
    var unlockTargetItem by remember { mutableStateOf<VaultItem?>(null) }
    var unlockPinInput by remember { mutableStateOf("") }
    var unlockError by remember { mutableStateOf<String?>(null) }
    var onUnlockSuccess by remember { mutableStateOf<(() -> Unit)?>(null) }

    // Full View Item Modal (Read note or inspect)
    var viewingItem by remember { mutableStateOf<VaultItem?>(null) }
    var itemToDelete by remember { mutableStateOf<VaultItem?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    fun showToast(msg: String) {
        toastMessage = msg
        scope.launch {
            delay(2800)
            if (toastMessage == msg) toastMessage = null
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingPhotoUri = uri.toString()
            pendingPhotoTitle = "Private Photo ${allVaultItems.count { it.type == "photo" } + 1}"
            pendingPhotoPin = ""
        }
    }

    val formatItemNumber = { num: Int ->
        String.format(Locale.US, "#%03d", num)
    }

    val currentItems = remember(allVaultItems, activeTab, searchQuery) {
        val q = searchQuery.trim()
        allVaultItems.filter { item ->
            val matchType = item.type == activeTab
            val matchSearch = q.isEmpty() ||
                item.title.contains(q, ignoreCase = true) ||
                item.content.contains(q, ignoreCase = true) ||
                formatItemNumber(item.itemNumber).contains(q, ignoreCase = true)
            matchType && matchSearch
        }.sortedWith(
            compareByDescending<VaultItem> { it.isPinned }.thenByDescending { it.createdAt }
        )
    }

    val videoCount = allVaultItems.count { it.type == "video" }
    val photoCount = allVaultItems.count { it.type == "photo" }
    val textCount = allVaultItems.count { it.type == "text" }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp)
        ) {
            // Header (reserves end space for permanent top-right QR shortcut)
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
                        modifier = Modifier.testTag("vault_menu_button")
                    ) {
                        Icon(Icons.Default.Menu, contentDescription = "Open Menu", tint = palette.textPrimary)
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column {
                        Text(
                            text = "Private Vault",
                            color = palette.textPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "SHA-256 PIN Protected Storage",
                            color = AmberNeon,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Contextual Add Button
                val addAccent = when (activeTab) {
                    "video" -> AmberNeon
                    "photo" -> RoseNeon
                    else -> CyanNeon
                }
                Button(
                    onClick = {
                        when (activeTab) {
                            "text" -> {
                                newTextTitle = ""
                                newTextContent = ""
                                newTextPin = ""
                                newTextIsPinned = false
                                showAddTextModal = true
                            }
                            "photo" -> {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            else -> {
                                showToast("Choose any video's 3-dot menu in Video Player to lock it here")
                                onNavigateToVideo()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = addAccent,
                        contentColor = ObsidianBg
                    ),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("vault_add_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = when (activeTab) {
                            "video" -> "Lock Video"
                            "photo" -> "Lock Photo"
                            else -> "Lock Note"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 3 Lock Tabs: Lock Video | Lock Photo | Lock Text
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple("video", "Videos ($videoCount)", AmberNeon),
                    Triple("photo", "Photos ($photoCount)", RoseNeon),
                    Triple("text", "Secrets ($textCount)", CyanNeon)
                ).forEach { (tabId, label, accent) ->
                    val isSelected = activeTab == tabId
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
                                activeTab = tabId
                                onSectionKeyChanged("vault:$tabId")
                            }
                            .testTag("vault_tab_$tabId")
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) accent else palette.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        "Search vault by title or #001...",
                        fontSize = 13.sp,
                        color = palette.textTertiary
                    )
                },
                leadingIcon = {
                    Icon(Icons.Default.Search, null, tint = CyanNeon, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyanNeon,
                    unfocusedBorderColor = palette.borderSubtle,
                    focusedContainerColor = palette.surfaceElevated.copy(alpha = 0.9f),
                    unfocusedContainerColor = palette.surface.copy(alpha = 0.9f),
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary,
                    cursorColor = CyanNeon
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .testTag("vault_search_input")
            )

            // Vault Content
            if (currentItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    AuraEmptyStateCard(
                        icon = when (activeTab) {
                            "video" -> Icons.Default.Videocam
                            "photo" -> Icons.Default.Image
                            else -> Icons.Default.Description
                        },
                        title = when (activeTab) {
                            "video" -> "No Locked Videos"
                            "photo" -> "No Locked Photos"
                            else -> "No Locked Secret Notes"
                        },
                        subtitle = when (activeTab) {
                            "video" -> "Open the Video Player tab and choose \"Lock Video to Vault\" from any video's menu."
                            "photo" -> "Tap \"Lock Photo\" above to securely store photos from your gallery with PIN protection."
                            else -> "Tap \"Lock Note\" above to create a SHA-256 PIN-protected private text note."
                        },
                        accentColor = when (activeTab) {
                            "video" -> AmberNeon
                            "photo" -> RoseNeon
                            else -> CyanNeon
                        },
                        actionLabel = when (activeTab) {
                            "video" -> "Go to Video Player"
                            "photo" -> "Pick Photo to Lock"
                            else -> "Create Locked Note"
                        },
                        onAction = {
                            when (activeTab) {
                                "video" -> onNavigateToVideo()
                                "photo" -> photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                                else -> {
                                    newTextTitle = ""
                                    newTextContent = ""
                                    newTextPin = ""
                                    newTextIsPinned = false
                                    showAddTextModal = true
                                }
                            }
                        }
                    )
                }
            } else if (activeTab == "text") {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 110.dp)
                ) {
                    itemsIndexed(currentItems, key = { _, item -> item.id }) { _, item ->
                        var isMenuOpen by remember { mutableStateOf(false) }
                        val accent = if (item.isPinned) AmberNeon else CyanNeon

                        AuraPremiumCard(
                            accentColor = accent,
                            isHighlighted = item.isPinned,
                            showBottomAccentStrip = true,
                            contentPadding = PaddingValues(14.dp),
                            onClick = {
                                if (item.isLocked && item.lockPin != null) {
                                    unlockTargetItem = item
                                    unlockPinInput = ""
                                    unlockError = null
                                    onUnlockSuccess = { viewingItem = item }
                                } else {
                                    viewingItem = item
                                }
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AuraAccentStrip(color = accent, height = 22.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = CyanNeon.copy(alpha = 0.18f)
                                    ) {
                                        Text(
                                            text = formatItemNumber(item.itemNumber),
                                            color = CyanBright,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    if (item.isPinned) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(Icons.Default.PushPin, contentDescription = "Pinned", tint = AmberNeon, modifier = Modifier.size(14.dp))
                                    }
                                    if (item.isLocked) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(Icons.Default.Lock, contentDescription = "Locked", tint = AmberNeon, modifier = Modifier.size(14.dp))
                                    }
                                }

                                Box {
                                    IconButton(onClick = { isMenuOpen = true }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "Vault item options", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                                    }
                                    DropdownMenu(
                                        expanded = isMenuOpen,
                                        onDismissRequest = { isMenuOpen = false },
                                        modifier = Modifier.background(palette.surfaceElevated)
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(if (item.isPinned) "Unpin" else "Pin to Top", color = palette.textPrimary) },
                                            leadingIcon = { Icon(Icons.Default.PushPin, null, tint = AmberNeon) },
                                            onClick = {
                                                isMenuOpen = false
                                                scope.launch {
                                                    repository.updateVaultItem(item.copy(isPinned = !item.isPinned))
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete", color = RoseNeon) },
                                            leadingIcon = { Icon(Icons.Default.Delete, null, tint = RoseNeon) },
                                            onClick = {
                                                isMenuOpen = false
                                                itemToDelete = item
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = item.title,
                                color = palette.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (item.isLocked) "Locked Note. Tap and enter PIN to read." else item.content,
                                color = if (item.isLocked) AmberNeon.copy(alpha = 0.85f) else palette.textSecondary,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 110.dp)
                ) {
                    itemsIndexed(currentItems, key = { _, item -> item.id }) { _, item ->
                        var isMenuOpen by remember { mutableStateOf(false) }
                        val accent = if (item.type == "video") AmberNeon else RoseNeon

                        AuraPremiumCard(
                            accentColor = accent,
                            isHighlighted = item.isPinned,
                            showBottomAccentStrip = true,
                            contentPadding = PaddingValues(0.dp),
                            onClick = {
                                val openItem: () -> Unit = {
                                    if (item.type == "video" && !item.uri.isNullOrBlank()) {
                                        onPlayRestoredVideo(
                                            MediaItem(
                                                id = item.originalMediaId ?: item.id,
                                                name = item.title,
                                                type = "video",
                                                size = item.size,
                                                uri = item.uri,
                                                folder = item.originalFolder
                                            )
                                        )
                                    } else {
                                        viewingItem = item
                                    }
                                }
                                if (item.isLocked && item.lockPin != null) {
                                    unlockTargetItem = item
                                    unlockPinInput = ""
                                    unlockError = null
                                    onUnlockSuccess = openItem
                                } else {
                                    openItem()
                                }
                            }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(if (activeTab == "video") 16f / 10f else 1f)
                                    .background(palette.bgBottom),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!item.isLocked && !item.uri.isNullOrBlank()) {
                                    if (item.type == "video") {
                                        VideoThumbnailView(
                                            uriString = item.uri,
                                            contentDescription = item.title,
                                            cornerRadius = 0.dp,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        AsyncImage(
                                            model = item.uri,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                } else {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            imageVector = if (item.isLocked) Icons.Default.Lock else if (item.type == "video") Icons.Default.PlayArrow else Icons.Default.Image,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(30.dp)
                                        )
                                        if (item.isLocked) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text("PIN LOCKED", color = AmberNeon, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                        .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = formatItemNumber(item.itemNumber),
                                        color = accent,
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                if (item.isLocked) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .background(AmberNeon, CircleShape)
                                            .padding(4.dp)
                                    ) {
                                        Icon(Icons.Default.Lock, null, tint = ObsidianBg, modifier = Modifier.size(10.dp))
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.title,
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                Box {
                                    IconButton(onClick = { isMenuOpen = true }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "Options", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                                    }
                                    DropdownMenu(
                                        expanded = isMenuOpen,
                                        onDismissRequest = { isMenuOpen = false },
                                        modifier = Modifier.background(palette.surfaceElevated)
                                    ) {
                                        if (item.type == "video") {
                                            DropdownMenuItem(
                                                text = { Text("Unlock & Move to Video Tab", color = palette.textPrimary) },
                                                leadingIcon = { Icon(Icons.Default.LockOpen, null, tint = CyanNeon) },
                                                onClick = {
                                                    isMenuOpen = false
                                                    val executeRestore = {
                                                        scope.launch {
                                                            repository.unlockAndRestoreVideo(item)
                                                            showToast("\"${item.title}\" restored to Video Player")
                                                        }
                                                    }
                                                    if (item.isLocked && item.lockPin != null) {
                                                        unlockTargetItem = item
                                                        unlockPinInput = ""
                                                        unlockError = null
                                                        onUnlockSuccess = { executeRestore() }
                                                    } else {
                                                        executeRestore()
                                                    }
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text(if (item.isPinned) "Unpin" else "Pin to Top", color = palette.textPrimary) },
                                            leadingIcon = { Icon(Icons.Default.PushPin, null, tint = AmberNeon) },
                                            onClick = {
                                                isMenuOpen = false
                                                scope.launch {
                                                    repository.updateVaultItem(item.copy(isPinned = !item.isPinned))
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete", color = RoseNeon) },
                                            leadingIcon = { Icon(Icons.Default.Delete, null, tint = RoseNeon) },
                                            onClick = {
                                                isMenuOpen = false
                                                itemToDelete = item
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

        // Lock Photo Confirmation Dialog
        pendingPhotoUri?.let { uriStr ->
            AlertDialog(
                onDismissRequest = { pendingPhotoUri = null },
                containerColor = palette.surfaceElevated,
                title = { Text("Lock Photo in Vault", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = pendingPhotoTitle,
                            onValueChange = { pendingPhotoTitle = it },
                            label = { Text("Photo Title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = pendingPhotoPin,
                            onValueChange = { pendingPhotoPin = it },
                            label = { Text("PIN / Password (Optional)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            scope.launch {
                                val nextNum = allVaultItems.size + 1
                                repository.insertVaultItem(
                                    VaultItem(
                                        id = "vault-photo-${System.currentTimeMillis()}",
                                        itemNumber = nextNum,
                                        title = pendingPhotoTitle.trim().ifEmpty { "Private Photo $nextNum" },
                                        type = "photo",
                                        uri = uriStr,
                                        isLocked = pendingPhotoPin.isNotEmpty(),
                                        lockPin = pendingPhotoPin.ifEmpty { null }
                                    )
                                )
                                pendingPhotoUri = null
                                showToast("Photo locked in Private Vault")
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = RoseNeon, contentColor = Color.White)
                    ) {
                        Text("Lock Photo", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingPhotoUri = null }) {
                        Text("Cancel", color = palette.textSecondary)
                    }
                }
            )
        }

        // Add Private Text Note Dialog
        if (showAddTextModal) {
            AlertDialog(
                onDismissRequest = { showAddTextModal = false },
                containerColor = palette.surfaceElevated,
                title = { Text("Save Locked Vault Note", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = newTextTitle,
                            onValueChange = { newTextTitle = it },
                            label = { Text("Title") },
                            placeholder = { Text("e.g. Secret Memo") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = newTextContent,
                            onValueChange = { newTextContent = it },
                            label = { Text("Secret Content") },
                            minLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = newTextPin,
                            onValueChange = { newTextPin = it },
                            label = { Text("PIN / Password (Optional)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = newTextIsPinned,
                                onCheckedChange = { newTextIsPinned = it }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pin to top", fontSize = 12.sp, color = palette.textSecondary)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (newTextTitle.isNotBlank() || newTextContent.isNotBlank()) {
                                scope.launch {
                                    val count = allVaultItems.size
                                    val item = VaultItem(
                                        id = "vault-txt-${System.currentTimeMillis()}",
                                        itemNumber = count + 1,
                                        title = newTextTitle.trim().ifEmpty { "Secret Note ${count + 1}" },
                                        type = "text",
                                        content = newTextContent,
                                        isPinned = newTextIsPinned,
                                        isLocked = newTextPin.isNotEmpty(),
                                        lockPin = newTextPin.ifEmpty { null }
                                    )
                                    repository.insertVaultItem(item)
                                    showAddTextModal = false
                                    showToast("Saved to Private Vault")
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanNeon, contentColor = ObsidianBg)
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAddTextModal = false }) {
                        Text("Cancel", color = palette.textSecondary)
                    }
                }
            )
        }

        // PIN Unlock Prompt
        unlockTargetItem?.let { target ->
            AlertDialog(
                onDismissRequest = { unlockTargetItem = null },
                containerColor = palette.surfaceElevated,
                title = { Text("Enter Vault PIN", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        Text(
                            text = "\"${target.title}\" is PIN protected. Enter your PIN to unlock.",
                            fontSize = 12.sp,
                            color = palette.textSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = unlockPinInput,
                            onValueChange = {
                                unlockPinInput = it
                                unlockError = null
                            },
                            label = { Text("PIN") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (unlockError != null) {
                            Text(
                                text = unlockError ?: "",
                                color = RoseNeon,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (repository.verifyPin(unlockPinInput, target.lockPin)) {
                                val callback = onUnlockSuccess
                                unlockTargetItem = null
                                unlockPinInput = ""
                                callback?.invoke()
                            } else {
                                unlockError = "Incorrect PIN"
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AmberNeon, contentColor = ObsidianBg)
                    ) {
                        Text("Unlock", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { unlockTargetItem = null }) {
                        Text("Cancel", color = palette.textSecondary)
                    }
                }
            )
        }

        // View Vault Item Dialog
        viewingItem?.let { item ->
            AlertDialog(
                onDismissRequest = { viewingItem = null },
                containerColor = palette.surfaceElevated,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = CyanNeon.copy(alpha = 0.2f)
                        ) {
                            Text(
                                formatItemNumber(item.itemNumber),
                                color = CyanBright,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(item.title, color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                },
                text = {
                    Column {
                        if (item.type == "text") {
                            Text(
                                text = item.content,
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                lineHeight = 20.sp
                            )
                        } else if (item.type == "photo" && !item.uri.isNullOrBlank()) {
                            AsyncImage(
                                model = item.uri,
                                contentDescription = item.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        } else {
                            Text(
                                text = "Private ${item.type}: ${item.title}",
                                color = palette.textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { viewingItem = null }) {
                        Text("Close", color = CyanNeon, fontWeight = FontWeight.Bold)
                    }
                }
            )
        }

        // Delete Confirmation
        itemToDelete?.let { item ->
            AlertDialog(
                onDismissRequest = { itemToDelete = null },
                containerColor = palette.surfaceElevated,
                title = { Text("Delete Vault Item?", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        "Remove \"${item.title}\" (${formatItemNumber(item.itemNumber)}) from your Private Vault?\n\nThis deletes only the Private Vault entry and does not delete original files from your phone storage.",
                        color = palette.textSecondary,
                        fontSize = 13.sp
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            scope.launch {
                                repository.deleteVaultItem(item.id)
                                itemToDelete = null
                                showToast("Item deleted from Vault")
                            }
                        }
                    ) {
                        Text("Delete", color = RoseNeon, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { itemToDelete = null }) {
                        Text("Cancel", color = palette.textSecondary)
                    }
                }
            )
        }

        AnimatedVisibility(
            visible = toastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 84.dp)
        ) {
            toastMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, AmberNeon.copy(alpha = 0.55f))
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

package com.example.ui.notebook

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.NoteItem
import com.example.data.preferences.AuraPreferencesManager
import com.example.data.preferences.AuraUiSettings
import com.example.data.repository.AuraRepository
import com.example.drive.AuraBackupManager
import com.example.drive.GoogleDriveClient
import com.example.ui.hisab.HisabDashboardScreen
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.LocalAuraPalette
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Clean dual-section hub inside the Notebook tab with smooth HorizontalPager swipe navigation:
 *   PAGE 0 (LEFT)  : Notebook (personal full-screen notes, draft recovery, bottom-right FAB)
 *   PAGE 1 (RIGHT) : My Hisab (independent digital credit ledger, PDF statements, WhatsApp/SMS reminders)
 */
@Composable
fun NotebookHubScreen(
    activeSection: String, // "notebook" or "hisab"
    onSectionChange: (String) -> Unit,
    notes: List<NoteItem>,
    repository: AuraRepository,
    preferences: AuraPreferencesManager,
    uiSettings: AuraUiSettings,
    onOpenDrawer: () -> Unit,
    onCreateNewNote: () -> Unit,
    onOpenNote: (NoteItem) -> Unit,
    onRestoreDraft: () -> Unit,
    onOpenHisabCustomer: (String) -> Unit,
    onRequestNotificationPermission: (onResult: (Boolean) -> Unit) -> Unit,
    googleDriveClient: GoogleDriveClient? = null,
    backupManager: AuraBackupManager? = null,
    onOpenDriveSettings: () -> Unit = {}
) {
    val palette = LocalAuraPalette.current
    val scope = rememberCoroutineScope()
    val targetPage = if (activeSection == "hisab") 1 else 0
    val pagerState = rememberPagerState(initialPage = targetPage, pageCount = { 2 })
    val isHisab = pagerState.currentPage == 1
    val hisabAccent = if (palette.isLight) Color(0xFF047857) else EmeraldNeon

    // Sync external tab/voice/intent switches smoothly into pager
    LaunchedEffect(targetPage) {
        if (pagerState.currentPage != targetPage && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    // Sync user swipe gestures cleanly back to parent hub state
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                val section = if (settled == 1) "hisab" else "notebook"
                if (section != activeSection) {
                    onSectionChange(section)
                }
            }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Compact Unified Top Header + Independent Left/Right Section Switcher (reserves end space for QR pin)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenDrawer,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("notebook_hub_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Menu,
                            contentDescription = "Open Menu",
                            tint = palette.textPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text(
                            text = if (isHisab) "My Hisab" else "Notebook",
                            color = palette.textPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (isHisab) {
                                "Digital Credit Ledger & Offline Statements"
                            } else {
                                if (notes.size == 1) "1 saved note" else "${notes.size} saved notes"
                            },
                            color = if (isHisab) hisabAccent else palette.primaryAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Clean Top Segmented Toggle: LEFT: Notebook | RIGHT: My Hisab
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    HubSegmentButton(
                        label = "Notebook",
                        icon = Icons.AutoMirrored.Filled.Notes,
                        selected = !isHisab,
                        accent = palette.primaryAccent,
                        testTag = "hub_tab_notebook",
                        onClick = {
                            onSectionChange("notebook")
                            scope.launch { pagerState.animateScrollToPage(0) }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    HubSegmentButton(
                        label = "My Hisab",
                        icon = Icons.Default.AccountBalanceWallet,
                        selected = isHisab,
                        accent = hisabAccent,
                        testTag = "hub_tab_my_hisab",
                        onClick = {
                            onSectionChange("hisab")
                            scope.launch { pagerState.animateScrollToPage(1) }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Smooth HorizontalPager between Notebook and My Hisab
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { page ->
            Box(modifier = Modifier.fillMaxSize()) {
                if (page == 0) {
                    NotebookScreen(
                        notes = notes,
                        repository = repository,
                        preferences = preferences,
                        uiSettings = uiSettings,
                        onCreateNewNote = onCreateNewNote,
                        onOpenNote = onOpenNote,
                        onRestoreDraft = onRestoreDraft,
                        googleDriveClient = googleDriveClient,
                        backupManager = backupManager,
                        onOpenDriveSettings = onOpenDriveSettings
                    )
                } else {
                    HisabDashboardScreen(
                        repository = repository,
                        uiSettings = uiSettings,
                        onOpenCustomerDetail = onOpenHisabCustomer,
                        onRequestNotificationPermission = onRequestNotificationPermission,
                        preferences = preferences,
                        googleDriveClient = googleDriveClient,
                        backupManager = backupManager,
                        onOpenDriveSettings = onOpenDriveSettings
                    )
                }
            }
        }
    }
}

@Composable
private fun HubSegmentButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.65f)) else null,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) accent else palette.textSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = if (selected) accent else palette.textSecondary,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

package com.example.ui.hisab

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.HisabCustomerEntity
import com.example.data.model.HisabTransactionEntity
import com.example.data.preferences.AuraPreferencesManager
import com.example.data.preferences.AuraUiSettings
import com.example.data.repository.AuraRepository
import com.example.drive.AuraBackupManager
import com.example.drive.GoogleDriveClient
import com.example.hisab.HisabCustomerSummary
import com.example.hisab.HisabLedgerCalculator
import com.example.hisab.HisabPdfGenerator
import com.example.hisab.HisabReminderScheduler
import com.example.hisab.HisabShareHelper
import com.example.ui.components.AuraAccentStrip
import com.example.ui.components.AuraEmptyStateCard
import com.example.ui.components.AuraPremiumCard
import com.example.ui.components.CompactDriveBackupStrip
import com.example.ui.theme.AmberNeon
import com.example.ui.theme.BlueNeon
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.RoseNeon
import com.example.ui.theme.VioletNeon
import com.example.util.AuraHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * My Hisaab Dashboard with a Fixed Compact Header pinned above the scrollable list:
 * - Compact live date/time & ledger bar
 * - Compact Receivable / Payable summary tiles + mini stats
 * - Compact Sub-view Tabs (Parties | History | Alerts)
 * - Compact Search Bar + Sort control + Filter Chips
 * Only the list beneath scrolls vertically.
 */
@Composable
fun HisabDashboardScreen(
    repository: AuraRepository,
    uiSettings: AuraUiSettings,
    onOpenCustomerDetail: (String) -> Unit,
    onRequestNotificationPermission: (onResult: (Boolean) -> Unit) -> Unit,
    preferences: AuraPreferencesManager? = null,
    googleDriveClient: GoogleDriveClient? = null,
    backupManager: AuraBackupManager? = null,
    onOpenDriveSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val palette = LocalAuraPalette.current

    val customers by repository.allHisabCustomers.collectAsState(initial = emptyList())
    val transactions by repository.allHisabTransactions.collectAsState(initial = emptyList())
    val reminders by repository.allHisabReminders.collectAsState(initial = emptyList())

    var activeView by remember { mutableStateOf("customers") }
    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("all") }
    var sortMode by remember { mutableStateOf("recent") }

    // Live date/time for pinned header (updates every 30s)
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(30_000L)
        }
    }
    val dateTimeText = remember(nowMillis) {
        SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(nowMillis))
    }

    // Dialog states
    var showAddCustomerDialog by remember { mutableStateOf(false) }
    var editTargetCustomer by remember { mutableStateOf<HisabCustomerEntity?>(null) }
    var deleteTargetCustomer by remember { mutableStateOf<HisabCustomerEntity?>(null) }
    var reminderTargetSummary by remember { mutableStateOf<HisabCustomerSummary?>(null) }
    var scheduleReminderState by remember { mutableStateOf<Triple<HisabCustomerEntity, Long, String>?>(null) }

    val dashboardSummary = remember(customers, transactions) {
        HisabLedgerCalculator.computeDashboardSummary(customers, transactions)
    }

    val customerSummaries = remember(customers, transactions) {
        val byCust = transactions.groupBy { it.customerId }
        customers.map { c ->
            HisabLedgerCalculator.computeCustomerSummary(c, byCust[c.id].orEmpty())
        }
    }

    val customersById = remember(customers) { customers.associateBy { it.id } }

    val filteredSummaries = remember(customerSummaries, searchQuery, filterMode, sortMode) {
        val q = searchQuery.trim()
        val now = System.currentTimeMillis()
        val startOfToday = HisabLedgerCalculator.startOfLocalDayMs(now)
        val monthAgo = now - 30L * 24L * 60L * 60L * 1000L

        customerSummaries.filter { s ->
            val matchQuery = q.isEmpty() ||
                s.customer.name.contains(q, ignoreCase = true) ||
                s.customer.phone.contains(q, ignoreCase = true) ||
                s.customer.category.contains(q, ignoreCase = true) ||
                s.customer.referenceCode.contains(q, ignoreCase = true)
            val matchFilter = when (filterMode) {
                "customer" -> s.customer.customerType == HisabCustomerEntity.TYPE_CUSTOMER
                "supplier" -> s.customer.customerType == HisabCustomerEntity.TYPE_SUPPLIER
                "pending" -> s.netBalancePaise != 0L
                "today" -> (s.lastTransactionAt ?: 0L) >= startOfToday
                "month" -> (s.lastTransactionAt ?: 0L) >= monthAgo
                else -> true
            }
            matchQuery && matchFilter
        }.let { list ->
            when (sortMode) {
                "name" -> list.sortedBy { it.customer.name.lowercase() }
                "balance" -> list.sortedByDescending { abs(it.netBalancePaise) }
                else -> list.sortedByDescending { it.lastTransactionAt ?: it.customer.updatedAt }
            }
        }
    }

    val filteredTransactions = remember(transactions, customersById, searchQuery, filterMode) {
        val q = searchQuery.trim()
        val now = System.currentTimeMillis()
        val startOfToday = HisabLedgerCalculator.startOfLocalDayMs(now)
        val monthAgo = now - 30L * 24L * 60L * 60L * 1000L
        transactions.filter { tx ->
            val cust = customersById[tx.customerId]
            val typeLabel = HisabTransactionEntity.displayLabel(tx.type)
            val matchQuery = q.isEmpty() ||
                (cust?.name?.contains(q, ignoreCase = true) == true) ||
                (cust?.phone?.contains(q, ignoreCase = true) == true) ||
                (cust?.referenceCode?.contains(q, ignoreCase = true) == true) ||
                tx.description.contains(q, ignoreCase = true) ||
                typeLabel.contains(q, ignoreCase = true)
            val matchFilter = when (filterMode) {
                "today" -> tx.timestamp >= startOfToday
                "month" -> tx.timestamp >= monthAgo
                "tx_in" -> !HisabTransactionEntity.isReceivableIncrease(tx.type)
                "tx_out" -> HisabTransactionEntity.isReceivableIncrease(tx.type)
                "tx_adj" -> tx.type == HisabTransactionEntity.TYPE_ADJUSTMENT_ADD ||
                    tx.type == HisabTransactionEntity.TYPE_ADJUSTMENT_SUB
                else -> true
            }
            matchQuery && matchFilter
        }
    }

    val receivableAccent = if (palette.isLight) Color(0xFF047857) else EmeraldNeon
    val payableAccent = if (palette.isLight) Color(0xFFBE123C) else RoseNeon

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // =====================================================================
            // FIXED COMPACT HEADER (Stays pinned while list beneath scrolls)
            // =====================================================================
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .testTag("hisab_fixed_header"),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                // Row 1: Compact Ledger Bar with Live Date/Time + Quick Stats
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${dashboardSummary.totalCustomers} Parties • ${dashboardSummary.todayTransactionsCount} Today • ${dashboardSummary.pendingCustomersCount} Pending",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = dateTimeText,
                        color = palette.primaryAccent,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Row 2: Compact Receivable & Payable Summary Cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactMoneyTile(
                        title = "Receivable (लेने हैं)",
                        amount = HisabLedgerCalculator.formatRupees(dashboardSummary.totalReceivablePaise),
                        accent = receivableAccent,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("hisab_total_receivable_card")
                    )
                    CompactMoneyTile(
                        title = "Payable (देने हैं)",
                        amount = HisabLedgerCalculator.formatRupees(dashboardSummary.totalPayablePaise),
                        accent = payableAccent,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("hisab_total_payable_card")
                    )
                }

                // Direct Google Drive Smart Backup Strip (Single permanent file: Aura_Player_My_Hisab_Backup)
                if (preferences != null && googleDriveClient != null && backupManager != null) {
                    CompactDriveBackupStrip(
                        backupScope = "hisab",
                        driveClient = googleDriveClient,
                        backupManager = backupManager,
                        preferences = preferences,
                        uiSettings = uiSettings,
                        onOpenDriveSettings = onOpenDriveSettings
                    )
                }

                // Row 3: Compact Sub-view Tabs (Parties | History | Alerts)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        Triple("customers", "Parties (${customers.size})", palette.primaryAccent),
                        Triple("transactions", "History (${transactions.size})", VioletNeon),
                        Triple("reminders", "Alerts (${reminders.count { !it.isCompleted }})", AmberNeon)
                    ).forEach { (id, label, accent) ->
                        val selected = activeView == id
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) accent.copy(alpha = 0.16f) else palette.surface,
                            border = BorderStroke(1.dp, if (selected) accent else palette.borderSubtle),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    activeView = id
                                    AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                                }
                                .testTag("hisab_subview_$id")
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) accent else palette.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Row 4: Compact Search & Sort Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search name, phone, note...", color = palette.textTertiary, fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, null, tint = receivableAccent, modifier = Modifier.size(17.dp)) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Close, "Clear search", tint = palette.textSecondary, modifier = Modifier.size(15.dp))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = receivableAccent,
                            unfocusedBorderColor = palette.borderSubtle,
                            focusedContainerColor = palette.surface,
                            unfocusedContainerColor = palette.surface,
                            focusedTextColor = palette.textPrimary,
                            unfocusedTextColor = palette.textPrimary,
                            cursorColor = receivableAccent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("hisab_search_input")
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        modifier = Modifier.size(48.dp)
                    ) {
                        IconButton(
                            onClick = {
                                sortMode = when (sortMode) {
                                    "recent" -> "balance"
                                    "balance" -> "name"
                                    else -> "recent"
                                }
                                AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                                val msg = when (sortMode) {
                                    "balance" -> "Sorted by Outstanding Amount"
                                    "name" -> "Sorted by Name (A–Z)"
                                    else -> "Sorted by Recent Activity"
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.testTag("hisab_sort_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort parties", tint = receivableAccent)
                        }
                    }
                }

                // Row 5: Compact Filter Chips
                val filterChips = if (activeView == "transactions") {
                    listOf(
                        "all" to "All",
                        "tx_in" to "Received",
                        "tx_out" to "Given",
                        "tx_adj" to "Adjustments",
                        "today" to "Today",
                        "month" to "30 Days"
                    )
                } else {
                    listOf(
                        "all" to "All",
                        "customer" to "Customers",
                        "supplier" to "Suppliers",
                        "pending" to "Pending",
                        "today" to "Today",
                        "month" to "30 Days"
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filterChips.forEach { (id, label) ->
                        val selected = filterMode == id
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (selected) palette.primaryAccent.copy(alpha = 0.16f) else palette.surface,
                            border = BorderStroke(1.dp, if (selected) palette.primaryAccent else palette.borderSubtle),
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .clickable {
                                    filterMode = id
                                    AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                                }
                                .testTag("hisab_filter_$id")
                        ) {
                            Text(
                                text = label,
                                color = if (selected) palette.primaryAccent else palette.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = palette.borderSubtle.copy(alpha = 0.6f))

            // =====================================================================
            // SCROLLABLE LIST ONLY (Parties / Transaction History / Reminders)
            // =====================================================================
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 148.dp)
            ) {
                when (activeView) {
                    "customers" -> {
                        if (filteredSummaries.isEmpty()) {
                            item(key = "hisab_empty_customers") {
                                AuraEmptyStateCard(
                                    icon = Icons.Default.AccountBalanceWallet,
                                    title = if (customers.isEmpty()) "Start Your My Hisab Ledger" else "No Matching Parties",
                                    subtitle = if (customers.isEmpty()) {
                                        "Add your first customer or supplier to track receivables, payables, offline PDF statements, and payment reminders."
                                    } else {
                                        "No parties matched your current search or filter."
                                    },
                                    accentColor = receivableAccent,
                                    actionLabel = if (customers.isEmpty()) "Add First Customer" else "Reset Filters",
                                    onAction = {
                                        if (customers.isEmpty()) {
                                            showAddCustomerDialog = true
                                        } else {
                                            searchQuery = ""
                                            filterMode = "all"
                                        }
                                    }
                                )
                            }
                        } else {
                            itemsIndexed(filteredSummaries, key = { _, s -> s.customer.id }) { _, summary ->
                                val customer = summary.customer
                                var menuOpen by remember { mutableStateOf(false) }
                                val balColor = when {
                                    summary.netBalancePaise > 0L -> receivableAccent
                                    summary.netBalancePaise < 0L -> payableAccent
                                    else -> palette.textSecondary
                                }
                                val balTag = when {
                                    summary.netBalancePaise > 0L -> "To Receive"
                                    summary.netBalancePaise < 0L -> "To Pay"
                                    else -> "Settled"
                                }

                                AuraPremiumCard(
                                    accentColor = balColor,
                                    showBottomAccentStrip = true,
                                    contentPadding = PaddingValues(11.dp),
                                    onClick = { onOpenCustomerDetail(customer.id) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("hisab_customer_card_${customer.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(balColor.copy(alpha = 0.14f))
                                                .border(1.dp, balColor.copy(alpha = 0.45f), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = customer.name.take(1).uppercase(),
                                                color = balColor,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(11.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = customer.name,
                                                color = palette.textPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = buildString {
                                                    append("${customer.phone} • ${customer.category}")
                                                    if (customer.referenceCode.isNotBlank()) {
                                                        append(" • Ref: ${customer.referenceCode}")
                                                    }
                                                },
                                                color = palette.textSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (summary.transactionCount == 0) {
                                                    "No entries yet"
                                                } else {
                                                    "${summary.transactionCount} entries • ${HisabLedgerCalculator.formatDateOnly(summary.lastTransactionAt ?: customer.updatedAt)}"
                                                },
                                                color = palette.textTertiary,
                                                fontSize = 10.sp
                                            )
                                        }

                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = HisabLedgerCalculator.formatRupees(abs(summary.netBalancePaise)),
                                                color = balColor,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            Text(
                                                text = balTag,
                                                color = balColor.copy(alpha = 0.85f),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }

                                        Box {
                                            IconButton(
                                                onClick = { menuOpen = true },
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .testTag("hisab_customer_menu_${customer.id}")
                                            ) {
                                                Icon(Icons.Default.MoreVert, contentDescription = "Customer options", tint = palette.textSecondary)
                                            }
                                            DropdownMenu(
                                                expanded = menuOpen,
                                                onDismissRequest = { menuOpen = false },
                                                modifier = Modifier.background(palette.surfaceElevated)
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text("Open Account Details", color = palette.textPrimary) },
                                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, null, tint = palette.primaryAccent) },
                                                    onClick = {
                                                        menuOpen = false
                                                        onOpenCustomerDetail(customer.id)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Edit Customer", color = palette.textPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.Edit, null, tint = BlueNeon) },
                                                    onClick = {
                                                        menuOpen = false
                                                        editTargetCustomer = customer
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Send Payment Reminder", color = palette.textPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.NotificationsActive, null, tint = AmberNeon) },
                                                    onClick = {
                                                        menuOpen = false
                                                        reminderTargetSummary = summary
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Generate & Share PDF", color = palette.textPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.PictureAsPdf, null, tint = VioletNeon) },
                                                    onClick = {
                                                        menuOpen = false
                                                        scope.launch {
                                                            val txList = repository.getTransactionsForCustomerChronological(customer.id)
                                                            val pdf = HisabPdfGenerator.generateCustomerStatementPdf(context, customer, txList)
                                                            HisabShareHelper.shareFile(context, pdf, "application/pdf", "Share Statement PDF")
                                                        }
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Delete Customer", color = payableAccent) },
                                                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = payableAccent) },
                                                    onClick = {
                                                        menuOpen = false
                                                        deleteTargetCustomer = customer
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    "transactions" -> {
                        if (filteredTransactions.isEmpty()) {
                            item(key = "hisab_empty_tx") {
                                AuraEmptyStateCard(
                                    icon = Icons.AutoMirrored.Filled.ReceiptLong,
                                    title = "No Transactions Found",
                                    subtitle = "Open any customer to record Received or Given entries.",
                                    accentColor = VioletNeon
                                )
                            }
                        } else {
                            itemsIndexed(filteredTransactions.take(150), key = { _, tx -> tx.id }) { _, tx ->
                                val cust = customersById[tx.customerId]
                                val isReceivableIncrease = HisabTransactionEntity.isReceivableIncrease(tx.type)
                                val typeLabel = HisabTransactionEntity.displayLabel(tx.type)
                                val accent = if (!isReceivableIncrease) receivableAccent else payableAccent
                                AuraPremiumCard(
                                    accentColor = accent,
                                    contentPadding = PaddingValues(11.dp),
                                    onClick = { if (cust != null) onOpenCustomerDetail(cust.id) }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            AuraAccentStrip(color = accent, height = 32.dp)
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = cust?.name ?: "Party",
                                                    color = palette.textPrimary,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp
                                                )
                                                if (tx.description.isNotBlank()) {
                                                    Text(
                                                        text = tx.description,
                                                        color = palette.textSecondary,
                                                        fontSize = 12.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Text(
                                                    text = HisabLedgerCalculator.formatDateTime(tx.timestamp),
                                                    color = palette.textTertiary,
                                                    fontSize = 10.sp
                                                )
                                            }
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = (if (!isReceivableIncrease) "+ " else "- ") + HisabLedgerCalculator.formatRupees(tx.amountPaise),
                                                color = accent,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            Text(
                                                text = typeLabel,
                                                color = accent.copy(alpha = 0.85f),
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    "reminders" -> {
                        if (reminders.isEmpty()) {
                            item(key = "hisab_empty_reminders") {
                                AuraEmptyStateCard(
                                    icon = Icons.Default.NotificationsActive,
                                    title = "No Scheduled Reminders",
                                    subtitle = "Schedule payment reminders from any customer's menu or account details page.",
                                    accentColor = AmberNeon
                                )
                            }
                        } else {
                            itemsIndexed(reminders, key = { _, r -> r.id }) { _, rem ->
                                AuraPremiumCard(
                                    accentColor = if (rem.isCompleted) palette.textSecondary else AmberNeon,
                                    contentPadding = PaddingValues(11.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${rem.customerName} • ${HisabLedgerCalculator.formatRupees(rem.amountPaise)}",
                                                color = palette.textPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp
                                            )
                                            Text(
                                                text = rem.message,
                                                color = palette.textSecondary,
                                                fontSize = 12.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Due: ${HisabLedgerCalculator.formatDateTime(rem.scheduledAt)}",
                                                color = AmberNeon,
                                                fontSize = 10.sp
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                HisabReminderScheduler.cancelReminder(context, rem.id)
                                                scope.launch { repository.deleteHisabReminder(rem.id) }
                                                AuraHaptics.performConfirmAction(view, context, uiSettings.hapticFeedbackEnabled)
                                                Toast.makeText(context, "Reminder removed", Toast.LENGTH_SHORT).show()
                                            }
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete reminder", tint = payableAccent)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Independent Bottom-Right FAB for My Hisab ONLY
        ExtendedFloatingActionButton(
            onClick = {
                AuraHaptics.performTapConfirm(view, context, uiSettings.hapticFeedbackEnabled)
                showAddCustomerDialog = true
            },
            containerColor = receivableAccent,
            contentColor = Color.White,
            shape = RoundedCornerShape(14.dp),
            icon = { Icon(Icons.Default.PersonAdd, contentDescription = "Add Customer", modifier = Modifier.size(19.dp)) },
            text = { Text("Add Customer", fontWeight = FontWeight.Bold, fontSize = 13.sp) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 92.dp)
                .testTag("hisab_fab_add_customer")
        )
    }

    if (showAddCustomerDialog || editTargetCustomer != null) {
        AddEditCustomerDialog(
            existingCustomer = editTargetCustomer,
            repository = repository,
            onSaved = { saved ->
                showAddCustomerDialog = false
                editTargetCustomer = null
                AuraHaptics.performConfirmAction(view, context, uiSettings.hapticFeedbackEnabled)
                Toast.makeText(context, "Saved ${saved.name}", Toast.LENGTH_SHORT).show()
            },
            onDismiss = {
                showAddCustomerDialog = false
                editTargetCustomer = null
            }
        )
    }

    deleteTargetCustomer?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTargetCustomer = null },
            containerColor = palette.surface,
            title = { Text("Delete Customer?", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Deleting \"${target.name}\" will permanently remove their profile and all linked ledger transactions.",
                    color = palette.textSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch { repository.deleteHisabCustomer(target.id) }
                        deleteTargetCustomer = null
                        AuraHaptics.performConfirmAction(view, context, uiSettings.hapticFeedbackEnabled)
                        Toast.makeText(context, "Customer deleted", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = payableAccent, contentColor = Color.White)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetCustomer = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }

    reminderTargetSummary?.let { summary ->
        WhatsAppSmsReminderDialog(
            customer = summary.customer,
            netBalancePaise = summary.netBalancePaise,
            defaultLang = uiSettings.hisabReminderLang,
            onScheduleLocalAlert = { msg ->
                reminderTargetSummary = null
                scheduleReminderState = Triple(summary.customer, summary.netBalancePaise, msg)
            },
            onDismiss = { reminderTargetSummary = null }
        )
    }

    scheduleReminderState?.let { (customer, bal, msg) ->
        ScheduleReminderDialog(
            customer = customer,
            netBalancePaise = bal,
            initialMessage = msg,
            onConfirmSchedule = { reminder ->
                scheduleReminderState = null
                fun commitReminder() {
                    scope.launch {
                        repository.saveHisabReminder(reminder)
                        val scheduled = HisabReminderScheduler.scheduleReminder(context, reminder)
                        AuraHaptics.performConfirmAction(view, context, uiSettings.hapticFeedbackEnabled)
                        Toast.makeText(
                            context,
                            if (scheduled) "Reminder scheduled" else "Reminder saved locally",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                if (HisabReminderScheduler.hasNotificationPermission(context)) {
                    commitReminder()
                } else {
                    onRequestNotificationPermission { granted ->
                        commitReminder()
                        if (!granted) {
                            Toast.makeText(
                                context,
                                "Notification permission denied — reminder saved in Alerts tab",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            },
            onDismiss = { scheduleReminderState = null }
        )
    }
}

@Composable
private fun CompactMoneyTile(
    title: String,
    amount: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = title,
                color = palette.textSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = amount,
                color = accent,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

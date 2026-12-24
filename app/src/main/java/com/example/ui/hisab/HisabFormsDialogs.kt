package com.example.ui.hisab

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.HisabCustomerEntity
import com.example.data.model.HisabReminderEntity
import com.example.data.model.HisabTransactionEntity
import com.example.data.repository.AuraRepository
import com.example.hisab.HisabLedgerCalculator
import com.example.hisab.HisabShareHelper
import com.example.ui.theme.AmberNeon
import com.example.ui.theme.BlueNeon
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanNeon
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseNeon
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VioletNeon
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.UUID
import kotlin.math.abs
import com.example.ui.theme.LocalAuraPalette

@Composable
fun AddEditCustomerDialog(
    existingCustomer: HisabCustomerEntity?,
    repository: AuraRepository,
    onSaved: (HisabCustomerEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(existingCustomer?.name ?: "") }
    var phone by remember { mutableStateOf(existingCustomer?.phone ?: "") }
    var address by remember { mutableStateOf(existingCustomer?.address ?: "") }
    var notes by remember { mutableStateOf(existingCustomer?.notes ?: "") }
    var referenceCode by remember { mutableStateOf(existingCustomer?.referenceCode ?: "") }
    var customerType by remember {
        mutableStateOf(existingCustomer?.customerType ?: HisabCustomerEntity.TYPE_CUSTOMER)
    }
    var category by remember { mutableStateOf(existingCustomer?.category ?: "General") }
    var openingBalanceText by remember {
        mutableStateOf(
            if (existingCustomer == null || existingCustomer.openingBalancePaise == 0L) ""
            else {
                val absP = abs(existingCustomer.openingBalancePaise)
                if (absP % 100L == 0L) (absP / 100L).toString()
                else "${absP / 100L}.${(absP % 100L).toString().padStart(2, '0')}"
            }
        )
    }
    var openingIsReceivable by remember {
        mutableStateOf((existingCustomer?.openingBalancePaise ?: 0L) >= 0L)
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        title = {
            Text(
                text = if (existingCustomer == null) "Add New Customer" else "Edit Customer",
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Customer / Supplier Type Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        HisabCustomerEntity.TYPE_CUSTOMER to "Customer",
                        HisabCustomerEntity.TYPE_SUPPLIER to "Supplier"
                    ).forEach { (typeVal, label) ->
                        val selected = customerType == typeVal
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) CyanNeon.copy(alpha = 0.2f) else palette.surface,
                            border = BorderStroke(1.dp, if (selected) CyanNeon else palette.borderSubtle),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { customerType = typeVal }
                        ) {
                            Text(
                                text = label,
                                color = if (selected) CyanNeon else palette.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp)
                            )
                        }
                    }
                }

                HisabTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = "Customer / Party Name *",
                    placeholder = "e.g. Rajesh Traders",
                    testTag = "hisab_customer_name_input"
                )

                HisabTextField(
                    value = phone,
                    onValueChange = { phone = it; errorMsg = null },
                    label = "Mobile Number *",
                    placeholder = "e.g. 9876543210",
                    keyboardType = KeyboardType.Phone,
                    testTag = "hisab_customer_phone_input"
                )

                // Category Chips
                Text("Category", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HisabLedgerCalculator.DEFAULT_CATEGORIES.forEach { cat ->
                        val selected = category.equals(cat, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) VioletNeon.copy(alpha = 0.22f) else palette.surface,
                            border = BorderStroke(1.dp, if (selected) VioletNeon else palette.borderSubtle),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { category = cat }
                        ) {
                            Text(
                                text = cat,
                                color = if (selected) VioletNeon else palette.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                HisabTextField(
                    value = openingBalanceText,
                    onValueChange = { openingBalanceText = it; errorMsg = null },
                    label = "Opening Balance ₹ (Optional)",
                    placeholder = "0",
                    keyboardType = KeyboardType.Decimal,
                    testTag = "hisab_customer_opening_input"
                )

                if (openingBalanceText.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (openingIsReceivable) EmeraldNeon.copy(alpha = 0.2f) else palette.surface,
                            border = BorderStroke(1.dp, if (openingIsReceivable) EmeraldNeon else palette.borderSubtle),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { openingIsReceivable = true }
                        ) {
                            Text(
                                text = "Receivable (लेने हैं)",
                                color = if (openingIsReceivable) EmeraldNeon else palette.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (!openingIsReceivable) RoseNeon.copy(alpha = 0.2f) else palette.surface,
                            border = BorderStroke(1.dp, if (!openingIsReceivable) RoseNeon else palette.borderSubtle),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { openingIsReceivable = false }
                        ) {
                            Text(
                                text = "Payable (देने हैं)",
                                color = if (!openingIsReceivable) RoseNeon else palette.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }

                HisabTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = "Address (Optional)",
                    placeholder = "Shop / City",
                    testTag = "hisab_customer_address_input"
                )

                HisabTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = "Notes (Optional)",
                    placeholder = "Additional party notes",
                    testTag = "hisab_customer_notes_input"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        HisabTextField(
                            value = referenceCode,
                            onValueChange = { referenceCode = it },
                            label = "Keyword / Reference Code (Optional)",
                            placeholder = "e.g. RAHUL-2026-01",
                            testTag = "hisab_customer_reference_code_input"
                        )
                    }
                    if (referenceCode.isNotEmpty()) {
                        TextButton(onClick = { referenceCode = "" }) {
                            Text("Clear", color = RoseNeon, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                errorMsg?.let { msg ->
                    Text(text = msg, color = RoseNeon, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim()
                    val cleanPhone = phone.trim()
                    if (cleanName.isEmpty()) {
                        errorMsg = "Please enter customer name"
                        return@Button
                    }
                    if (!HisabLedgerCalculator.isValidPhone(cleanPhone)) {
                        errorMsg = "Please enter a valid mobile number (7–15 digits)"
                        return@Button
                    }
                    val openingPaise = HisabLedgerCalculator.parseOptionalOpeningPaise(
                        openingBalanceText,
                        isReceivable = openingIsReceivable
                    )
                    if (openingPaise == null) {
                        errorMsg = "Invalid opening balance amount"
                        return@Button
                    }

                    val normalized = HisabLedgerCalculator.normalizePhone(cleanPhone)
                    scope.launch {
                        val duplicate = repository.findHisabCustomerByNormalizedPhone(normalized)
                        if (duplicate != null && duplicate.id != existingCustomer?.id) {
                            errorMsg = "A customer with this phone number already exists (${duplicate.name})"
                            return@launch
                        }
                        val now = System.currentTimeMillis()
                        val entity = if (existingCustomer != null) {
                            existingCustomer.copy(
                                name = cleanName,
                                phone = cleanPhone,
                                normalizedPhone = normalized,
                                address = address.trim(),
                                notes = notes.trim(),
                                customerType = customerType,
                                category = category.trim().ifEmpty { "General" },
                                openingBalancePaise = openingPaise,
                                referenceCode = referenceCode.trim(),
                                updatedAt = now
                            )
                        } else {
                            HisabCustomerEntity(
                                id = "cust-${UUID.randomUUID()}",
                                name = cleanName,
                                phone = cleanPhone,
                                normalizedPhone = normalized,
                                address = address.trim(),
                                notes = notes.trim(),
                                customerType = customerType,
                                category = category.trim().ifEmpty { "General" },
                                openingBalancePaise = openingPaise,
                                referenceCode = referenceCode.trim(),
                                createdAt = now,
                                updatedAt = now
                            )
                        }
                        val saved = repository.saveHisabCustomer(entity)
                        onSaved(saved)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldNeon, contentColor = ObsidianBg),
                modifier = Modifier.testTag("hisab_save_customer_button")
            ) {
                Text(if (existingCustomer == null) "Add Customer" else "Save Changes", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textSecondary)
            }
        }
    )
}

@Composable
fun AddEditTransactionDialog(
    customer: HisabCustomerEntity,
    initialType: String,
    existingTransaction: HisabTransactionEntity?,
    repository: AuraRepository,
    onSaved: (HisabTransactionEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var txType by remember {
        mutableStateOf(existingTransaction?.type ?: initialType)
    }
    var amountText by remember {
        mutableStateOf(
            if (existingTransaction == null) ""
            else {
                val p = existingTransaction.amountPaise
                if (p % 100L == 0L) (p / 100L).toString()
                else "${p / 100L}.${(p % 100L).toString().padStart(2, '0')}"
            }
        )
    }
    var description by remember { mutableStateOf(existingTransaction?.description ?: "") }
    var timestampMs by remember { mutableLongStateOf(existingTransaction?.timestamp ?: System.currentTimeMillis()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun openDateTimePicker() {
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                cal.set(Calendar.YEAR, year)
                cal.set(Calendar.MONTH, month)
                cal.set(Calendar.DAY_OF_MONTH, day)
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        cal.set(Calendar.HOUR_OF_DAY, hour)
                        cal.set(Calendar.MINUTE, minute)
                        timestampMs = cal.timeInMillis
                    },
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    false
                ).show()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        title = {
            Column {
                Text(
                    text = if (existingTransaction == null) "New Entry" else "Edit Entry",
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = customer.name,
                    color = CyanBright,
                    fontSize = 12.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Transaction Type: Received vs Given
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isReceived = txType == HisabTransactionEntity.TYPE_RECEIVED
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isReceived) EmeraldNeon.copy(alpha = 0.22f) else palette.surface,
                        border = BorderStroke(1.2.dp, if (isReceived) EmeraldNeon else palette.borderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { txType = HisabTransactionEntity.TYPE_RECEIVED }
                            .testTag("hisab_tx_type_received")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Received",
                                color = if (isReceived) EmeraldNeon else palette.textSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text("पैसे मिले", color = palette.textTertiary, fontSize = 10.sp)
                        }
                    }

                    val isGiven = txType == HisabTransactionEntity.TYPE_GIVEN
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isGiven) RoseNeon.copy(alpha = 0.22f) else palette.surface,
                        border = BorderStroke(1.2.dp, if (isGiven) RoseNeon else palette.borderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { txType = HisabTransactionEntity.TYPE_GIVEN }
                            .testTag("hisab_tx_type_given")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Given",
                                color = if (isGiven) RoseNeon else palette.textSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text("पैसे दिए / उधार", color = palette.textTertiary, fontSize = 10.sp)
                        }
                    }
                }

                // Extended Entry Types: Credit, Debit, Payment, Balance Adjustment (+/-)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        HisabTransactionEntity.TYPE_CREDIT to "Credit (+)",
                        HisabTransactionEntity.TYPE_DEBIT to "Debit (-)",
                        HisabTransactionEntity.TYPE_PAYMENT to "Payment (-)",
                        HisabTransactionEntity.TYPE_ADJUSTMENT_ADD to "Adj (+)",
                        HisabTransactionEntity.TYPE_ADJUSTMENT_SUB to "Adj (-)"
                    ).forEach { (typeKey, chipLabel) ->
                        val selected = txType == typeKey
                        val accent = if (HisabTransactionEntity.isReceivableIncrease(typeKey)) RoseNeon else EmeraldNeon
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) accent.copy(alpha = 0.22f) else palette.surface,
                            border = BorderStroke(1.dp, if (selected) accent else palette.borderSubtle),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { txType = typeKey }
                        ) {
                            Text(
                                text = chipLabel,
                                color = if (selected) accent else palette.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                HisabTextField(
                    value = amountText,
                    onValueChange = { amountText = it; errorMsg = null },
                    label = "Amount (₹) *",
                    placeholder = "e.g. 500 or 1250.50",
                    keyboardType = KeyboardType.Decimal,
                    testTag = "hisab_tx_amount_input"
                )

                HisabTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = "Description / Reason (Optional)",
                    placeholder = "Leave blank if not needed",
                    testTag = "hisab_tx_description_input"
                )

                // Auto-filled Local Date & Time with Edit Option
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { openDateTimePicker() }
                        .testTag("hisab_tx_datetime_picker")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CalendarMonth, null, tint = CyanNeon, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("Date & Time (Device Local)", color = palette.textTertiary, fontSize = 10.sp)
                                Text(
                                    text = HisabLedgerCalculator.formatDateTime(timestampMs),
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Text("Change", color = CyanNeon, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                errorMsg?.let {
                    Text(it, color = RoseNeon, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val paise = HisabLedgerCalculator.parseAmountToPaise(amountText)
                    if (paise == null) {
                        errorMsg = "Enter a valid amount greater than ₹0"
                        return@Button
                    }
                    scope.launch {
                        val now = System.currentTimeMillis()
                        val entity = if (existingTransaction != null) {
                            existingTransaction.copy(
                                amountPaise = paise,
                                type = txType,
                                description = description.trim(),
                                timestamp = timestampMs,
                                updatedAt = now
                            )
                        } else {
                            HisabTransactionEntity(
                                id = "tx-${UUID.randomUUID()}",
                                customerId = customer.id,
                                amountPaise = paise,
                                type = txType,
                                description = description.trim(),
                                timestamp = timestampMs,
                                createdAt = now,
                                updatedAt = now
                            )
                        }
                        val saved = repository.saveHisabTransaction(entity)
                        onSaved(saved)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (txType == HisabTransactionEntity.TYPE_RECEIVED) EmeraldNeon else RoseNeon,
                    contentColor = if (txType == HisabTransactionEntity.TYPE_RECEIVED) ObsidianBg else Color.White
                ),
                modifier = Modifier.testTag("hisab_save_tx_button")
            ) {
                Text("Save Entry", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textSecondary)
            }
        }
    )
}

@Composable
fun PostTransactionActionDialog(
    customer: HisabCustomerEntity,
    transaction: HisabTransactionEntity,
    updatedBalancePaise: Long,
    defaultLanguage: String,
    onShareInfo: () -> Unit,
    onShareWhatsApp: () -> Unit,
    onCreateReminder: () -> Unit,
    onGeneratePdf: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val typeText = if (transaction.type == HisabTransactionEntity.TYPE_RECEIVED) "Received" else "Given"
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        title = {
            Column {
                Text("Entry Saved Successfully", color = EmeraldNeon, fontWeight = FontWeight.Bold)
                Text(
                    text = "$typeText ${HisabLedgerCalculator.formatRupees(transaction.amountPaise)} • ${customer.name}",
                    color = palette.textSecondary,
                    fontSize = 12.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Updated Balance: ${HisabLedgerCalculator.formatRupees(abs(updatedBalancePaise))} (${HisabLedgerCalculator.balanceStatusLabel(updatedBalancePaise)})",
                    color = palette.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                ActionSheetButton("Share Payment Info", Icons.Default.Share, CyanNeon, onShareInfo)
                ActionSheetButton("Share via WhatsApp", Icons.Default.Share, EmeraldNeon, onShareWhatsApp)
                ActionSheetButton("Create Payment Reminder", Icons.Default.NotificationsActive, AmberNeon, onCreateReminder)
                ActionSheetButton("Generate & Share PDF Statement", Icons.Default.PictureAsPdf, VioletNeon, onGeneratePdf)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = CyanNeon, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun WhatsAppSmsReminderDialog(
    customer: HisabCustomerEntity,
    netBalancePaise: Long,
    defaultLang: String,
    onScheduleLocalAlert: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    var lang by remember { mutableStateOf(defaultLang) }
    var message by remember(customer.id, netBalancePaise, lang) {
        mutableStateOf(
            HisabLedgerCalculator.buildReminderMessage(
                customerName = customer.name,
                balancePaise = netBalancePaise,
                language = lang,
                referenceCode = customer.referenceCode
            )
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        title = {
            Column {
                Text("Send Payment Reminder", color = palette.textPrimary, fontWeight = FontWeight.Bold)
                Text(
                    text = buildString {
                        append("${customer.name} • ${customer.phone}")
                        if (customer.referenceCode.isNotBlank()) append(" • Ref: ${customer.referenceCode}")
                    },
                    color = CyanBright,
                    fontSize = 12.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("hi" to "Hindi (हिन्दी)", "en" to "English").forEach { (code, label) ->
                        val selected = lang == code
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) CyanNeon.copy(alpha = 0.2f) else palette.surface,
                            border = BorderStroke(1.dp, if (selected) CyanNeon else palette.borderSubtle),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    lang = code
                                    message = HisabLedgerCalculator.buildReminderMessage(
                                        customerName = customer.name,
                                        balancePaise = netBalancePaise,
                                        language = code,
                                        referenceCode = customer.referenceCode
                                    )
                                }
                        ) {
                            Text(
                                text = label,
                                color = if (selected) CyanNeon else palette.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text("Editable Reminder Message") },
                    minLines = 4,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanNeon,
                        unfocusedBorderColor = palette.borderSubtle,
                        focusedContainerColor = palette.surface,
                        unfocusedContainerColor = palette.surface,
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "WhatsApp & SMS open your official messaging app so you confirm before sending. Standard carrier SMS charges may apply for SMS.",
                    color = palette.textTertiary,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )

                ActionSheetButton(
                    label = "Share via WhatsApp",
                    icon = Icons.Default.Share,
                    accent = EmeraldNeon,
                    onClick = {
                        HisabShareHelper.shareViaWhatsApp(context, customer.phone, message)
                        onDismiss()
                    }
                )
                ActionSheetButton(
                    label = "Open SMS App (User Confirmed)",
                    icon = Icons.Default.Sms,
                    accent = BlueNeon,
                    onClick = {
                        HisabShareHelper.openSmsComposer(context, customer.phone, message)
                        onDismiss()
                    }
                )
                ActionSheetButton(
                    label = "Schedule Local Notification Alert",
                    icon = Icons.Default.NotificationsActive,
                    accent = AmberNeon,
                    onClick = { onScheduleLocalAlert(message) }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = palette.textSecondary)
            }
        }
    )
}

@Composable
fun ScheduleReminderDialog(
    customer: HisabCustomerEntity,
    netBalancePaise: Long,
    initialMessage: String,
    onConfirmSchedule: (HisabReminderEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    var message by remember { mutableStateOf(initialMessage) }
    var scheduledAt by remember { mutableLongStateOf(System.currentTimeMillis() + 60L * 60L * 1000L) }

    fun pickDateTime() {
        val cal = Calendar.getInstance().apply { timeInMillis = scheduledAt }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                cal.set(Calendar.YEAR, year)
                cal.set(Calendar.MONTH, month)
                cal.set(Calendar.DAY_OF_MONTH, day)
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        cal.set(Calendar.HOUR_OF_DAY, hour)
                        cal.set(Calendar.MINUTE, minute)
                        scheduledAt = cal.timeInMillis
                    },
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    false
                ).show()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        title = { Text("Schedule Payment Reminder", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quick Presets", color = palette.textSecondary, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "1 Hour" to (System.currentTimeMillis() + 60L * 60L * 1000L),
                        "Tomorrow" to (System.currentTimeMillis() + 24L * 60L * 60L * 1000L),
                        "3 Days" to (System.currentTimeMillis() + 3L * 24L * 60L * 60L * 1000L)
                    ).forEach { (label, targetMs) ->
                        OutlinedButton(
                            onClick = { scheduledAt = targetMs },
                            border = BorderStroke(1.dp, CyanNeon.copy(alpha = 0.5f)),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(label, color = CyanBright, fontSize = 11.sp)
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { pickDateTime() }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Alert Time", color = palette.textTertiary, fontSize = 10.sp)
                            Text(
                                text = HisabLedgerCalculator.formatDateTime(scheduledAt),
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text("Pick", color = CyanNeon, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                HisabTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = "Reminder Note",
                    placeholder = "Follow up for due payment",
                    testTag = "hisab_reminder_message_input"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val reminder = HisabReminderEntity(
                        id = "rem-${UUID.randomUUID()}",
                        customerId = customer.id,
                        customerName = customer.name,
                        amountPaise = abs(netBalancePaise),
                        message = message.trim().ifEmpty { "Payment follow-up for ${customer.name}" },
                        scheduledAt = scheduledAt,
                        isCompleted = false,
                        createdAt = System.currentTimeMillis(),
                        referenceCode = customer.referenceCode
                    )
                    onConfirmSchedule(reminder)
                },
                colors = ButtonDefaults.buttonColors(containerColor = AmberNeon, contentColor = ObsidianBg)
            ) {
                Text("Schedule Alert", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textSecondary)
            }
        }
    )
}

@Composable
private fun ActionSheetButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    val palette = LocalAuraPalette.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(label, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun HisabTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    testTag: String
) {
    val palette = LocalAuraPalette.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = { Text(placeholder, color = palette.textTertiary, fontSize = 12.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = CyanNeon,
            unfocusedBorderColor = palette.borderSubtle,
            focusedContainerColor = palette.surface,
            unfocusedContainerColor = palette.surface,
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
            cursorColor = CyanNeon
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}

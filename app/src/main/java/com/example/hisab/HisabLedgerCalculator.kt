package com.example.hisab

import androidx.compose.runtime.Immutable
import com.example.data.model.HisabCustomerEntity
import com.example.data.model.HisabTransactionEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Immutable
data class HisabCustomerSummary(
    val customer: HisabCustomerEntity,
    val totalGivenPaise: Long,
    val totalReceivedPaise: Long,
    /**
     * Signed net balance in paise:
     *   > 0 : Receivable (पैसे लेने हैं — customer owes you)
     *   < 0 : Payable (पैसे देने हैं — you owe customer)
     *   == 0 : Settled
     */
    val netBalancePaise: Long,
    val transactionCount: Int,
    val lastTransactionAt: Long?
)

@Immutable
data class HisabDashboardSummary(
    val totalReceivablePaise: Long,
    val totalPayablePaise: Long,
    val totalCustomers: Int,
    val pendingCustomersCount: Int,
    val todayTransactionsCount: Int,
    val todayReceivedPaise: Long,
    val todayGivenPaise: Long
)

@Immutable
data class HisabStatementBreakdown(
    /** Balance before today's transactions (including opening balance & prior entries). */
    val previousOutstandingPaise: Long,
    /** Total charges / receivable increases (opening receivable + all given/credit/add entries). */
    val totalChargesPaise: Long,
    /** Total payments received before today (including negative opening balance). */
    val previousPaymentsPaise: Long,
    /** Payments received on the statement day (local calendar day of [nowMs]). */
    val paidTodayPaise: Long,
    /** New charges added today. */
    val chargedTodayPaise: Long,
    /** Sum of previousPaymentsPaise + paidTodayPaise. */
    val totalPaymentsPaise: Long,
    /** Final net remaining balance (matches computeCustomerSummary.netBalancePaise). */
    val remainingBalancePaise: Long
)

/**
 * Pure, deterministic ledger calculation and formatting engine for My Hisab.
 * Uses integer paise (1 Rupee = 100 paise) for exact financial arithmetic with zero rounding drift.
 */
object HisabLedgerCalculator {

    val DEFAULT_CATEGORIES = listOf(
        "General",
        "Customer",
        "Supplier",
        "Wholesale",
        "Retail",
        "Services",
        "Personal"
    )

    /**
     * Parses a user-entered rupee amount string (e.g. "500", "1,250.50", "₹99.75") into positive paise.
     * Returns null if invalid or <= 0.
     */
    fun parseAmountToPaise(rawInput: String): Long? {
        val cleaned = rawInput
            .replace("₹", "")
            .replace(",", "")
            .replace(" ", "")
            .trim()
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            if (bd <= BigDecimal.ZERO) return null
            val paise = bd.multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
            if (paise > 0L) paise else null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses an optional opening balance input (allows 0 or empty string -> 0L).
     */
    fun parseOptionalOpeningPaise(rawInput: String, isReceivable: Boolean): Long? {
        val cleaned = rawInput.replace("₹", "").replace(",", "").trim()
        if (cleaned.isEmpty()) return 0L
        return try {
            val bd = BigDecimal(cleaned)
            if (bd < BigDecimal.ZERO) return null
            val absPaise = bd.multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
            if (absPaise == 0L) 0L else if (isReceivable) absPaise else -absPaise
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Formats paise in standard Indian Rupee grouping (e.g. ₹1,25,000 or ₹1,250.50).
     */
    fun formatRupees(paise: Long, includeSign: Boolean = false): String {
        val negative = paise < 0L
        val absPaise = abs(paise)
        val rupees = absPaise / 100L
        val remPaise = absPaise % 100L

        val formattedRupees = formatIndianInteger(rupees)
        val amountPart = if (remPaise == 0L) {
            formattedRupees
        } else {
            "$formattedRupees.${remPaise.toString().padStart(2, '0')}"
        }
        val signPrefix = when {
            !includeSign -> ""
            negative -> "-"
            paise > 0L -> "+"
            else -> ""
        }
        return "${signPrefix}₹$amountPart"
    }

    private fun formatIndianInteger(value: Long): String {
        val digits = value.toString()
        if (digits.length <= 3) return digits
        val lastThree = digits.takeLast(3)
        val rest = digits.dropLast(3)
        val sb = StringBuilder()
        var idx = rest.length % 2
        if (idx > 0) {
            sb.append(rest.substring(0, idx))
            if (idx < rest.length) sb.append(',')
        }
        while (idx < rest.length) {
            sb.append(rest.substring(idx, idx + 2))
            idx += 2
            if (idx < rest.length) sb.append(',')
        }
        sb.append(',').append(lastThree)
        return sb.toString()
    }

    /**
     * Normalizes a mobile/phone number for reliable duplicate detection.
     * Example: "+91 98765-43210", "09876543210", and "9876543210" all normalize to "9876543210".
     */
    fun normalizePhone(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        if (digits.length == 12 && digits.startsWith("91")) {
            return digits.substring(2)
        }
        if (digits.length == 11 && digits.startsWith("0")) {
            return digits.substring(1)
        }
        return digits
    }

    fun isValidPhone(raw: String): Boolean {
        val digits = raw.filter { it.isDigit() }
        return digits.length in 7..15
    }

    /**
     * Converts phone into international digits suitable for official https://wa.me/<number> deep-link.
     */
    fun formatWhatsAppDigits(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.length == 10 -> "91$digits"
            digits.length == 11 && digits.startsWith("0") -> "91${digits.substring(1)}"
            else -> digits
        }
    }

    fun computeCustomerSummary(
        customer: HisabCustomerEntity,
        transactions: List<HisabTransactionEntity>
    ): HisabCustomerSummary {
        var txGiven = 0L
        var txReceived = 0L
        var lastAt: Long? = null

        for (tx in transactions) {
            if (tx.customerId != customer.id) continue
            val amt = tx.amountPaise.coerceAtLeast(0L)
            if (HisabTransactionEntity.isReceivableIncrease(tx.type)) {
                txGiven += amt
            } else {
                txReceived += amt
            }
            if (lastAt == null || tx.timestamp > lastAt) {
                lastAt = tx.timestamp
            }
        }

        val openingGiven = if (customer.openingBalancePaise > 0L) customer.openingBalancePaise else 0L
        val openingReceived = if (customer.openingBalancePaise < 0L) abs(customer.openingBalancePaise) else 0L

        val netBalance = customer.openingBalancePaise + txGiven - txReceived

        return HisabCustomerSummary(
            customer = customer,
            totalGivenPaise = openingGiven + txGiven,
            totalReceivedPaise = openingReceived + txReceived,
            netBalancePaise = netBalance,
            transactionCount = transactions.count { it.customerId == customer.id },
            lastTransactionAt = lastAt
        )
    }

    /**
     * Computes exact integer-paise payment statement breakdown distinguishing previous balance,
     * previous payments, payments received today, total payments, and remaining balance.
     */
    fun computeStatementBreakdown(
        customer: HisabCustomerEntity,
        transactions: List<HisabTransactionEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): HisabStatementBreakdown {
        val startOfDay = startOfLocalDayMs(nowMs)
        val endOfDay = startOfDay + 24L * 60L * 60L * 1000L

        var priorCharges = if (customer.openingBalancePaise > 0L) customer.openingBalancePaise else 0L
        var priorPayments = if (customer.openingBalancePaise < 0L) abs(customer.openingBalancePaise) else 0L
        var chargedToday = 0L
        var paidToday = 0L

        for (tx in transactions) {
            if (tx.customerId != customer.id) continue
            val amt = tx.amountPaise.coerceAtLeast(0L)
            val isToday = tx.timestamp in startOfDay until endOfDay
            if (HisabTransactionEntity.isReceivableIncrease(tx.type)) {
                if (isToday) chargedToday += amt else priorCharges += amt
            } else {
                if (isToday) paidToday += amt else priorPayments += amt
            }
        }

        val previousOutstanding = priorCharges - priorPayments
        val totalCharges = priorCharges + chargedToday
        val totalPayments = priorPayments + paidToday
        val remainingBalance = totalCharges - totalPayments

        return HisabStatementBreakdown(
            previousOutstandingPaise = previousOutstanding,
            totalChargesPaise = totalCharges,
            previousPaymentsPaise = priorPayments,
            paidTodayPaise = paidToday,
            chargedTodayPaise = chargedToday,
            totalPaymentsPaise = totalPayments,
            remainingBalancePaise = remainingBalance
        )
    }

    fun computeDashboardSummary(
        customers: List<HisabCustomerEntity>,
        transactions: List<HisabTransactionEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): HisabDashboardSummary {
        val txByCustomer = transactions.groupBy { it.customerId }
        var totalReceivable = 0L
        var totalPayable = 0L
        var pendingCustomers = 0

        for (customer in customers) {
            val summary = computeCustomerSummary(customer, txByCustomer[customer.id].orEmpty())
            when {
                summary.netBalancePaise > 0L -> {
                    totalReceivable += summary.netBalancePaise
                    pendingCustomers++
                }
                summary.netBalancePaise < 0L -> {
                    totalPayable += abs(summary.netBalancePaise)
                    pendingCustomers++
                }
            }
        }

        val startOfDay = startOfLocalDayMs(nowMs)
        val endOfDay = startOfDay + 24L * 60L * 60L * 1000L
        var todayCount = 0
        var todayReceived = 0L
        var todayGiven = 0L

        for (tx in transactions) {
            if (tx.timestamp in startOfDay until endOfDay) {
                todayCount++
                if (HisabTransactionEntity.isReceivableIncrease(tx.type)) {
                    todayGiven += tx.amountPaise
                } else {
                    todayReceived += tx.amountPaise
                }
            }
        }

        return HisabDashboardSummary(
            totalReceivablePaise = totalReceivable,
            totalPayablePaise = totalPayable,
            totalCustomers = customers.size,
            pendingCustomersCount = pendingCustomers,
            todayTransactionsCount = todayCount,
            todayReceivedPaise = todayReceived,
            todayGivenPaise = todayGiven
        )
    }

    fun startOfLocalDayMs(timestampMs: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = timestampMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun formatDateTime(timestampMs: Long): String {
        return SimpleDateFormat("dd/MM/yyyy, hh:mm a", Locale.getDefault()).format(Date(timestampMs))
    }

    fun formatDateOnly(timestampMs: Long): String {
        return SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(timestampMs))
    }

    fun balanceStatusLabel(netBalancePaise: Long): String = when {
        netBalancePaise > 0L -> "To Receive (पैसे लेने हैं)"
        netBalancePaise < 0L -> "To Pay (पैसे देने हैं)"
        else -> "Settled (हिसाब बराबर)"
    }

    /**
     * Generates a polite editable Hindi or English payment reminder message.
     */
    fun buildReminderMessage(
        customerName: String,
        balancePaise: Long,
        language: String = "hi",
        referenceCode: String = ""
    ): String {
        val cleanName = customerName.trim().ifEmpty { "Customer" }
        val amountFormatted = formatRupees(abs(balancePaise))
        val cleanRef = referenceCode.trim()
        val refSuffixEn = if (cleanRef.isNotEmpty()) " (Ref: $cleanRef)" else ""
        val refSuffixHi = if (cleanRef.isNotEmpty()) " (Ref: $cleanRef)" else ""
        return if (language == "en") {
            when {
                balancePaise > 0L ->
                    "Hello $cleanName$refSuffixEn, a balance of $amountFormatted is pending in your account. Please pay at your convenience. Thank you.\n— Aura Player • My Hisab"
                balancePaise < 0L ->
                    "Hello $cleanName$refSuffixEn, your account currently shows $amountFormatted payable from our side. Thank you.\n— Aura Player • My Hisab"
                else ->
                    "Hello $cleanName$refSuffixEn, your account balance is currently settled (₹0). Thank you.\n— Aura Player • My Hisab"
            }
        } else {
            when {
                balancePaise > 0L ->
                    "नमस्ते $cleanName$refSuffixHi, आपके खाते में $amountFormatted बाकी हैं। कृपया सुविधानुसार भुगतान कर दें। धन्यवाद।\n— Aura Player • My Hisab"
                balancePaise < 0L ->
                    "नमस्ते $cleanName$refSuffixHi, आपके खाते में हमारी तरफ से $amountFormatted देय हैं। धन्यवाद।\n— Aura Player • My Hisab"
                else ->
                    "नमस्ते $cleanName$refSuffixHi, आपका खाता हिसाब बराबर (₹0) है। धन्यवाद।\n— Aura Player • My Hisab"
            }
        }
    }

    fun buildTransactionShareMessage(
        customer: HisabCustomerEntity,
        transaction: HisabTransactionEntity,
        updatedBalancePaise: Long,
        language: String = "hi"
    ): String {
        val isGive = HisabTransactionEntity.isReceivableIncrease(transaction.type)
        val baseLabel = HisabTransactionEntity.displayLabel(transaction.type)
        val txTypeText = if (!isGive) {
            if (language == "en") baseLabel else "भुगतान प्राप्त ($baseLabel)"
        } else {
            if (language == "en") baseLabel else "उधार / भुगतान दिया ($baseLabel)"
        }
        val descLine = if (transaction.description.isNotBlank()) {
            "\nNote: ${transaction.description.trim()}"
        } else {
            ""
        }
        val balanceLine = when {
            updatedBalancePaise > 0L -> "Outstanding Receivable: ${formatRupees(updatedBalancePaise)}"
            updatedBalancePaise < 0L -> "Outstanding Payable: ${formatRupees(abs(updatedBalancePaise))}"
            else -> "Account Status: Settled (₹0)"
        }
        return buildString {
            appendLine("Aura Player • My Hisab Receipt")
            appendLine("Customer: ${customer.name}")
            if (customer.referenceCode.isNotBlank()) {
                appendLine("Ref Code: ${customer.referenceCode.trim()}")
            }
            appendLine("Entry: $txTypeText — ${formatRupees(transaction.amountPaise)}")
            append("Date: ${formatDateTime(transaction.timestamp)}")
            appendLine(descLine)
            append(balanceLine)
        }
    }

    fun buildStatementShareText(
        customer: HisabCustomerEntity,
        summary: HisabCustomerSummary,
        transactions: List<HisabTransactionEntity>
    ): String {
        return buildString {
            appendLine("Aura Player • My Hisab Statement")
            appendLine("Customer: ${customer.name} (${customer.phone})")
            if (customer.referenceCode.isNotBlank()) {
                appendLine("Ref Code: ${customer.referenceCode.trim()}")
            }
            appendLine("Date: ${formatDateTime(System.currentTimeMillis())}")
            appendLine("--------------------------------")
            appendLine("Total Given (Credit): ${formatRupees(summary.totalGivenPaise)}")
            appendLine("Total Received: ${formatRupees(summary.totalReceivedPaise)}")
            appendLine("Net Balance: ${formatRupees(abs(summary.netBalancePaise))} — ${balanceStatusLabel(summary.netBalancePaise)}")
            if (transactions.isNotEmpty()) {
                appendLine("--------------------------------")
                appendLine("Recent Entries:")
                transactions.take(15).forEach { tx ->
                    val tag = HisabTransactionEntity.displayLabel(tx.type).uppercase(Locale.US)
                    val note = if (tx.description.isNotBlank()) " (${tx.description.trim()})" else ""
                    appendLine("• ${formatDateOnly(tx.timestamp)} | $tag ${formatRupees(tx.amountPaise)}$note")
                }
            }
        }
    }
}

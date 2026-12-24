package com.example.hisab

import android.content.ContentValues
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.model.HisabCustomerEntity
import com.example.data.model.HisabTransactionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 100% offline professional PDF Payment Statement generator using Android's native PdfDocument API.
 * Produces clean, printable A4 statements branded for Aura Player • My Hisab:
 *  - Header with Customer Name, optional Reference Code, and Statement Date
 *  - Account Summary grid: Previous Outstanding Balance, Total Charges, Previous Payments,
 *    Payment Received Today (highlighted), Total Payments, and Remaining Balance
 *  - Multi-page Table: | Date | Description | Amount | Payment Received | Balance |
 *  - Hindi/English wrapping via StaticLayout with dynamic row heights (no cut-off rows across pages)
 */
object HisabPdfGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 32f
    private const val FOOTER_Y = 816f
    private const val CONTENT_WIDTH = PAGE_WIDTH - 2f * MARGIN

    suspend fun generateCustomerStatementPdf(
        context: Context,
        customer: HisabCustomerEntity,
        transactionsChronological: List<HisabTransactionEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): File = withContext(Dispatchers.IO) {
        val breakdown = HisabLedgerCalculator.computeStatementBreakdown(customer, transactionsChronological, nowMs)
        val document = PdfDocument()

        val headerBgPaint = Paint().apply { color = Color.rgb(12, 22, 42) }
        val accentPaint = Paint().apply { color = Color.rgb(0, 172, 193) }
        val cardBgPaint = Paint().apply { color = Color.rgb(245, 248, 252) }
        val cardBorderPaint = Paint().apply {
            color = Color.rgb(212, 220, 232)
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val highlightTodayBg = Paint().apply { color = Color.rgb(232, 248, 240) }
        val highlightTodayBorder = Paint().apply {
            color = Color.rgb(22, 150, 92)
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val highlightRemBg = Paint().apply {
            color = if (breakdown.remainingBalancePaise > 0L) Color.rgb(254, 242, 244)
            else if (breakdown.remainingBalancePaise < 0L) Color.rgb(232, 248, 240)
            else Color.rgb(240, 246, 252)
        }
        val highlightRemBorder = Paint().apply {
            color = if (breakdown.remainingBalancePaise > 0L) Color.rgb(204, 46, 74)
            else if (breakdown.remainingBalancePaise < 0L) Color.rgb(14, 138, 86)
            else Color.rgb(0, 150, 180)
            style = Paint.Style.STROKE
            strokeWidth = 1.1f
        }
        val tableHeaderBgPaint = Paint().apply { color = Color.rgb(22, 34, 58) }
        val rowAltPaint = Paint().apply { color = Color.rgb(249, 250, 253) }
        val dividerPaint = Paint().apply {
            color = Color.rgb(218, 224, 234)
            strokeWidth = 0.7f
        }

        val brandTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val brandSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(170, 232, 246)
            textSize = 9.5f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(92, 105, 125)
            textSize = 8.4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 28, 42)
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val refBadgeBgPaint = Paint().apply { color = Color.rgb(224, 246, 250) }
        val refBadgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 118, 138)
            textSize = 8.8f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val tableHeadTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val rowTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(28, 36, 50)
            textSize = 8.8f
        }
        val receivedTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(14, 138, 86)
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val chargeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(198, 42, 70)
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val balanceTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 30, 48)
            textSize = 8.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(118, 128, 142)
            textSize = 8.2f
        }

        // Column X offsets across CONTENT_WIDTH (531pt): Date | Description | Amount | Payment Received | Balance
        val colDateX = MARGIN + 6f
        val colDescX = MARGIN + 96f
        val colDescWidth = 178
        val colAmountRightX = MARGIN + 356f
        val colPaidRightX = MARGIN + 444f
        val colBalRightX = PAGE_WIDTH - MARGIN - 6f

        var pageNumber = 1
        var page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = page.canvas

        fun drawRightAligned(text: String, rightX: Float, baselineY: Float, paint: Paint) {
            val w = paint.measureText(text)
            canvas.drawText(text, rightX - w, baselineY, paint)
        }

        fun drawFooter(pNum: Int) {
            canvas.drawLine(MARGIN, FOOTER_Y - 12f, PAGE_WIDTH - MARGIN, FOOTER_Y - 12f, dividerPaint)
            canvas.drawText(
                "Generated offline by Aura Player • My Hisab Payment Statement",
                MARGIN,
                FOOTER_Y,
                footerPaint
            )
            val pageStr = "Page $pNum"
            drawRightAligned(pageStr, PAGE_WIDTH - MARGIN, FOOTER_Y, footerPaint)
        }

        fun drawTableHeader(topY: Float): Float {
            canvas.drawRect(MARGIN, topY, PAGE_WIDTH - MARGIN, topY + 24f, tableHeaderBgPaint)
            canvas.drawText("Date", colDateX, topY + 15.5f, tableHeadTextPaint)
            canvas.drawText("Description", colDescX, topY + 15.5f, tableHeadTextPaint)
            drawRightAligned("Amount", colAmountRightX, topY + 15.5f, tableHeadTextPaint)
            drawRightAligned("Payment Recd.", colPaidRightX, topY + 15.5f, tableHeadTextPaint)
            drawRightAligned("Balance", colBalRightX, topY + 15.5f, tableHeadTextPaint)
            return topY + 24f
        }

        fun measureTextLayout(text: String, widthPx: Int): StaticLayout {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                StaticLayout.Builder.obtain(text, 0, text.length, rowTextPaint, widthPx)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setIncludePad(false)
                    .setLineSpacing(1.5f, 1.05f)
                    .build()
            } else {
                @Suppress("DEPRECATION")
                StaticLayout(text, rowTextPaint, widthPx, Layout.Alignment.ALIGN_NORMAL, 1.05f, 1.5f, false)
            }
        }

        fun startContinuationPage(): Float {
            drawFooter(pageNumber)
            document.finishPage(page)
            pageNumber++
            page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            canvas = page.canvas
            val headerNote = "${customer.name}${if (customer.referenceCode.isNotBlank()) " • Ref: ${customer.referenceCode.trim()}" else ""} (Continued)"
            canvas.drawText(headerNote, MARGIN, MARGIN + 12f, labelPaint)
            return drawTableHeader(MARGIN + 22f)
        }

        // 1. HEADER BANNER
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 74f, headerBgPaint)
        canvas.drawRect(0f, 70f, PAGE_WIDTH.toFloat(), 74f, accentPaint)
        canvas.drawText("Aura Player • My Hisab", MARGIN, 33f, brandTitlePaint)
        canvas.drawText("PAYMENT STATEMENT & LEDGER", MARGIN, 52f, brandSubPaint)
        val genDate = "Statement Date: ${HisabLedgerCalculator.formatDateTime(nowMs)}"
        drawRightAligned(genDate, PAGE_WIDTH - MARGIN, 52f, brandSubPaint)

        // 2. CUSTOMER / REFERENCE CODE CARD
        var cursorY = 88f
        canvas.drawRoundRect(MARGIN, cursorY, PAGE_WIDTH - MARGIN, cursorY + 76f, 8f, 8f, cardBgPaint)
        canvas.drawRoundRect(MARGIN, cursorY, PAGE_WIDTH - MARGIN, cursorY + 76f, 8f, 8f, cardBorderPaint)

        canvas.drawText("CUSTOMER / PARTY", MARGIN + 12f, cursorY + 17f, labelPaint)
        canvas.drawText(customer.name.take(36), MARGIN + 12f, cursorY + 34f, valuePaint)
        canvas.drawText("Phone: ${customer.phone}", MARGIN + 12f, cursorY + 50f, rowTextPaint)
        if (customer.address.isNotBlank()) {
            canvas.drawText("Address: ${customer.address.take(44)}", MARGIN + 12f, cursorY + 65f, rowTextPaint)
        }

        val rightColX = PAGE_WIDTH / 2f + 16f
        val typeLabel = if (customer.customerType == HisabCustomerEntity.TYPE_SUPPLIER) "Supplier" else "Customer"
        canvas.drawText("ACCOUNT DETAILS", rightColX, cursorY + 17f, labelPaint)
        canvas.drawText("$typeLabel • ${customer.category}", rightColX, cursorY + 34f, valuePaint)
        var rightDetailY = cursorY + 50f
        if (customer.referenceCode.isNotBlank()) {
            val refLabel = "Ref Code: ${customer.referenceCode.trim().take(24)}"
            val refWidth = refBadgeTextPaint.measureText(refLabel) + 14f
            canvas.drawRoundRect(rightColX, rightDetailY - 10f, rightColX + refWidth, rightDetailY + 5f, 4f, 4f, refBadgeBgPaint)
            canvas.drawText(refLabel, rightColX + 7f, rightDetailY + 1f, refBadgeTextPaint)
            rightDetailY += 16f
        }
        canvas.drawText("Total Entries: ${transactionsChronological.size}", rightColX, rightDetailY, rowTextPaint)

        // 3. PROFESSIONAL ACCOUNT SUMMARY (2 rows x 3 columns)
        cursorY += 88f
        val gap = 8f
        val boxW = (CONTENT_WIDTH - gap * 2f) / 3f
        val boxH = 48f

        fun drawSummaryBox(
            colIdx: Int,
            rowTopY: Float,
            title: String,
            amountText: String,
            textColor: Int,
            bgPaint: Paint = cardBgPaint,
            borderPaint: Paint = cardBorderPaint,
            subNote: String? = null
        ) {
            val left = MARGIN + colIdx * (boxW + gap)
            canvas.drawRoundRect(left, rowTopY, left + boxW, rowTopY + boxH, 6f, 6f, bgPaint)
            canvas.drawRoundRect(left, rowTopY, left + boxW, rowTopY + boxH, 6f, 6f, borderPaint)
            canvas.drawText(title, left + 10f, rowTopY + 15f, labelPaint)
            val amtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor
                textSize = 12.2f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText(amountText, left + 10f, rowTopY + 33f, amtPaint)
            if (subNote != null) {
                val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(100, 112, 128)
                    textSize = 7.4f
                }
                canvas.drawText(subNote, left + 10f, rowTopY + 43f, notePaint)
            }
        }

        // Row 1: Previous Outstanding Balance | Total Amount / Charges | Previous Payments
        drawSummaryBox(
            colIdx = 0,
            rowTopY = cursorY,
            title = "PREVIOUS BALANCE",
            amountText = HisabLedgerCalculator.formatRupees(abs(breakdown.previousOutstandingPaise)),
            textColor = Color.rgb(28, 36, 52),
            subNote = when {
                breakdown.previousOutstandingPaise > 0L -> "Previous due"
                breakdown.previousOutstandingPaise < 0L -> "Advance / payable"
                else -> "Settled before today"
            }
        )
        drawSummaryBox(
            colIdx = 1,
            rowTopY = cursorY,
            title = "TOTAL CHARGES",
            amountText = HisabLedgerCalculator.formatRupees(breakdown.totalChargesPaise),
            textColor = Color.rgb(198, 42, 70),
            subNote = "Opening + billed entries"
        )
        drawSummaryBox(
            colIdx = 2,
            rowTopY = cursorY,
            title = "PREVIOUS PAYMENTS",
            amountText = HisabLedgerCalculator.formatRupees(breakdown.previousPaymentsPaise),
            textColor = Color.rgb(14, 138, 86),
            subNote = "Received before today"
        )

        // Row 2: Payment Received Today (Highlighted!) | Total Payments | Remaining Balance (Highlighted!)
        val row2Y = cursorY + boxH + gap
        drawSummaryBox(
            colIdx = 0,
            rowTopY = row2Y,
            title = "PAYMENT TODAY",
            amountText = HisabLedgerCalculator.formatRupees(breakdown.paidTodayPaise),
            textColor = Color.rgb(12, 128, 78),
            bgPaint = highlightTodayBg,
            borderPaint = highlightTodayBorder,
            subNote = HisabLedgerCalculator.formatDateOnly(nowMs)
        )
        drawSummaryBox(
            colIdx = 1,
            rowTopY = row2Y,
            title = "TOTAL PAYMENTS",
            amountText = HisabLedgerCalculator.formatRupees(breakdown.totalPaymentsPaise),
            textColor = Color.rgb(14, 138, 86),
            subNote = "Previous + paid today"
        )
        val remColor = when {
            breakdown.remainingBalancePaise > 0L -> Color.rgb(204, 46, 74)
            breakdown.remainingBalancePaise < 0L -> Color.rgb(14, 138, 86)
            else -> Color.rgb(0, 128, 158)
        }
        val remTitle = when {
            breakdown.remainingBalancePaise > 0L -> "REMAINING BALANCE"
            breakdown.remainingBalancePaise < 0L -> "ADVANCE / PAYABLE"
            else -> "BALANCE SETTLED"
        }
        drawSummaryBox(
            colIdx = 2,
            rowTopY = row2Y,
            title = remTitle,
            amountText = HisabLedgerCalculator.formatRupees(abs(breakdown.remainingBalancePaise)),
            textColor = remColor,
            bgPaint = highlightRemBg,
            borderPaint = highlightRemBorder,
            subNote = when {
                breakdown.remainingBalancePaise > 0L -> "Amount due"
                breakdown.remainingBalancePaise < 0L -> "To pay back"
                else -> "All clear (₹0)"
            }
        )

        // 4. TRANSACTION TABLE
        cursorY = row2Y + boxH + 16f
        cursorY = drawTableHeader(cursorY)

        var runningBalance = customer.openingBalancePaise
        if (customer.openingBalancePaise != 0L) {
            val openRowH = 22f
            canvas.drawRect(MARGIN, cursorY, PAGE_WIDTH - MARGIN, cursorY + openRowH, rowAltPaint)
            canvas.drawText(HisabLedgerCalculator.formatDateOnly(customer.createdAt), colDateX, cursorY + 14f, rowTextPaint)
            canvas.drawText("Opening Balance", colDescX, cursorY + 14f, rowTextPaint)
            if (customer.openingBalancePaise > 0L) {
                drawRightAligned(HisabLedgerCalculator.formatRupees(customer.openingBalancePaise), colAmountRightX, cursorY + 14f, chargeTextPaint)
                drawRightAligned("-", colPaidRightX, cursorY + 14f, labelPaint)
            } else {
                drawRightAligned("-", colAmountRightX, cursorY + 14f, labelPaint)
                drawRightAligned(HisabLedgerCalculator.formatRupees(abs(customer.openingBalancePaise)), colPaidRightX, cursorY + 14f, receivedTextPaint)
            }
            drawRightAligned(HisabLedgerCalculator.formatRupees(runningBalance, includeSign = true), colBalRightX, cursorY + 14f, balanceTextPaint)
            canvas.drawLine(MARGIN, cursorY + openRowH, PAGE_WIDTH - MARGIN, cursorY + openRowH, dividerPaint)
            cursorY += openRowH
        }

        if (transactionsChronological.isEmpty()) {
            canvas.drawText("No transactions recorded yet.", colDateX, cursorY + 18f, labelPaint)
        } else {
            transactionsChronological.forEachIndexed { idx, tx ->
                val isIncrease = HisabTransactionEntity.isReceivableIncrease(tx.type)
                val descText = tx.description.trim().ifEmpty {
                    HisabTransactionEntity.displayLabel(tx.type)
                }
                val layout = measureTextLayout(descText, colDescWidth)
                val rowHeight = (layout.height + 12f).coerceAtLeast(24f)

                // Keep entire row intact — never split a row across page breaks!
                if (cursorY + rowHeight > FOOTER_Y - 22f) {
                    cursorY = startContinuationPage()
                }

                if (idx % 2 == 1) {
                    canvas.drawRect(MARGIN, cursorY, PAGE_WIDTH - MARGIN, cursorY + rowHeight, rowAltPaint)
                }

                if (isIncrease) {
                    runningBalance += tx.amountPaise
                } else {
                    runningBalance -= tx.amountPaise
                }

                val textBaselineY = cursorY + 14f
                canvas.drawText(HisabLedgerCalculator.formatDateOnly(tx.timestamp), colDateX, textBaselineY, rowTextPaint)

                canvas.save()
                canvas.translate(colDescX, cursorY + 6f)
                layout.draw(canvas)
                canvas.restore()

                if (isIncrease) {
                    drawRightAligned(HisabLedgerCalculator.formatRupees(tx.amountPaise), colAmountRightX, textBaselineY, chargeTextPaint)
                    drawRightAligned("-", colPaidRightX, textBaselineY, labelPaint)
                } else {
                    drawRightAligned("-", colAmountRightX, textBaselineY, labelPaint)
                    drawRightAligned(HisabLedgerCalculator.formatRupees(tx.amountPaise), colPaidRightX, textBaselineY, receivedTextPaint)
                }
                drawRightAligned(HisabLedgerCalculator.formatRupees(runningBalance, includeSign = true), colBalRightX, textBaselineY, balanceTextPaint)

                canvas.drawLine(MARGIN, cursorY + rowHeight, PAGE_WIDTH - MARGIN, cursorY + rowHeight, dividerPaint)
                cursorY += rowHeight
            }
        }

        drawFooter(pageNumber)
        document.finishPage(page)

        val safeCustomer = customer.name.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24).ifEmpty { "Customer" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMs))
        val pdfDir = File(context.cacheDir, "hisab_pdfs").apply { mkdirs() }
        val outFile = File(pdfDir, "MyHisab_${safeCustomer}_$stamp.pdf")

        FileOutputStream(outFile).use { fos ->
            document.writeTo(fos)
        }
        document.close()
        outFile
    }

    /**
     * Copies a generated PDF statement into Downloads (API 29+ via MediaStore, zero permission)
     * or app Documents folder (API 24-28), returning a human-readable saved location.
     */
    suspend fun savePdfToDevice(context: Context, pdfFile: File): String = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, pdfFile.name)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/AuraPlayer")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    pdfFile.inputStream().use { input -> input.copyTo(out) }
                }
                return@withContext "Downloads/AuraPlayer/${pdfFile.name}"
            }
        }
        val docsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        val destDir = File(docsDir, "MyHisab").apply { mkdirs() }
        val dest = File(destDir, pdfFile.name)
        pdfFile.copyTo(dest, overwrite = true)
        "Documents/MyHisab/${dest.name}"
    }
}

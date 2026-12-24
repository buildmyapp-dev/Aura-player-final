package com.example.drive

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.data.local.AuraDatabase
import com.example.data.model.CustomLabelEntity
import com.example.data.model.HisabCustomerEntity
import com.example.data.model.HisabReminderEntity
import com.example.data.model.HisabTransactionEntity
import com.example.data.model.NoteItem
import com.example.data.model.PlaylistEntity
import com.example.data.model.PlaylistTrackCrossRef
import com.example.data.preferences.AuraPreferencesManager
import com.example.hisab.HisabLedgerCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BackupCategory(val key: String, val label: String, val description: String) {
    NOTEBOOK_NOTES(
        "notebook_notes",
        "Notebook Notes",
        "All personal notes, titles, pinned states & edit timestamps"
    ),
    HISAB_CUSTOMERS(
        "hisab_customers",
        "My Hisaab Customers",
        "Customer & supplier profiles, phone numbers, addresses & opening balances"
    ),
    HISAB_TRANSACTIONS(
        "hisab_transactions",
        "My Hisaab Transactions",
        "Complete ledger entries, amounts, types, dates & notes"
    ),
    HISAB_BALANCES_HISTORY(
        "hisab_balances_history",
        "Customer Balances & Payment History",
        "Computed balance snapshots & scheduled payment reminders"
    ),
    APP_SETTINGS(
        "app_settings",
        "App Settings & Preferences",
        "Theme, 90 FPS preference, haptics, bubble, cursor & defaults"
    ),
    OTHER_PERSONAL_DATA(
        "other_personal_data",
        "Other Personal Text App Data",
        "Custom playlists & local display rename labels"
    )
}

data class BackupPreviewInfo(
    val schemaVersion: Int,
    val createdAtMs: Long,
    val availableCategories: Set<BackupCategory>,
    val noteCount: Int,
    val customerCount: Int,
    val transactionCount: Int,
    val reminderCount: Int,
    val hasSettings: Boolean,
    val otherItemsCount: Int,
    val fileName: String = "",
    val formatVersion: Int = 1,
    val isZipArchive: Boolean = false,
    val integrityVerified: Boolean = false,
    val playlistCount: Int = 0,
    val customLabelCount: Int = 0
)

data class CreatedArchiveResult(
    val file: File,
    val manifest: AuraArchiveManifest,
    val historyEntry: BackupHistoryEntry
)

data class RestoreSummary(
    val safetyBackupFilePath: String,
    val restoredNotes: Int = 0,
    val restoredCustomers: Int = 0,
    val restoredTransactions: Int = 0,
    val restoredReminders: Int = 0,
    val restoredSettings: Boolean = false,
    val restoredOtherItems: Int = 0,
    val restoreMode: RestoreMode = RestoreMode.MERGE,
    val skippedDuplicates: Int = 0
)

/**
 * Structured, versioned Backup & Restore engine for Aura Player.
 * - Produces integrity-checked `.aura` ZIP archives with `backup_manifest.json` and SHA-256 checksums.
 * - Preserves 100% backwards compatibility with legacy v1 JSON backups.
 * - Always creates a local safety backup BEFORE any restore operation.
 * - Runs all restore writes inside a Room `withTransaction` block for atomic rollback on failure.
 * - Supports both Merge Data (deduplicated) and Replace Existing Data modes.
 */
class AuraBackupManager(
    private val context: Context,
    private val preferences: AuraPreferencesManager
) {
    private val db = AuraDatabase.getDatabase(context)
    val historyStore = BackupHistoryStore(context)

    /**
     * Collects selected sections into structured JSON arrays/objects once so both
     * legacy JSON export and versioned `.aura` ZIP archive creation stay consistent.
     */
    private suspend fun collectBackupSections(
        selectedCategories: Set<BackupCategory>
    ): CollectedBackupSections {
        val notesArr = if (BackupCategory.NOTEBOOK_NOTES in selectedCategories) {
            serializeNotes(db.noteDao().getAllNotesSnapshot())
        } else null

        val needCustomers = BackupCategory.HISAB_CUSTOMERS in selectedCategories ||
            BackupCategory.HISAB_BALANCES_HISTORY in selectedCategories
        val customers = if (needCustomers) db.hisabDao().getAllCustomersSnapshot() else emptyList()

        val needTx = BackupCategory.HISAB_TRANSACTIONS in selectedCategories ||
            BackupCategory.HISAB_BALANCES_HISTORY in selectedCategories
        val transactions = if (needTx) db.hisabDao().getAllTransactionsSnapshot() else emptyList()

        val customersArr = if (BackupCategory.HISAB_CUSTOMERS in selectedCategories) {
            serializeCustomers(customers)
        } else null

        val transactionsArr = if (BackupCategory.HISAB_TRANSACTIONS in selectedCategories) {
            serializeTransactions(transactions)
        } else null

        var remindersArr: JSONArray? = null
        var balancesArr: JSONArray? = null
        if (BackupCategory.HISAB_BALANCES_HISTORY in selectedCategories) {
            val reminders = db.hisabDao().getAllRemindersSnapshot()
            remindersArr = serializeReminders(reminders)

            val txByCust = transactions.groupBy { it.customerId }
            balancesArr = JSONArray().apply {
                customers.forEach { c ->
                    val summary = HisabLedgerCalculator.computeCustomerSummary(c, txByCust[c.id].orEmpty())
                    put(JSONObject().apply {
                        put("customerId", c.id)
                        put("customerName", c.name)
                        put("totalGivenPaise", summary.totalGivenPaise)
                        put("totalReceivedPaise", summary.totalReceivedPaise)
                        put("netBalancePaise", summary.netBalancePaise)
                        put("transactionCount", summary.transactionCount)
                        put("lastTransactionAt", summary.lastTransactionAt ?: 0L)
                    })
                }
            }
        }

        val settingsObj = if (BackupCategory.APP_SETTINGS in selectedCategories) {
            preferences.exportSettingsJson()
        } else null

        var playlistsArr: JSONArray? = null
        var playlistTracksArr: JSONArray? = null
        var labelsArr: JSONArray? = null
        if (BackupCategory.OTHER_PERSONAL_DATA in selectedCategories) {
            playlistsArr = serializePlaylists(db.playlistDao().getAllPlaylists().first())
            playlistTracksArr = serializePlaylistTracks(db.playlistDao().getAllPlaylistTracks().first())
            labelsArr = serializeCustomLabels(db.customLabelDao().getAllCustomLabels().first())
        }

        return CollectedBackupSections(
            notes = notesArr,
            customers = customersArr,
            transactions = transactionsArr,
            reminders = remindersArr,
            balances = balancesArr,
            settings = settingsObj,
            playlists = playlistsArr,
            playlistTracks = playlistTracksArr,
            customLabels = labelsArr
        )
    }

    suspend fun createBackupJson(
        selectedCategories: Set<BackupCategory> = BackupCategory.entries.toSet()
    ): String = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val collected = collectBackupSections(selectedCategories)
        val root = JSONObject().apply {
            put("app", AuraArchiveCodec.APP_NAME)
            put("schemaVersion", SCHEMA_VERSION)
            put("createdAtMs", now)
            put("createdAtIso", AuraArchiveCodec.formatIsoTimestamp(now))
            put("categories", JSONArray(selectedCategories.map { it.key }))
        }
        val data = JSONObject()
        collected.notes?.let { data.put("notes", it) }
        collected.customers?.let { data.put("hisabCustomers", it) }
        collected.transactions?.let { data.put("hisabTransactions", it) }
        collected.reminders?.let { data.put("hisabReminders", it) }
        collected.balances?.let { data.put("hisabBalanceSnapshots", it) }
        collected.settings?.let { data.put("settings", it) }
        collected.playlists?.let { data.put("playlists", it) }
        collected.playlistTracks?.let { data.put("playlistTracks", it) }
        collected.customLabels?.let { data.put("customLabels", it) }
        root.put("data", data)
        root.toString(2)
    }

    /**
     * Creates a versioned `.aura` ZIP archive atomically in the specified directory
     * (defaults to `filesDir/aura_backups/`), updates Backup History when requested,
     * and returns the created file + manifest + history metadata.
     */
    suspend fun createBackupArchiveFile(
        selectedCategories: Set<BackupCategory> = BackupCategory.entries.toSet(),
        targetDir: File = historyStore.backupsDir,
        customFileName: String? = null,
        recordInHistory: Boolean = true
    ): CreatedArchiveResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val collected = collectBackupSections(selectedCategories)
        val entries = linkedMapOf<String, ByteArray>()

        collected.notes?.let {
            entries[AuraArchiveCodec.ENTRY_NOTES] = it.toString(2).toByteArray(Charsets.UTF_8)
        }
        collected.customers?.let {
            entries[AuraArchiveCodec.ENTRY_HISAB_CUSTOMERS] = it.toString(2).toByteArray(Charsets.UTF_8)
        }
        collected.transactions?.let {
            entries[AuraArchiveCodec.ENTRY_HISAB_TRANSACTIONS] = it.toString(2).toByteArray(Charsets.UTF_8)
        }
        collected.reminders?.let {
            entries[AuraArchiveCodec.ENTRY_HISAB_REMINDERS] = it.toString(2).toByteArray(Charsets.UTF_8)
        }
        collected.balances?.let {
            entries[AuraArchiveCodec.ENTRY_HISAB_BALANCES] = it.toString(2).toByteArray(Charsets.UTF_8)
        }
        collected.settings?.let {
            entries[AuraArchiveCodec.ENTRY_SETTINGS] = it.toString(2).toByteArray(Charsets.UTF_8)
        }
        collected.playlists?.let {
            entries[AuraArchiveCodec.ENTRY_PLAYLISTS] = it.toString(2).toByteArray(Charsets.UTF_8)
        }
        collected.playlistTracks?.let {
            entries[AuraArchiveCodec.ENTRY_PLAYLIST_TRACKS] = it.toString(2).toByteArray(Charsets.UTF_8)
        }
        collected.customLabels?.let {
            entries[AuraArchiveCodec.ENTRY_CUSTOM_LABELS] = it.toString(2).toByteArray(Charsets.UTF_8)
        }
        entries[AuraArchiveCodec.ENTRY_ATTACHMENTS_KEEP] = ByteArray(0)

        val baseManifest = AuraArchiveManifest(
            createdAtMs = now,
            createdAtIso = AuraArchiveCodec.formatIsoTimestamp(now),
            includedSections = selectedCategories.map { it.key },
            noteCount = collected.notes?.length() ?: 0,
            customerCount = collected.customers?.length() ?: 0,
            transactionCount = collected.transactions?.length() ?: 0,
            reminderCount = collected.reminders?.length() ?: 0,
            playlistCount = collected.playlists?.length() ?: 0,
            customLabelCount = collected.customLabels?.length() ?: 0,
            hasSettings = collected.settings != null
        )

        val desiredName = customFileName?.ifBlank { null }
            ?: AuraArchiveCodec.formatBackupFileName(selectedCategories, now)
        val outFile = historyStore.resolveNonOverwritingFile(targetDir, desiredName)
        val finalManifest = AuraArchiveCodec.writeArchiveAtomically(outFile, entries, baseManifest)

        val historyEntry = BackupHistoryEntry(
            fileName = outFile.name,
            createdAtMs = now,
            locationType = BackupLocationType.LOCAL_APP,
            locationLabel = "Local History",
            uriOrPath = outFile.absolutePath,
            sizeBytes = outFile.length(),
            sections = buildSectionLabels(selectedCategories),
            status = BackupHistoryEntry.STATUS_COMPLETED,
            noteCount = finalManifest.noteCount,
            customerCount = finalManifest.customerCount,
            transactionCount = finalManifest.transactionCount,
            reminderCount = finalManifest.reminderCount
        )
        if (recordInHistory) {
            historyStore.addEntry(historyEntry)
        }

        CreatedArchiveResult(file = outFile, manifest = finalManifest, historyEntry = historyEntry)
    }

    /**
     * Exports a single note as an integrity-checked `.aura` archive named after its title & date.
     */
    suspend fun exportSingleNoteArchiveFile(
        note: NoteItem,
        targetDir: File = historyStore.backupsDir
    ): CreatedArchiveResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val notesArr = serializeNotes(listOf(note))
        val entries = linkedMapOf(
            AuraArchiveCodec.ENTRY_NOTES to notesArr.toString(2).toByteArray(Charsets.UTF_8),
            AuraArchiveCodec.ENTRY_ATTACHMENTS_KEEP to ByteArray(0)
        )
        val baseManifest = AuraArchiveManifest(
            createdAtMs = now,
            createdAtIso = AuraArchiveCodec.formatIsoTimestamp(now),
            includedSections = listOf(BackupCategory.NOTEBOOK_NOTES.key),
            noteCount = 1,
            exportType = AuraArchiveManifest.EXPORT_TYPE_SINGLE_NOTE
        )
        val fileName = AuraArchiveCodec.formatSingleNoteFileName(note.title, note.createdAt)
        val outFile = historyStore.resolveNonOverwritingFile(targetDir, fileName)
        val finalManifest = AuraArchiveCodec.writeArchiveAtomically(outFile, entries, baseManifest)

        val historyEntry = BackupHistoryEntry(
            fileName = outFile.name,
            createdAtMs = now,
            locationType = BackupLocationType.LOCAL_APP,
            locationLabel = "Single Note Export",
            uriOrPath = outFile.absolutePath,
            sizeBytes = outFile.length(),
            sections = listOf("Notebook Note"),
            status = BackupHistoryEntry.STATUS_COMPLETED,
            noteCount = 1
        )
        historyStore.addEntry(historyEntry)

        CreatedArchiveResult(file = outFile, manifest = finalManifest, historyEntry = historyEntry)
    }

    suspend fun saveSafetyLocalBackup(): File = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val result = createBackupArchiveFile(
            selectedCategories = BackupCategory.entries.toSet(),
            targetDir = historyStore.safetyBackupsDir,
            customFileName = "Aura_Safety_Backup_${stamp}.aura",
            recordInHistory = false
        )
        // Retain only the latest 10 safety backups to avoid unbounded disk growth
        historyStore.safetyBackupsDir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(10)
            ?.forEach { it.delete() }
        result.file
    }

    suspend fun readBytesFromUri(uri: Uri): Result<ByteArray> = withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalArgumentException("Could not open selected backup file."))
            if (bytes.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Selected backup file is empty."))
            }
            Result.success(bytes)
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Failed to read backup file: ${e.message}"))
        }
    }

    suspend fun writeBytesToUri(uri: Uri, bytes: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: return@withContext Result.failure(IllegalStateException("Could not open destination for writing."))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Failed to save backup file: ${e.message}"))
        }
    }

    /**
     * Restores from raw backup bytes (either a versioned `.aura` ZIP archive or legacy `.json`).
     * Validates everything first, creates a safety backup, then applies DB updates atomically.
     */
    suspend fun restoreFromBackupBytes(
        bytes: ByteArray,
        selectedCategories: Set<BackupCategory>,
        restoreMode: RestoreMode = RestoreMode.MERGE
    ): Result<RestoreSummary> = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Backup file is empty."))
        }
        val parsed = if (AuraArchiveCodec.isLikelyZip(bytes)) {
            AuraArchiveCodec.readAndValidateArchive(bytes).map { payload ->
                payloadToJsonData(payload)
            }
        } else {
            runCatching {
                val root = JSONObject(bytes.toString(Charsets.UTF_8))
                root.optJSONObject("data") ?: root
            }
        }

        val data = parsed.getOrElse { err ->
            return@withContext Result.failure(err)
        }
        restoreFromParsedData(data, selectedCategories, restoreMode)
    }

    /**
     * Restores only the selected categories from a structured Aura Player backup JSON.
     * Always creates a local safety backup BEFORE writing any restored record.
     * Prevents duplicate records by matching primary keys & normalized customer phone numbers.
     */
    suspend fun restoreFromBackupJson(
        backupJson: String,
        selectedCategories: Set<BackupCategory>
    ): Result<RestoreSummary> = withContext(Dispatchers.IO) {
        val data = try {
            val root = JSONObject(backupJson)
            root.optJSONObject("data") ?: root // backwards compatibility with older exports
        } catch (e: Exception) {
            return@withContext Result.failure(
                IllegalArgumentException("Backup file could not be parsed: ${e.message}")
            )
        }
        restoreFromParsedData(data, selectedCategories, RestoreMode.MERGE)
    }

    private suspend fun restoreFromParsedData(
        data: JSONObject,
        selectedCategories: Set<BackupCategory>,
        restoreMode: RestoreMode
    ): Result<RestoreSummary> = withContext(Dispatchers.IO) {
        try {
            if (selectedCategories.isEmpty()) {
                return@withContext Result.failure(
                    IllegalArgumentException("Please select at least one section to restore.")
                )
            }

            // Always create a safety backup BEFORE touching live Room tables or preferences
            val safetyFile = saveSafetyLocalBackup()

            var notesRestored = 0
            var customersRestored = 0
            var transactionsRestored = 0
            var remindersRestored = 0
            var otherRestored = 0
            var skippedDuplicates = 0

            // Execute ALL database mutations inside a single transaction so any error rolls back cleanly
            db.withTransaction {
                // 1. Notebook Notes (exact IDs, titles, text, newlines, original timestamps, pinned state)
                if (BackupCategory.NOTEBOOK_NOTES in selectedCategories) {
                    val arr = data.optJSONArray("notes")
                    if (arr != null) {
                        if (restoreMode == RestoreMode.REPLACE) {
                            db.noteDao().deleteAll()
                        }
                        val existingNotes = if (restoreMode == RestoreMode.MERGE) {
                            db.noteDao().getAllNotesSnapshot().associateBy { it.id }
                        } else emptyMap()

                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val id = o.optString("id").ifBlank { continue }
                            val note = NoteItem(
                                id = id,
                                title = o.optString("title", ""),
                                content = o.optString("content", ""),
                                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                                updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                                isPinned = o.optBoolean("isPinned", false)
                            )
                            val existing = existingNotes[id]
                            if (restoreMode == RestoreMode.MERGE && existing == note) {
                                skippedDuplicates++
                                continue
                            }
                            db.noteDao().insert(note)
                            notesRestored++
                        }
                    }
                }

                // Clear Hisab tables in FK-safe order when replacing
                if (restoreMode == RestoreMode.REPLACE) {
                    if (BackupCategory.HISAB_BALANCES_HISTORY in selectedCategories) {
                        db.hisabDao().deleteAllReminders()
                    }
                    if (BackupCategory.HISAB_TRANSACTIONS in selectedCategories) {
                        db.hisabDao().deleteAllTransactions()
                    }
                    if (BackupCategory.HISAB_CUSTOMERS in selectedCategories) {
                        // Deleting customers cascades to transactions/reminders unless those are also replaced
                        db.hisabDao().deleteAllCustomers()
                    }
                }

                // 2. My Hisaab Customers (must precede transactions/reminders for FK integrity)
                val needCustomersForFk = BackupCategory.HISAB_CUSTOMERS in selectedCategories ||
                    BackupCategory.HISAB_TRANSACTIONS in selectedCategories ||
                    BackupCategory.HISAB_BALANCES_HISTORY in selectedCategories
                val customerIdRemap = mutableMapOf<String, String>()

                if (needCustomersForFk) {
                    val arr = data.optJSONArray("hisabCustomers")
                    if (arr != null) {
                        val existingById = db.hisabDao().getAllCustomersSnapshot().associateBy { it.id }
                        val existingByPhone = existingById.values
                            .filter { it.normalizedPhone.isNotBlank() }
                            .associateBy { it.normalizedPhone }

                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val rawId = o.optString("id").ifBlank { continue }
                            val phone = o.optString("phone", "")
                            val normPhone = o.optString("normalizedPhone").ifBlank {
                                HisabLedgerCalculator.normalizePhone(phone)
                            }
                            val existingMatch = if (restoreMode == RestoreMode.MERGE) {
                                existingById[rawId] ?: if (normPhone.isNotBlank()) existingByPhone[normPhone] else null
                            } else null

                            val targetId = existingMatch?.id ?: rawId
                            customerIdRemap[rawId] = targetId

                            if (BackupCategory.HISAB_CUSTOMERS in selectedCategories || existingMatch == null) {
                                val entity = HisabCustomerEntity(
                                    id = targetId,
                                    name = o.optString("name", existingMatch?.name ?: "Customer"),
                                    phone = phone.ifBlank { existingMatch?.phone ?: "" },
                                    normalizedPhone = normPhone.ifBlank { existingMatch?.normalizedPhone ?: "" },
                                    address = o.optString("address", existingMatch?.address ?: ""),
                                    notes = o.optString("notes", existingMatch?.notes ?: ""),
                                    customerType = o.optString("customerType", HisabCustomerEntity.TYPE_CUSTOMER),
                                    category = o.optString("category", "General"),
                                    openingBalancePaise = o.optLong("openingBalancePaise", 0L),
                                    referenceCode = o.optString("referenceCode", existingMatch?.referenceCode ?: ""),
                                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                                )
                                db.hisabDao().upsertCustomer(entity)
                                if (BackupCategory.HISAB_CUSTOMERS in selectedCategories) {
                                    customersRestored++
                                }
                            }
                        }
                    }
                }

                // 3. My Hisaab Transactions (preserving IDs, exact Long paise amounts, timestamps & order)
                if (BackupCategory.HISAB_TRANSACTIONS in selectedCategories) {
                    val arr = data.optJSONArray("hisabTransactions")
                    if (arr != null) {
                        val validCustomerIds = db.hisabDao().getAllCustomersSnapshot().map { it.id }.toSet()
                        val existingTxSnapshot = if (restoreMode == RestoreMode.MERGE) {
                            db.hisabDao().getAllTransactionsSnapshot()
                        } else emptyList()
                        val existingTxById = existingTxSnapshot.associateBy { it.id }
                        val existingSignatures = existingTxSnapshot.map {
                            TxDuplicateKey(it.customerId, it.amountPaise, it.type, it.description.trim(), it.timestamp)
                        }.toMutableSet()

                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val txId = o.optString("id").ifBlank { continue }
                            val rawCustomerId = o.optString("customerId").ifBlank { continue }
                            val resolvedCustomerId = customerIdRemap[rawCustomerId] ?: rawCustomerId
                            if (resolvedCustomerId !in validCustomerIds) continue
                            val amount = o.optLong("amountPaise", 0L)
                            if (amount <= 0L) continue
                            val tx = HisabTransactionEntity(
                                id = txId,
                                customerId = resolvedCustomerId,
                                amountPaise = amount,
                                type = o.optString("type", HisabTransactionEntity.TYPE_GIVEN),
                                description = o.optString("description", ""),
                                timestamp = o.optLong("timestamp", System.currentTimeMillis()),
                                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                                updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                            )
                            if (restoreMode == RestoreMode.MERGE) {
                                val dupKey = TxDuplicateKey(
                                    tx.customerId,
                                    tx.amountPaise,
                                    tx.type,
                                    tx.description.trim(),
                                    tx.timestamp
                                )
                                val existingById = existingTxById[txId]
                                if (existingById == tx || (existingById == null && dupKey in existingSignatures)) {
                                    skippedDuplicates++
                                    continue
                                }
                                existingSignatures.add(dupKey)
                            }
                            db.hisabDao().upsertTransaction(tx)
                            transactionsRestored++
                        }
                    }
                }

                // 4. Reminders / Payment History
                if (BackupCategory.HISAB_BALANCES_HISTORY in selectedCategories) {
                    val remArr = data.optJSONArray("hisabReminders")
                    if (remArr != null) {
                        val validCustomerIds = db.hisabDao().getAllCustomersSnapshot().map { it.id }.toSet()
                        for (i in 0 until remArr.length()) {
                            val o = remArr.optJSONObject(i) ?: continue
                            val remId = o.optString("id").ifBlank { continue }
                            val rawCustomerId = o.optString("customerId").ifBlank { continue }
                            val resolvedCustomerId = customerIdRemap[rawCustomerId] ?: rawCustomerId
                            if (resolvedCustomerId !in validCustomerIds) continue
                            db.hisabDao().upsertReminder(
                                HisabReminderEntity(
                                    id = remId,
                                    customerId = resolvedCustomerId,
                                    customerName = o.optString("customerName", "Customer"),
                                    amountPaise = o.optLong("amountPaise", 0L),
                                    message = o.optString("message", ""),
                                    scheduledAt = o.optLong("scheduledAt", System.currentTimeMillis()),
                                    isCompleted = o.optBoolean("isCompleted", false),
                                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                                    referenceCode = o.optString("referenceCode", "")
                                )
                            )
                            remindersRestored++
                        }
                    }
                }

                // 5. Other personal text data (Playlists & Custom Labels)
                if (BackupCategory.OTHER_PERSONAL_DATA in selectedCategories) {
                    if (restoreMode == RestoreMode.REPLACE) {
                        db.playlistDao().deleteAllPlaylistTracks()
                        db.playlistDao().deleteAllPlaylists()
                        db.customLabelDao().deleteAllLabels()
                    }
                    val plArr = data.optJSONArray("playlists")
                    if (plArr != null) {
                        for (i in 0 until plArr.length()) {
                            val o = plArr.optJSONObject(i) ?: continue
                            val id = o.optString("id").ifBlank { continue }
                            db.playlistDao().upsertPlaylist(
                                PlaylistEntity(
                                    id = id,
                                    name = o.optString("name", "Playlist"),
                                    description = o.optString("description", ""),
                                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                                )
                            )
                            otherRestored++
                        }
                    }
                    val ptArr = data.optJSONArray("playlistTracks")
                    if (ptArr != null) {
                        val validPlIds = db.playlistDao().getAllPlaylists().first().map { it.id }.toSet()
                        for (i in 0 until ptArr.length()) {
                            val o = ptArr.optJSONObject(i) ?: continue
                            val plId = o.optString("playlistId")
                            val mediaId = o.optString("mediaId")
                            if (plId in validPlIds && mediaId.isNotBlank()) {
                                db.playlistDao().addTrackToPlaylist(
                                    PlaylistTrackCrossRef(
                                        playlistId = plId,
                                        mediaId = mediaId,
                                        addedAt = o.optLong("addedAt", System.currentTimeMillis())
                                    )
                                )
                            }
                        }
                    }
                    val lbArr = data.optJSONArray("customLabels")
                    if (lbArr != null) {
                        for (i in 0 until lbArr.length()) {
                            val o = lbArr.optJSONObject(i) ?: continue
                            val key = o.optString("targetKey").ifBlank { continue }
                            val title = o.optString("customTitle").ifBlank { continue }
                            db.customLabelDao().upsertLabel(
                                CustomLabelEntity(
                                    targetKey = key,
                                    customTitle = title,
                                    note = o.optString("note", ""),
                                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                                )
                            )
                            otherRestored++
                        }
                    }
                }
            }

            // 6. App Settings (applied after DB transaction succeeds)
            var settingsRestored = false
            if (BackupCategory.APP_SETTINGS in selectedCategories) {
                val settingsObj = data.optJSONObject("settings")
                if (settingsObj != null) {
                    preferences.importSettingsJson(settingsObj)
                    settingsRestored = true
                }
            }

            Result.success(
                RestoreSummary(
                    safetyBackupFilePath = safetyFile.absolutePath,
                    restoredNotes = notesRestored,
                    restoredCustomers = customersRestored,
                    restoredTransactions = transactionsRestored,
                    restoredReminders = remindersRestored,
                    restoredSettings = settingsRestored,
                    restoredOtherItems = otherRestored,
                    restoreMode = restoreMode,
                    skippedDuplicates = skippedDuplicates
                )
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalArgumentException("Restore rolled back safely: ${e.message ?: "unexpected error"}")
            )
        }
    }

    private data class CollectedBackupSections(
        val notes: JSONArray?,
        val customers: JSONArray?,
        val transactions: JSONArray?,
        val reminders: JSONArray?,
        val balances: JSONArray?,
        val settings: JSONObject?,
        val playlists: JSONArray?,
        val playlistTracks: JSONArray?,
        val customLabels: JSONArray?
    )

    private data class TxDuplicateKey(
        val customerId: String,
        val amountPaise: Long,
        val type: String,
        val description: String,
        val timestamp: Long
    )

    companion object {
        const val SCHEMA_VERSION = 1

        private fun serializeNotes(notes: List<NoteItem>): JSONArray = JSONArray().apply {
            notes.forEach { n ->
                put(JSONObject().apply {
                    put("id", n.id)
                    put("title", n.title)
                    put("content", n.content)
                    put("createdAt", n.createdAt)
                    put("updatedAt", n.updatedAt)
                    put("isPinned", n.isPinned)
                })
            }
        }

        private fun serializeCustomers(customers: List<HisabCustomerEntity>): JSONArray = JSONArray().apply {
            customers.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("phone", c.phone)
                    put("normalizedPhone", c.normalizedPhone)
                    put("address", c.address)
                    put("notes", c.notes)
                    put("customerType", c.customerType)
                    put("category", c.category)
                    put("openingBalancePaise", c.openingBalancePaise)
                    put("referenceCode", c.referenceCode)
                    put("createdAt", c.createdAt)
                    put("updatedAt", c.updatedAt)
                })
            }
        }

        private fun serializeTransactions(transactions: List<HisabTransactionEntity>): JSONArray = JSONArray().apply {
            transactions.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("customerId", t.customerId)
                    put("amountPaise", t.amountPaise)
                    put("type", t.type)
                    put("description", t.description)
                    put("timestamp", t.timestamp)
                    put("createdAt", t.createdAt)
                    put("updatedAt", t.updatedAt)
                })
            }
        }

        private fun serializeReminders(reminders: List<HisabReminderEntity>): JSONArray = JSONArray().apply {
            reminders.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("customerId", r.customerId)
                    put("customerName", r.customerName)
                    put("amountPaise", r.amountPaise)
                    put("message", r.message)
                    put("scheduledAt", r.scheduledAt)
                    put("isCompleted", r.isCompleted)
                    put("createdAt", r.createdAt)
                    put("referenceCode", r.referenceCode)
                })
            }
        }

        private fun serializePlaylists(playlists: List<PlaylistEntity>): JSONArray = JSONArray().apply {
            playlists.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("description", p.description)
                    put("createdAt", p.createdAt)
                    put("updatedAt", p.updatedAt)
                })
            }
        }

        private fun serializePlaylistTracks(tracks: List<PlaylistTrackCrossRef>): JSONArray = JSONArray().apply {
            tracks.forEach { pt ->
                put(JSONObject().apply {
                    put("playlistId", pt.playlistId)
                    put("mediaId", pt.mediaId)
                    put("addedAt", pt.addedAt)
                })
            }
        }

        private fun serializeCustomLabels(labels: List<CustomLabelEntity>): JSONArray = JSONArray().apply {
            labels.forEach { l ->
                put(JSONObject().apply {
                    put("targetKey", l.targetKey)
                    put("customTitle", l.customTitle)
                    put("note", l.note)
                    put("updatedAt", l.updatedAt)
                })
            }
        }

        fun buildSectionLabels(categories: Set<BackupCategory>): List<String> = buildList {
            if (BackupCategory.NOTEBOOK_NOTES in categories) add("Notebook")
            if (BackupCategory.HISAB_CUSTOMERS in categories ||
                BackupCategory.HISAB_TRANSACTIONS in categories ||
                BackupCategory.HISAB_BALANCES_HISTORY in categories
            ) {
                add("Hisab")
            }
            if (BackupCategory.APP_SETTINGS in categories) add("Settings")
            if (BackupCategory.OTHER_PERSONAL_DATA in categories) add("Playlists & Labels")
        }

        private fun payloadToJsonData(payload: AuraArchivePayload): JSONObject {
            val data = JSONObject()
            payload.entryAsUtf8(AuraArchiveCodec.ENTRY_NOTES)?.let { data.put("notes", JSONArray(it)) }
            payload.entryAsUtf8(AuraArchiveCodec.ENTRY_HISAB_CUSTOMERS)?.let { data.put("hisabCustomers", JSONArray(it)) }
            payload.entryAsUtf8(AuraArchiveCodec.ENTRY_HISAB_TRANSACTIONS)?.let { data.put("hisabTransactions", JSONArray(it)) }
            payload.entryAsUtf8(AuraArchiveCodec.ENTRY_HISAB_REMINDERS)?.let { data.put("hisabReminders", JSONArray(it)) }
            payload.entryAsUtf8(AuraArchiveCodec.ENTRY_HISAB_BALANCES)?.let { data.put("hisabBalanceSnapshots", JSONArray(it)) }
            payload.entryAsUtf8(AuraArchiveCodec.ENTRY_SETTINGS)?.let { data.put("settings", JSONObject(it)) }
            payload.entryAsUtf8(AuraArchiveCodec.ENTRY_PLAYLISTS)?.let { data.put("playlists", JSONArray(it)) }
            payload.entryAsUtf8(AuraArchiveCodec.ENTRY_PLAYLIST_TRACKS)?.let { data.put("playlistTracks", JSONArray(it)) }
            payload.entryAsUtf8(AuraArchiveCodec.ENTRY_CUSTOM_LABELS)?.let { data.put("customLabels", JSONArray(it)) }
            return data
        }

        /**
         * Inspects raw bytes (either `.aura` ZIP archive with SHA-256 verification or legacy `.json`).
         */
        fun inspectBackupBytes(bytes: ByteArray, fileName: String = ""): Result<BackupPreviewInfo> {
            return if (AuraArchiveCodec.isLikelyZip(bytes)) {
                AuraArchiveCodec.readAndValidateArchive(bytes).map { payload ->
                    val data = payloadToJsonData(payload)
                    val available = detectAvailableCategories(data)
                    val m = payload.manifest
                    BackupPreviewInfo(
                        schemaVersion = m.dbSchemaVersion,
                        createdAtMs = m.createdAtMs,
                        availableCategories = available,
                        noteCount = data.optJSONArray("notes")?.length() ?: m.noteCount,
                        customerCount = data.optJSONArray("hisabCustomers")?.length() ?: m.customerCount,
                        transactionCount = data.optJSONArray("hisabTransactions")?.length() ?: m.transactionCount,
                        reminderCount = data.optJSONArray("hisabReminders")?.length() ?: m.reminderCount,
                        hasSettings = data.optJSONObject("settings") != null,
                        otherItemsCount = (data.optJSONArray("playlists")?.length() ?: 0) +
                            (data.optJSONArray("customLabels")?.length() ?: 0),
                        fileName = fileName,
                        formatVersion = m.formatVersion,
                        isZipArchive = true,
                        integrityVerified = true,
                        playlistCount = data.optJSONArray("playlists")?.length() ?: m.playlistCount,
                        customLabelCount = data.optJSONArray("customLabels")?.length() ?: m.customLabelCount
                    )
                }
            } else {
                inspectBackupJson(bytes.toString(Charsets.UTF_8)).map { info ->
                    info.copy(fileName = fileName, formatVersion = info.schemaVersion, isZipArchive = false)
                }
            }
        }

        fun inspectBackupJson(backupJson: String): Result<BackupPreviewInfo> {
            return try {
                val root = JSONObject(backupJson)
                val data = root.optJSONObject("data") ?: root
                val noteCount = data.optJSONArray("notes")?.length() ?: 0
                val customerCount = data.optJSONArray("hisabCustomers")?.length() ?: 0
                val txCount = data.optJSONArray("hisabTransactions")?.length() ?: 0
                val remCount = data.optJSONArray("hisabReminders")?.length() ?: 0
                val hasSettings = data.optJSONObject("settings") != null
                val playlistCount = data.optJSONArray("playlists")?.length() ?: 0
                val labelCount = data.optJSONArray("customLabels")?.length() ?: 0
                val otherCount = playlistCount + labelCount
                val available = detectAvailableCategories(data)

                Result.success(
                    BackupPreviewInfo(
                        schemaVersion = root.optInt("schemaVersion", 1),
                        createdAtMs = root.optLong("createdAtMs", root.optLong("exportedAt", 0L)),
                        availableCategories = available,
                        noteCount = noteCount,
                        customerCount = customerCount,
                        transactionCount = txCount,
                        reminderCount = remCount,
                        hasSettings = hasSettings,
                        otherItemsCount = otherCount,
                        formatVersion = root.optInt("schemaVersion", 1),
                        isZipArchive = false,
                        integrityVerified = false,
                        playlistCount = playlistCount,
                        customLabelCount = labelCount
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        private fun detectAvailableCategories(data: JSONObject): Set<BackupCategory> = buildSet {
            if (data.has("notes")) add(BackupCategory.NOTEBOOK_NOTES)
            if (data.has("hisabCustomers")) add(BackupCategory.HISAB_CUSTOMERS)
            if (data.has("hisabTransactions")) add(BackupCategory.HISAB_TRANSACTIONS)
            if (data.has("hisabReminders") || data.has("hisabBalanceSnapshots")) {
                add(BackupCategory.HISAB_BALANCES_HISTORY)
            }
            if (data.optJSONObject("settings") != null) add(BackupCategory.APP_SETTINGS)
            if (data.has("playlists") || data.has("customLabels")) {
                add(BackupCategory.OTHER_PERSONAL_DATA)
            }
        }
    }
}

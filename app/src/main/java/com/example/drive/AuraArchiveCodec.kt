package com.example.drive

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Restore conflict resolution mode shown to the user before restoring a backup.
 */
enum class RestoreMode(val label: String, val description: String) {
    MERGE(
        label = "Merge Data",
        description = "Add new records and update matching IDs without deleting your existing records."
    ),
    REPLACE(
        label = "Replace Existing Data",
        description = "Replace selected sections completely with this backup. A safety backup is saved first."
    )
}

/**
 * Metadata embedded as `backup_manifest.json` inside every `.aura` ZIP archive.
 */
data class AuraArchiveManifest(
    val formatVersion: Int = AuraArchiveCodec.CURRENT_FORMAT_VERSION,
    val appName: String = AuraArchiveCodec.APP_NAME,
    val dbSchemaVersion: Int = AuraArchiveCodec.CURRENT_DB_SCHEMA_VERSION,
    val createdAtMs: Long,
    val createdAtIso: String,
    val includedSections: List<String>,
    val noteCount: Int = 0,
    val customerCount: Int = 0,
    val transactionCount: Int = 0,
    val reminderCount: Int = 0,
    val playlistCount: Int = 0,
    val customLabelCount: Int = 0,
    val hasSettings: Boolean = false,
    val entryChecksums: Map<String, String> = emptyMap(),
    val exportType: String = EXPORT_TYPE_FULL
) {
    fun toJsonString(): String {
        val checksumsObj = JSONObject()
        entryChecksums.toSortedMap().forEach { (k, v) -> checksumsObj.put(k, v) }

        val countsObj = JSONObject().apply {
            put("notes", noteCount)
            put("customers", customerCount)
            put("transactions", transactionCount)
            put("reminders", reminderCount)
            put("playlists", playlistCount)
            put("customLabels", customLabelCount)
        }

        return JSONObject().apply {
            put("app", appName)
            put("format", "aura-archive-zip")
            put("formatVersion", formatVersion)
            put("dbSchemaVersion", dbSchemaVersion)
            put("exportType", exportType)
            put("createdAtMs", createdAtMs)
            put("createdAtIso", createdAtIso)
            put("includedSections", JSONArray(includedSections))
            put("hasSettings", hasSettings)
            put("counts", countsObj)
            put("checksums", checksumsObj)
        }.toString(2)
    }

    companion object {
        const val EXPORT_TYPE_FULL = "full_backup"
        const val EXPORT_TYPE_SINGLE_NOTE = "single_note"

        fun fromJsonString(json: String): AuraArchiveManifest {
            val obj = JSONObject(json)
            val sectionsArr = obj.optJSONArray("includedSections") ?: JSONArray()
            val sections = buildList {
                for (i in 0 until sectionsArr.length()) {
                    val value = sectionsArr.optString(i)
                    if (value.isNotBlank()) add(value)
                }
            }
            val counts = obj.optJSONObject("counts") ?: JSONObject()
            val checksumsObj = obj.optJSONObject("checksums") ?: JSONObject()
            val checksums = mutableMapOf<String, String>()
            val keys = checksumsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = checksumsObj.optString(k)
                if (v.isNotBlank()) checksums[k] = v
            }
            return AuraArchiveManifest(
                formatVersion = obj.optInt("formatVersion", 1),
                appName = obj.optString("app", AuraArchiveCodec.APP_NAME),
                dbSchemaVersion = obj.optInt("dbSchemaVersion", AuraArchiveCodec.CURRENT_DB_SCHEMA_VERSION),
                createdAtMs = obj.optLong("createdAtMs", 0L),
                createdAtIso = obj.optString("createdAtIso", ""),
                includedSections = sections,
                noteCount = counts.optInt("notes", 0),
                customerCount = counts.optInt("customers", 0),
                transactionCount = counts.optInt("transactions", 0),
                reminderCount = counts.optInt("reminders", 0),
                playlistCount = counts.optInt("playlists", 0),
                customLabelCount = counts.optInt("customLabels", 0),
                hasSettings = obj.optBoolean("hasSettings", false),
                entryChecksums = checksums,
                exportType = obj.optString("exportType", EXPORT_TYPE_FULL)
            )
        }
    }
}

data class AuraArchivePayload(
    val manifest: AuraArchiveManifest,
    val rawEntries: Map<String, ByteArray>
) {
    fun entryAsUtf8(path: String): String? = rawEntries[path]?.toString(Charsets.UTF_8)
}

/**
 * Pure ZIP archive encoder/decoder for versioned `.aura` backup files.
 *
 * Layout inside `.aura` archive:
 * - `backup_manifest.json`
 * - `notebook/notes.json`
 * - `hisab/customers.json`
 * - `hisab/transactions.json`
 * - `hisab/reminders.json`
 * - `hisab/balances.json`
 * - `metadata/playlists.json`
 * - `metadata/playlist_tracks.json`
 * - `metadata/custom_labels.json`
 * - `metadata/settings.json`
 * - `attachments/.keep`
 */
object AuraArchiveCodec {
    const val APP_NAME = "Aura Player"
    const val CURRENT_FORMAT_VERSION = 2
    const val MAX_SUPPORTED_FORMAT_VERSION = 2
    const val CURRENT_DB_SCHEMA_VERSION = 4
    const val FILE_EXTENSION = "aura"
    const val MIME_TYPE_AURA = "application/octet-stream"

    const val ENTRY_MANIFEST = "backup_manifest.json"
    const val ENTRY_NOTES = "notebook/notes.json"
    const val ENTRY_HISAB_CUSTOMERS = "hisab/customers.json"
    const val ENTRY_HISAB_TRANSACTIONS = "hisab/transactions.json"
    const val ENTRY_HISAB_REMINDERS = "hisab/reminders.json"
    const val ENTRY_HISAB_BALANCES = "hisab/balances.json"
    const val ENTRY_PLAYLISTS = "metadata/playlists.json"
    const val ENTRY_PLAYLIST_TRACKS = "metadata/playlist_tracks.json"
    const val ENTRY_CUSTOM_LABELS = "metadata/custom_labels.json"
    const val ENTRY_SETTINGS = "metadata/settings.json"
    const val ENTRY_ATTACHMENTS_KEEP = "attachments/.keep"

    private const val MAX_ENTRY_COUNT = 200
    private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 128L * 1024L * 1024L // 128 MB zip-bomb guard

    fun formatTimestampForFile(nowMs: Long): String {
        return SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date(nowMs))
    }

    fun formatIsoTimestamp(nowMs: Long): String {
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date(nowMs))
    }

    /**
     * Automatic backup file naming convention:
     * - Notebook only -> `My_Notes_YYYY-MM-DD_HH-mm-ss.aura`
     * - Hisab only    -> `My_Hisab_YYYY-MM-DD_HH-mm-ss.aura`
     * - Both / full   -> `Aura_Complete_Backup_YYYY-MM-DD_HH-mm-ss.aura`
     */
    fun formatBackupFileName(
        selectedCategories: Set<BackupCategory>,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val hasNotebook = BackupCategory.NOTEBOOK_NOTES in selectedCategories
        val hasHisab = BackupCategory.HISAB_CUSTOMERS in selectedCategories ||
            BackupCategory.HISAB_TRANSACTIONS in selectedCategories ||
            BackupCategory.HISAB_BALANCES_HISTORY in selectedCategories
        val hasOnlyNotebook = hasNotebook && !hasHisab &&
            BackupCategory.APP_SETTINGS !in selectedCategories &&
            BackupCategory.OTHER_PERSONAL_DATA !in selectedCategories
        val hasOnlyHisab = hasHisab && !hasNotebook &&
            BackupCategory.APP_SETTINGS !in selectedCategories &&
            BackupCategory.OTHER_PERSONAL_DATA !in selectedCategories

        val prefix = when {
            hasOnlyNotebook -> "My_Notes"
            hasOnlyHisab -> "My_Hisab"
            else -> "Aura_Complete_Backup"
        }
        return "${prefix}_${formatTimestampForFile(nowMs)}.$FILE_EXTENSION"
    }

    /**
     * Builds a safe filename for exporting an individual note while keeping readable characters.
     */
    fun formatSingleNoteFileName(title: String, dateMs: Long): String {
        val dateStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(dateMs))
        val cleaned = title
            .trim()
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "")
            .replace(Regex("\\s+"), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '.')
            .take(48)
            .ifBlank { "Untitled_Note" }
        return "${cleaned}_${dateStamp}.$FILE_EXTENSION"
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = CharArray(digest.size * 2)
        val digits = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex)
    }

    /**
     * Checks ZIP local file header magic bytes (`PK\x03\x04`) so legacy `.json` files
     * continue to be recognized cleanly.
     */
    fun isLikelyZip(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()
    }

    fun writeArchive(
        entries: Map<String, ByteArray>,
        manifestWithoutChecksums: AuraArchiveManifest,
        outStream: OutputStream
    ): AuraArchiveManifest {
        val checksums = sortedMapOf<String, String>()
        entries.toSortedMap().forEach { (path, data) ->
            validateSafeEntryPath(path)
            if (path != ENTRY_MANIFEST) {
                checksums[path] = sha256Hex(data)
            }
        }
        val finalManifest = manifestWithoutChecksums.copy(entryChecksums = checksums)
        val manifestBytes = finalManifest.toJsonString().toByteArray(Charsets.UTF_8)

        ZipOutputStream(outStream).use { zip ->
            zip.setLevel(6)
            // Always write manifest first for quick streaming inspection
            writeZipEntry(zip, ENTRY_MANIFEST, manifestBytes)
            entries.toSortedMap().forEach { (path, data) ->
                if (path != ENTRY_MANIFEST) {
                    writeZipEntry(zip, path, data)
                }
            }
            if (!entries.containsKey(ENTRY_ATTACHMENTS_KEEP)) {
                writeZipEntry(zip, ENTRY_ATTACHMENTS_KEEP, ByteArray(0))
            }
            zip.finish()
        }
        return finalManifest
    }

    fun writeArchiveToBytes(
        entries: Map<String, ByteArray>,
        manifestWithoutChecksums: AuraArchiveManifest
    ): Pair<ByteArray, AuraArchiveManifest> {
        val baos = ByteArrayOutputStream()
        val finalManifest = writeArchive(entries, manifestWithoutChecksums, baos)
        return baos.toByteArray() to finalManifest
    }

    /**
     * Atomically creates a `.aura` archive file via a temporary `.tmp` file so interrupted
     * writes never leave behind corrupted backups.
     */
    fun writeArchiveAtomically(
        targetFile: File,
        entries: Map<String, ByteArray>,
        manifestWithoutChecksums: AuraArchiveManifest
    ): AuraArchiveManifest {
        targetFile.parentFile?.mkdirs()
        val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        try {
            val finalManifest = FileOutputStream(tmpFile).use { fos ->
                writeArchive(entries, manifestWithoutChecksums, fos)
            }
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            return finalManifest
        } catch (e: Exception) {
            if (tmpFile.exists()) tmpFile.delete()
            throw e
        }
    }

    /**
     * Reads, validates structure, rejects zip-slip/zip-bomb anomalies, checks manifest version,
     * parses JSON payloads, and verifies SHA-256 checksums for every listed entry.
     */
    fun readAndValidateArchive(bytes: ByteArray): Result<AuraArchivePayload> {
        if (bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("Backup file is empty."))
        }
        if (!isLikelyZip(bytes)) {
            return Result.failure(IllegalArgumentException("File is not a valid .aura backup archive."))
        }

        return try {
            val entries = linkedMapOf<String, ByteArray>()
            var totalBytes = 0L
            var entryCount = 0

            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val rawName = entry.name
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }
                    validateSafeEntryPath(rawName)
                    entryCount++
                    if (entryCount > MAX_ENTRY_COUNT) {
                        throw IllegalArgumentException("Backup archive contains too many entries.")
                    }

                    val buffer = ByteArray(8192)
                    val baos = ByteArrayOutputStream()
                    while (true) {
                        val read = zis.read(buffer)
                        if (read == -1) break
                        totalBytes += read
                        if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                            throw IllegalArgumentException("Backup archive exceeds safe size limit.")
                        }
                        baos.write(buffer, 0, read)
                    }
                    entries[rawName] = baos.toByteArray()
                    zis.closeEntry()
                }
            }

            val manifestBytes = entries[ENTRY_MANIFEST]
                ?: return Result.failure(IllegalArgumentException("Backup archive is missing backup_manifest.json."))

            val manifest = AuraArchiveManifest.fromJsonString(manifestBytes.toString(Charsets.UTF_8))

            if (manifest.appName != APP_NAME) {
                return Result.failure(
                    IllegalArgumentException("Backup belongs to '${manifest.appName}', not $APP_NAME.")
                )
            }
            if (manifest.formatVersion <= 0 || manifest.formatVersion > MAX_SUPPORTED_FORMAT_VERSION) {
                return Result.failure(
                    IllegalArgumentException(
                        "Unsupported backup version (v${manifest.formatVersion}). Please update Aura Player."
                    )
                )
            }

            // Verify SHA-256 integrity checksums for every manifest-listed entry
            manifest.entryChecksums.forEach { (path, expectedHash) ->
                val data = entries[path]
                    ?: return Result.failure(
                        IllegalArgumentException("Corrupted backup: missing file '$path'.")
                    )
                val actualHash = sha256Hex(data)
                if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                    return Result.failure(
                        IllegalArgumentException("Corrupted backup: checksum mismatch for '$path'.")
                    )
                }
            }

            // Pre-validate every JSON file inside the archive before any DB write occurs
            entries.forEach { (path, data) ->
                if (path.endsWith(".json", ignoreCase = true)) {
                    val text = data.toString(Charsets.UTF_8).trim()
                    if (text.startsWith("[")) {
                        JSONArray(text)
                    } else {
                        JSONObject(text)
                    }
                }
            }

            Result.success(AuraArchivePayload(manifest = manifest, rawEntries = entries))
        } catch (e: Exception) {
            Result.failure(
                IllegalArgumentException(
                    "Backup archive could not be verified: ${e.message ?: "corrupted file"}"
                )
            )
        }
    }

    private fun writeZipEntry(zip: ZipOutputStream, path: String, data: ByteArray) {
        val entry = ZipEntry(path).apply {
            size = data.size.toLong()
        }
        zip.putNextEntry(entry)
        if (data.isNotEmpty()) {
            zip.write(data)
        }
        zip.closeEntry()
    }

    private fun validateSafeEntryPath(path: String) {
        if (path.isBlank() ||
            path.startsWith("/") ||
            path.startsWith("\\") ||
            path.contains("..") ||
            path.contains(":")
        ) {
            throw SecurityException("Unsafe archive entry path: $path")
        }
    }
}

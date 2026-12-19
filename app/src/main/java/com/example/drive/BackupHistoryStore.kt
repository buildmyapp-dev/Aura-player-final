package com.example.drive

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

enum class BackupLocationType(val label: String) {
    LOCAL_APP("Local History"),
    LOCAL_SAF("Device Storage"),
    GOOGLE_DRIVE("Google Drive")
}

data class BackupHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val createdAtMs: Long,
    val locationType: BackupLocationType,
    val locationLabel: String,
    val uriOrPath: String = "",
    val driveFileId: String? = null,
    val sizeBytes: Long,
    val sections: List<String>,
    val status: String = STATUS_COMPLETED,
    val noteCount: Int = 0,
    val customerCount: Int = 0,
    val transactionCount: Int = 0,
    val reminderCount: Int = 0
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("fileName", fileName)
        put("createdAtMs", createdAtMs)
        put("locationType", locationType.name)
        put("locationLabel", locationLabel)
        put("uriOrPath", uriOrPath)
        if (!driveFileId.isNullOrBlank()) put("driveFileId", driveFileId)
        put("sizeBytes", sizeBytes)
        put("sections", JSONArray(sections))
        put("status", status)
        put("noteCount", noteCount)
        put("customerCount", customerCount)
        put("transactionCount", transactionCount)
        put("reminderCount", reminderCount)
    }

    companion object {
        const val STATUS_COMPLETED = "Completed"
        const val STATUS_UPLOADED = "Uploaded to Drive"
        const val STATUS_EXPORTED = "Saved to Device"
        const val STATUS_RESTORED = "Restored"

        fun fromJson(obj: JSONObject): BackupHistoryEntry? {
            val fileName = obj.optString("fileName").ifBlank { return null }
            val sectionsArr = obj.optJSONArray("sections") ?: JSONArray()
            val sections = buildList {
                for (i in 0 until sectionsArr.length()) {
                    val value = sectionsArr.optString(i)
                    if (value.isNotBlank()) add(value)
                }
            }
            val locType = BackupLocationType.entries.firstOrNull {
                it.name == obj.optString("locationType")
            } ?: BackupLocationType.LOCAL_APP
            return BackupHistoryEntry(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                fileName = fileName,
                createdAtMs = obj.optLong("createdAtMs", 0L),
                locationType = locType,
                locationLabel = obj.optString("locationLabel", locType.label),
                uriOrPath = obj.optString("uriOrPath", ""),
                driveFileId = obj.optString("driveFileId").ifBlank { null },
                sizeBytes = obj.optLong("sizeBytes", 0L),
                sections = sections,
                status = obj.optString("status", STATUS_COMPLETED),
                noteCount = obj.optInt("noteCount", 0),
                customerCount = obj.optInt("customerCount", 0),
                transactionCount = obj.optInt("transactionCount", 0),
                reminderCount = obj.optInt("reminderCount", 0)
            )
        }
    }
}

/**
 * Persists local Backup History metadata in SharedPreferences without altering the Room DB schema.
 * Also manages atomic storage of `.aura` backup files under `filesDir/aura_backups/`.
 */
class BackupHistoryStore(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val backupsDir: File
        get() = File(context.filesDir, BACKUPS_FOLDER_NAME).apply { mkdirs() }

    val safetyBackupsDir: File
        get() = File(context.filesDir, SAFETY_BACKUPS_FOLDER_NAME).apply { mkdirs() }

    fun loadHistory(): List<BackupHistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    BackupHistoryEntry.fromJson(obj)?.let { add(it) }
                }
            }.sortedByDescending { it.createdAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addEntry(entry: BackupHistoryEntry): List<BackupHistoryEntry> {
        val updated = (listOf(entry) + loadHistory().filterNot { it.id == entry.id })
            .sortedByDescending { it.createdAtMs }
            .take(MAX_HISTORY_ENTRIES)
        saveHistory(updated)
        return updated
    }

    fun updateEntry(
        entryId: String,
        status: String? = null,
        driveFileId: String? = null,
        locationLabel: String? = null
    ): List<BackupHistoryEntry> {
        val updated = loadHistory().map { existing ->
            if (existing.id == entryId) {
                existing.copy(
                    status = status ?: existing.status,
                    driveFileId = driveFileId ?: existing.driveFileId,
                    locationLabel = locationLabel ?: existing.locationLabel
                )
            } else {
                existing
            }
        }
        saveHistory(updated)
        return updated
    }

    fun removeEntry(entryId: String, deleteLocalFile: Boolean = true): List<BackupHistoryEntry> {
        val current = loadHistory()
        val target = current.firstOrNull { it.id == entryId }
        if (deleteLocalFile && target != null && target.locationType == BackupLocationType.LOCAL_APP) {
            val file = File(target.uriOrPath)
            if (file.exists() && isInsideManagedDir(file)) {
                file.delete()
            }
        }
        val updated = current.filterNot { it.id == entryId }
        saveHistory(updated)
        return updated
    }

    /**
     * Saves bytes atomically under `filesDir/aura_backups/` via a `.tmp` file.
     * Appends a numeric suffix if a file with the same name already exists so existing backups
     * are never silently overwritten.
     */
    fun saveBytesAtomically(requestedFileName: String, bytes: ByteArray): File {
        val dir = backupsDir
        val targetFile = resolveNonOverwritingFile(dir, requestedFileName)
        val tmpFile = File(dir, "${targetFile.name}.tmp")
        try {
            FileOutputStream(tmpFile).use { fos ->
                fos.write(bytes)
                fos.flush()
            }
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            return targetFile
        } catch (e: Exception) {
            if (tmpFile.exists()) tmpFile.delete()
            throw e
        }
    }

    fun resolveNonOverwritingFile(dir: File, requestedName: String): File {
        dir.mkdirs()
        val candidate = File(dir, requestedName)
        if (!candidate.exists()) return candidate
        val dotIndex = requestedName.lastIndexOf('.')
        val base = if (dotIndex > 0) requestedName.substring(0, dotIndex) else requestedName
        val ext = if (dotIndex > 0) requestedName.substring(dotIndex) else ""
        var counter = 2
        while (counter <= 999) {
            val alt = File(dir, "${base}_${counter}$ext")
            if (!alt.exists()) return alt
            counter++
        }
        return File(dir, "${base}_${System.currentTimeMillis()}$ext")
    }

    fun saveLastSafTreeUri(uriString: String?) {
        prefs.edit().apply {
            if (uriString.isNullOrBlank()) remove(KEY_LAST_SAF_TREE_URI)
            else putString(KEY_LAST_SAF_TREE_URI, uriString)
        }.apply()
    }

    fun getLastSafTreeUri(): String? = prefs.getString(KEY_LAST_SAF_TREE_URI, null)

    private fun isInsideManagedDir(file: File): Boolean {
        return try {
            val canonicalTarget = file.canonicalPath
            canonicalTarget.startsWith(backupsDir.canonicalPath) ||
                canonicalTarget.startsWith(safetyBackupsDir.canonicalPath)
        } catch (_: Exception) {
            false
        }
    }

    private fun saveHistory(entries: List<BackupHistoryEntry>) {
        val arr = JSONArray()
        entries.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_HISTORY_JSON, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "aura_backup_history_prefs"
        private const val KEY_HISTORY_JSON = "history_entries_json"
        private const val KEY_LAST_SAF_TREE_URI = "last_saf_tree_uri"
        private const val BACKUPS_FOLDER_NAME = "aura_backups"
        private const val SAFETY_BACKUPS_FOLDER_NAME = "safety_backups"
        private const val MAX_HISTORY_ENTRIES = 100
    }
}

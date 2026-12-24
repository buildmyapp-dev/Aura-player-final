package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.drive.AuraArchiveCodec
import com.example.drive.AuraArchiveManifest
import com.example.drive.AuraBackupManager
import com.example.drive.BackupCategory
import com.example.drive.BackupHistoryEntry
import com.example.drive.BackupHistoryStore
import com.example.drive.BackupLocationType
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupRestoreSystemTest {

    @Test
    fun backupFileNamesFollowRequiredConventionForNotebookHisabAndBoth() {
        val fixedTimeMs = 1_797_690_600_000L // deterministic valid timestamp

        val noteName = AuraArchiveCodec.formatBackupFileName(
            setOf(BackupCategory.NOTEBOOK_NOTES),
            fixedTimeMs
        )
        assertTrue(noteName.startsWith("My_Notes_"))
        assertTrue(noteName.endsWith(".aura"))

        val hisabName = AuraArchiveCodec.formatBackupFileName(
            setOf(BackupCategory.HISAB_CUSTOMERS, BackupCategory.HISAB_TRANSACTIONS),
            fixedTimeMs
        )
        assertTrue(hisabName.startsWith("My_Hisab_"))
        assertTrue(hisabName.endsWith(".aura"))

        val bothName = AuraArchiveCodec.formatBackupFileName(
            setOf(
                BackupCategory.NOTEBOOK_NOTES,
                BackupCategory.HISAB_CUSTOMERS,
                BackupCategory.HISAB_TRANSACTIONS
            ),
            fixedTimeMs
        )
        assertTrue(bothName.startsWith("Aura_Complete_Backup_"))
        assertTrue(bothName.endsWith(".aura"))
    }

    @Test
    fun singleNoteFileNameSanitizesInvalidCharactersAndPreservesUnicode() {
        val name = AuraArchiveCodec.formatSingleNoteFileName("दुकान / हिसाब: Q4*?", 1_700_000_000_000L)
        assertFalse(name.contains('/'))
        assertFalse(name.contains(':'))
        assertFalse(name.contains('*'))
        assertFalse(name.contains('?'))
        assertTrue(name.contains("दुकान"))
        assertTrue(name.endsWith(".aura"))

        val blankName = AuraArchiveCodec.formatSingleNoteFileName("   ", 1_700_000_000_000L)
        assertTrue(blankName.startsWith("Untitled_Note_"))
        assertTrue(blankName.endsWith(".aura"))
    }

    @Test
    fun archiveRoundTripPreservesUnicodeNewlinesExactPaiseAndTimestamps() {
        val originalCreatedAt = 1_690_000_123_456L
        val originalUpdatedAt = 1_695_000_789_012L
        val noteContent = "रामू से उधार हिसाब 📒\nLine 2: حساب کتاب\n₹5,000.50 बाकी"

        val notesArr = JSONArray().put(
            JSONObject().apply {
                put("id", "note-1")
                put("title", "दुकान डायरी")
                put("content", noteContent)
                put("createdAt", originalCreatedAt)
                put("updatedAt", originalUpdatedAt)
                put("isPinned", true)
            }
        )
        val customersArr = JSONArray().put(
            JSONObject().apply {
                put("id", "cust-1")
                put("name", "रामू किराना")
                put("phone", "9876543210")
                put("normalizedPhone", "9876543210")
                put("openingBalancePaise", 125050L)
                put("referenceCode", "RAMU-2026-01")
                put("createdAt", originalCreatedAt)
                put("updatedAt", originalUpdatedAt)
            }
        )
        val txArr = JSONArray().put(
            JSONObject().apply {
                put("id", "tx-1")
                put("customerId", "cust-1")
                put("amountPaise", 500000L) // ₹5,000 exact
                put("type", "GIVEN")
                put("description", "सामान उधार — حساب")
                put("timestamp", originalCreatedAt)
                put("createdAt", originalCreatedAt)
                put("updatedAt", originalUpdatedAt)
            }
        )

        val entries = linkedMapOf(
            AuraArchiveCodec.ENTRY_NOTES to notesArr.toString(2).toByteArray(Charsets.UTF_8),
            AuraArchiveCodec.ENTRY_HISAB_CUSTOMERS to customersArr.toString(2).toByteArray(Charsets.UTF_8),
            AuraArchiveCodec.ENTRY_HISAB_TRANSACTIONS to txArr.toString(2).toByteArray(Charsets.UTF_8)
        )
        val manifest = AuraArchiveManifest(
            createdAtMs = 1_700_000_000_000L,
            createdAtIso = AuraArchiveCodec.formatIsoTimestamp(1_700_000_000_000L),
            includedSections = listOf("notebook_notes", "hisab_customers", "hisab_transactions"),
            noteCount = 1,
            customerCount = 1,
            transactionCount = 1
        )

        val (zipBytes, writtenManifest) = AuraArchiveCodec.writeArchiveToBytes(entries, manifest)
        assertTrue(AuraArchiveCodec.isLikelyZip(zipBytes))
        assertEquals(3, writtenManifest.entryChecksums.size)

        val preview = AuraBackupManager.inspectBackupBytes(zipBytes, "Aura_Backup_test.aura").getOrThrow()
        assertTrue(preview.isZipArchive)
        assertTrue(preview.integrityVerified)
        assertEquals(AuraArchiveCodec.CURRENT_FORMAT_VERSION, preview.formatVersion)
        assertEquals(1, preview.noteCount)
        assertEquals(1, preview.customerCount)
        assertEquals(1, preview.transactionCount)

        val payload = AuraArchiveCodec.readAndValidateArchive(zipBytes).getOrThrow()
        val restoredNote = JSONArray(payload.entryAsUtf8(AuraArchiveCodec.ENTRY_NOTES)!!).getJSONObject(0)
        assertEquals(noteContent, restoredNote.getString("content"))
        assertEquals(originalCreatedAt, restoredNote.getLong("createdAt"))
        assertEquals(originalUpdatedAt, restoredNote.getLong("updatedAt"))
        assertTrue(restoredNote.getBoolean("isPinned"))

        val restoredTx = JSONArray(payload.entryAsUtf8(AuraArchiveCodec.ENTRY_HISAB_TRANSACTIONS)!!).getJSONObject(0)
        assertEquals(500000L, restoredTx.getLong("amountPaise"))
        assertEquals(originalCreatedAt, restoredTx.getLong("timestamp"))
        assertEquals("सामान उधार — حساب", restoredTx.getString("description"))

        val restoredCustomer = JSONArray(payload.entryAsUtf8(AuraArchiveCodec.ENTRY_HISAB_CUSTOMERS)!!).getJSONObject(0)
        assertEquals("RAMU-2026-01", restoredCustomer.getString("referenceCode"))
    }

    @Test
    fun corruptedChecksumTruncatedArchiveAndZipSlipAreRejected() {
        val originalNotes = JSONArray().put(
            JSONObject().apply {
                put("id", "n1")
                put("title", "Safe")
                put("content", "Original text")
            }
        ).toString().toByteArray(Charsets.UTF_8)
        val manifest = AuraArchiveManifest(
            createdAtMs = 1_700_000_000_000L,
            createdAtIso = AuraArchiveCodec.formatIsoTimestamp(1_700_000_000_000L),
            includedSections = listOf("notebook_notes"),
            noteCount = 1
        )
        val (validBytes, writtenManifest) = AuraArchiveCodec.writeArchiveToBytes(
            mapOf(AuraArchiveCodec.ENTRY_NOTES to originalNotes),
            manifest
        )

        // 1. Tampered file inside ZIP fails SHA-256 verification
        val tamperedOut = ByteArrayOutputStream()
        ZipOutputStream(tamperedOut).use { zip ->
            zip.putNextEntry(ZipEntry(AuraArchiveCodec.ENTRY_MANIFEST))
            zip.write(writtenManifest.toJsonString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(AuraArchiveCodec.ENTRY_NOTES))
            zip.write("[{\"id\":\"n1\",\"title\":\"Hacked\",\"content\":\"Tampered\"}]".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        assertTrue(AuraArchiveCodec.readAndValidateArchive(tamperedOut.toByteArray()).isFailure)

        // 2. Truncated archive fails cleanly
        val truncated = validBytes.copyOf(validBytes.size / 2)
        assertTrue(AuraArchiveCodec.readAndValidateArchive(truncated).isFailure)

        // 3. Zip-slip entry path fails cleanly
        val slipOut = ByteArrayOutputStream()
        ZipOutputStream(slipOut).use { zip ->
            zip.putNextEntry(ZipEntry("../evil.json"))
            zip.write("{}".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        assertTrue(AuraArchiveCodec.readAndValidateArchive(slipOut.toByteArray()).isFailure)

        // 4. Unsupported future formatVersion fails cleanly
        val futureManifest = writtenManifest.copy(formatVersion = 99)
        val futureOut = ByteArrayOutputStream()
        ZipOutputStream(futureOut).use { zip ->
            zip.putNextEntry(ZipEntry(AuraArchiveCodec.ENTRY_MANIFEST))
            zip.write(futureManifest.toJsonString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(AuraArchiveCodec.ENTRY_NOTES))
            zip.write(originalNotes)
            zip.closeEntry()
        }
        assertTrue(AuraArchiveCodec.readAndValidateArchive(futureOut.toByteArray()).isFailure)
    }

    @Test
    fun legacyJsonBackupRemainsSupportedByInspectBackupBytes() {
        val legacyJson = """
            {
              "app": "Aura Player",
              "schemaVersion": 1,
              "createdAtMs": 1700000000000,
              "data": {
                "notes": [{"id":"n1","title":"Old Note","content":"Hello","createdAt":10,"updatedAt":20,"isPinned":false}]
              }
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        assertFalse(AuraArchiveCodec.isLikelyZip(legacyJson))
        val preview = AuraBackupManager.inspectBackupBytes(legacyJson, "legacy.json").getOrThrow()
        assertFalse(preview.isZipArchive)
        assertFalse(preview.integrityVerified)
        assertEquals(1, preview.noteCount)
        assertTrue(BackupCategory.NOTEBOOK_NOTES in preview.availableCategories)
    }

    @Test
    fun backupHistoryStorePersistsUpdatesAndRemovesEntries() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = BackupHistoryStore(context)
        val entry = BackupHistoryEntry(
            id = "hist-1",
            fileName = "My_Note_2026-12-19_14-30-00.aura",
            createdAtMs = 1_797_690_600_000L,
            locationType = BackupLocationType.LOCAL_APP,
            locationLabel = "Local History",
            uriOrPath = store.backupsDir.absolutePath + "/My_Note_2026-12-19_14-30-00.aura",
            sizeBytes = 2048L,
            sections = listOf("Notebook"),
            noteCount = 4
        )
        store.addEntry(entry)
        assertEquals(1, store.loadHistory().count { it.id == "hist-1" })

        store.updateEntry("hist-1", status = BackupHistoryEntry.STATUS_UPLOADED, driveFileId = "drv_123")
        val updated = store.loadHistory().first { it.id == "hist-1" }
        assertEquals(BackupHistoryEntry.STATUS_UPLOADED, updated.status)
        assertEquals("drv_123", updated.driveFileId)

        store.removeEntry("hist-1", deleteLocalFile = false)
        assertTrue(store.loadHistory().none { it.id == "hist-1" })
    }
}

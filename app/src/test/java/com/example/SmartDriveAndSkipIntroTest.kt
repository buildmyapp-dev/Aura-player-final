package com.example

import com.example.data.model.MediaItem
import com.example.drive.BackupCategory
import com.example.drive.DriveUploadVerifier
import com.example.player.SmartIntroSkipEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests covering:
 *  - Permanent single-file Google Drive backup names, versioning, duplicate detection & date formatting
 *  - Permanent Skip Intro priority matrix (Disabled > Manual > Automatic > 00:00)
 *  - Manual timestamp preservation when global Auto Skip Intro is OFF or during file rescan
 *  - Song menu status labels ("Manual", "Automatic", "Not configured", "Off")
 */
class SmartDriveAndSkipIntroTest {

    private fun audioTrack(
        id: String = "track-1",
        durationSec: Long = 200L,
        size: Long = 4_500_000L,
        detectedStartMs: Long = -1L,
        manualStartMs: Long = -1L,
        disabled: Boolean = false
    ) = MediaItem(
        id = id,
        name = "Test Song.mp3",
        type = "audio",
        size = size,
        duration = durationSec,
        uri = "content://media/external/audio/media/$id",
        folder = "Music",
        format = "MP3",
        artist = "Artist",
        album = "Album",
        bitrate = null,
        addedAt = 1_700_000_000_000L,
        introDetectedStartMs = detectedStartMs,
        introManualStartMs = manualStartMs,
        introSkipDisabled = disabled
    )

    // ------------------------------------------------------------------
    // 1. GOOGLE DRIVE PERMANENT FILE NAMES & DUPLICATE PREVENTION
    // ------------------------------------------------------------------

    @Test
    fun permanentDriveFileNames_matchContractExactly() {
        assertEquals(
            "Aura_Player_My_Hisab_Backup",
            DriveUploadVerifier.permanentFileNameForScope("hisab")
        )
        assertEquals(
            "Aura_Player_My_Hisab_Backup",
            DriveUploadVerifier.permanentFileNameForScope("HISAB")
        )
        assertEquals(
            "Aura_Player_Notebook_Backup",
            DriveUploadVerifier.permanentFileNameForScope("notebook")
        )
        assertNull(DriveUploadVerifier.permanentFileNameForScope("music"))
        assertNull(DriveUploadVerifier.permanentFileNameForScope("videos"))
        assertNull(DriveUploadVerifier.permanentFileNameForScope("vault"))
    }

    @Test
    fun backupVersion_incrementsMonotonically() {
        assertEquals(1, DriveUploadVerifier.nextBackupVersion(0))
        assertEquals(1, DriveUploadVerifier.nextBackupVersion(-3))
        assertEquals(2, DriveUploadVerifier.nextBackupVersion(1))
        assertEquals(5, DriveUploadVerifier.nextBackupVersion(4))
    }

    @Test
    fun duplicateFileMatch_detectsExistingPermanentBackupByScopeOrExactName() {
        assertTrue(
            DriveUploadVerifier.isDuplicateFileMatch(
                expectedScope = "hisab",
                expectedName = "Aura_Player_My_Hisab_Backup",
                fileScope = "hisab",
                fileName = "legacy_name.aura"
            )
        )
        assertTrue(
            DriveUploadVerifier.isDuplicateFileMatch(
                expectedScope = "notebook",
                expectedName = "Aura_Player_Notebook_Backup",
                fileScope = "",
                fileName = "Aura_Player_Notebook_Backup"
            )
        )
        assertFalse(
            DriveUploadVerifier.isDuplicateFileMatch(
                expectedScope = "hisab",
                expectedName = "Aura_Player_My_Hisab_Backup",
                fileScope = "notebook",
                fileName = "Aura_Player_Notebook_Backup"
            )
        )
    }

    @Test
    fun formatBackupDateTime_handlesNeverAndValidTimestamp() {
        assertEquals("Never backed up", DriveUploadVerifier.formatBackupDateTime(0L))
        val formatted = DriveUploadVerifier.formatBackupDateTime(1_760_000_000_000L)
        assertTrue("Expected formatted date containing year", formatted.contains("2025"))
    }

    @Test
    fun driveScope_allowsOnlyNotebookAndMyHisabCategories() {
        assertEquals(setOf(BackupCategory.NOTEBOOK_NOTES), DriveUploadVerifier.allowedDriveBackupCategories("notebook"))
        assertEquals(
            setOf(
                BackupCategory.HISAB_CUSTOMERS,
                BackupCategory.HISAB_TRANSACTIONS,
                BackupCategory.HISAB_BALANCES_HISTORY
            ),
            DriveUploadVerifier.allowedDriveBackupCategories("hisab")
        )
        assertTrue(DriveUploadVerifier.allowedDriveBackupCategories("songs").isEmpty())
    }

    // ------------------------------------------------------------------
    // 2. SKIP INTRO PRIORITY MATRIX & PERMANENT MANUAL SETTINGS
    // ------------------------------------------------------------------

    @Test
    fun resolvePlaybackStartMs_manualAlwaysOverridesAutomatic() {
        val start = SmartIntroSkipEngine.resolvePlaybackStartMs(
            detectedVocalStartMs = 18_000L,
            manualStartMs = 32_000L,
            disabledForSong = false,
            durationMs = 200_000L,
            globalAutoEnabled = true,
            manualActiveWhenGlobalOff = true,
            confidence = 0.95f,
            isFresh = true
        )
        assertEquals(32_000L, start)
    }

    @Test
    fun resolvePlaybackStartMs_manualSurvivesWhenGlobalAutoIsOff() {
        val activeWhenOff = SmartIntroSkipEngine.resolvePlaybackStartMs(
            detectedVocalStartMs = 18_000L,
            manualStartMs = 24_000L,
            disabledForSong = false,
            durationMs = 200_000L,
            globalAutoEnabled = false,
            manualActiveWhenGlobalOff = true,
            confidence = 0.95f,
            isFresh = true
        )
        assertEquals(24_000L, activeWhenOff)

        val pausedWhenOff = SmartIntroSkipEngine.resolvePlaybackStartMs(
            detectedVocalStartMs = 18_000L,
            manualStartMs = 24_000L,
            disabledForSong = false,
            durationMs = 200_000L,
            globalAutoEnabled = false,
            manualActiveWhenGlobalOff = false,
            confidence = 0.95f,
            isFresh = true
        )
        assertEquals(0L, pausedWhenOff)
    }

    @Test
    fun resolvePlaybackStartMs_autoFallsBackWhenOffOrStaleOrLowConfidence() {
        assertEquals(
            15_000L,
            SmartIntroSkipEngine.resolvePlaybackStartMs(
                detectedVocalStartMs = 18_000L,
                manualStartMs = -1L,
                disabledForSong = false,
                durationMs = 200_000L,
                globalAutoEnabled = true,
                confidence = 0.90f,
                isFresh = true
            )
        )
        assertEquals(
            0L,
            SmartIntroSkipEngine.resolvePlaybackStartMs(
                detectedVocalStartMs = 18_000L,
                manualStartMs = -1L,
                disabledForSong = false,
                durationMs = 200_000L,
                globalAutoEnabled = false,
                confidence = 0.90f,
                isFresh = true
            )
        )
        assertEquals(
            0L,
            SmartIntroSkipEngine.resolvePlaybackStartMs(
                detectedVocalStartMs = 18_000L,
                manualStartMs = -1L,
                disabledForSong = false,
                durationMs = 200_000L,
                globalAutoEnabled = true,
                confidence = 0.90f,
                isFresh = false
            )
        )
        assertEquals(
            0L,
            SmartIntroSkipEngine.resolvePlaybackStartMs(
                detectedVocalStartMs = 18_000L,
                manualStartMs = -1L,
                disabledForSong = false,
                durationMs = 200_000L,
                globalAutoEnabled = true,
                confidence = 0.45f,
                isFresh = true
            )
        )
    }

    @Test
    fun needsReanalysis_neverOverwritesManualSongSetting() {
        val manualTrack = audioTrack(detectedStartMs = -1L, manualStartMs = 28_000L)
        assertFalse(SmartIntroSkipEngine.needsReanalysis(manualTrack, cachedFingerprint = "different:fp"))

        val autoTrack = audioTrack(detectedStartMs = -1L, manualStartMs = -1L)
        assertTrue(SmartIntroSkipEngine.needsReanalysis(autoTrack, cachedFingerprint = null))
    }

    @Test
    fun disabledSong_alwaysPlaysFromZeroEvenWithManualTimestamp() {
        val start = SmartIntroSkipEngine.resolvePlaybackStartMs(
            detectedVocalStartMs = 18_000L,
            manualStartMs = 30_000L,
            disabledForSong = true,
            durationMs = 200_000L,
            globalAutoEnabled = true,
            manualActiveWhenGlobalOff = true,
            confidence = 0.95f,
            isFresh = true
        )
        assertEquals(0L, start)
    }

    @Test
    fun skipModeLabelsAndMenuDetails_reflectExactSongState() {
        val manual = audioTrack(manualStartMs = 32_000L, detectedStartMs = 18_000L)
        assertEquals("Manual", SmartIntroSkipEngine.skipModeLabel(manual, globalAutoEnabled = true, manualActiveWhenGlobalOff = true))
        assertEquals("Manual • 00:32", SmartIntroSkipEngine.skipMenuDetailText(manual, globalAutoEnabled = true, manualActiveWhenGlobalOff = true))
        assertEquals("Manual (Paused)", SmartIntroSkipEngine.skipModeLabel(manual, globalAutoEnabled = false, manualActiveWhenGlobalOff = false))

        val auto = audioTrack(manualStartMs = -1L, detectedStartMs = 18_000L)
        assertEquals("Automatic", SmartIntroSkipEngine.skipModeLabel(auto, globalAutoEnabled = true))
        assertEquals("Automatic • 00:15", SmartIntroSkipEngine.skipMenuDetailText(auto, globalAutoEnabled = true))
        assertEquals("Not configured", SmartIntroSkipEngine.skipModeLabel(auto, globalAutoEnabled = false))

        val unconfigured = audioTrack(manualStartMs = -1L, detectedStartMs = -1L)
        assertEquals("Not configured", SmartIntroSkipEngine.skipModeLabel(unconfigured, globalAutoEnabled = true))
        assertEquals("Not configured", SmartIntroSkipEngine.skipMenuDetailText(unconfigured, globalAutoEnabled = true))

        val off = audioTrack(manualStartMs = 32_000L, disabled = true)
        assertEquals("Off", SmartIntroSkipEngine.skipModeLabel(off, globalAutoEnabled = true))
        assertEquals("Disabled (00:00)", SmartIntroSkipEngine.skipMenuDetailText(off, globalAutoEnabled = true))
    }
}

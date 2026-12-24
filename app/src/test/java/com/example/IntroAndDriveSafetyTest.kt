package com.example

import com.example.data.model.MediaItem
import com.example.drive.BackupCategory
import com.example.drive.DriveUploadVerifier
import com.example.player.AuraAudioPlayer
import com.example.player.SmartIntroSkipEngine
import com.example.ui.music.filterAndSortMusicTracks
import com.example.ui.music.nextMusicSortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntroAndDriveSafetyTest {

    private fun sampleTrack(
        id: String,
        name: String,
        size: Long = 4_000_000L,
        durationSec: Long = 180L,
        playCount: Int = 0,
        lastPlayedAt: Long = 0L,
        introDetectedStartMs: Long = -1L
    ) = MediaItem(
        id = id,
        name = name,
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
        playCount = playCount,
        lastPlayedAt = lastPlayedAt,
        introDetectedStartMs = introDetectedStartMs
    )

    // ------------------------------------------------------------------
    // 1. SMART AUTOMATIC INTRO DETECTION
    // ------------------------------------------------------------------

    @Test
    fun richFrameDetector_skipsSpokenIntroAndFindsTonalSongStart() {
        val totalFrames = 260 // 26 seconds at 100ms per frame
        val rms = FloatArray(totalFrames)
        val zcr = FloatArray(totalFrames)
        val periodicity = FloatArray(totalFrames)

        // 0..11s: intermittent spoken intro with pauses, noisy ZCR, weak periodicity
        for (i in 0 until 110) {
            val speaking = (i % 7) in 0..3
            rms[i] = if (speaking) 0.24f else 0.01f
            zcr[i] = if (i % 2 == 0) 0.36f else 0.09f
            periodicity[i] = 0.14f
        }
        // 11..15s: brief silence
        for (i in 110 until 150) {
            rms[i] = 0.005f
            zcr[i] = 0.05f
            periodicity[i] = 0.05f
        }
        // 15..26s: sustained harmonic singing / melody
        for (i in 150 until totalFrames) {
            rms[i] = 0.38f + (if (i % 4 == 0) 0.03f else -0.02f)
            zcr[i] = 0.14f
            periodicity[i] = 0.78f
        }

        val result = SmartIntroSkipEngine.detectVocalStartFromRichFrames(
            frameRms = rms,
            frameZcr = zcr,
            framePeriodicity = periodicity,
            frameDurationMs = 100
        )

        assertTrue("Expected confident intro skip", result.isConfidentSkip)
        assertTrue("Detected start should be near 15s", result.detectedVocalStartMs in 14_500L..15_500L)
        val effective = SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
            detectedVocalStartMs = result.detectedVocalStartMs,
            manualStartMs = -1L,
            disabledForSong = false,
            durationMs = 180_000L,
            confidence = result.confidence
        )
        assertTrue("Effective playback start should be ~3s before singing", effective in 11_500L..12_500L)
    }

    @Test
    fun lowConfidence_safelyFallsBackToZero() {
        val effective = SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
            detectedVocalStartMs = 18_000L,
            manualStartMs = -1L,
            disabledForSong = false,
            durationMs = 200_000L,
            confidence = 0.40f
        )
        assertEquals(0L, effective)
    }

    @Test
    fun disabledIntroSkip_alwaysPlaysFromZero() {
        val effective = SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
            detectedVocalStartMs = 18_000L,
            manualStartMs = -1L,
            disabledForSong = true,
            durationMs = 200_000L,
            confidence = 0.95f
        )
        assertEquals(0L, effective)
    }

    @Test
    fun fileChangeFingerprint_triggersAutomaticReanalysis() {
        val original = sampleTrack(id = "t1", name = "Song.mp3", size = 3_500_000L, durationSec = 180L, introDetectedStartMs = 12_000L)
        val sameFp = SmartIntroSkipEngine.fileFingerprint(3_500_000L, 180L)
        assertFalse(SmartIntroSkipEngine.needsReanalysis(original, sameFp))

        val replaced = original.copy(size = 4_200_000L)
        assertTrue(SmartIntroSkipEngine.needsReanalysis(replaced, sameFp))

        val unanalyzed = original.copy(introDetectedStartMs = -1L)
        assertTrue(SmartIntroSkipEngine.needsReanalysis(unanalyzed, sameFp))
    }

    // ------------------------------------------------------------------
    // 2. PLAY COUNT THRESHOLD & MOST PLAYED SORTING
    // ------------------------------------------------------------------

    @Test
    fun playCountThreshold_preventsAccidentalTapInflation() {
        assertEquals(30_000L, AuraAudioPlayer.computePlayCountThresholdMs(240_000L))
        assertEquals(20_000L, AuraAudioPlayer.computePlayCountThresholdMs(60_000L))
        assertEquals(10_000L, AuraAudioPlayer.computePlayCountThresholdMs(20_000L))
        assertEquals(5_000L, AuraAudioPlayer.computePlayCountThresholdMs(10_000L))
    }

    @Test
    fun mostPlayedSort_ordersByCountThenRecencyThenTitle() {
        val tracks = listOf(
            sampleTrack(id = "a", name = "Alpha.mp3", playCount = 2, lastPlayedAt = 500L),
            sampleTrack(id = "b", name = "Beta.mp3", playCount = 10, lastPlayedAt = 100L),
            sampleTrack(id = "c", name = "Gamma.mp3", playCount = 10, lastPlayedAt = 900L),
            sampleTrack(id = "d", name = "Delta.mp3", playCount = 0, lastPlayedAt = 1_000L)
        )
        val sorted = filterAndSortMusicTracks(tracks, query = "", sortOrder = "most_played")
        assertEquals(listOf("c", "b", "a", "d"), sorted.map { it.id })
        assertEquals("name", nextMusicSortOrder("most_played"))
        assertEquals("name_desc", nextMusicSortOrder("name"))
        assertEquals("date", nextMusicSortOrder("name_desc"))
        assertEquals("folder", nextMusicSortOrder("date"))
        assertEquals("name", nextMusicSortOrder("folder"))
    }

    // ------------------------------------------------------------------
    // 3. GOOGLE DRIVE ZERO-BYTE VERIFICATION & STRICT SCOPE
    // ------------------------------------------------------------------

    @Test
    fun driveUploadVerifier_rejectsZeroByteAndMismatch() {
        assertFalse(DriveUploadVerifier.isVerifiedRemoteSize(expectedBytes = 0L, reportedRemoteSize = 0L))
        assertFalse(DriveUploadVerifier.isVerifiedRemoteSize(expectedBytes = 2048L, reportedRemoteSize = 0L))
        assertFalse(DriveUploadVerifier.isVerifiedRemoteSize(expectedBytes = 2048L, reportedRemoteSize = null))
        assertFalse(DriveUploadVerifier.isVerifiedRemoteSize(expectedBytes = 2048L, reportedRemoteSize = 1024L))
        assertTrue(DriveUploadVerifier.isVerifiedRemoteSize(expectedBytes = 2048L, reportedRemoteSize = 2048L))
    }

    @Test
    fun driveUploadVerifier_countsUtf8BytesAccuratelyForHindi() {
        val hindi = "मेरा हिसाब किताब"
        val utf8Bytes = DriveUploadVerifier.utf8ByteLength(hindi)
        assertTrue(
            "UTF-8 byte length must exceed UTF-16 char length for Devanagari text",
            utf8Bytes > hindi.length.toLong()
        )
        assertEquals(hindi.toByteArray(Charsets.UTF_8).size.toLong(), utf8Bytes)
    }

    @Test
    fun driveBackupScope_allowsOnlyNotebookAndMyHisab() {
        val notebookCats = DriveUploadVerifier.allowedDriveBackupCategories("notebook")
        assertEquals(setOf(BackupCategory.NOTEBOOK_NOTES), notebookCats)

        val hisabCats = DriveUploadVerifier.allowedDriveBackupCategories("hisab")
        assertEquals(
            setOf(
                BackupCategory.HISAB_CUSTOMERS,
                BackupCategory.HISAB_TRANSACTIONS,
                BackupCategory.HISAB_BALANCES_HISTORY
            ),
            hisabCats
        )

        assertTrue(DriveUploadVerifier.allowedDriveBackupCategories("music").isEmpty())
        assertTrue(DriveUploadVerifier.allowedDriveBackupCategories("videos").isEmpty())
        assertTrue(DriveUploadVerifier.allowedDriveBackupCategories("vault").isEmpty())
        assertTrue(DriveUploadVerifier.allowedDriveBackupCategories("app_settings").isEmpty())
    }
}

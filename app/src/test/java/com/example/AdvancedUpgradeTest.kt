package com.example

import com.example.data.model.HisabCustomerEntity
import com.example.data.model.HisabTransactionEntity
import com.example.data.model.MediaItem
import com.example.hisab.HisabLedgerCalculator
import com.example.player.SmartIntroSkipEngine
import com.example.ui.music.filterAndSortMusicTracks
import com.example.ui.music.musicSortChipLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the Aura Player Advanced Feature Upgrade:
 * - Smart Song Intro Skip (math, LRC parsing, PCM energy frame detection, manual override, disable)
 * - Smart Song Sorting (recent_played, most_played, duration, date, name, name_desc)
 * - My Hisab payment statement breakdown (exact integer paise) & Reference Code messages
 */
class AdvancedUpgradeTest {

    // -------------------------------------------------------------------------
    // PART 1: SMART SONG INTRO SKIP
    // -------------------------------------------------------------------------

    @Test
    fun introSkipSubtractsThreeSecondLeadInAndNeverGoesNegative() {
        // Vocals start at 00:18 -> playback starts at 00:15
        val start = SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
            detectedVocalStartMs = 18_000L,
            manualStartMs = -1L,
            disabledForSong = false,
            durationMs = 240_000L
        )
        assertEquals(15_000L, start)

        // Vocals start immediately -> no skip (0ms)
        val noSkip = SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
            detectedVocalStartMs = 1_500L,
            manualStartMs = -1L,
            disabledForSong = false,
            durationMs = 180_000L
        )
        assertEquals(0L, noSkip)

        // Short audio clip (<25s) -> safe fallback 0ms
        val shortClip = SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
            detectedVocalStartMs = 10_000L,
            manualStartMs = -1L,
            disabledForSong = false,
            durationMs = 20_000L
        )
        assertEquals(0L, shortClip)
    }

    @Test
    fun introSkipRespectsManualOverrideDisableAndSafetyCap() {
        // Per-song disable wins even when manual & detected positions exist
        assertEquals(
            0L,
            SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
                detectedVocalStartMs = 20_000L,
                manualStartMs = 12_000L,
                disabledForSong = true,
                durationMs = 240_000L
            )
        )

        // Manual override replaces automatic detection
        assertEquals(
            9_000L,
            SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
                detectedVocalStartMs = 22_000L,
                manualStartMs = 9_000L,
                disabledForSong = false,
                durationMs = 240_000L
            )
        )

        // Safety cap prevents skipping past 45% of a 40s song
        val capped = SmartIntroSkipEngine.computeEffectivePlaybackStartMs(
            detectedVocalStartMs = 35_000L,
            manualStartMs = -1L,
            disabledForSong = false,
            durationMs = 40_000L
        )
        assertTrue(capped <= 18_000L)
    }

    @Test
    fun parseFirstLyricTimestampIgnoresInstrumentalAndIntroMarkers() {
        val lrc = """
            [00:00.00]
            [00:02.50] Intro
            [00:05.00] Music
            [00:18.40] Pehla sur yaad aaya
            [00:24.10] Doosri line
        """.trimIndent()
        assertEquals(18_400L, SmartIntroSkipEngine.parseFirstLyricTimestampMs(lrc))
        assertNull(SmartIntroSkipEngine.parseFirstLyricTimestampMs("Plain unsynced lyrics without timestamps"))
    }

    @Test
    fun detectVocalStartFromFramesSkipsSilenceAndSparseIntroToSustainedVocals() {
        // 150 frames * 100ms = 15s: 0-8s silence/sparse speech, 8s-15s sustained vocal energy
        val rms = FloatArray(150) { i ->
            when {
                i < 40 -> 0.002f // silence
                i < 80 -> if (i % 6 == 0) 0.09f else 0.005f // sparse spoken words with pauses
                else -> 0.14f // sustained singing
            }
        }
        val zcr = FloatArray(150) { 0.12f }
        val result = SmartIntroSkipEngine.detectVocalStartFromFrames(rms, zcr, 100)
        assertEquals("audio_analysis", result.method)
        assertTrue("Expected detected vocal start near 8000ms, got ${result.detectedVocalStartMs}", result.detectedVocalStartMs in 7_000L..9_500L)

        // Quiet audio falls back cleanly to 0ms
        val quiet = SmartIntroSkipEngine.detectVocalStartFromFrames(FloatArray(80) { 0.001f }, FloatArray(80) { 0.05f }, 100)
        assertEquals(0L, quiet.detectedVocalStartMs)
        assertEquals("fallback", quiet.method)
    }

    // -------------------------------------------------------------------------
    // PART 5: SMART SONG SORTING
    // -------------------------------------------------------------------------

    @Test
    fun smartSongSortingSupportsRecentMostPlayedDurationAndDefaults() {
        val t1 = MediaItem(id = "1", name = "Alpha", type = "audio", size = 3_500_000L, uri = "u1", duration = 120L, playCount = 2, lastPlayedAt = 1_000L, addedAt = 100L)
        val t2 = MediaItem(id = "2", name = "Gamma", type = "audio", size = 5_200_000L, uri = "u2", duration = 300L, playCount = 15, lastPlayedAt = 5_000L, addedAt = 300L)
        val t3 = MediaItem(id = "3", name = "Beta", type = "audio", size = 4_100_000L, uri = "u3", duration = 210L, playCount = 7, lastPlayedAt = 9_000L, addedAt = 200L)
        val all = listOf(t1, t2, t3)

        assertEquals(listOf("3", "2", "1"), filterAndSortMusicTracks(all, "", "recent_played").map { it.id })
        assertEquals(listOf("2", "3", "1"), filterAndSortMusicTracks(all, "", "most_played").map { it.id })
        assertEquals(listOf("2", "3", "1"), filterAndSortMusicTracks(all, "", "duration").map { it.id })
        assertEquals(listOf("2", "3", "1"), filterAndSortMusicTracks(all, "", "date").map { it.id })
        assertEquals(listOf("1", "3", "2"), filterAndSortMusicTracks(all, "", "name").map { it.id })
        assertEquals(listOf("2", "3", "1"), filterAndSortMusicTracks(all, "", "name_desc").map { it.id })

        assertEquals("Recent", musicSortChipLabel("recent_played"))
        assertEquals("Most", musicSortChipLabel("most_played"))
        assertEquals("Duration", musicSortChipLabel("duration"))
    }

    // -------------------------------------------------------------------------
    // PARTS 7 & 8: MY HISAB REFERENCE CODE & STATEMENT BREAKDOWN
    // -------------------------------------------------------------------------

    @Test
    fun statementBreakdownCalculatesPreviousBalancePaymentTodayAndRemainingExactPaise() {
        val nowMs = 1_800_000_000_000L
        val startOfToday = HisabLedgerCalculator.startOfLocalDayMs(nowMs)
        val twoDaysAgo = startOfToday - 2L * 24L * 60L * 60L * 1000L
        val yesterday = startOfToday - 24L * 60L * 60L * 1000L
        val todayNoon = startOfToday + 12L * 60L * 60L * 1000L

        val customer = HisabCustomerEntity(
            id = "c1",
            name = "Rahul Verma",
            phone = "9876543210",
            normalizedPhone = "9876543210",
            openingBalancePaise = 200_000L, // ₹2,000 opening due
            referenceCode = "RAHUL-2026-01"
        )
        val txs = listOf(
            // ₹4,000 charge two days ago -> prior charges = ₹6,000
            HisabTransactionEntity(id = "t1", customerId = "c1", amountPaise = 400_000L, type = HisabTransactionEntity.TYPE_CREDIT, timestamp = twoDaysAgo),
            // ₹1,000 payment yesterday -> prior payments = ₹1,000 -> previous outstanding = ₹5,000
            HisabTransactionEntity(id = "t2", customerId = "c1", amountPaise = 100_000L, type = HisabTransactionEntity.TYPE_PAYMENT, timestamp = yesterday),
            // ₹2,000 payment today -> total payments = ₹3,000 -> remaining balance = ₹3,000
            HisabTransactionEntity(id = "t3", customerId = "c1", amountPaise = 200_000L, type = HisabTransactionEntity.TYPE_RECEIVED, timestamp = todayNoon)
        )

        val breakdown = HisabLedgerCalculator.computeStatementBreakdown(customer, txs, nowMs = todayNoon)
        assertEquals(500_000L, breakdown.previousOutstandingPaise) // ₹5,000
        assertEquals(600_000L, breakdown.totalChargesPaise)        // ₹6,000
        assertEquals(100_000L, breakdown.previousPaymentsPaise)    // ₹1,000
        assertEquals(200_000L, breakdown.paidTodayPaise)           // ₹2,000
        assertEquals(300_000L, breakdown.totalPaymentsPaise)       // ₹3,000
        assertEquals(300_000L, breakdown.remainingBalancePaise)    // ₹3,000

        // Matches computeCustomerSummary net balance exactly
        val summary = HisabLedgerCalculator.computeCustomerSummary(customer, txs)
        assertEquals(summary.netBalancePaise, breakdown.remainingBalancePaise)
    }

    @Test
    fun referenceCodeAppearsInMessagesOnlyWhenProvided() {
        val withRef = HisabLedgerCalculator.buildReminderMessage(
            customerName = "Rahul",
            balancePaise = 300_000L,
            language = "en",
            referenceCode = "RAHUL-2026-01"
        )
        assertTrue(withRef.contains("Ref: RAHUL-2026-01"))

        val withoutRef = HisabLedgerCalculator.buildReminderMessage(
            customerName = "Rahul",
            balancePaise = 300_000L,
            language = "en",
            referenceCode = ""
        )
        assertFalse(withoutRef.contains("Ref:"))

        val customerWithRef = HisabCustomerEntity(
            id = "c2",
            name = "Rahul",
            phone = "9876543210",
            normalizedPhone = "9876543210",
            referenceCode = "INV-77"
        )
        val tx = HisabTransactionEntity(
            id = "tx2",
            customerId = "c2",
            amountPaise = 150_000L,
            type = HisabTransactionEntity.TYPE_RECEIVED,
            timestamp = 1_800_000_000_000L
        )
        val receipt = HisabLedgerCalculator.buildTransactionShareMessage(customerWithRef, tx, 150_000L, "en")
        assertTrue(receipt.contains("Ref Code: INV-77"))
    }
}

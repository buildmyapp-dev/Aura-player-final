package com.example

import androidx.compose.ui.geometry.Rect
import com.example.data.model.AppTheme
import com.example.data.preferences.BubbleSizeOption
import com.example.data.preferences.CursorIntensity
import com.example.player.MediaPlaybackService
import com.example.ui.components.FloatingBubbleBoundsHelper
import com.example.ui.components.UiTraceTarget
import com.example.ui.components.UiTraceTargetSelector
import com.example.ui.theme.AuraThemePalettes
import com.example.voice.VoiceControlService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuraUpgradeUnitTest {

    @Test
    fun allThemesExistWithUniqueNamesAndDistinctPalettes() {
        val themes = AppTheme.entries
        assertEquals(33, themes.size)

        val displayNames = themes.map { it.displayName }.toSet()
        assertEquals(33, displayNames.size)

        val expectedSignatureNames = setOf(
            "Aurora Glow",
            "Cyberpunk Neon",
            "AMOLED Black",
            "Ocean Blue",
            "Purple Galaxy",
            "Sunset Gradient",
            "Emerald Glass",
            "Crimson Neon",
            "Arctic Frost",
            "Midnight Luxury",
            "Electric Violet",
            "Matrix Green",
            "Rose Gold",
            "Holographic",
            "Deep Space",
            "Custom Photo",
            "Frosted Glass",
            "Arctic Glass",
            "Prism Glass",
            "Obsidian Glass",
            "Anime Neon City",
            "Cyberpunk Anime",
            "Sakura Pink",
            "Dark Anime Night",
            "Electric Blue Anime",
            "Purple Fantasy Anime"
        )
        assertTrue(displayNames.containsAll(expectedSignatureNames))

        val palettes = themes.map { AuraThemePalettes.paletteFor(it) }
        // Each theme defines a unique combination of background + primary + secondary accents
        val signatures = palettes.map { Triple(it.bgTop, it.primaryAccent, it.secondaryAccent) }.toSet()
        assertEquals(33, signatures.size)

        // Verify strong readable contrast for both dark and light themes
        palettes.forEach { palette ->
            if (palette.isLight) {
                assertTrue("Light theme primary text should remain dark", palette.textPrimary.red < 0.25f)
                assertTrue("Light theme surface should stay bright", palette.surface.red > 0.85f && palette.surface.blue > 0.85f)
            } else {
                assertTrue("Dark theme primary text should remain bright", palette.textPrimary.red > 0.85f)
                assertTrue("Dark theme surface should stay dark", palette.surface.red < 0.25f && palette.surface.blue < 0.36f)
            }
        }
    }

    @Test
    fun legacyStoredThemeNamesMigrateGracefully() {
        assertEquals(AppTheme.ANIME_NEON_CITY, AppTheme.fromStoredName("NEON_ANIME"))
        assertEquals(AppTheme.CRIMSON_NEON, AppTheme.fromStoredName("CYBER_NINJA"))
        assertEquals(AppTheme.SAKURA_PINK, AppTheme.fromStoredName("SAKURA_DREAM"))
        assertEquals(AppTheme.PURPLE_GALAXY, AppTheme.fromStoredName("DARK_SHADOW"))
        assertEquals(AppTheme.PURPLE_FANTASY_ANIME, AppTheme.fromStoredName("GALAXY_ANIME"))
        assertEquals(AppTheme.ELECTRIC_BLUE_ANIME, AppTheme.fromStoredName("ELECTRIC_AURA"))
        assertEquals(AppTheme.MATRIX_GREEN, AppTheme.fromStoredName("MATRIX_GREEN"))
        assertEquals(AppTheme.CYBERPUNK_NEON, AppTheme.fromStoredName("UNKNOWN_LEGACY"))
        assertEquals(AppTheme.CYBERPUNK_NEON, AppTheme.fromStoredName(null))
    }

    @Test
    fun cursorIntensityAndBubbleSizeOptionsParseCorrectly() {
        assertEquals(CursorIntensity.LOW, CursorIntensity.fromStored("LOW"))
        assertEquals(2, CursorIntensity.LOW.maxTargets)
        assertEquals(4, CursorIntensity.MEDIUM.maxTargets)
        assertEquals(6, CursorIntensity.HIGH.maxTargets)
        assertEquals(CursorIntensity.MEDIUM, CursorIntensity.fromStored("INVALID"))

        assertEquals(BubbleSizeOption.SMALL, BubbleSizeOption.fromStored("SMALL"))
        assertEquals(56, BubbleSizeOption.SMALL.diameterDp)
        assertEquals(66, BubbleSizeOption.MEDIUM.diameterDp)
        assertEquals(78, BubbleSizeOption.LARGE.diameterDp)
        assertEquals(BubbleSizeOption.MEDIUM, BubbleSizeOption.fromStored(null))
    }

    @Test
    fun cursorTargetSelectorFiltersOrdersDeduplicatesAndCapsTargets() {
        val candidates = listOf(
            // Off-screen (above top)
            UiTraceTarget("off_top", Rect(20f, -100f, 300f, 10f), 16f, priority = 0),
            // Too small to trace
            UiTraceTarget("tiny", Rect(40f, 100f, 60f, 115f), 8f, priority = 0),
            // Valid priority 1 card near top
            UiTraceTarget("card_p1", Rect(24f, 120f, 1000f, 260f), 20f, priority = 1),
            // Valid priority 0 card lower down (should come before priority 1)
            UiTraceTarget("card_p0", Rect(24f, 300f, 1000f, 440f), 20f, priority = 0),
            // Overlapping duplicate of card_p0 (should be deduplicated)
            UiTraceTarget("card_p0_dup", Rect(28f, 304f, 1004f, 444f), 20f, priority = 0),
            // Valid second priority 1 card
            UiTraceTarget("card_p1_b", Rect(24f, 500f, 1000f, 640f), 20f, priority = 1),
            // Valid third priority 1 card (should be cut off when maxTargets = 3)
            UiTraceTarget("card_p1_c", Rect(24f, 700f, 1000f, 840f), 20f, priority = 1)
        )

        val selected = UiTraceTargetSelector.selectVisibleTargets(
            allTargets = candidates,
            viewportWidth = 1080f,
            viewportHeight = 2200f,
            maxTargets = 3
        )

        assertEquals(3, selected.size)
        assertEquals(listOf("card_p0", "card_p1", "card_p1_b"), selected.map { it.id })
    }

    @Test
    fun floatingBubbleBoundsHelperClampsAndRoundTripsFractions() {
        val clampedOutOfBounds = FloatingBubbleBoundsHelper.clampPosition(
            rawX = -500f,
            rawY = 5000f,
            containerWidth = 1080f,
            containerHeight = 2400f,
            bubbleWidth = 220f,
            bubbleHeight = 220f,
            minLeft = 24f,
            minTop = 120f,
            marginRight = 24f,
            marginBottom = 260f
        )

        assertEquals(24f, clampedOutOfBounds.xPx, 0.01f)
        assertEquals(2400f - 220f - 260f, clampedOutOfBounds.yPx, 0.01f)
        assertEquals(0f, clampedOutOfBounds.xFraction, 0.001f)
        assertEquals(1f, clampedOutOfBounds.yFraction, 0.001f)

        // Round-trip mid-screen position across a different orientation/resolution
        val midPos = FloatingBubbleBoundsHelper.fromFractions(
            xFraction = 0.75f,
            yFraction = 0.40f,
            containerWidth = 2400f,
            containerHeight = 1080f,
            bubbleWidth = 200f,
            bubbleHeight = 200f,
            minLeft = 20f,
            minTop = 80f,
            marginRight = 20f,
            marginBottom = 200f
        )
        assertEquals(0.75f, midPos.xFraction, 0.001f)
        assertEquals(0.40f, midPos.yFraction, 0.001f)
        assertTrue(midPos.xPx >= 20f && midPos.xPx <= 2400f - 200f - 20f)
        assertTrue(midPos.yPx >= 80f && midPos.yPx <= 1080f - 200f - 200f)
    }

    @Test
    fun mediaPlaybackAndVoiceServicesHaveZeroNotificationCollision() {
        assertNotEquals(MediaPlaybackService.NOTIFICATION_ID, VoiceControlService.NOTIFICATION_ID)
        assertNotEquals(MediaPlaybackService.CHANNEL_ID, VoiceControlService.CHANNEL_ID)

        val actions = setOf(
            MediaPlaybackService.ACTION_SYNC_PLAYBACK,
            MediaPlaybackService.ACTION_PREVIOUS,
            MediaPlaybackService.ACTION_PLAY_PAUSE,
            MediaPlaybackService.ACTION_NEXT,
            MediaPlaybackService.ACTION_STOP
        )
        assertEquals(5, actions.size)
    }
}

package com.example

import com.example.data.model.AppTheme
import com.example.ui.theme.AuraThemePalettes
import com.example.ui.theme.CustomBackgroundStorage
import com.example.ui.theme.CustomBgScaleMode
import com.example.util.AudioArtworkLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterUpgradePart2Test {

    @Test
    fun isLikelyVideoUriString_identifiesVideoUrisAndExcludesAudio() {
        assertTrue(AudioArtworkLoader.isLikelyVideoUriString("content://media/external/video/media/42"))
        assertTrue(AudioArtworkLoader.isLikelyVideoUriString("file:///storage/emulated/0/Movies/clip.mp4"))
        assertTrue(AudioArtworkLoader.isLikelyVideoUriString("/storage/emulated/0/Download/movie.MKV"))
        assertTrue(AudioArtworkLoader.isLikelyVideoUriString("content://provider/item/sample.webm"))
        assertTrue(AudioArtworkLoader.isLikelyVideoUriString("file:///sdcard/DCIM/camera.3gp"))

        assertFalse(AudioArtworkLoader.isLikelyVideoUriString("content://media/external/audio/media/99"))
        assertFalse(AudioArtworkLoader.isLikelyVideoUriString("file:///storage/emulated/0/Music/song.mp3"))
        assertFalse(AudioArtworkLoader.isLikelyVideoUriString("file:///storage/emulated/0/Music/track.flac"))
        assertFalse(AudioArtworkLoader.isLikelyVideoUriString(""))
    }

    @Test
    fun appTheme_includesCustomPhotoAndMigratesLegacyCustomName() {
        assertTrue(AppTheme.entries.contains(AppTheme.CUSTOM_PHOTO))
        assertEquals(AppTheme.CUSTOM_PHOTO, AppTheme.fromStoredName("CUSTOM_PHOTO"))
        assertEquals(AppTheme.CUSTOM_PHOTO, AppTheme.fromStoredName("CUSTOM"))
        assertEquals(AppTheme.CYBERPUNK_NEON, AppTheme.fromStoredName(null))
        assertEquals(AppTheme.CYBERPUNK_NEON, AppTheme.fromStoredName("NON_EXISTENT_THEME"))
    }

    @Test
    fun allThemePalettes_haveReadableForegroundAndCompleteSemanticTokens() {
        for (theme in AppTheme.entries) {
            val palette = AuraThemePalettes.paletteFor(theme)
            assertNotEquals("textPrimary must contrast bgBottom for $theme", palette.textPrimary, palette.bgBottom)
            assertNotEquals("onAccent must contrast primaryAccent for $theme", palette.onAccent, palette.primaryAccent)
            assertNotEquals("surface should have alpha > 0 for $theme", 0f, palette.surface.alpha)
            assertNotEquals("cardBg should have alpha > 0 for $theme", 0f, palette.cardBg.alpha)
            assertNotEquals("error should be visible for $theme", 0f, palette.error.alpha)
            assertNotEquals("success should be visible for $theme", 0f, palette.success.alpha)
        }
    }

    @Test
    fun customBackgroundHelpers_clampBoundsAndComputeSafeSampleSize() {
        assertEquals(CustomBgScaleMode.FILL, CustomBgScaleMode.fromStored(null))
        assertEquals(CustomBgScaleMode.FIT, CustomBgScaleMode.fromStored("fit"))
        assertEquals(CustomBgScaleMode.CENTER, CustomBgScaleMode.fromStored("CENTER"))
        assertEquals(CustomBgScaleMode.FILL, CustomBgScaleMode.fromStored("UNKNOWN"))

        assertEquals(0f, CustomBackgroundStorage.clampDimOpacity(-0.4f), 0.0001f)
        assertEquals(CustomBackgroundStorage.MAX_DIM_OPACITY, CustomBackgroundStorage.clampDimOpacity(1.5f), 0.0001f)
        assertEquals(CustomBackgroundStorage.DEFAULT_DIM_OPACITY, CustomBackgroundStorage.clampDimOpacity(Float.NaN), 0.0001f)

        assertEquals(0f, CustomBackgroundStorage.clampOffset(-2f), 0.0001f)
        assertEquals(1f, CustomBackgroundStorage.clampOffset(3f), 0.0001f)
        assertEquals(0.5f, CustomBackgroundStorage.clampOffset(Float.NaN), 0.0001f)

        assertEquals(1, CustomBackgroundStorage.computeInSampleSize(1080, 1920, 1920))
        assertEquals(2, CustomBackgroundStorage.computeInSampleSize(4000, 3000, 1920))
        assertEquals(4, CustomBackgroundStorage.computeInSampleSize(8000, 6000, 1920))
        assertEquals(1, CustomBackgroundStorage.computeInSampleSize(0, 0, 1920))
    }
}

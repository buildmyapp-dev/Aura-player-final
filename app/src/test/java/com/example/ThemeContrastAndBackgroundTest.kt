package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.model.AppTheme
import com.example.ui.theme.AuraThemePalettes
import com.example.ui.theme.CustomBackgroundStorage
import com.example.ui.theme.CustomBgScaleMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class ThemeContrastAndBackgroundTest {

    private fun linearizeChannel(channel: Float): Double {
        val c = channel.toDouble().coerceIn(0.0, 1.0)
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(color: Color): Double {
        val r = linearizeChannel(color.red)
        val g = linearizeChannel(color.green)
        val b = linearizeChannel(color.blue)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun compositeOver(foreground: Color, background: Color): Color {
        val a = foreground.alpha.coerceIn(0f, 1f)
        return Color(
            red = foreground.red * a + background.red * (1f - a),
            green = foreground.green * a + background.green * (1f - a),
            blue = foreground.blue * a + background.blue * (1f - a),
            alpha = 1f
        )
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun everyThemePassesWcagReadabilityAcrossAllCoreSurfaces() {
        AppTheme.entries.forEach { theme ->
            val p = AuraThemePalettes.paletteFor(theme)
            val surfaceOpaque = compositeOver(p.surface, p.bgMid)
            val cardOpaque = compositeOver(p.cardBg, p.bgMid)
            val miniOpaque = compositeOver(p.miniPlayerBg, p.bgMid)
            val dialogOpaque = compositeOver(p.dialogBg, p.bgMid)

            val bgContrast = contrastRatio(p.textPrimary, p.bgMid)
            val surfaceContrast = contrastRatio(p.textPrimary, surfaceOpaque)
            val cardContrast = contrastRatio(p.textPrimary, cardOpaque)
            val miniContrast = contrastRatio(p.textPrimary, miniOpaque)
            val dialogContrast = contrastRatio(p.textPrimary, dialogOpaque)
            val accentBtnContrast = contrastRatio(p.onAccent, p.primaryAccent)
            val secondaryContrast = contrastRatio(p.textSecondary, surfaceOpaque)

            assertTrue("${theme.name} textPrimary vs bgMid contrast too low: $bgContrast", bgContrast >= 4.5)
            assertTrue("${theme.name} textPrimary vs surface contrast too low: $surfaceContrast", surfaceContrast >= 4.5)
            assertTrue("${theme.name} textPrimary vs cardBg contrast too low: $cardContrast", cardContrast >= 4.5)
            assertTrue("${theme.name} textPrimary vs miniPlayerBg contrast too low: $miniContrast", miniContrast >= 4.5)
            assertTrue("${theme.name} textPrimary vs dialogBg contrast too low: $dialogContrast", dialogContrast >= 4.5)
            assertTrue("${theme.name} onAccent vs primaryAccent contrast too low: $accentBtnContrast", accentBtnContrast >= 4.5)
            assertTrue("${theme.name} textSecondary vs surface contrast too low: $secondaryContrast", secondaryContrast >= 3.5)
        }
    }

    @Test
    fun noWhiteTextOnLightOrBlackTextOnDarkBugs() {
        AppTheme.entries.forEach { theme ->
            val p = AuraThemePalettes.paletteFor(theme)
            val bgLum = relativeLuminance(p.bgMid)
            val textLum = relativeLuminance(p.textPrimary)
            if (p.isLight) {
                assertTrue("${theme.name} marked light but bg is dark ($bgLum)", bgLum > 0.65)
                assertTrue("${theme.name} light theme text is too bright ($textLum)", textLum < 0.15)
            } else {
                assertTrue("${theme.name} marked dark but bg is light ($bgLum)", bgLum < 0.15)
                assertTrue("${theme.name} dark theme text is too dark ($textLum)", textLum > 0.70)
            }
        }
    }

    @Test
    fun themeCategoriesPartitionAll33ThemesCleanly() {
        assertEquals(7, AppTheme.simplePresets.size)
        assertEquals(5, AppTheme.glassThemes.size)
        assertEquals(6, AppTheme.animeThemes.size)
        assertEquals(15, AppTheme.signatureThemes.size)
        val combined = AppTheme.simplePresets + AppTheme.glassThemes + AppTheme.animeThemes + AppTheme.signatureThemes
        assertEquals(AppTheme.entries.size, combined.toSet().size)
    }

    @Test
    fun customBackgroundClampingAndScaleModeSanitizationWorkSafely() {
        assertEquals(CustomBackgroundStorage.MIN_IMAGE_OPACITY, CustomBackgroundStorage.clampImageOpacity(-0.4f), 0.0001f)
        assertEquals(CustomBackgroundStorage.MAX_IMAGE_OPACITY, CustomBackgroundStorage.clampImageOpacity(1.8f), 0.0001f)
        assertEquals(CustomBackgroundStorage.DEFAULT_IMAGE_OPACITY, CustomBackgroundStorage.clampImageOpacity(Float.NaN), 0.0001f)

        assertEquals(CustomBackgroundStorage.MIN_DIM_OPACITY, CustomBackgroundStorage.clampDimOpacity(-1f), 0.0001f)
        assertEquals(CustomBackgroundStorage.MAX_DIM_OPACITY, CustomBackgroundStorage.clampDimOpacity(0.99f), 0.0001f)
        assertEquals(CustomBackgroundStorage.DEFAULT_DIM_OPACITY, CustomBackgroundStorage.clampDimOpacity(Float.NaN), 0.0001f)

        assertEquals(CustomBackgroundStorage.MIN_BLUR_RADIUS_DP, CustomBackgroundStorage.clampBlurRadiusDp(-5f), 0.0001f)
        assertEquals(CustomBackgroundStorage.MAX_BLUR_RADIUS_DP, CustomBackgroundStorage.clampBlurRadiusDp(99f), 0.0001f)
        assertEquals(CustomBackgroundStorage.DEFAULT_BLUR_RADIUS_DP, CustomBackgroundStorage.clampBlurRadiusDp(Float.NaN), 0.0001f)

        assertEquals(0f, CustomBackgroundStorage.clampOffset(-2f), 0.0001f)
        assertEquals(1f, CustomBackgroundStorage.clampOffset(3f), 0.0001f)
        assertEquals(0.5f, CustomBackgroundStorage.clampOffset(Float.NaN), 0.0001f)

        assertEquals(CustomBgScaleMode.FILL, CustomBgScaleMode.fromStored("fill"))
        assertEquals(CustomBgScaleMode.FIT, CustomBgScaleMode.fromStored("FIT"))
        assertEquals(CustomBgScaleMode.CENTER, CustomBgScaleMode.fromStored("center"))
        assertEquals(CustomBgScaleMode.FILL, CustomBgScaleMode.fromStored("unknown"))
    }
}

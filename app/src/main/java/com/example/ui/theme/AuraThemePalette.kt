package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.data.model.AppTheme

@Immutable
data class AuraPalette(
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val primaryAccent: Color,
    val secondaryAccent: Color,
    val tertiaryAccent: Color,
    val borderSubtle: Color,
    val textPrimary: Color = Color(0xFFF3F6FC),
    val textSecondary: Color = Color(0xFFA0AEC0),
    val textTertiary: Color = Color(0xFF718096),
    val onAccent: Color = Color(0xFF060911),
    val cardBg: Color = surface,
    val divider: Color = borderSubtle,
    val error: Color = RoseNeon,
    val success: Color = EmeraldNeon,
    val isLight: Boolean = false
)

object AuraThemePalettes {
    fun paletteFor(theme: AppTheme): AuraPalette = when (theme) {
        // ============================================================
        // 7 SIMPLE PROFESSIONAL PRESETS (Clean contrast, no glass clutter)
        // ============================================================
        AppTheme.AMOLED_BLACK_CYAN -> AuraPalette(
            bgTop = Color(0xFF000000),
            bgMid = Color(0xFF000000),
            bgBottom = Color(0xFF000000),
            surface = Color(0xFF0B0E14),
            surfaceElevated = Color(0xFF121822),
            primaryAccent = Color(0xFF06B6D4),
            secondaryAccent = Color(0xFF22D3EE),
            tertiaryAccent = Color(0xFF38BDF8),
            borderSubtle = Color(0xFF1C2736),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFF94A3B8),
            textTertiary = Color(0xFF64748B),
            onAccent = Color(0xFF041016),
            isLight = false
        )

        AppTheme.BLACK_WHITE -> AuraPalette(
            bgTop = Color(0xFF050505),
            bgMid = Color(0xFF080808),
            bgBottom = Color(0xFF050505),
            surface = Color(0xFF111111),
            surfaceElevated = Color(0xFF1B1B1B),
            primaryAccent = Color(0xFFFFFFFF),
            secondaryAccent = Color(0xFFD4D4D8),
            tertiaryAccent = Color(0xFFA1A1AA),
            borderSubtle = Color(0xFF2A2A2E),
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFFB4B4BC),
            textTertiary = Color(0xFF71717A),
            onAccent = Color(0xFF09090B),
            isLight = false
        )

        AppTheme.WHITE_BLACK -> AuraPalette(
            bgTop = Color(0xFFF8FAFC),
            bgMid = Color(0xFFF4F6F8),
            bgBottom = Color(0xFFF1F5F9),
            surface = Color(0xFFFFFFFF),
            surfaceElevated = Color(0xFFF8FAFC),
            primaryAccent = Color(0xFF111827),
            secondaryAccent = Color(0xFF374151),
            tertiaryAccent = Color(0xFF4B5563),
            borderSubtle = Color(0xFFD1D5DB),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF475569),
            textTertiary = Color(0xFF64748B),
            onAccent = Color(0xFFFFFFFF),
            isLight = true
        )

        AppTheme.ORANGE_WHITE -> AuraPalette(
            bgTop = Color(0xFFFFFBF7),
            bgMid = Color(0xFFFFF7ED),
            bgBottom = Color(0xFFFEF3E7),
            surface = Color(0xFFFFFFFF),
            surfaceElevated = Color(0xFFFFF7ED),
            primaryAccent = Color(0xFFEA580C),
            secondaryAccent = Color(0xFFF97316),
            tertiaryAccent = Color(0xFFC2410C),
            borderSubtle = Color(0xFFFED7AA),
            textPrimary = Color(0xFF1C1917),
            textSecondary = Color(0xFF57534E),
            textTertiary = Color(0xFF78716C),
            onAccent = Color(0xFFFFFFFF),
            isLight = true
        )

        AppTheme.NAVY_BLUE_WHITE -> AuraPalette(
            bgTop = Color(0xFFF8FAFF),
            bgMid = Color(0xFFF1F5F9),
            bgBottom = Color(0xFFEFF4FB),
            surface = Color(0xFFFFFFFF),
            surfaceElevated = Color(0xFFF1F5F9),
            primaryAccent = Color(0xFF1E3A8A),
            secondaryAccent = Color(0xFF2563EB),
            tertiaryAccent = Color(0xFF1D4ED8),
            borderSubtle = Color(0xFFCBD5E1),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF475569),
            textTertiary = Color(0xFF64748B),
            onAccent = Color(0xFFFFFFFF),
            isLight = true
        )

        AppTheme.DARK_GREY_ORANGE -> AuraPalette(
            bgTop = Color(0xFF141518),
            bgMid = Color(0xFF181A1E),
            bgBottom = Color(0xFF121316),
            surface = Color(0xFF1F2228),
            surfaceElevated = Color(0xFF292D36),
            primaryAccent = Color(0xFFF97316),
            secondaryAccent = Color(0xFFFB923C),
            tertiaryAccent = Color(0xFFF59E0B),
            borderSubtle = Color(0xFF353A45),
            textPrimary = Color(0xFFF5F6F8),
            textSecondary = Color(0xFFB0B7C3),
            textTertiary = Color(0xFF7D8594),
            onAccent = Color(0xFF140A02),
            isLight = false
        )

        AppTheme.PURPLE_WHITE -> AuraPalette(
            bgTop = Color(0xFFFAF8FF),
            bgMid = Color(0xFFF5F3FF),
            bgBottom = Color(0xFFF3EFFB),
            surface = Color(0xFFFFFFFF),
            surfaceElevated = Color(0xFFF5F3FF),
            primaryAccent = Color(0xFF7C3AED),
            secondaryAccent = Color(0xFF8B5CF6),
            tertiaryAccent = Color(0xFF6D28D9),
            borderSubtle = Color(0xFFDDD6FE),
            textPrimary = Color(0xFF1E1B4B),
            textSecondary = Color(0xFF4C1D95),
            textTertiary = Color(0xFF6B7280),
            onAccent = Color(0xFFFFFFFF),
            isLight = true
        )

        // ============================================================
        // EXISTING SIGNATURE DARK THEMES
        // ============================================================
        AppTheme.AURORA_GLOW -> AuraPalette(
            bgTop = Color(0xFF041418),
            bgMid = Color(0xFF072329),
            bgBottom = Color(0xFF040D14),
            surface = Color(0xFF0A1D24),
            surfaceElevated = Color(0xFF102A34),
            primaryAccent = Color(0xFF2DD4BF),
            secondaryAccent = Color(0xFF34D399),
            tertiaryAccent = Color(0xFF38BDF8),
            borderSubtle = Color(0xFF1A3C47)
        )

        AppTheme.CYBERPUNK_NEON -> AuraPalette(
            bgTop = Color(0xFF070A19),
            bgMid = Color(0xFF100E2C),
            bgBottom = Color(0xFF050712),
            surface = Color(0xFF0E1529),
            surfaceElevated = Color(0xFF16203D),
            primaryAccent = Color(0xFF06B6D4),
            secondaryAccent = Color(0xFFD946EF),
            tertiaryAccent = Color(0xFF3B82F6),
            borderSubtle = Color(0xFF233256)
        )

        AppTheme.AMOLED_BLACK -> AuraPalette(
            bgTop = Color(0xFF000000),
            bgMid = Color(0xFF030508),
            bgBottom = Color(0xFF000000),
            surface = Color(0xFF090C12),
            surfaceElevated = Color(0xFF111622),
            primaryAccent = Color(0xFF38BDF8),
            secondaryAccent = Color(0xFF94A3B8),
            tertiaryAccent = Color(0xFF22D3EE),
            borderSubtle = Color(0xFF1E2636)
        )

        AppTheme.OCEAN_BLUE -> AuraPalette(
            bgTop = Color(0xFF031024),
            bgMid = Color(0xFF072245),
            bgBottom = Color(0xFF020B18),
            surface = Color(0xFF091B36),
            surfaceElevated = Color(0xFF0F294D),
            primaryAccent = Color(0xFF38BDF8),
            secondaryAccent = Color(0xFF0EA5E9),
            tertiaryAccent = Color(0xFF2DD4BF),
            borderSubtle = Color(0xFF1A3A63)
        )

        AppTheme.PURPLE_GALAXY -> AuraPalette(
            bgTop = Color(0xFF0C051C),
            bgMid = Color(0xFF1A0B36),
            bgBottom = Color(0xFF070312),
            surface = Color(0xFF150C2B),
            surfaceElevated = Color(0xFF211342),
            primaryAccent = Color(0xFFA855F7),
            secondaryAccent = Color(0xFFEC4899),
            tertiaryAccent = Color(0xFF6366F1),
            borderSubtle = Color(0xFF322059)
        )

        AppTheme.SUNSET_GRADIENT -> AuraPalette(
            bgTop = Color(0xFF1C0A14),
            bgMid = Color(0xFF2B1218),
            bgBottom = Color(0xFF10070D),
            surface = Color(0xFF211018),
            surfaceElevated = Color(0xFF301823),
            primaryAccent = Color(0xFFFB923C),
            secondaryAccent = Color(0xFFF43F5E),
            tertiaryAccent = Color(0xFFFBBF24),
            borderSubtle = Color(0xFF472534)
        )

        AppTheme.EMERALD_GLASS -> AuraPalette(
            bgTop = Color(0xFF04140F),
            bgMid = Color(0xFF08261D),
            bgBottom = Color(0xFF030D0A),
            surface = Color(0xFF0A1F18),
            surfaceElevated = Color(0xFF103025),
            primaryAccent = Color(0xFF10B981),
            secondaryAccent = Color(0xFF34D399),
            tertiaryAccent = Color(0xFF2DD4BF),
            borderSubtle = Color(0xFF1C4739)
        )

        AppTheme.CRIMSON_NEON -> AuraPalette(
            bgTop = Color(0xFF140409),
            bgMid = Color(0xFF240710),
            bgBottom = Color(0xFF0A0205),
            surface = Color(0xFF1C090F),
            surfaceElevated = Color(0xFF2B0E18),
            primaryAccent = Color(0xFFF43F5E),
            secondaryAccent = Color(0xFFFB7185),
            tertiaryAccent = Color(0xFFF97316),
            borderSubtle = Color(0xFF471A28)
        )

        AppTheme.ARCTIC_FROST -> AuraPalette(
            bgTop = Color(0xFF0A1520),
            bgMid = Color(0xFF122638),
            bgBottom = Color(0xFF07101A),
            surface = Color(0xFF102030),
            surfaceElevated = Color(0xFF183047),
            primaryAccent = Color(0xFF7DD3FC),
            secondaryAccent = Color(0xFFBAE6FD),
            tertiaryAccent = Color(0xFFA5B4FC),
            borderSubtle = Color(0xFF2B4A66),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFFBBD0E3)
        )

        AppTheme.MIDNIGHT_LUXURY -> AuraPalette(
            bgTop = Color(0xFF090B14),
            bgMid = Color(0xFF14182B),
            bgBottom = Color(0xFF060810),
            surface = Color(0xFF111524),
            surfaceElevated = Color(0xFF1B2138),
            primaryAccent = Color(0xFFF5C563),
            secondaryAccent = Color(0xFFD99B38),
            tertiaryAccent = Color(0xFF93C5FD),
            borderSubtle = Color(0xFF333954)
        )

        AppTheme.ELECTRIC_VIOLET -> AuraPalette(
            bgTop = Color(0xFF0A0621),
            bgMid = Color(0xFF160B42),
            bgBottom = Color(0xFF060414),
            surface = Color(0xFF120C33),
            surfaceElevated = Color(0xFF1D154F),
            primaryAccent = Color(0xFF8B5CF6),
            secondaryAccent = Color(0xFF38BDF8),
            tertiaryAccent = Color(0xFFC084FC),
            borderSubtle = Color(0xFF31266E)
        )

        AppTheme.MATRIX_GREEN -> AuraPalette(
            bgTop = Color(0xFF020C05),
            bgMid = Color(0xFF051C0B),
            bgBottom = Color(0xFF010803),
            surface = Color(0xFF06160A),
            surfaceElevated = Color(0xFF0B2412),
            primaryAccent = Color(0xFF22C55E),
            secondaryAccent = Color(0xFF4ADE80),
            tertiaryAccent = Color(0xFF14B8A6),
            borderSubtle = Color(0xFF163D22)
        )

        AppTheme.ROSE_GOLD -> AuraPalette(
            bgTop = Color(0xFF170B12),
            bgMid = Color(0xFF291420),
            bgBottom = Color(0xFF0F070C),
            surface = Color(0xFF20101A),
            surfaceElevated = Color(0xFF301928),
            primaryAccent = Color(0xFFF4A29E),
            secondaryAccent = Color(0xFFF472B6),
            tertiaryAccent = Color(0xFFFBD38D),
            borderSubtle = Color(0xFF4A2A3E)
        )

        AppTheme.HOLOGRAPHIC -> AuraPalette(
            bgTop = Color(0xFF0A0E1C),
            bgMid = Color(0xFF161630),
            bgBottom = Color(0xFF080E1A),
            surface = Color(0xFF12182D),
            surfaceElevated = Color(0xFF1B2340),
            primaryAccent = Color(0xFF67E8F9),
            secondaryAccent = Color(0xFFE879F9),
            tertiaryAccent = Color(0xFF86EFAC),
            borderSubtle = Color(0xFF303B61)
        )

        AppTheme.DEEP_SPACE -> AuraPalette(
            bgTop = Color(0xFF03050F),
            bgMid = Color(0xFF0A0D24),
            bgBottom = Color(0xFF02030A),
            surface = Color(0xFF0B1024),
            surfaceElevated = Color(0xFF131B38),
            primaryAccent = Color(0xFF60A5FA),
            secondaryAccent = Color(0xFF818CF8),
            tertiaryAccent = Color(0xFF22D3EE),
            borderSubtle = Color(0xFF212D54)
        )

        AppTheme.CUSTOM_PHOTO -> AuraPalette(
            bgTop = Color(0xFF070A12),
            bgMid = Color(0xFF0B101B),
            bgBottom = Color(0xFF05070D),
            surface = Color(0xCC0D1320),
            surfaceElevated = Color(0xE0141D2F),
            primaryAccent = Color(0xFF22D3EE),
            secondaryAccent = Color(0xFFA78BFA),
            tertiaryAccent = Color(0xFF38BDF8),
            borderSubtle = Color(0x6694A3B8),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFFCBD5E1),
            textTertiary = Color(0xFF94A3B8),
            onAccent = Color(0xFF041016),
            cardBg = Color(0xB80E1525),
            divider = Color(0x4D94A3B8),
            error = Color(0xFFFB7185),
            success = Color(0xFF34D399),
            isLight = false
        )
    }
}

val LocalAuraPalette = staticCompositionLocalOf {
    AuraThemePalettes.paletteFor(AppTheme.CYBERPUNK_NEON)
}

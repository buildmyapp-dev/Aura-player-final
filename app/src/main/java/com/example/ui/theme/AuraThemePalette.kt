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
    val isLight: Boolean = false,
    val iconColor: Color = textPrimary,
    val miniPlayerBg: Color = surfaceElevated,
    val miniPlayerBorder: Color = primaryAccent,
    val navSelectedBg: Color = primaryAccent.copy(alpha = 0.16f),
    val dialogBg: Color = surfaceElevated,
    val isGlass: Boolean = false,
    val glassAlpha: Float = 0.94f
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
            primaryAccent = Color(0xFFC2410C),
            secondaryAccent = Color(0xFFEA580C),
            tertiaryAccent = Color(0xFF9A3412),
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
        // 4 PREMIUM GLASSMORPHISM THEMES (Translucent surfaces, high contrast)
        // ============================================================
        AppTheme.FROSTED_GLASS -> AuraPalette(
            bgTop = Color(0xFF0E1726),
            bgMid = Color(0xFF16243A),
            bgBottom = Color(0xFF0B1320),
            surface = Color(0xCC1E2F47),
            surfaceElevated = Color(0xDE273B57),
            primaryAccent = Color(0xFF7DD3FC),
            secondaryAccent = Color(0xFFC4B5FD),
            tertiaryAccent = Color(0xFF67E8F9),
            borderSubtle = Color(0x66CBD5E1),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFFCBD5E1),
            textTertiary = Color(0xFF94A3B8),
            onAccent = Color(0xFF061524),
            cardBg = Color(0xBC1B2B42),
            miniPlayerBg = Color(0xD820324D),
            miniPlayerBorder = Color(0xFF7DD3FC),
            dialogBg = Color(0xF21D2E47),
            isLight = false,
            isGlass = true,
            glassAlpha = 0.80f
        )

        AppTheme.ARCTIC_GLASS -> AuraPalette(
            bgTop = Color(0xFF061A28),
            bgMid = Color(0xFF0B2C42),
            bgBottom = Color(0xFF051520),
            surface = Color(0xC80F334B),
            surfaceElevated = Color(0xDC16425E),
            primaryAccent = Color(0xFF22D3EE),
            secondaryAccent = Color(0xFF38BDF8),
            tertiaryAccent = Color(0xFFA5F3FC),
            borderSubtle = Color(0x6B67E8F9),
            textPrimary = Color(0xFFF0FDFF),
            textSecondary = Color(0xFFBAE6FD),
            textTertiary = Color(0xFF7DD3FC),
            onAccent = Color(0xFF041722),
            cardBg = Color(0xB80E2E44),
            miniPlayerBg = Color(0xD6113954),
            miniPlayerBorder = Color(0xFF22D3EE),
            dialogBg = Color(0xF2103650),
            isLight = false,
            isGlass = true,
            glassAlpha = 0.78f
        )

        AppTheme.PRISM_GLASS -> AuraPalette(
            bgTop = Color(0xFF120B24),
            bgMid = Color(0xFF1F133A),
            bgBottom = Color(0xFF0C0A1E),
            surface = Color(0xC8241942),
            surfaceElevated = Color(0xDE302257),
            primaryAccent = Color(0xFF67E8F9),
            secondaryAccent = Color(0xFFF0ABFC),
            tertiaryAccent = Color(0xFF818CF8),
            borderSubtle = Color(0x6EE879F9),
            textPrimary = Color(0xFFFAF5FF),
            textSecondary = Color(0xFFD8B4FE),
            textTertiary = Color(0xFFA78BFA),
            onAccent = Color(0xFF120826),
            cardBg = Color(0xBC22163E),
            miniPlayerBg = Color(0xD8291B4C),
            miniPlayerBorder = Color(0xFF67E8F9),
            dialogBg = Color(0xF2271949),
            isLight = false,
            isGlass = true,
            glassAlpha = 0.79f
        )

        AppTheme.OBSIDIAN_GLASS -> AuraPalette(
            bgTop = Color(0xFF05070A),
            bgMid = Color(0xFF0A0F16),
            bgBottom = Color(0xFF040608),
            surface = Color(0xCC121922),
            surfaceElevated = Color(0xDE192330),
            primaryAccent = Color(0xFF2DD4BF),
            secondaryAccent = Color(0xFF22D3EE),
            tertiaryAccent = Color(0xFF94A3B8),
            borderSubtle = Color(0x5E2DD4BF),
            textPrimary = Color(0xFFF1F5F9),
            textSecondary = Color(0xFFB3C2D1),
            textTertiary = Color(0xFF7D8FA3),
            onAccent = Color(0xFF041716),
            cardBg = Color(0xC2101720),
            miniPlayerBg = Color(0xDA141D28),
            miniPlayerBorder = Color(0xFF2DD4BF),
            dialogBg = Color(0xF4141D29),
            isLight = false,
            isGlass = true,
            glassAlpha = 0.82f
        )

        // ============================================================
        // 6 ANIME-INSPIRED ATMOSPHERIC THEMES (Original art direction)
        // ============================================================
        AppTheme.ANIME_NEON_CITY -> AuraPalette(
            bgTop = Color(0xFF0A0C24),
            bgMid = Color(0xFF17133B),
            bgBottom = Color(0xFF07091C),
            surface = Color(0xFF131533),
            surfaceElevated = Color(0xFF1C204A),
            primaryAccent = Color(0xFF22D3EE),
            secondaryAccent = Color(0xFFF472B6),
            tertiaryAccent = Color(0xFFA78BFA),
            borderSubtle = Color(0xFF313670),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFFC4B5FD),
            textTertiary = Color(0xFF8B93C2),
            onAccent = Color(0xFF07131E),
            miniPlayerBg = Color(0xFF161A3D),
            miniPlayerBorder = Color(0xFF22D3EE),
            isLight = false
        )

        AppTheme.CYBERPUNK_ANIME -> AuraPalette(
            bgTop = Color(0xFF0D0819),
            bgMid = Color(0xFF1B0E2E),
            bgBottom = Color(0xFF080510),
            surface = Color(0xFF160E26),
            surfaceElevated = Color(0xFF22163B),
            primaryAccent = Color(0xFFFACC15),
            secondaryAccent = Color(0xFF22D3EE),
            tertiaryAccent = Color(0xFFF43F5E),
            borderSubtle = Color(0xFF3F2863),
            textPrimary = Color(0xFFFEFCE8),
            textSecondary = Color(0xFFD6C8F0),
            textTertiary = Color(0xFF9F8CC2),
            onAccent = Color(0xFF1A1402),
            miniPlayerBg = Color(0xFF1C1230),
            miniPlayerBorder = Color(0xFF22D3EE),
            isLight = false
        )

        AppTheme.SAKURA_PINK -> AuraPalette(
            bgTop = Color(0xFFFFF5F7),
            bgMid = Color(0xFFFCE7F3),
            bgBottom = Color(0xFFFDF2F8),
            surface = Color(0xFFFFFFFF),
            surfaceElevated = Color(0xFFFFF1F6),
            primaryAccent = Color(0xFFBE185D),
            secondaryAccent = Color(0xFFEC4899),
            tertiaryAccent = Color(0xFFF472B6),
            borderSubtle = Color(0xFFFBCFE8),
            textPrimary = Color(0xFF3B0A24),
            textSecondary = Color(0xFF702447),
            textTertiary = Color(0xFF9D4E72),
            onAccent = Color(0xFFFFFFFF),
            miniPlayerBg = Color(0xFFFFFFFF),
            miniPlayerBorder = Color(0xFFDB2777),
            isLight = true
        )

        AppTheme.DARK_ANIME_NIGHT -> AuraPalette(
            bgTop = Color(0xFF050A18),
            bgMid = Color(0xFF0C1833),
            bgBottom = Color(0xFF040712),
            surface = Color(0xFF0C152B),
            surfaceElevated = Color(0xFF142244),
            primaryAccent = Color(0xFF93C5FD),
            secondaryAccent = Color(0xFF818CF8),
            tertiaryAccent = Color(0xFFE2E8F0),
            borderSubtle = Color(0xFF24396B),
            textPrimary = Color(0xFFF1F5F9),
            textSecondary = Color(0xFFBDD0EA),
            textTertiary = Color(0xFF829CC2),
            onAccent = Color(0xFF071326),
            miniPlayerBg = Color(0xFF101D3B),
            miniPlayerBorder = Color(0xFF93C5FD),
            isLight = false
        )

        AppTheme.ELECTRIC_BLUE_ANIME -> AuraPalette(
            bgTop = Color(0xFF020C21),
            bgMid = Color(0xFF061E4A),
            bgBottom = Color(0xFF020817),
            surface = Color(0xFF081B3E),
            surfaceElevated = Color(0xFF0E2A5C),
            primaryAccent = Color(0xFF38BDF8),
            secondaryAccent = Color(0xFF06B6D4),
            tertiaryAccent = Color(0xFF60A5FA),
            borderSubtle = Color(0xFF1C4A8A),
            textPrimary = Color(0xFFF0F9FF),
            textSecondary = Color(0xFFBAE6FD),
            textTertiary = Color(0xFF7CB4DE),
            onAccent = Color(0xFF041426),
            miniPlayerBg = Color(0xFF0A2350),
            miniPlayerBorder = Color(0xFF38BDF8),
            isLight = false
        )

        AppTheme.PURPLE_FANTASY_ANIME -> AuraPalette(
            bgTop = Color(0xFF110624),
            bgMid = Color(0xFF220C42),
            bgBottom = Color(0xFF0A0418),
            surface = Color(0xFF1A0D33),
            surfaceElevated = Color(0xFF27144A),
            primaryAccent = Color(0xFFC084FC),
            secondaryAccent = Color(0xFFF472B6),
            tertiaryAccent = Color(0xFF67E8F9),
            borderSubtle = Color(0xFF422473),
            textPrimary = Color(0xFFFAF5FF),
            textSecondary = Color(0xFFDDD6FE),
            textTertiary = Color(0xFFA690D9),
            onAccent = Color(0xFF19072E),
            miniPlayerBg = Color(0xFF20103D),
            miniPlayerBorder = Color(0xFFC084FC),
            isLight = false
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
            surface = Color(0xCC0A221B),
            surfaceElevated = Color(0xDE11362A),
            primaryAccent = Color(0xFF10B981),
            secondaryAccent = Color(0xFF34D399),
            tertiaryAccent = Color(0xFF2DD4BF),
            borderSubtle = Color(0x6634D399),
            cardBg = Color(0xBF0A1F18),
            miniPlayerBg = Color(0xD80E2B22),
            miniPlayerBorder = Color(0xFF34D399),
            dialogBg = Color(0xF20D2A21),
            isGlass = true,
            glassAlpha = 0.80f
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

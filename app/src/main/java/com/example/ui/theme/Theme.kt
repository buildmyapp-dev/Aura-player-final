package com.example.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.data.model.AppTheme

@Composable
fun MyApplicationTheme(
    appTheme: AppTheme = AppTheme.CYBERPUNK_NEON,
    reducedMotion: Boolean = false,
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val target = AuraThemePalettes.paletteFor(appTheme)
    val animDuration = if (reducedMotion) 0 else 280
    val animSpec = tween<Color>(durationMillis = animDuration)

    val bgTop by animateColorAsState(target.bgTop, animSpec, label = "bgTop")
    val bgMid by animateColorAsState(target.bgMid, animSpec, label = "bgMid")
    val bgBottom by animateColorAsState(target.bgBottom, animSpec, label = "bgBottom")
    val surface by animateColorAsState(target.surface, animSpec, label = "surface")
    val surfaceElevated by animateColorAsState(target.surfaceElevated, animSpec, label = "surfaceElevated")
    val primaryAccent by animateColorAsState(target.primaryAccent, animSpec, label = "primaryAccent")
    val secondaryAccent by animateColorAsState(target.secondaryAccent, animSpec, label = "secondaryAccent")
    val tertiaryAccent by animateColorAsState(target.tertiaryAccent, animSpec, label = "tertiaryAccent")
    val borderSubtle by animateColorAsState(target.borderSubtle, animSpec, label = "borderSubtle")
    val textPrimary by animateColorAsState(target.textPrimary, animSpec, label = "textPrimary")
    val textSecondary by animateColorAsState(target.textSecondary, animSpec, label = "textSecondary")
    val textTertiary by animateColorAsState(target.textTertiary, animSpec, label = "textTertiary")
    val cardBg by animateColorAsState(target.cardBg, animSpec, label = "cardBg")
    val divider by animateColorAsState(target.divider, animSpec, label = "divider")
    val errorColor by animateColorAsState(target.error, animSpec, label = "errorColor")
    val successColor by animateColorAsState(target.success, animSpec, label = "successColor")
    val iconColor by animateColorAsState(target.iconColor, animSpec, label = "iconColor")
    val miniPlayerBg by animateColorAsState(target.miniPlayerBg, animSpec, label = "miniPlayerBg")
    val miniPlayerBorder by animateColorAsState(target.miniPlayerBorder, animSpec, label = "miniPlayerBorder")
    val navSelectedBg by animateColorAsState(target.navSelectedBg, animSpec, label = "navSelectedBg")
    val dialogBg by animateColorAsState(target.dialogBg, animSpec, label = "dialogBg")

    val animatedPalette = AuraPalette(
        bgTop = bgTop,
        bgMid = bgMid,
        bgBottom = bgBottom,
        surface = surface,
        surfaceElevated = surfaceElevated,
        primaryAccent = primaryAccent,
        secondaryAccent = secondaryAccent,
        tertiaryAccent = tertiaryAccent,
        borderSubtle = borderSubtle,
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        textTertiary = textTertiary,
        onAccent = target.onAccent,
        cardBg = cardBg,
        divider = divider,
        error = errorColor,
        success = successColor,
        isLight = target.isLight,
        iconColor = iconColor,
        miniPlayerBg = miniPlayerBg,
        miniPlayerBorder = miniPlayerBorder,
        navSelectedBg = navSelectedBg,
        dialogBg = dialogBg,
        isGlass = target.isGlass,
        glassAlpha = target.glassAlpha
    )

    val colorScheme = if (target.isLight) {
        lightColorScheme(
            primary = animatedPalette.primaryAccent,
            onPrimary = animatedPalette.onAccent,
            primaryContainer = animatedPalette.surfaceElevated,
            onPrimaryContainer = animatedPalette.primaryAccent,
            secondary = animatedPalette.secondaryAccent,
            onSecondary = animatedPalette.onAccent,
            secondaryContainer = animatedPalette.surface,
            onSecondaryContainer = animatedPalette.textPrimary,
            tertiary = animatedPalette.tertiaryAccent,
            onTertiary = animatedPalette.onAccent,
            background = animatedPalette.bgBottom,
            onBackground = animatedPalette.textPrimary,
            surface = animatedPalette.surface,
            onSurface = animatedPalette.textPrimary,
            surfaceVariant = animatedPalette.surfaceElevated,
            onSurfaceVariant = animatedPalette.textSecondary,
            outline = animatedPalette.borderSubtle,
            outlineVariant = animatedPalette.divider,
            error = animatedPalette.error,
            onError = Color.White
        )
    } else {
        darkColorScheme(
            primary = animatedPalette.primaryAccent,
            onPrimary = animatedPalette.onAccent,
            primaryContainer = animatedPalette.surfaceElevated,
            onPrimaryContainer = animatedPalette.primaryAccent,
            secondary = animatedPalette.secondaryAccent,
            onSecondary = animatedPalette.onAccent,
            secondaryContainer = animatedPalette.surface,
            onSecondaryContainer = animatedPalette.textPrimary,
            tertiary = animatedPalette.tertiaryAccent,
            onTertiary = animatedPalette.onAccent,
            background = animatedPalette.bgBottom,
            onBackground = animatedPalette.textPrimary,
            surface = animatedPalette.surface,
            onSurface = animatedPalette.textPrimary,
            surfaceVariant = animatedPalette.surfaceElevated,
            onSurfaceVariant = animatedPalette.textSecondary,
            outline = animatedPalette.borderSubtle,
            outlineVariant = animatedPalette.divider,
            error = animatedPalette.error,
            onError = Color.White
        )
    }

    // Sync system status bar & navigation bar icon brightness with light/dark themes
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = target.isLight
                controller.isAppearanceLightNavigationBars = target.isLight
            }
        }
    }

    CompositionLocalProvider(LocalAuraPalette provides animatedPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}

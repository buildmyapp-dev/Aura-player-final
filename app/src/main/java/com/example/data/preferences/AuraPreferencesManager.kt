package com.example.data.preferences

import android.content.Context
import androidx.compose.runtime.Immutable
import com.example.data.model.AppTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

enum class CursorIntensity(val label: String, val maxTargets: Int, val strokeWidthDp: Float, val glowAlpha: Float) {
    LOW("Low", maxTargets = 2, strokeWidthDp = 1.6f, glowAlpha = 0.45f),
    MEDIUM("Medium", maxTargets = 4, strokeWidthDp = 2.2f, glowAlpha = 0.72f),
    HIGH("High", maxTargets = 6, strokeWidthDp = 2.8f, glowAlpha = 0.92f);

    companion object {
        fun fromStored(name: String?): CursorIntensity =
            entries.firstOrNull { it.name == name } ?: MEDIUM
    }
}

enum class BubbleSizeOption(val label: String, val diameterDp: Int) {
    SMALL("Small", 56),
    MEDIUM("Medium", 66),
    LARGE("Large", 78);

    companion object {
        fun fromStored(name: String?): BubbleSizeOption =
            entries.firstOrNull { it.name == name } ?: MEDIUM
    }
}

@Immutable
data class NoteDraft(
    val noteId: String?,
    val title: String,
    val content: String,
    val isPinned: Boolean,
    val savedAt: Long
)

@Immutable
data class AuraUiSettings(
    val selectedTheme: AppTheme = AppTheme.CYBERPUNK_NEON,
    val cursorEffectEnabled: Boolean = true,
    val cursorIntensity: CursorIntensity = CursorIntensity.MEDIUM,
    val floatingBubbleEnabled: Boolean = true,
    val floatingBubbleSize: BubbleSizeOption = BubbleSizeOption.MEDIUM,
    val floatingBubbleAnimationEnabled: Boolean = true,
    val miniPlayerEnabled: Boolean = true,
    val reducedMotion: Boolean = false,
    val bubbleXFraction: Float = 0.92f,
    val bubbleYFraction: Float = 0.74f,
    val highRefreshRateEnabled: Boolean = true,
    val autoScanOnLaunch: Boolean = true,
    val notebookAutoDraftEnabled: Boolean = true,
    val notebookSortOrder: String = "updated", // "updated", "title", "created"
    val hisabReminderLang: String = "hi", // "hi", "en"
    val hisabNotificationsEnabled: Boolean = true,
    val playbackDefaultSpeed: Float = 1.0f,
    val jarvisBackgroundListeningEnabled: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val driveAutoBackupEnabled: Boolean = false,
    val driveIncludeMediaScope: Boolean = false,
    val driveLastBackupAtMs: Long = 0L,
    val geminiLocalOnlyMode: Boolean = true,
    val musicSortOrder: String = "name", // "name", "name_desc", "date", "folder"
    val customBgImagePath: String? = null,
    val customBgDimOpacity: Float = 0.55f,
    val customBgScaleMode: String = "FILL", // "FILL", "FIT", "CENTER"
    val customBgOffsetX: Float = 0.5f,
    val customBgOffsetY: Float = 0.5f,
    val customBgRevision: Long = 0L,
    val customBgImageOpacity: Float = 1.0f,
    val customBgBlurRadiusDp: Float = 0f,
    val smartIntroSkipEnabled: Boolean = true,
    val manualIntroActiveWhenGlobalOff: Boolean = true,
    val driveHisabFileId: String? = null,
    val driveHisabLastBackupAtMs: Long = 0L,
    val driveHisabBackupVersion: Int = 0,
    val driveNotebookFileId: String? = null,
    val driveNotebookLastBackupAtMs: Long = 0L,
    val driveNotebookBackupVersion: Int = 0
)

/**
 * Local persistent settings store for Aura Player themes, adaptive refresh rate,
 * animated cursor, floating music bubble, Notebook draft recovery, My Hisab defaults, and Jarvis.
 */
class AuraPreferencesManager(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadFromPrefs())
    val settings: StateFlow<AuraUiSettings> = _settings.asStateFlow()

    private fun loadFromPrefs(): AuraUiSettings {
        return AuraUiSettings(
            selectedTheme = AppTheme.fromStoredName(prefs.getString(KEY_THEME, AppTheme.CYBERPUNK_NEON.name)),
            cursorEffectEnabled = prefs.getBoolean(KEY_CURSOR_ENABLED, true),
            cursorIntensity = CursorIntensity.fromStored(prefs.getString(KEY_CURSOR_INTENSITY, CursorIntensity.MEDIUM.name)),
            floatingBubbleEnabled = prefs.getBoolean(KEY_BUBBLE_ENABLED, true),
            floatingBubbleSize = BubbleSizeOption.fromStored(prefs.getString(KEY_BUBBLE_SIZE, BubbleSizeOption.MEDIUM.name)),
            floatingBubbleAnimationEnabled = prefs.getBoolean(KEY_BUBBLE_ANIMATION, true),
            miniPlayerEnabled = prefs.getBoolean(KEY_MINI_PLAYER_ENABLED, true),
            reducedMotion = prefs.getBoolean(KEY_REDUCED_MOTION, false),
            bubbleXFraction = prefs.getFloat(KEY_BUBBLE_X_FRAC, 0.92f).coerceIn(0f, 1f),
            bubbleYFraction = prefs.getFloat(KEY_BUBBLE_Y_FRAC, 0.74f).coerceIn(0f, 1f),
            highRefreshRateEnabled = prefs.getBoolean(KEY_HIGH_REFRESH_RATE, true),
            autoScanOnLaunch = prefs.getBoolean(KEY_AUTO_SCAN_LAUNCH, true),
            notebookAutoDraftEnabled = prefs.getBoolean(KEY_NOTEBOOK_AUTO_DRAFT, true),
            notebookSortOrder = prefs.getString(KEY_NOTEBOOK_SORT, "updated") ?: "updated",
            hisabReminderLang = prefs.getString(KEY_HISAB_REMINDER_LANG, "hi") ?: "hi",
            hisabNotificationsEnabled = prefs.getBoolean(KEY_HISAB_NOTIFICATIONS, true),
            playbackDefaultSpeed = prefs.getFloat(KEY_PLAYBACK_SPEED, 1.0f).coerceIn(0.5f, 2.0f),
            jarvisBackgroundListeningEnabled = prefs.getBoolean(KEY_JARVIS_BG_LISTENING, true),
            hapticFeedbackEnabled = prefs.getBoolean(KEY_HAPTIC_ENABLED, true),
            driveAutoBackupEnabled = prefs.getBoolean(KEY_DRIVE_AUTO_BACKUP, false),
            driveIncludeMediaScope = prefs.getBoolean(KEY_DRIVE_MEDIA_SCOPE, false),
            driveLastBackupAtMs = prefs.getLong(KEY_DRIVE_LAST_BACKUP_AT, 0L),
            geminiLocalOnlyMode = prefs.getBoolean(KEY_GEMINI_LOCAL_ONLY, true),
            musicSortOrder = sanitizeMusicSortOrder(prefs.getString(KEY_MUSIC_SORT_ORDER, "name")),
            customBgImagePath = prefs.getString(KEY_CUSTOM_BG_PATH, null)?.takeIf { it.isNotBlank() },
            customBgDimOpacity = prefs.getFloat(KEY_CUSTOM_BG_DIM, 0.55f).coerceIn(0f, 0.85f),
            customBgScaleMode = sanitizeCustomBgScaleMode(prefs.getString(KEY_CUSTOM_BG_SCALE, "FILL")),
            customBgOffsetX = prefs.getFloat(KEY_CUSTOM_BG_OFFSET_X, 0.5f).coerceIn(0f, 1f),
            customBgOffsetY = prefs.getFloat(KEY_CUSTOM_BG_OFFSET_Y, 0.5f).coerceIn(0f, 1f),
            customBgRevision = prefs.getLong(KEY_CUSTOM_BG_REVISION, 0L),
            customBgImageOpacity = prefs.getFloat(KEY_CUSTOM_BG_IMAGE_OPACITY, 1.0f).coerceIn(0.15f, 1.0f),
            customBgBlurRadiusDp = prefs.getFloat(KEY_CUSTOM_BG_BLUR_DP, 0f).coerceIn(0f, 24f),
            smartIntroSkipEnabled = prefs.getBoolean(KEY_SMART_INTRO_SKIP, true),
            manualIntroActiveWhenGlobalOff = prefs.getBoolean(KEY_MANUAL_INTRO_WHEN_OFF, true),
            driveHisabFileId = prefs.getString(KEY_DRIVE_HISAB_FILE_ID, null)?.takeIf { it.isNotBlank() },
            driveHisabLastBackupAtMs = prefs.getLong(KEY_DRIVE_HISAB_LAST_BACKUP_AT, 0L),
            driveHisabBackupVersion = prefs.getInt(KEY_DRIVE_HISAB_BACKUP_VERSION, 0),
            driveNotebookFileId = prefs.getString(KEY_DRIVE_NOTEBOOK_FILE_ID, null)?.takeIf { it.isNotBlank() },
            driveNotebookLastBackupAtMs = prefs.getLong(KEY_DRIVE_NOTEBOOK_LAST_BACKUP_AT, 0L),
            driveNotebookBackupVersion = prefs.getInt(KEY_DRIVE_NOTEBOOK_BACKUP_VERSION, 0)
        )
    }

    private fun sanitizeMusicSortOrder(raw: String?): String = when (raw) {
        "name", "name_desc", "date", "folder", "recent_played", "most_played", "duration" -> raw
        else -> "name"
    }

    private fun sanitizeCustomBgScaleMode(raw: String?): String = when (raw?.uppercase()) {
        "FILL", "FIT", "CENTER" -> raw.uppercase()
        else -> "FILL"
    }

    fun setTheme(theme: AppTheme) {
        prefs.edit().putString(KEY_THEME, theme.name).apply()
        _settings.update { it.copy(selectedTheme = theme) }
    }

    fun setCursorEffectEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CURSOR_ENABLED, enabled).apply()
        _settings.update { it.copy(cursorEffectEnabled = enabled) }
    }

    fun setCursorIntensity(intensity: CursorIntensity) {
        prefs.edit().putString(KEY_CURSOR_INTENSITY, intensity.name).apply()
        _settings.update { it.copy(cursorIntensity = intensity) }
    }

    fun setFloatingBubbleEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BUBBLE_ENABLED, enabled).apply()
        _settings.update { it.copy(floatingBubbleEnabled = enabled) }
    }

    fun setFloatingBubbleSize(size: BubbleSizeOption) {
        prefs.edit().putString(KEY_BUBBLE_SIZE, size.name).apply()
        _settings.update { it.copy(floatingBubbleSize = size) }
    }

    fun setFloatingBubbleAnimationEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BUBBLE_ANIMATION, enabled).apply()
        _settings.update { it.copy(floatingBubbleAnimationEnabled = enabled) }
    }

    fun setMiniPlayerEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MINI_PLAYER_ENABLED, enabled).apply()
        _settings.update { it.copy(miniPlayerEnabled = enabled) }
    }

    fun setReducedMotion(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REDUCED_MOTION, enabled).apply()
        _settings.update { it.copy(reducedMotion = enabled) }
    }

    fun setHighRefreshRateEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HIGH_REFRESH_RATE, enabled).apply()
        _settings.update { it.copy(highRefreshRateEnabled = enabled) }
    }

    fun setAutoScanOnLaunch(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SCAN_LAUNCH, enabled).apply()
        _settings.update { it.copy(autoScanOnLaunch = enabled) }
    }

    fun setNotebookAutoDraftEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTEBOOK_AUTO_DRAFT, enabled).apply()
        _settings.update { it.copy(notebookAutoDraftEnabled = enabled) }
    }

    fun setNotebookSortOrder(order: String) {
        val safe = if (order in setOf("updated", "title", "created")) order else "updated"
        prefs.edit().putString(KEY_NOTEBOOK_SORT, safe).apply()
        _settings.update { it.copy(notebookSortOrder = safe) }
    }

    fun setHisabReminderLang(lang: String) {
        val safe = if (lang in setOf("hi", "en")) lang else "hi"
        prefs.edit().putString(KEY_HISAB_REMINDER_LANG, safe).apply()
        _settings.update { it.copy(hisabReminderLang = safe) }
    }

    fun setHisabNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HISAB_NOTIFICATIONS, enabled).apply()
        _settings.update { it.copy(hisabNotificationsEnabled = enabled) }
    }

    fun setPlaybackDefaultSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        prefs.edit().putFloat(KEY_PLAYBACK_SPEED, clamped).apply()
        _settings.update { it.copy(playbackDefaultSpeed = clamped) }
    }

    fun setJarvisBackgroundListeningEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_JARVIS_BG_LISTENING, enabled).apply()
        _settings.update { it.copy(jarvisBackgroundListeningEnabled = enabled) }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTIC_ENABLED, enabled).apply()
        _settings.update { it.copy(hapticFeedbackEnabled = enabled) }
    }

    fun setDriveAutoBackupEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DRIVE_AUTO_BACKUP, enabled).apply()
        _settings.update { it.copy(driveAutoBackupEnabled = enabled) }
    }

    fun setDriveIncludeMediaScope(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DRIVE_MEDIA_SCOPE, enabled).apply()
        _settings.update { it.copy(driveIncludeMediaScope = enabled) }
    }

    fun setDriveLastBackupAtMs(timestampMs: Long) {
        prefs.edit().putLong(KEY_DRIVE_LAST_BACKUP_AT, timestampMs).apply()
        _settings.update { it.copy(driveLastBackupAtMs = timestampMs) }
    }

    fun setGeminiLocalOnlyMode(localOnly: Boolean) {
        prefs.edit().putBoolean(KEY_GEMINI_LOCAL_ONLY, localOnly).apply()
        _settings.update { it.copy(geminiLocalOnlyMode = localOnly) }
    }

    fun setMusicSortOrder(order: String) {
        val safe = sanitizeMusicSortOrder(order)
        prefs.edit().putString(KEY_MUSIC_SORT_ORDER, safe).apply()
        _settings.update { it.copy(musicSortOrder = safe) }
    }

    fun setSmartIntroSkipEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SMART_INTRO_SKIP, enabled).apply()
        _settings.update { it.copy(smartIntroSkipEnabled = enabled) }
    }

    fun setManualIntroActiveWhenGlobalOff(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MANUAL_INTRO_WHEN_OFF, enabled).apply()
        _settings.update { it.copy(manualIntroActiveWhenGlobalOff = enabled) }
    }

    fun saveDriveBackupSlot(scope: String, fileId: String, timestampMs: Long, version: Int) {
        val cleanScope = scope.trim().lowercase()
        val safeVersion = version.coerceAtLeast(1)
        when (cleanScope) {
            "hisab" -> {
                prefs.edit()
                    .putString(KEY_DRIVE_HISAB_FILE_ID, fileId)
                    .putLong(KEY_DRIVE_HISAB_LAST_BACKUP_AT, timestampMs)
                    .putInt(KEY_DRIVE_HISAB_BACKUP_VERSION, safeVersion)
                    .putLong(KEY_DRIVE_LAST_BACKUP_AT, timestampMs)
                    .apply()
                _settings.update {
                    it.copy(
                        driveHisabFileId = fileId,
                        driveHisabLastBackupAtMs = timestampMs,
                        driveHisabBackupVersion = safeVersion,
                        driveLastBackupAtMs = timestampMs
                    )
                }
            }
            "notebook" -> {
                prefs.edit()
                    .putString(KEY_DRIVE_NOTEBOOK_FILE_ID, fileId)
                    .putLong(KEY_DRIVE_NOTEBOOK_LAST_BACKUP_AT, timestampMs)
                    .putInt(KEY_DRIVE_NOTEBOOK_BACKUP_VERSION, safeVersion)
                    .putLong(KEY_DRIVE_LAST_BACKUP_AT, timestampMs)
                    .apply()
                _settings.update {
                    it.copy(
                        driveNotebookFileId = fileId,
                        driveNotebookLastBackupAtMs = timestampMs,
                        driveNotebookBackupVersion = safeVersion,
                        driveLastBackupAtMs = timestampMs
                    )
                }
            }
        }
    }

    fun clearDriveBackupSlot(scope: String) {
        when (scope.trim().lowercase()) {
            "hisab" -> {
                prefs.edit()
                    .remove(KEY_DRIVE_HISAB_FILE_ID)
                    .remove(KEY_DRIVE_HISAB_LAST_BACKUP_AT)
                    .remove(KEY_DRIVE_HISAB_BACKUP_VERSION)
                    .apply()
                _settings.update {
                    it.copy(
                        driveHisabFileId = null,
                        driveHisabLastBackupAtMs = 0L,
                        driveHisabBackupVersion = 0
                    )
                }
            }
            "notebook" -> {
                prefs.edit()
                    .remove(KEY_DRIVE_NOTEBOOK_FILE_ID)
                    .remove(KEY_DRIVE_NOTEBOOK_LAST_BACKUP_AT)
                    .remove(KEY_DRIVE_NOTEBOOK_BACKUP_VERSION)
                    .apply()
                _settings.update {
                    it.copy(
                        driveNotebookFileId = null,
                        driveNotebookLastBackupAtMs = 0L,
                        driveNotebookBackupVersion = 0
                    )
                }
            }
        }
    }

    fun getDriveBackupSlotFileId(scope: String): String? = when (scope.trim().lowercase()) {
        "hisab" -> _settings.value.driveHisabFileId
        "notebook" -> _settings.value.driveNotebookFileId
        else -> null
    }

    fun getDriveBackupSlotLastBackupAtMs(scope: String): Long = when (scope.trim().lowercase()) {
        "hisab" -> _settings.value.driveHisabLastBackupAtMs
        "notebook" -> _settings.value.driveNotebookLastBackupAtMs
        else -> 0L
    }

    fun getDriveBackupSlotVersion(scope: String): Int = when (scope.trim().lowercase()) {
        "hisab" -> _settings.value.driveHisabBackupVersion
        "notebook" -> _settings.value.driveNotebookBackupVersion
        else -> 0
    }

    fun setCustomBgImagePath(path: String?) {
        val nextRev = _settings.value.customBgRevision + 1L
        val clean = path?.takeIf { it.isNotBlank() }
        val editor = prefs.edit().putLong(KEY_CUSTOM_BG_REVISION, nextRev)
        if (clean == null) editor.remove(KEY_CUSTOM_BG_PATH) else editor.putString(KEY_CUSTOM_BG_PATH, clean)
        editor.apply()
        _settings.update { it.copy(customBgImagePath = clean, customBgRevision = nextRev) }
    }

    fun setCustomBgDimOpacity(opacity: Float) {
        val clamped = if (opacity.isNaN()) 0.55f else opacity.coerceIn(0f, 0.85f)
        prefs.edit().putFloat(KEY_CUSTOM_BG_DIM, clamped).apply()
        _settings.update { it.copy(customBgDimOpacity = clamped) }
    }

    fun setCustomBgImageOpacity(opacity: Float) {
        val clamped = if (opacity.isNaN()) 1.0f else opacity.coerceIn(0.15f, 1.0f)
        prefs.edit().putFloat(KEY_CUSTOM_BG_IMAGE_OPACITY, clamped).apply()
        _settings.update { it.copy(customBgImageOpacity = clamped) }
    }

    fun setCustomBgBlurRadiusDp(radiusDp: Float) {
        val clamped = if (radiusDp.isNaN()) 0f else radiusDp.coerceIn(0f, 24f)
        prefs.edit().putFloat(KEY_CUSTOM_BG_BLUR_DP, clamped).apply()
        _settings.update { it.copy(customBgBlurRadiusDp = clamped) }
    }

    fun setCustomBgScaleMode(mode: String) {
        val safe = sanitizeCustomBgScaleMode(mode)
        prefs.edit().putString(KEY_CUSTOM_BG_SCALE, safe).apply()
        _settings.update { it.copy(customBgScaleMode = safe) }
    }

    fun setCustomBgOffset(offsetX: Float, offsetY: Float) {
        val cx = if (offsetX.isNaN()) 0.5f else offsetX.coerceIn(0f, 1f)
        val cy = if (offsetY.isNaN()) 0.5f else offsetY.coerceIn(0f, 1f)
        prefs.edit()
            .putFloat(KEY_CUSTOM_BG_OFFSET_X, cx)
            .putFloat(KEY_CUSTOM_BG_OFFSET_Y, cy)
            .apply()
        _settings.update { it.copy(customBgOffsetX = cx, customBgOffsetY = cy) }
    }

    fun clearCustomBackground() {
        val nextRev = _settings.value.customBgRevision + 1L
        prefs.edit()
            .remove(KEY_CUSTOM_BG_PATH)
            .putLong(KEY_CUSTOM_BG_REVISION, nextRev)
            .apply()
        _settings.update {
            it.copy(
                customBgImagePath = null,
                customBgRevision = nextRev
            )
        }
    }

    fun saveLastPlayback(trackId: String?, positionSec: Float) {
        val editor = prefs.edit()
        if (trackId.isNullOrBlank()) {
            editor.remove(KEY_LAST_TRACK_ID).remove(KEY_LAST_TRACK_POS_SEC)
        } else {
            editor.putString(KEY_LAST_TRACK_ID, trackId)
                .putFloat(KEY_LAST_TRACK_POS_SEC, positionSec.coerceAtLeast(0f))
        }
        editor.apply()
    }

    fun loadLastTrackId(): String? = prefs.getString(KEY_LAST_TRACK_ID, null)?.takeIf { it.isNotBlank() }

    fun loadLastTrackPositionSec(): Float = prefs.getFloat(KEY_LAST_TRACK_POS_SEC, 0f).coerceAtLeast(0f)

    fun exportSettingsJson(): JSONObject {
        val s = _settings.value
        return JSONObject().apply {
            put("selectedTheme", s.selectedTheme.name)
            put("cursorEffectEnabled", s.cursorEffectEnabled)
            put("cursorIntensity", s.cursorIntensity.name)
            put("floatingBubbleEnabled", s.floatingBubbleEnabled)
            put("floatingBubbleSize", s.floatingBubbleSize.name)
            put("floatingBubbleAnimationEnabled", s.floatingBubbleAnimationEnabled)
            put("miniPlayerEnabled", s.miniPlayerEnabled)
            put("reducedMotion", s.reducedMotion)
            put("highRefreshRateEnabled", s.highRefreshRateEnabled)
            put("autoScanOnLaunch", s.autoScanOnLaunch)
            put("notebookAutoDraftEnabled", s.notebookAutoDraftEnabled)
            put("notebookSortOrder", s.notebookSortOrder)
            put("hisabReminderLang", s.hisabReminderLang)
            put("hisabNotificationsEnabled", s.hisabNotificationsEnabled)
            put("playbackDefaultSpeed", s.playbackDefaultSpeed.toDouble())
            put("jarvisBackgroundListeningEnabled", s.jarvisBackgroundListeningEnabled)
            put("hapticFeedbackEnabled", s.hapticFeedbackEnabled)
            put("driveAutoBackupEnabled", s.driveAutoBackupEnabled)
            put("geminiLocalOnlyMode", s.geminiLocalOnlyMode)
            put("customBgDimOpacity", s.customBgDimOpacity.toDouble())
            put("customBgScaleMode", s.customBgScaleMode)
            put("customBgOffsetX", s.customBgOffsetX.toDouble())
            put("customBgOffsetY", s.customBgOffsetY.toDouble())
            put("customBgImageOpacity", s.customBgImageOpacity.toDouble())
            put("customBgBlurRadiusDp", s.customBgBlurRadiusDp.toDouble())
            put("smartIntroSkipEnabled", s.smartIntroSkipEnabled)
            put("manualIntroActiveWhenGlobalOff", s.manualIntroActiveWhenGlobalOff)
        }
    }

    fun importSettingsJson(obj: JSONObject) {
        if (obj.has("selectedTheme")) setTheme(AppTheme.fromStoredName(obj.optString("selectedTheme")))
        if (obj.has("cursorEffectEnabled")) setCursorEffectEnabled(obj.optBoolean("cursorEffectEnabled", true))
        if (obj.has("cursorIntensity")) setCursorIntensity(CursorIntensity.fromStored(obj.optString("cursorIntensity")))
        if (obj.has("floatingBubbleEnabled")) setFloatingBubbleEnabled(obj.optBoolean("floatingBubbleEnabled", true))
        if (obj.has("floatingBubbleSize")) setFloatingBubbleSize(BubbleSizeOption.fromStored(obj.optString("floatingBubbleSize")))
        if (obj.has("floatingBubbleAnimationEnabled")) setFloatingBubbleAnimationEnabled(obj.optBoolean("floatingBubbleAnimationEnabled", true))
        if (obj.has("miniPlayerEnabled")) setMiniPlayerEnabled(obj.optBoolean("miniPlayerEnabled", true))
        if (obj.has("reducedMotion")) setReducedMotion(obj.optBoolean("reducedMotion", false))
        if (obj.has("highRefreshRateEnabled")) setHighRefreshRateEnabled(obj.optBoolean("highRefreshRateEnabled", true))
        if (obj.has("autoScanOnLaunch")) setAutoScanOnLaunch(obj.optBoolean("autoScanOnLaunch", true))
        if (obj.has("notebookAutoDraftEnabled")) setNotebookAutoDraftEnabled(obj.optBoolean("notebookAutoDraftEnabled", true))
        if (obj.has("notebookSortOrder")) setNotebookSortOrder(obj.optString("notebookSortOrder", "updated"))
        if (obj.has("hisabReminderLang")) setHisabReminderLang(obj.optString("hisabReminderLang", "hi"))
        if (obj.has("hisabNotificationsEnabled")) setHisabNotificationsEnabled(obj.optBoolean("hisabNotificationsEnabled", true))
        if (obj.has("playbackDefaultSpeed")) setPlaybackDefaultSpeed(obj.optDouble("playbackDefaultSpeed", 1.0).toFloat())
        if (obj.has("jarvisBackgroundListeningEnabled")) setJarvisBackgroundListeningEnabled(obj.optBoolean("jarvisBackgroundListeningEnabled", true))
        if (obj.has("hapticFeedbackEnabled")) setHapticFeedbackEnabled(obj.optBoolean("hapticFeedbackEnabled", true))
        if (obj.has("driveAutoBackupEnabled")) setDriveAutoBackupEnabled(obj.optBoolean("driveAutoBackupEnabled", false))
        if (obj.has("geminiLocalOnlyMode")) setGeminiLocalOnlyMode(obj.optBoolean("geminiLocalOnlyMode", true))
        if (obj.has("customBgDimOpacity")) setCustomBgDimOpacity(obj.optDouble("customBgDimOpacity", 0.55).toFloat())
        if (obj.has("customBgScaleMode")) setCustomBgScaleMode(obj.optString("customBgScaleMode", "FILL"))
        if (obj.has("customBgOffsetX") || obj.has("customBgOffsetY")) {
            setCustomBgOffset(
                obj.optDouble("customBgOffsetX", _settings.value.customBgOffsetX.toDouble()).toFloat(),
                obj.optDouble("customBgOffsetY", _settings.value.customBgOffsetY.toDouble()).toFloat()
            )
        }
        if (obj.has("customBgImageOpacity")) setCustomBgImageOpacity(obj.optDouble("customBgImageOpacity", 1.0).toFloat())
        if (obj.has("customBgBlurRadiusDp")) setCustomBgBlurRadiusDp(obj.optDouble("customBgBlurRadiusDp", 0.0).toFloat())
        if (obj.has("smartIntroSkipEnabled")) setSmartIntroSkipEnabled(obj.optBoolean("smartIntroSkipEnabled", true))
        if (obj.has("manualIntroActiveWhenGlobalOff")) setManualIntroActiveWhenGlobalOff(obj.optBoolean("manualIntroActiveWhenGlobalOff", true))
    }

    fun saveBubblePosition(xFraction: Float, yFraction: Float) {
        val cx = xFraction.coerceIn(0f, 1f)
        val cy = yFraction.coerceIn(0f, 1f)
        prefs.edit()
            .putFloat(KEY_BUBBLE_X_FRAC, cx)
            .putFloat(KEY_BUBBLE_Y_FRAC, cy)
            .apply()
        _settings.update { it.copy(bubbleXFraction = cx, bubbleYFraction = cy) }
    }

    fun resetBubblePosition() {
        saveBubblePosition(0.92f, 0.74f)
    }

    // --- Notebook Automatic Draft Recovery ---
    fun saveNoteDraft(noteId: String?, title: String, content: String, isPinned: Boolean) {
        if (!_settings.value.notebookAutoDraftEnabled) return
        if (title.isBlank() && content.isBlank()) {
            clearNoteDraft()
            return
        }
        prefs.edit()
            .putBoolean(KEY_DRAFT_PRESENT, true)
            .putString(KEY_DRAFT_NOTE_ID, noteId)
            .putString(KEY_DRAFT_TITLE, title)
            .putString(KEY_DRAFT_CONTENT, content)
            .putBoolean(KEY_DRAFT_PINNED, isPinned)
            .putLong(KEY_DRAFT_SAVED_AT, System.currentTimeMillis())
            .apply()
    }

    fun loadNoteDraft(): NoteDraft? {
        if (!prefs.getBoolean(KEY_DRAFT_PRESENT, false)) return null
        val title = prefs.getString(KEY_DRAFT_TITLE, "") ?: ""
        val content = prefs.getString(KEY_DRAFT_CONTENT, "") ?: ""
        if (title.isBlank() && content.isBlank()) return null
        return NoteDraft(
            noteId = prefs.getString(KEY_DRAFT_NOTE_ID, null),
            title = title,
            content = content,
            isPinned = prefs.getBoolean(KEY_DRAFT_PINNED, false),
            savedAt = prefs.getLong(KEY_DRAFT_SAVED_AT, System.currentTimeMillis())
        )
    }

    fun clearNoteDraft() {
        prefs.edit()
            .remove(KEY_DRAFT_PRESENT)
            .remove(KEY_DRAFT_NOTE_ID)
            .remove(KEY_DRAFT_TITLE)
            .remove(KEY_DRAFT_CONTENT)
            .remove(KEY_DRAFT_PINNED)
            .remove(KEY_DRAFT_SAVED_AT)
            .apply()
    }

    companion object {
        const val PREFS_NAME = "aura_player_prefs"
        private const val KEY_THEME = "selected_theme"
        private const val KEY_CURSOR_ENABLED = "cursor_effect_enabled"
        private const val KEY_CURSOR_INTENSITY = "cursor_intensity"
        private const val KEY_BUBBLE_ENABLED = "floating_bubble_enabled"
        private const val KEY_BUBBLE_SIZE = "floating_bubble_size"
        private const val KEY_BUBBLE_ANIMATION = "floating_bubble_animation_enabled"
        private const val KEY_MINI_PLAYER_ENABLED = "mini_player_enabled"
        private const val KEY_REDUCED_MOTION = "reduced_motion_enabled"
        private const val KEY_BUBBLE_X_FRAC = "floating_bubble_x_frac"
        private const val KEY_BUBBLE_Y_FRAC = "floating_bubble_y_frac"
        private const val KEY_HIGH_REFRESH_RATE = "high_refresh_rate_enabled"
        private const val KEY_AUTO_SCAN_LAUNCH = "auto_scan_on_launch"
        private const val KEY_NOTEBOOK_AUTO_DRAFT = "notebook_auto_draft_enabled"
        private const val KEY_NOTEBOOK_SORT = "notebook_sort_order"
        private const val KEY_HISAB_REMINDER_LANG = "hisab_reminder_lang"
        private const val KEY_HISAB_NOTIFICATIONS = "hisab_notifications_enabled"
        private const val KEY_PLAYBACK_SPEED = "playback_default_speed"
        private const val KEY_JARVIS_BG_LISTENING = "jarvis_bg_listening_enabled"
        private const val KEY_HAPTIC_ENABLED = "haptic_feedback_enabled"
        private const val KEY_DRIVE_AUTO_BACKUP = "drive_auto_backup_enabled"
        private const val KEY_DRIVE_MEDIA_SCOPE = "drive_include_media_scope"
        private const val KEY_DRIVE_LAST_BACKUP_AT = "drive_last_backup_at_ms"
        private const val KEY_GEMINI_LOCAL_ONLY = "gemini_local_only_mode"
        private const val KEY_MUSIC_SORT_ORDER = "music_sort_order"
        private const val KEY_LAST_TRACK_ID = "last_played_track_id"
        private const val KEY_LAST_TRACK_POS_SEC = "last_played_track_pos_sec"
        private const val KEY_CUSTOM_BG_PATH = "custom_bg_image_path"
        private const val KEY_CUSTOM_BG_DIM = "custom_bg_dim_opacity"
        private const val KEY_CUSTOM_BG_SCALE = "custom_bg_scale_mode"
        private const val KEY_CUSTOM_BG_OFFSET_X = "custom_bg_offset_x"
        private const val KEY_CUSTOM_BG_OFFSET_Y = "custom_bg_offset_y"
        private const val KEY_CUSTOM_BG_REVISION = "custom_bg_revision"
        private const val KEY_CUSTOM_BG_IMAGE_OPACITY = "custom_bg_image_opacity"
        private const val KEY_CUSTOM_BG_BLUR_DP = "custom_bg_blur_radius_dp"
        private const val KEY_SMART_INTRO_SKIP = "smart_intro_skip_enabled"
        private const val KEY_MANUAL_INTRO_WHEN_OFF = "manual_intro_active_when_global_off"
        private const val KEY_DRIVE_HISAB_FILE_ID = "drive_hisab_permanent_file_id"
        private const val KEY_DRIVE_HISAB_LAST_BACKUP_AT = "drive_hisab_last_backup_at_ms"
        private const val KEY_DRIVE_HISAB_BACKUP_VERSION = "drive_hisab_backup_version"
        private const val KEY_DRIVE_NOTEBOOK_FILE_ID = "drive_notebook_permanent_file_id"
        private const val KEY_DRIVE_NOTEBOOK_LAST_BACKUP_AT = "drive_notebook_last_backup_at_ms"
        private const val KEY_DRIVE_NOTEBOOK_BACKUP_VERSION = "drive_notebook_backup_version"

        private const val KEY_DRAFT_PRESENT = "note_draft_present"
        private const val KEY_DRAFT_NOTE_ID = "note_draft_note_id"
        private const val KEY_DRAFT_TITLE = "note_draft_title"
        private const val KEY_DRAFT_CONTENT = "note_draft_content"
        private const val KEY_DRAFT_PINNED = "note_draft_pinned"
        private const val KEY_DRAFT_SAVED_AT = "note_draft_saved_at"
    }
}

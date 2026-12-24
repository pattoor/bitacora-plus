package com.pattoor.bitacora.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pattoor.bitacora.domain.CaptureMode
import com.pattoor.bitacora.domain.TranscriptionMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "bitacora_settings")

enum class CaptureGesture {
    HOLD,
    TOGGLE
}

enum class AppTheme {
    SYSTEM,
    LIGHT,
    DARK,
}

const val MIN_OVERLAY_SIZE_DP = 48
const val MAX_OVERLAY_SIZE_DP = 120
const val DEFAULT_OVERLAY_SIZE_DP = 64
const val MIN_OVERLAY_OPACITY_PERCENT = 20
const val MAX_OVERLAY_OPACITY_PERCENT = 100
const val DEFAULT_OVERLAY_OPACITY_PERCENT = 100

data class AppSettings(
    val captureMode: CaptureMode = CaptureMode.SCREENSHOT_AUDIO,
    val gesture: CaptureGesture = CaptureGesture.HOLD,
    val transcriptionMode: TranscriptionMode = TranscriptionMode.DISABLED,
    val languageTag: String = "es-ES",
    val skippedVersionCode: Long? = null,
    val overlaySizeDp: Int = DEFAULT_OVERLAY_SIZE_DP,
    val overlayOpacityPercent: Int = DEFAULT_OVERLAY_OPACITY_PERCENT,
    val overlayPositionX: Int? = null,
    val overlayPositionY: Int? = null,
    val theme: AppTheme = AppTheme.SYSTEM,
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val captureMode = stringPreferencesKey("capture_mode")
        val gesture = stringPreferencesKey("capture_gesture")
        val transcriptionMode = stringPreferencesKey("transcription_mode")
        val languageTag = stringPreferencesKey("language_tag")
        val transcriptionEnabled = booleanPreferencesKey("transcription_enabled")
        val skippedVersionCode = intPreferencesKey("skipped_version_code")
        val overlaySizeDp = intPreferencesKey("overlay_size_dp")
        val overlayOpacityPercent = intPreferencesKey("overlay_opacity_percent")
        val overlayPositionX = intPreferencesKey("overlay_position_x")
        val overlayPositionY = intPreferencesKey("overlay_position_y")
        val theme = stringPreferencesKey("theme")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { preferences ->
        val mode = preferences[Keys.captureMode]
            ?.let { value -> runCatching { CaptureMode.valueOf(value) }.getOrNull() }
            ?: CaptureMode.SCREENSHOT_AUDIO
        val gesture = preferences[Keys.gesture]
            ?.let { value -> runCatching { CaptureGesture.valueOf(value) }.getOrNull() }
            ?: CaptureGesture.HOLD
        val transcriptionMode = preferences[Keys.transcriptionMode]
            ?.let { value -> runCatching { TranscriptionMode.valueOf(value) }.getOrNull() }
            ?: if (preferences[Keys.transcriptionEnabled] == true) {
                TranscriptionMode.AUTOMATIC_OFFLINE_FALLBACK
            } else {
                TranscriptionMode.DISABLED
            }
        AppSettings(
            captureMode = mode,
            gesture = gesture,
            transcriptionMode = transcriptionMode,
            languageTag = preferences[Keys.languageTag] ?: "es-ES",
            skippedVersionCode = preferences[Keys.skippedVersionCode]?.toLong(),
            overlaySizeDp = preferences[Keys.overlaySizeDp]
                ?.coerceIn(MIN_OVERLAY_SIZE_DP, MAX_OVERLAY_SIZE_DP)
                ?: DEFAULT_OVERLAY_SIZE_DP,
            overlayOpacityPercent = preferences[Keys.overlayOpacityPercent]
                ?.coerceIn(MIN_OVERLAY_OPACITY_PERCENT, MAX_OVERLAY_OPACITY_PERCENT)
                ?: DEFAULT_OVERLAY_OPACITY_PERCENT,
            overlayPositionX = preferences[Keys.overlayPositionX]?.coerceAtLeast(0),
            overlayPositionY = preferences[Keys.overlayPositionY]?.coerceAtLeast(0),
            theme = preferences[Keys.theme]
                ?.let { value -> runCatching { AppTheme.valueOf(value) }.getOrNull() }
                ?: AppTheme.SYSTEM,
        )
    }

    suspend fun setCaptureMode(mode: CaptureMode) {
        context.settingsDataStore.edit { it[Keys.captureMode] = mode.name }
    }

    suspend fun setGesture(gesture: CaptureGesture) {
        context.settingsDataStore.edit { it[Keys.gesture] = gesture.name }
    }

    suspend fun setTranscriptionMode(mode: TranscriptionMode) {
        context.settingsDataStore.edit {
            it[Keys.transcriptionMode] = mode.name
            it[Keys.transcriptionEnabled] = mode != TranscriptionMode.DISABLED
        }
    }

    suspend fun setLanguageTag(languageTag: String) {
        require(languageTag.isNotBlank()) { "languageTag must not be blank" }
        context.settingsDataStore.edit { it[Keys.languageTag] = languageTag }
    }

    suspend fun setSkippedVersionCode(versionCode: Long?) {
        context.settingsDataStore.edit {
            if (versionCode == null) {
                it.remove(Keys.skippedVersionCode)
            } else {
                require(versionCode in 0..Int.MAX_VALUE) { "versionCode is out of range" }
                it[Keys.skippedVersionCode] = versionCode.toInt()
            }
        }
    }

    suspend fun setOverlaySizeDp(sizeDp: Int) {
        require(sizeDp in MIN_OVERLAY_SIZE_DP..MAX_OVERLAY_SIZE_DP) {
            "overlaySizeDp está fuera de rango"
        }
        context.settingsDataStore.edit { it[Keys.overlaySizeDp] = sizeDp }
    }

    suspend fun setOverlayOpacityPercent(opacityPercent: Int) {
        require(opacityPercent in MIN_OVERLAY_OPACITY_PERCENT..MAX_OVERLAY_OPACITY_PERCENT) {
            "overlayOpacityPercent está fuera de rango"
        }
        context.settingsDataStore.edit { it[Keys.overlayOpacityPercent] = opacityPercent }
    }

    suspend fun setOverlayPosition(x: Int, y: Int) {
        require(x >= 0 && y >= 0) { "La posición del overlay no puede ser negativa" }
        context.settingsDataStore.edit {
            it[Keys.overlayPositionX] = x
            it[Keys.overlayPositionY] = y
        }
    }

    suspend fun resetOverlayPosition() {
        context.settingsDataStore.edit {
            it.remove(Keys.overlayPositionX)
            it.remove(Keys.overlayPositionY)
        }
    }

    suspend fun setTheme(theme: AppTheme) {
        context.settingsDataStore.edit { it[Keys.theme] = theme.name }
    }
}


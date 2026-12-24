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

data class AppSettings(
    val captureMode: CaptureMode = CaptureMode.SCREENSHOT_AUDIO,
    val gesture: CaptureGesture = CaptureGesture.HOLD,
    val transcriptionMode: TranscriptionMode = TranscriptionMode.DISABLED,
    val languageTag: String = "es-ES",
    val skippedVersionCode: Long? = null,
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val captureMode = stringPreferencesKey("capture_mode")
        val gesture = stringPreferencesKey("capture_gesture")
        val transcriptionMode = stringPreferencesKey("transcription_mode")
        val languageTag = stringPreferencesKey("language_tag")
        val transcriptionEnabled = booleanPreferencesKey("transcription_enabled")
        val skippedVersionCode = intPreferencesKey("skipped_version_code")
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
}


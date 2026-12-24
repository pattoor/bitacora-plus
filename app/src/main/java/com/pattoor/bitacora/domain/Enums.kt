package com.pattoor.bitacora.domain

/**
 * Forma de captura solicitada por el usuario. `SCREENSHOT_AUDIO` es la captura
 * combinada de pulsación mantenida; los demás modos son individuales.
 */
enum class CaptureMode(val expectedAssets: Set<AssetType>) {
    SCREENSHOT(linkedSetOf(AssetType.SCREENSHOT)),
    AUDIO(linkedSetOf(AssetType.AUDIO)),
    SCREENSHOT_AUDIO(linkedSetOf(AssetType.SCREENSHOT, AssetType.AUDIO)),
    VIDEO(linkedSetOf(AssetType.VIDEO)),
    VOICE_NOTE(linkedSetOf(AssetType.VOICE_NOTE)),
    NOTE(emptySet())
}

enum class CaptureState {
    RECORDING,
    COMPLETED,
    PARTIAL,
    FAILED,
    DELETED
}

/** Preferencia de transcripción local; nunca habilita servicios en la nube. */
enum class TranscriptionMode {
    DISABLED,
    NATIVE_ANDROID,
    VOSK,
    AUTOMATIC_OFFLINE_FALLBACK
}

enum class TranscriptStatus {
    NONE,
    PENDING,
    PROCESSING,
    COMPLETED,
    FAILED,
    SKIPPED
}

enum class AssetType {
    SCREENSHOT,
    AUDIO,
    VIDEO,
    VOICE_NOTE
}

enum class AssetState {
    PRESENT,
    PARTIAL,
    MISSING,
    CORRUPT
}

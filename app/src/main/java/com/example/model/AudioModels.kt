package com.example.model

import kotlin.math.roundToInt

enum class DeviceType {
    BLUETOOTH_A2DP,
    BLE_AUDIO,
    USB_AUDIO,
    WIRED_HEADSET,
    PHONE_SPEAKER,
    OTHER
}

data class ConnectedAudioDevice(
    val id: String,
    val name: String,
    val type: DeviceType,
    val isSpeaker: Boolean
) {
    companion object {
        val PhoneSpeaker = ConnectedAudioDevice(
            id = "phone_speaker",
            name = "Phone Speaker",
            type = DeviceType.PHONE_SPEAKER,
            isSpeaker = true
        )
    }
}

enum class EngineStatus {
    ACTIVE_GLOBAL,
    ACTIVE_APP_SESSION,
    PAUSED,
    AUTO_DISABLED_SPEAKER
}

data class EffectSupport(
    val equalizer: Boolean = true,
    val bassBoost: Boolean = true,
    val virtualizer: Boolean = true,
    val loudness: Boolean = true
)

data class EqBandInfo(
    val index: Int,
    val centerFreqHz: Int,
    val label: String,
    val levelMb: Int
) {
    val levelDb: Float get() = levelMb / 100f
}

/**
 * Preset definition that adapts dynamically to any hardware Equalizer band count and dB range.
 * [normalizedCurve] contains values in [-1.0f, 1.0f] sampled from lowest to highest frequency.
 */
data class EqPreset(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean,
    val normalizedCurve: List<Float>,
    val bassStrength: Int,       // 0..1000
    val virtualizerStrength: Int,// 0..1000
    val loudnessGainMb: Int      // 0..1500
)

data class DeviceAudioProfile(
    val deviceKey: String,
    val masterEnabled: Boolean,
    val activePresetId: String,
    val bandLevelsMb: List<Int>,
    val bassStrength: Int,
    val virtualizerStrength: Int,
    val loudnessGainMb: Int
)

data class AudioEngineState(
    val isServiceRunning: Boolean = false,
    val masterEnabled: Boolean = true,
    val engineStatus: EngineStatus = EngineStatus.PAUSED,
    val activeSessionId: Int = 0,
    val activeSessionPackage: String? = null,
    val connectedDevice: ConnectedAudioDevice = ConnectedAudioDevice.PhoneSpeaker,
    val minBandLevelMb: Int = -1500,
    val maxBandLevelMb: Int = 1500,
    val bands: List<EqBandInfo> = emptyList(),
    val bassStrength: Int = 0,          // 0..1000
    val virtualizerStrength: Int = 0,   // 0..1000
    val loudnessGainMb: Int = 0,        // 0..1500
    val support: EffectSupport = EffectSupport(),
    val activePresetId: String = BuiltInPresets.FLAT_ID,
    val presets: List<EqPreset> = BuiltInPresets.all,
    val forceGlobalMix: Boolean = true,
    val autoDisableOnSpeaker: Boolean = false,
    val isTestTonePlaying: Boolean = false,
    val testToneLevel: Float = 0f,
    val savedDeviceCount: Int = 0,
    val bluetoothPermissionMissing: Boolean = false
) {
    val activePresetName: String
        get() = presets.firstOrNull { it.id == activePresetId }?.name ?: "Custom"

    val bassPercent: Int get() = ((bassStrength / 1000f) * 100f).roundToInt().coerceIn(0, 100)
    val virtualizerPercent: Int get() = ((virtualizerStrength / 1000f) * 100f).roundToInt().coerceIn(0, 100)
    val loudnessPercent: Int get() = ((loudnessGainMb / 1500f) * 100f).roundToInt().coerceIn(0, 100)
    val isLoudnessHighWarning: Boolean get() = loudnessPercent > 60
}

object BuiltInPresets {
    const val FLAT_ID = "builtin_flat"
    const val BOAT_DEEP_BASS_ID = "builtin_boat_deep_bass"
    const val ULTRA_BASS_ID = "builtin_ultra_bass"
    const val CRYSTAL_VOCALS_ID = "builtin_crystal_vocals"
    const val GAMING_ID = "builtin_gaming"
    const val ROCK_ID = "builtin_rock"
    const val POP_ID = "builtin_pop"
    const val CUSTOM_UNSAVED_ID = "custom_unsaved"

    val all: List<EqPreset> = listOf(
        EqPreset(
            id = FLAT_ID,
            name = "Flat",
            isBuiltIn = true,
            normalizedCurve = listOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f),
            bassStrength = 0,
            virtualizerStrength = 0,
            loudnessGainMb = 0
        ),
        EqPreset(
            id = BOAT_DEEP_BASS_ID,
            name = "boAt Deep Bass",
            isBuiltIn = true,
            normalizedCurve = listOf(0.75f, 0.45f, -0.05f, 0.25f, 0.40f),
            bassStrength = 780,
            virtualizerStrength = 300,
            loudnessGainMb = 360
        ),
        EqPreset(
            id = ULTRA_BASS_ID,
            name = "Ultra Bass",
            isBuiltIn = true,
            normalizedCurve = listOf(0.95f, 0.65f, 0.05f, 0.15f, 0.25f),
            bassStrength = 960,
            virtualizerStrength = 350,
            loudnessGainMb = 540
        ),
        EqPreset(
            id = CRYSTAL_VOCALS_ID,
            name = "Crystal Vocals",
            isBuiltIn = true,
            normalizedCurve = listOf(-0.15f, 0.10f, 0.55f, 0.65f, 0.30f),
            bassStrength = 180,
            virtualizerStrength = 250,
            loudnessGainMb = 300
        ),
        EqPreset(
            id = GAMING_ID,
            name = "Gaming",
            isBuiltIn = true,
            normalizedCurve = listOf(0.45f, 0.20f, 0.15f, 0.60f, 0.70f),
            bassStrength = 550,
            virtualizerStrength = 780,
            loudnessGainMb = 450
        ),
        EqPreset(
            id = ROCK_ID,
            name = "Rock",
            isBuiltIn = true,
            normalizedCurve = listOf(0.55f, 0.25f, -0.10f, 0.40f, 0.60f),
            bassStrength = 600,
            virtualizerStrength = 400,
            loudnessGainMb = 360
        ),
        EqPreset(
            id = POP_ID,
            name = "Pop",
            isBuiltIn = true,
            normalizedCurve = listOf(0.30f, 0.40f, 0.20f, 0.35f, 0.45f),
            bassStrength = 500,
            virtualizerStrength = 320,
            loudnessGainMb = 300
        )
    )

    /**
     * Resamples a preset's normalized curve [-1f..1f] onto any device's dynamic band count and millibel range.
     */
    fun sampleCurveToMillibels(
        normalizedCurve: List<Float>,
        bandCount: Int,
        minMb: Int,
        maxMb: Int
    ): List<Int> {
        if (bandCount <= 0) return emptyList()
        if (normalizedCurve.isEmpty()) return List(bandCount) { 0 }
        if (normalizedCurve.size == bandCount) {
            return normalizedCurve.map { normalizedToMb(it, minMb, maxMb) }
        }
        return List(bandCount) { idx ->
            val t = if (bandCount == 1) 0f else idx.toFloat() / (bandCount - 1).toFloat()
            val scaledPos = t * (normalizedCurve.size - 1)
            val lowIdx = scaledPos.toInt().coerceIn(0, normalizedCurve.lastIndex)
            val highIdx = (lowIdx + 1).coerceIn(0, normalizedCurve.lastIndex)
            val frac = scaledPos - lowIdx
            val interpolated = normalizedCurve[lowIdx] * (1f - frac) + normalizedCurve[highIdx] * frac
            normalizedToMb(interpolated, minMb, maxMb)
        }
    }

    fun millibelsToNormalized(levelsMb: List<Int>, minMb: Int, maxMb: Int): List<Float> {
        return levelsMb.map { mb ->
            when {
                mb > 0 && maxMb > 0 -> (mb.toFloat() / maxMb.toFloat()).coerceIn(0f, 1f)
                mb < 0 && minMb < 0 -> -(mb.toFloat() / minMb.toFloat()).coerceIn(0f, 1f)
                else -> 0f
            }
        }
    }

    private fun normalizedToMb(value: Float, minMb: Int, maxMb: Int): Int {
        val clamped = value.coerceIn(-1f, 1f)
        val raw = if (clamped >= 0f) clamped * maxMb else (-clamped) * minMb
        return raw.roundToInt().coerceIn(minMb, maxMb)
    }
}

fun formatFrequencyHz(hz: Int): String {
    return when {
        hz >= 1000 -> {
            val khz = hz / 1000f
            if (khz >= 10f || (khz * 10f).roundToInt() % 10 == 0) {
                "${khz.roundToInt()}kHz"
            } else {
                String.format("%.1fkHz", khz)
            }
        }
        else -> "${hz}Hz"
    }
}

fun formatDb(millibels: Int): String {
    val db = millibels / 100f
    return when {
        millibels > 0 -> String.format("+%.1f", db)
        millibels < 0 -> String.format("%.1f", db)
        else -> "0.0"
    }
}

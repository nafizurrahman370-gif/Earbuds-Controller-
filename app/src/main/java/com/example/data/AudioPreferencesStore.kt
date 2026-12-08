package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.DeviceAudioProfile
import com.example.model.EqPreset
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

private val Context.audioDataStore: DataStore<Preferences> by preferencesDataStore(name = "pulseeq_prefs")

data class StoredPreferencesSnapshot(
    val forceGlobalMix: Boolean = true,
    val autoDisableOnSpeaker: Boolean = false,
    val customPresets: List<EqPreset> = emptyList(),
    val deviceProfiles: Map<String, DeviceAudioProfile> = emptyMap(),
    val permissionPromptShown: Boolean = false
)

class AudioPreferencesStore(private val context: Context) {

    private object Keys {
        val FORCE_GLOBAL_MIX = booleanPreferencesKey("force_global_mix")
        val AUTO_DISABLE_SPEAKER = booleanPreferencesKey("auto_disable_speaker")
        val CUSTOM_PRESETS_JSON = stringPreferencesKey("custom_presets_json")
        val DEVICE_PROFILES_JSON = stringPreferencesKey("device_profiles_json")
        val PERMISSION_PROMPT_SHOWN = booleanPreferencesKey("permission_prompt_shown")
    }

    suspend fun loadSnapshot(): StoredPreferencesSnapshot {
        return try {
            val prefs = context.audioDataStore.data.first()
            StoredPreferencesSnapshot(
                forceGlobalMix = prefs[Keys.FORCE_GLOBAL_MIX] ?: true,
                autoDisableOnSpeaker = prefs[Keys.AUTO_DISABLE_SPEAKER] ?: false,
                customPresets = parsePresets(prefs[Keys.CUSTOM_PRESETS_JSON]),
                deviceProfiles = parseDeviceProfiles(prefs[Keys.DEVICE_PROFILES_JSON]),
                permissionPromptShown = prefs[Keys.PERMISSION_PROMPT_SHOWN] ?: false
            )
        } catch (_: Throwable) {
            StoredPreferencesSnapshot()
        }
    }

    suspend fun saveForceGlobalMix(enabled: Boolean) {
        try {
            context.audioDataStore.edit { it[Keys.FORCE_GLOBAL_MIX] = enabled }
        } catch (_: Throwable) {
        }
    }

    suspend fun saveAutoDisableOnSpeaker(enabled: Boolean) {
        try {
            context.audioDataStore.edit { it[Keys.AUTO_DISABLE_SPEAKER] = enabled }
        } catch (_: Throwable) {
        }
    }

    suspend fun savePermissionPromptShown(shown: Boolean) {
        try {
            context.audioDataStore.edit { it[Keys.PERMISSION_PROMPT_SHOWN] = shown }
        } catch (_: Throwable) {
        }
    }

    suspend fun saveCustomPresets(presets: List<EqPreset>) {
        try {
            val json = serializePresets(presets)
            context.audioDataStore.edit { it[Keys.CUSTOM_PRESETS_JSON] = json }
        } catch (_: Throwable) {
        }
    }

    suspend fun saveDeviceProfiles(profiles: Map<String, DeviceAudioProfile>) {
        try {
            val json = serializeDeviceProfiles(profiles)
            context.audioDataStore.edit { it[Keys.DEVICE_PROFILES_JSON] = json }
        } catch (_: Throwable) {
        }
    }

    private fun serializePresets(presets: List<EqPreset>): String {
        val array = JSONArray()
        presets.forEach { preset ->
            val obj = JSONObject().apply {
                put("id", preset.id)
                put("name", preset.name)
                put("bass", preset.bassStrength)
                put("virt", preset.virtualizerStrength)
                put("loud", preset.loudnessGainMb)
                val curveArr = JSONArray()
                preset.normalizedCurve.forEach { curveArr.put(it.toDouble()) }
                put("curve", curveArr)
            }
            array.put(obj)
        }
        return array.toString()
    }

    private fun parsePresets(raw: String?): List<EqPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val curveJson = obj.optJSONArray("curve")
                    val curve = buildList {
                        if (curveJson != null) {
                            for (j in 0 until curveJson.length()) {
                                add(curveJson.optDouble(j, 0.0).toFloat())
                            }
                        }
                    }
                    add(
                        EqPreset(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            isBuiltIn = false,
                            normalizedCurve = curve,
                            bassStrength = obj.optInt("bass", 0).coerceIn(0, 1000),
                            virtualizerStrength = obj.optInt("virt", 0).coerceIn(0, 1000),
                            loudnessGainMb = obj.optInt("loud", 0).coerceIn(0, 1500)
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun serializeDeviceProfiles(profiles: Map<String, DeviceAudioProfile>): String {
        val root = JSONObject()
        profiles.forEach { (key, profile) ->
            val obj = JSONObject().apply {
                put("master", profile.masterEnabled)
                put("presetId", profile.activePresetId)
                put("bass", profile.bassStrength)
                put("virt", profile.virtualizerStrength)
                put("loud", profile.loudnessGainMb)
                val bandsArr = JSONArray()
                profile.bandLevelsMb.forEach { bandsArr.put(it) }
                put("bands", bandsArr)
            }
            root.put(key, obj)
        }
        return root.toString()
    }

    private fun parseDeviceProfiles(raw: String?): Map<String, DeviceAudioProfile> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val root = JSONObject(raw)
            val result = LinkedHashMap<String, DeviceAudioProfile>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val deviceKey = keys.next()
                val obj = root.optJSONObject(deviceKey) ?: continue
                val bandsArr = obj.optJSONArray("bands")
                val bands = buildList {
                    if (bandsArr != null) {
                        for (i in 0 until bandsArr.length()) {
                            add(bandsArr.optInt(i, 0))
                        }
                    }
                }
                result[deviceKey] = DeviceAudioProfile(
                    deviceKey = deviceKey,
                    masterEnabled = obj.optBoolean("master", true),
                    activePresetId = obj.optString("presetId", "builtin_flat"),
                    bandLevelsMb = bands,
                    bassStrength = obj.optInt("bass", 0).coerceIn(0, 1000),
                    virtualizerStrength = obj.optInt("virt", 0).coerceIn(0, 1000),
                    loudnessGainMb = obj.optInt("loud", 0).coerceIn(0, 1500)
                )
            }
            result
        } catch (_: Throwable) {
            emptyMap()
        }
    }
}

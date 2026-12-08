package com.example.audio

import android.content.Context
import com.example.data.AudioPreferencesStore
import com.example.model.AudioEngineState
import com.example.model.BuiltInPresets
import com.example.model.ConnectedAudioDevice
import com.example.model.DeviceAudioProfile
import com.example.model.EngineStatus
import com.example.model.EqBandInfo
import com.example.model.EqPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

interface AudioEngineBackend {
    fun onSyncRequested(state: AudioEngineState)
    fun onMasterToggled(enabled: Boolean, state: AudioEngineState)
    fun onBandLevelChanged(bandIndex: Int, levelMb: Int)
    fun onAllBandLevelsChanged(levelsMb: List<Int>)
    fun onBassChanged(strength: Int, effectiveEnabled: Boolean)
    fun onVirtualizerChanged(strength: Int, effectiveEnabled: Boolean)
    fun onLoudnessChanged(gainMb: Int, effectiveEnabled: Boolean)
    fun onForceGlobalMixChanged(forceGlobal: Boolean)
    fun onToggleTestSound(play: Boolean)
    fun onUpdateNotification(state: AudioEngineState)
}

/**
 * Central singleton repository exposing live engine StateFlow to the Compose UI,
 * managing per-device audio profiles, custom presets, and coordinating with AudioEngineService.
 */
object AudioEngineRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(AudioEngineState())
    val state: StateFlow<AudioEngineState> = _state.asStateFlow()

    private val _permissionPromptShown = MutableStateFlow(true)
    val permissionPromptShown: StateFlow<Boolean> = _permissionPromptShown.asStateFlow()

    @Volatile
    private var prefsStore: AudioPreferencesStore? = null

    @Volatile
    private var initialized = false

    @Volatile
    private var backend: AudioEngineBackend? = null

    private val deviceProfiles = LinkedHashMap<String, DeviceAudioProfile>()
    private var customPresets: MutableList<EqPreset> = mutableListOf()
    private var saveProfileJob: Job? = null

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val store = AudioPreferencesStore(context.applicationContext)
            prefsStore = store
            initialized = true
            scope.launch {
                val snapshot = store.loadSnapshot()
                synchronized(deviceProfiles) {
                    deviceProfiles.clear()
                    deviceProfiles.putAll(snapshot.deviceProfiles)
                }
                customPresets = snapshot.customPresets.toMutableList()
                _permissionPromptShown.value = snapshot.permissionPromptShown

                val combinedPresets = BuiltInPresets.all + customPresets
                _state.update { current ->
                    current.copy(
                        forceGlobalMix = snapshot.forceGlobalMix,
                        autoDisableOnSpeaker = snapshot.autoDisableOnSpeaker,
                        presets = combinedPresets,
                        savedDeviceCount = deviceProfiles.size
                    )
                }

                // Restore profile for currently detected device if one exists
                applyProfileForDevice(_state.value.connectedDevice, triggerHardwareSync = true)
            }
        }
    }

    fun attachBackend(engineBackend: AudioEngineBackend) {
        backend = engineBackend
        _state.update { it.copy(isServiceRunning = true) }
        recomputeStatusAndSync()
    }

    fun detachBackend(engineBackend: AudioEngineBackend) {
        if (backend === engineBackend) {
            backend = null
            _state.update {
                it.copy(
                    isServiceRunning = false,
                    isTestTonePlaying = false,
                    testToneLevel = 0f,
                    engineStatus = EngineStatus.PAUSED
                )
            }
        }
    }

    fun markPermissionPromptShown() {
        _permissionPromptShown.value = true
        scope.launch {
            prefsStore?.savePermissionPromptShown(true)
        }
    }

    fun onHardwareConfigUpdated(
        config: HardwareAudioConfig,
        activePackage: String?,
        isGlobalMix: Boolean
    ) {
        val currentState = _state.value
        val effectiveEnabled = isEffectivelyEnabled(currentState)
        val status = computeEngineStatus(
            serviceRunning = backend != null,
            masterEnabled = currentState.masterEnabled,
            autoDisabledSpeaker = currentState.autoDisableOnSpeaker && currentState.connectedDevice.isSpeaker,
            isGlobalMix = isGlobalMix
        )

        _state.update { state ->
            state.copy(
                activeSessionId = config.sessionId,
                activeSessionPackage = activePackage,
                minBandLevelMb = config.minBandLevelMb,
                maxBandLevelMb = config.maxBandLevelMb,
                bands = if (config.bands.isNotEmpty()) config.bands else state.bands,
                support = config.support,
                engineStatus = status
            )
        }

        // If we have a saved profile for this device and bands just became available, apply it
        if (currentState.bands.isEmpty() && config.bands.isNotEmpty()) {
            applyProfileForDevice(_state.value.connectedDevice, triggerHardwareSync = true)
        } else {
            backend?.onUpdateNotification(_state.value)
        }
        // Keep hardware synced with effective enabled state
        if (!effectiveEnabled) {
            backend?.onMasterToggled(false, _state.value)
        }
    }

    fun onDeviceChanged(device: ConnectedAudioDevice, bluetoothPermissionMissing: Boolean) {
        val previousDevice = _state.value.connectedDevice
        val deviceActuallyChanged = previousDevice.id != device.id || previousDevice.name != device.name

        _state.update {
            it.copy(
                connectedDevice = device,
                bluetoothPermissionMissing = bluetoothPermissionMissing
            )
        }

        if (deviceActuallyChanged) {
            applyProfileForDevice(device, triggerHardwareSync = true)
        } else {
            backend?.onUpdateNotification(_state.value)
        }
    }

    private fun applyProfileForDevice(device: ConnectedAudioDevice, triggerHardwareSync: Boolean) {
        val saved = synchronized(deviceProfiles) {
            deviceProfiles[device.name] ?: deviceProfiles[device.id]
        }

        val current = _state.value
        val bandCount = current.bands.size
        val minMb = current.minBandLevelMb
        val maxMb = current.maxBandLevelMb

        if (saved != null) {
            val mappedBands = if (bandCount > 0) {
                current.bands.mapIndexed { idx, band ->
                    val level = saved.bandLevelsMb.getOrElse(idx) { 0 }.coerceIn(minMb, maxMb)
                    band.copy(levelMb = level)
                }
            } else {
                current.bands
            }

            _state.update { state ->
                val updated = state.copy(
                    masterEnabled = saved.masterEnabled,
                    activePresetId = saved.activePresetId,
                    bands = mappedBands,
                    bassStrength = saved.bassStrength.coerceIn(0, 1000),
                    virtualizerStrength = saved.virtualizerStrength.coerceIn(0, 1000),
                    loudnessGainMb = saved.loudnessGainMb.coerceIn(0, AudioEffectsController.MAX_LOUDNESS_MB)
                )
                updated.copy(engineStatus = computeStatusForState(updated))
            }
        } else {
            // Recompute status (important for Auto-Disable on Phone Speaker even if no profile saved yet)
            _state.update { state ->
                state.copy(engineStatus = computeStatusForState(state))
            }
        }

        if (triggerHardwareSync) {
            backend?.onSyncRequested(_state.value)
        }
    }

    fun setMasterEnabled(enabled: Boolean) {
        _state.update { state ->
            val updated = state.copy(masterEnabled = enabled)
            updated.copy(engineStatus = computeStatusForState(updated))
        }
        val latest = _state.value
        val effectiveEnabled = isEffectivelyEnabled(latest)
        backend?.onMasterToggled(effectiveEnabled, latest)
        scheduleSaveCurrentDeviceProfile()
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        val current = _state.value
        val clamped = levelMb.coerceIn(current.minBandLevelMb, current.maxBandLevelMb)
        _state.update { state ->
            val updatedBands = state.bands.map { band ->
                if (band.index == bandIndex) band.copy(levelMb = clamped) else band
            }
            state.copy(
                bands = updatedBands,
                activePresetId = BuiltInPresets.CUSTOM_UNSAVED_ID
            )
        }
        backend?.onBandLevelChanged(bandIndex, clamped)
        backend?.onUpdateNotification(_state.value)
        scheduleSaveCurrentDeviceProfile()
    }

    fun resetEqualizerToFlat() {
        val current = _state.value
        val flatBands = current.bands.map { it.copy(levelMb = 0) }
        _state.update { state ->
            state.copy(
                bands = flatBands,
                activePresetId = if (state.bassStrength == 0 && state.virtualizerStrength == 0 && state.loudnessGainMb == 0) {
                    BuiltInPresets.FLAT_ID
                } else {
                    BuiltInPresets.CUSTOM_UNSAVED_ID
                }
            )
        }
        backend?.onAllBandLevelsChanged(flatBands.map { it.levelMb })
        backend?.onUpdateNotification(_state.value)
        scheduleSaveCurrentDeviceProfile()
    }

    fun setBassStrength(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        _state.update { state ->
            state.copy(
                bassStrength = clamped,
                activePresetId = BuiltInPresets.CUSTOM_UNSAVED_ID
            )
        }
        val latest = _state.value
        backend?.onBassChanged(clamped, isEffectivelyEnabled(latest))
        scheduleSaveCurrentDeviceProfile()
    }

    fun setVirtualizerStrength(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        _state.update { state ->
            state.copy(
                virtualizerStrength = clamped,
                activePresetId = BuiltInPresets.CUSTOM_UNSAVED_ID
            )
        }
        val latest = _state.value
        backend?.onVirtualizerChanged(clamped, isEffectivelyEnabled(latest))
        scheduleSaveCurrentDeviceProfile()
    }

    fun setLoudnessGain(gainMb: Int) {
        val clamped = gainMb.coerceIn(0, AudioEffectsController.MAX_LOUDNESS_MB)
        _state.update { state ->
            state.copy(
                loudnessGainMb = clamped,
                activePresetId = BuiltInPresets.CUSTOM_UNSAVED_ID
            )
        }
        val latest = _state.value
        backend?.onLoudnessChanged(clamped, isEffectivelyEnabled(latest))
        scheduleSaveCurrentDeviceProfile()
    }

    fun applyPreset(presetId: String) {
        val current = _state.value
        val preset = current.presets.firstOrNull { it.id == presetId } ?: return
        val newLevels = BuiltInPresets.sampleCurveToMillibels(
            normalizedCurve = preset.normalizedCurve,
            bandCount = current.bands.size,
            minMb = current.minBandLevelMb,
            maxMb = current.maxBandLevelMb
        )
        val updatedBands = current.bands.mapIndexed { idx, band ->
            band.copy(levelMb = newLevels.getOrElse(idx) { 0 })
        }

        _state.update { state ->
            state.copy(
                activePresetId = preset.id,
                bands = updatedBands,
                bassStrength = preset.bassStrength.coerceIn(0, 1000),
                virtualizerStrength = preset.virtualizerStrength.coerceIn(0, 1000),
                loudnessGainMb = preset.loudnessGainMb.coerceIn(0, AudioEffectsController.MAX_LOUDNESS_MB)
            )
        }

        val latest = _state.value
        val effectiveEnabled = isEffectivelyEnabled(latest)
        backend?.onAllBandLevelsChanged(updatedBands.map { it.levelMb })
        backend?.onBassChanged(latest.bassStrength, effectiveEnabled)
        backend?.onVirtualizerChanged(latest.virtualizerStrength, effectiveEnabled)
        backend?.onLoudnessChanged(latest.loudnessGainMb, effectiveEnabled)
        backend?.onUpdateNotification(latest)
        scheduleSaveCurrentDeviceProfile()
    }

    fun saveCustomPreset(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val current = _state.value
        val normalizedCurve = BuiltInPresets.millibelsToNormalized(
            levelsMb = current.bands.map { it.levelMb },
            minMb = current.minBandLevelMb,
            maxMb = current.maxBandLevelMb
        )
        val newPreset = EqPreset(
            id = "custom_${UUID.randomUUID()}",
            name = trimmed,
            isBuiltIn = false,
            normalizedCurve = normalizedCurve,
            bassStrength = current.bassStrength,
            virtualizerStrength = current.virtualizerStrength,
            loudnessGainMb = current.loudnessGainMb
        )
        customPresets.add(newPreset)
        val combined = BuiltInPresets.all + customPresets
        _state.update { state ->
            state.copy(
                presets = combined,
                activePresetId = newPreset.id
            )
        }
        backend?.onUpdateNotification(_state.value)
        val snapshotToSave = customPresets.toList()
        scope.launch {
            prefsStore?.saveCustomPresets(snapshotToSave)
        }
        scheduleSaveCurrentDeviceProfile()
    }

    fun deleteCustomPreset(presetId: String) {
        val removed = customPresets.removeAll { it.id == presetId && !it.isBuiltIn }
        if (!removed) return
        val combined = BuiltInPresets.all + customPresets
        _state.update { state ->
            state.copy(
                presets = combined,
                activePresetId = if (state.activePresetId == presetId) BuiltInPresets.CUSTOM_UNSAVED_ID else state.activePresetId
            )
        }
        val snapshotToSave = customPresets.toList()
        scope.launch {
            prefsStore?.saveCustomPresets(snapshotToSave)
        }
    }

    fun setForceGlobalMix(enabled: Boolean) {
        _state.update { it.copy(forceGlobalMix = enabled) }
        backend?.onForceGlobalMixChanged(enabled)
        scope.launch {
            prefsStore?.saveForceGlobalMix(enabled)
        }
    }

    fun setAutoDisableOnSpeaker(enabled: Boolean) {
        _state.update { state ->
            val updated = state.copy(autoDisableOnSpeaker = enabled)
            updated.copy(engineStatus = computeStatusForState(updated))
        }
        val latest = _state.value
        backend?.onMasterToggled(isEffectivelyEnabled(latest), latest)
        backend?.onUpdateNotification(latest)
        scope.launch {
            prefsStore?.saveAutoDisableOnSpeaker(enabled)
        }
    }

    fun toggleTestSound() {
        val shouldPlay = !_state.value.isTestTonePlaying
        backend?.onToggleTestSound(shouldPlay)
    }

    fun onTestToneStateChanged(playing: Boolean) {
        _state.update { state ->
            state.copy(
                isTestTonePlaying = playing,
                testToneLevel = if (playing) state.testToneLevel else 0f
            )
        }
    }

    fun onTestToneLevelChanged(level: Float) {
        _state.update { state ->
            if (state.isTestTonePlaying) state.copy(testToneLevel = level) else state
        }
    }

    fun isEffectivelyEnabled(state: AudioEngineState = _state.value): Boolean {
        if (!state.masterEnabled) return false
        if (state.autoDisableOnSpeaker && state.connectedDevice.isSpeaker) return false
        return true
    }

    private fun recomputeStatusAndSync() {
        _state.update { state ->
            state.copy(engineStatus = computeStatusForState(state))
        }
        backend?.onSyncRequested(_state.value)
    }

    private fun computeStatusForState(state: AudioEngineState): EngineStatus {
        return computeEngineStatus(
            serviceRunning = backend != null,
            masterEnabled = state.masterEnabled,
            autoDisabledSpeaker = state.autoDisableOnSpeaker && state.connectedDevice.isSpeaker,
            isGlobalMix = state.activeSessionId == 0
        )
    }

    private fun computeEngineStatus(
        serviceRunning: Boolean,
        masterEnabled: Boolean,
        autoDisabledSpeaker: Boolean,
        isGlobalMix: Boolean
    ): EngineStatus {
        if (!serviceRunning || !masterEnabled) return EngineStatus.PAUSED
        if (autoDisabledSpeaker) return EngineStatus.AUTO_DISABLED_SPEAKER
        return if (isGlobalMix) EngineStatus.ACTIVE_GLOBAL else EngineStatus.ACTIVE_APP_SESSION
    }

    private fun scheduleSaveCurrentDeviceProfile() {
        saveProfileJob?.cancel()
        saveProfileJob = scope.launch {
            delay(250L)
            val current = _state.value
            val key = current.connectedDevice.name
            val profile = DeviceAudioProfile(
                deviceKey = key,
                masterEnabled = current.masterEnabled,
                activePresetId = current.activePresetId,
                bandLevelsMb = current.bands.map { it.levelMb },
                bassStrength = current.bassStrength,
                virtualizerStrength = current.virtualizerStrength,
                loudnessGainMb = current.loudnessGainMb
            )
            val snapshot = synchronized(deviceProfiles) {
                deviceProfiles[key] = profile
                LinkedHashMap(deviceProfiles)
            }
            _state.update { it.copy(savedDeviceCount = snapshot.size) }
            prefsStore?.saveDeviceProfiles(snapshot)
        }
    }
}

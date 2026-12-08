package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.audio.AudioDeviceMonitor
import com.example.audio.AudioEngineRepository
import com.example.model.AudioEngineState
import com.example.service.AudioEngineService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class UiModalState(
    val showSettingsSheet: Boolean = false,
    val showSavePresetDialog: Boolean = false,
    val showPermissionRationale: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext

    val engineState: StateFlow<AudioEngineState> = AudioEngineRepository.state
    val permissionPromptShown: StateFlow<Boolean> = AudioEngineRepository.permissionPromptShown

    private val _modalState = MutableStateFlow(UiModalState())
    val modalState: StateFlow<UiModalState> = _modalState.asStateFlow()

    // Lightweight monitor keeps connected device pill live even if foreground service is paused
    private val uiDeviceMonitor = AudioDeviceMonitor(appContext) { device, btMissing ->
        if (!AudioEngineRepository.state.value.isServiceRunning) {
            AudioEngineRepository.onDeviceChanged(device, btMissing)
        }
    }

    init {
        AudioEngineRepository.ensureInitialized(appContext)
        uiDeviceMonitor.start()
        if (AudioEngineRepository.state.value.masterEnabled) {
            AudioEngineService.startEngine(appContext)
        }
    }

    override fun onCleared() {
        uiDeviceMonitor.stop()
        super.onCleared()
    }

    fun onPermissionsUpdated() {
        AudioEngineRepository.markPermissionPromptShown()
        _modalState.update { it.copy(showPermissionRationale = false) }
        if (AudioEngineRepository.state.value.isServiceRunning) {
            AudioEngineService.refreshDevices(appContext)
        } else {
            uiDeviceMonitor.refreshCurrentDevice()
        }
    }

    fun toggleMasterPower(enabled: Boolean) {
        AudioEngineRepository.setMasterEnabled(enabled)
        if (enabled && !AudioEngineRepository.state.value.isServiceRunning) {
            AudioEngineService.startEngine(appContext)
        }
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        if (!AudioEngineRepository.state.value.isServiceRunning && AudioEngineRepository.state.value.masterEnabled) {
            AudioEngineService.startEngine(appContext)
        }
        AudioEngineRepository.setBandLevel(bandIndex, levelMb)
    }

    fun resetEqualizer() {
        AudioEngineRepository.resetEqualizerToFlat()
    }

    fun setBassStrength(strength: Int) {
        AudioEngineRepository.setBassStrength(strength)
    }

    fun setVirtualizerStrength(strength: Int) {
        AudioEngineRepository.setVirtualizerStrength(strength)
    }

    fun setLoudnessGain(gainMb: Int) {
        AudioEngineRepository.setLoudnessGain(gainMb)
    }

    fun applyPreset(presetId: String) {
        if (!AudioEngineRepository.state.value.isServiceRunning && AudioEngineRepository.state.value.masterEnabled) {
            AudioEngineService.startEngine(appContext)
        }
        AudioEngineRepository.applyPreset(presetId)
    }

    fun saveCustomPreset(name: String) {
        AudioEngineRepository.saveCustomPreset(name)
        _modalState.update { it.copy(showSavePresetDialog = false) }
    }

    fun deleteCustomPreset(presetId: String) {
        AudioEngineRepository.deleteCustomPreset(presetId)
    }

    fun setForceGlobalMix(enabled: Boolean) {
        AudioEngineRepository.setForceGlobalMix(enabled)
    }

    fun setAutoDisableOnSpeaker(enabled: Boolean) {
        AudioEngineRepository.setAutoDisableOnSpeaker(enabled)
    }

    fun toggleTestSound() {
        val current = AudioEngineRepository.state.value
        if (!current.isServiceRunning) {
            AudioEngineService.startWithTestSound(appContext)
        } else {
            AudioEngineRepository.toggleTestSound()
        }
    }

    fun openSettings() {
        _modalState.update { it.copy(showSettingsSheet = true) }
    }

    fun closeSettings() {
        _modalState.update { it.copy(showSettingsSheet = false) }
    }

    fun openSavePresetDialog() {
        _modalState.update { it.copy(showSavePresetDialog = true) }
    }

    fun closeSavePresetDialog() {
        _modalState.update { it.copy(showSavePresetDialog = false) }
    }

    fun showPermissionRationale() {
        _modalState.update { it.copy(showPermissionRationale = true) }
    }

    fun dismissPermissionRationale() {
        AudioEngineRepository.markPermissionPromptShown()
        _modalState.update { it.copy(showPermissionRationale = false) }
    }
}

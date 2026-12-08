package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.model.AudioEngineState
import com.example.model.EngineStatus
import com.example.ui.components.EnhancementCard
import com.example.ui.components.EqualizerCard
import com.example.ui.components.PermissionRationaleDialog
import com.example.ui.components.PresetBar
import com.example.ui.components.SavePresetDialog
import com.example.ui.components.SettingsSheet
import com.example.ui.components.TestSoundBar
import com.example.ui.components.TopStatusHeader

@Composable
fun EqualizerHomeScreen(
    state: AudioEngineState,
    modalState: UiModalState,
    hasMissingRuntimePermissions: Boolean,
    onMasterToggle: (Boolean) -> Unit,
    onSelectPreset: (String) -> Unit,
    onOpenSavePreset: () -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    onDismissSavePreset: () -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    onBandLevelChange: (Int, Int) -> Unit,
    onResetEqualizer: () -> Unit,
    onBassChange: (Int) -> Unit,
    onVirtualizerChange: (Int) -> Unit,
    onLoudnessChange: (Int) -> Unit,
    onToggleTestSound: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismissSettings: () -> Unit,
    onForceGlobalMixChange: (Boolean) -> Unit,
    onAutoDisableSpeakerChange: (Boolean) -> Unit,
    onDeviceBadgeClick: () -> Unit,
    onRequestPermissions: () -> Unit,
    onDismissPermissionRationale: () -> Unit
) {
    val isEngineActive = state.engineStatus == EngineStatus.ACTIVE_GLOBAL ||
        state.engineStatus == EngineStatus.ACTIVE_APP_SESSION

    val bgColor = MaterialTheme.colorScheme.background
    val cyanGlow = MaterialTheme.colorScheme.primary
    val bassRedGlow = MaterialTheme.colorScheme.secondary

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            TestSoundBar(
                isPlaying = state.isTestTonePlaying,
                signalLevel = state.testToneLevel,
                onTogglePlay = onToggleTestSound
            )
        },
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .drawBehind {
                // Subtle atmospheric studio ambient lighting behind the dark console
                val alphaFactor = if (isEngineActive) 1f else 0.35f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            cyanGlow.copy(alpha = 0.09f * alphaFactor),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.85f, size.height * 0.08f),
                        radius = size.width * 0.75f
                    ),
                    radius = size.width * 0.75f,
                    center = Offset(size.width * 0.85f, size.height * 0.08f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            bassRedGlow.copy(alpha = 0.07f * alphaFactor),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.12f, size.height * 0.52f),
                        radius = size.width * 0.65f
                    ),
                    radius = size.width * 0.65f,
                    center = Offset(size.width * 0.12f, size.height * 0.52f)
                )
            }
    ) { innerPadding: PaddingValues ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            val isWideLayout = maxWidth >= 720.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = if (isWideLayout) 1080.dp else 640.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Spacer(modifier = Modifier.height(2.dp))

                    TopStatusHeader(
                        state = state,
                        onMasterToggle = onMasterToggle,
                        onSettingsClick = onOpenSettings,
                        onDeviceBadgeClick = onDeviceBadgeClick
                    )

                    PresetBar(
                        presets = state.presets,
                        activePresetId = state.activePresetId,
                        onSelectPreset = onSelectPreset,
                        onSavePresetClick = onOpenSavePreset,
                        onDeletePreset = onDeleteCustomPreset
                    )

                    if (isWideLayout) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            EqualizerCard(
                                bands = state.bands,
                                minBandLevelMb = state.minBandLevelMb,
                                maxBandLevelMb = state.maxBandLevelMb,
                                isSupported = state.support.equalizer,
                                isEngineActive = isEngineActive,
                                onBandLevelChange = onBandLevelChange,
                                onResetClick = onResetEqualizer,
                                modifier = Modifier.weight(1.15f)
                            )
                            EnhancementCard(
                                state = state,
                                isEngineActive = isEngineActive,
                                onBassChange = onBassChange,
                                onVirtualizerChange = onVirtualizerChange,
                                onLoudnessChange = onLoudnessChange,
                                modifier = Modifier.weight(0.85f)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            EqualizerCard(
                                bands = state.bands,
                                minBandLevelMb = state.minBandLevelMb,
                                maxBandLevelMb = state.maxBandLevelMb,
                                isSupported = state.support.equalizer,
                                isEngineActive = isEngineActive,
                                onBandLevelChange = onBandLevelChange,
                                onResetClick = onResetEqualizer
                            )

                            EnhancementCard(
                                state = state,
                                isEngineActive = isEngineActive,
                                onBassChange = onBassChange,
                                onVirtualizerChange = onVirtualizerChange,
                                onLoudnessChange = onLoudnessChange
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }

    if (modalState.showSettingsSheet) {
        SettingsSheet(
            state = state,
            hasMissingRuntimePermissions = hasMissingRuntimePermissions,
            onDismiss = onDismissSettings,
            onForceGlobalMixChange = onForceGlobalMixChange,
            onAutoDisableSpeakerChange = onAutoDisableSpeakerChange,
            onRequestPermissionsClick = onRequestPermissions
        )
    }

    if (modalState.showSavePresetDialog) {
        SavePresetDialog(
            onDismiss = onDismissSavePreset,
            onSave = onSaveCustomPreset
        )
    }

    if (modalState.showPermissionRationale) {
        PermissionRationaleDialog(
            onAllow = onRequestPermissions,
            onSkip = onDismissPermissionRationale
        )
    }
}

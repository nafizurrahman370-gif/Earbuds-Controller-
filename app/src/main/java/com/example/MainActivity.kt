package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.EqualizerHomeScreen
import com.example.ui.MainViewModel
import com.example.ui.theme.PulseEqTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            PulseEqTheme {
                val viewModel: MainViewModel = viewModel()
                val engineState by viewModel.engineState.collectAsStateWithLifecycle()
                val modalState by viewModel.modalState.collectAsStateWithLifecycle()
                val permissionPromptShown by viewModel.permissionPromptShown.collectAsStateWithLifecycle()
                val context = LocalContext.current

                fun missingPermissions(): List<String> = buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.BLUETOOTH_CONNECT
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        add(Manifest.permission.BLUETOOTH_CONNECT)
                    }
                }

                var hasMissingPerms by remember { mutableStateOf(missingPermissions().isNotEmpty()) }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { _ ->
                    hasMissingPerms = missingPermissions().isNotEmpty()
                    viewModel.onPermissionsUpdated()
                }

                // Show friendly one-time explanation dialog on Android 12+ if permissions not yet requested
                LaunchedEffect(permissionPromptShown) {
                    val missing = missingPermissions()
                    hasMissingPerms = missing.isNotEmpty()
                    if (!permissionPromptShown && missing.isNotEmpty()) {
                        viewModel.showPermissionRationale()
                    }
                }

                EqualizerHomeScreen(
                    state = engineState,
                    modalState = modalState,
                    hasMissingRuntimePermissions = hasMissingPerms,
                    onMasterToggle = viewModel::toggleMasterPower,
                    onSelectPreset = viewModel::applyPreset,
                    onOpenSavePreset = viewModel::openSavePresetDialog,
                    onSaveCustomPreset = viewModel::saveCustomPreset,
                    onDismissSavePreset = viewModel::closeSavePresetDialog,
                    onDeleteCustomPreset = viewModel::deleteCustomPreset,
                    onBandLevelChange = viewModel::setBandLevel,
                    onResetEqualizer = viewModel::resetEqualizer,
                    onBassChange = viewModel::setBassStrength,
                    onVirtualizerChange = viewModel::setVirtualizerStrength,
                    onLoudnessChange = viewModel::setLoudnessGain,
                    onToggleTestSound = viewModel::toggleTestSound,
                    onOpenSettings = viewModel::openSettings,
                    onDismissSettings = viewModel::closeSettings,
                    onForceGlobalMixChange = viewModel::setForceGlobalMix,
                    onAutoDisableSpeakerChange = viewModel::setAutoDisableOnSpeaker,
                    onDeviceBadgeClick = {
                        if (hasMissingPerms) {
                            viewModel.showPermissionRationale()
                        } else {
                            viewModel.openSettings()
                        }
                    },
                    onRequestPermissions = {
                        val toRequest = missingPermissions()
                        if (toRequest.isNotEmpty()) {
                            permissionLauncher.launch(toRequest.toTypedArray())
                        } else {
                            viewModel.onPermissionsUpdated()
                        }
                    },
                    onDismissPermissionRationale = viewModel::dismissPermissionRationale
                )
            }
        }
    }
}

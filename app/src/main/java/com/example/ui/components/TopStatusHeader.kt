package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AudioEngineState
import com.example.model.DeviceType
import com.example.model.EngineStatus
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.MonoReadoutStyle

@Composable
fun TopStatusHeader(
    state: AudioEngineState,
    onMasterToggle: (Boolean) -> Unit,
    onSettingsClick: () -> Unit,
    onDeviceBadgeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = state.engineStatus == EngineStatus.ACTIVE_GLOBAL ||
        state.engineStatus == EngineStatus.ACTIVE_APP_SESSION

    val statusDotColor by animateColorAsState(
        targetValue = when (state.engineStatus) {
            EngineStatus.ACTIVE_GLOBAL -> MaterialTheme.colorScheme.primary
            EngineStatus.ACTIVE_APP_SESSION -> ActiveGreen
            EngineStatus.AUTO_DISABLED_SPEAKER -> MaterialTheme.colorScheme.tertiary
            EngineStatus.PAUSED -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(250),
        label = "statusDotColor"
    )

    val statusLabel = when (state.engineStatus) {
        EngineStatus.ACTIVE_GLOBAL -> stringResource(R.string.status_active_global)
        EngineStatus.ACTIVE_APP_SESSION -> stringResource(R.string.status_active_session)
        EngineStatus.AUTO_DISABLED_SPEAKER -> stringResource(R.string.status_auto_disabled_speaker)
        EngineStatus.PAUSED -> stringResource(R.string.status_paused)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Primary Title Bar + Settings + Prominent Master Power Switch
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BrandEmblem(isActive = isActive)
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = onSettingsClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.cd_settings),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Prominent Master Power Switch Pill
                val masterCd = stringResource(R.string.cd_master_power)
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (state.masterEnabled) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (state.masterEnabled) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = null,
                            tint = if (state.masterEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        Switch(
                            checked = state.masterEnabled,
                            onCheckedChange = onMasterToggle,
                            modifier = Modifier
                                .testTag("master_power_switch")
                                .semantics { contentDescription = masterCd },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary,
                                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                uncheckedBorderColor = MaterialTheme.colorScheme.outline
                            )
                        )
                    }
                }
            }
        }

        // Live Connected Device Badge & Engine Status Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Connected Device Pill
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (!state.connectedDevice.isSpeaker) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                ),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onDeviceBadgeClick)
                    .testTag("connected_device_badge")
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = deviceIconFor(state.connectedDevice.type),
                        contentDescription = state.connectedDevice.name,
                        tint = if (!state.connectedDevice.isSpeaker) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = state.connectedDevice.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Engine Status Badge
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = statusDotColor.copy(alpha = 0.45f)
                ),
                modifier = Modifier.testTag("engine_status_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                    Text(
                        text = statusLabel,
                        style = MonoReadoutStyle.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isActive) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            statusDotColor
                        },
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun BrandEmblem(isActive: Boolean) {
    val bassRed = MaterialTheme.colorScheme.secondary
    val cyan = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.outline

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.colorScheme.surface
                    )
                )
            )
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        val barHeights = listOf(12.dp, 20.dp, 15.dp, 9.dp)
        barHeights.forEachIndexed { idx, h ->
            val barColor: Color = when {
                !isActive -> muted
                idx == 0 -> bassRed
                idx == 1 -> bassRed.copy(alpha = 0.85f)
                else -> cyan
            }
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height(h)
                    .clip(RoundedCornerShape(2.dp))
                    .background(barColor)
            )
        }
    }
}

private fun deviceIconFor(type: DeviceType): ImageVector {
    return when (type) {
        DeviceType.BLUETOOTH_A2DP, DeviceType.BLE_AUDIO -> Icons.Rounded.BluetoothAudio
        DeviceType.USB_AUDIO -> Icons.Rounded.Usb
        DeviceType.WIRED_HEADSET -> Icons.Rounded.Headphones
        DeviceType.PHONE_SPEAKER, DeviceType.OTHER -> Icons.Rounded.Speaker
    }
}

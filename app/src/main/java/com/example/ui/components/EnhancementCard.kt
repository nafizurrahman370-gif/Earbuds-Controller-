package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioEffectsController
import com.example.model.AudioEngineState
import com.example.ui.theme.MonoReadoutStyle
import kotlin.math.roundToInt

@Composable
fun EnhancementCard(
    state: AudioEngineState,
    isEngineActive: Boolean,
    onBassChange: (Int) -> Unit,
    onVirtualizerChange: (Int) -> Unit,
    onLoudnessChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val loudnessAccent by animateColorAsState(
        targetValue = if (state.isLoudnessHighWarning) {
            MaterialTheme.colorScheme.tertiary
        } else {
            MaterialTheme.colorScheme.primary
        },
        animationSpec = tween(220),
        label = "loudnessAccent"
    )

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("enhancement_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Card Title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = if (isEngineActive) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.enhancements_title).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // 1. Bass Boost (0..1000 -> 0..100%)
            EnhancementSliderRow(
                icon = Icons.Rounded.GraphicEq,
                label = stringResource(R.string.bass_boost_label),
                valueText = "${state.bassPercent}%",
                value = state.bassStrength.toFloat(),
                valueRange = 0f..1000f,
                accentColor = MaterialTheme.colorScheme.secondary,
                isSupported = state.support.bassBoost,
                isEngineActive = isEngineActive,
                sliderTag = "bass_boost_slider",
                onValueChange = { onBassChange(it.roundToInt()) }
            )

            // 2. 3D Surround / Virtualizer (0..1000 -> 0..100%)
            EnhancementSliderRow(
                icon = Icons.Rounded.SurroundSound,
                label = stringResource(R.string.virtualizer_label),
                valueText = "${state.virtualizerPercent}%",
                value = state.virtualizerStrength.toFloat(),
                valueRange = 0f..1000f,
                accentColor = MaterialTheme.colorScheme.primary,
                isSupported = state.support.virtualizer,
                isEngineActive = isEngineActive,
                sliderTag = "virtualizer_slider",
                onValueChange = { onVirtualizerChange(it.roundToInt()) }
            )

            // 3. Volume Boost / LoudnessEnhancer (0..1500 mB -> 0..100%) with amber warning > 60%
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val gainDbText = String.format("+%.1f dB", state.loudnessGainMb / 100f)
                EnhancementSliderRow(
                    icon = Icons.Rounded.VolumeUp,
                    label = stringResource(R.string.loudness_label),
                    valueText = "${state.loudnessPercent}% ($gainDbText)",
                    value = state.loudnessGainMb.toFloat(),
                    valueRange = 0f..AudioEffectsController.MAX_LOUDNESS_MB.toFloat(),
                    accentColor = loudnessAccent,
                    isSupported = state.support.loudness,
                    isEngineActive = isEngineActive,
                    sliderTag = "loudness_slider",
                    onValueChange = { onLoudnessChange(it.roundToInt()) }
                )

                AnimatedVisibility(visible = state.support.loudness && state.isLoudnessHighWarning) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("loudness_warning_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.loudness_warning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EnhancementSliderRow(
    icon: ImageVector,
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    isSupported: Boolean,
    isEngineActive: Boolean,
    sliderTag: String,
    onValueChange: (Float) -> Unit
) {
    val rowAlpha = when {
        !isSupported -> 0.48f
        !isEngineActive -> 0.65f
        else -> 1f
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .alpha(rowAlpha),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(accentColor.copy(alpha = if (isSupported) 0.16f else 0.08f))
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = if (isSupported) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (!isSupported) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = stringResource(R.string.unsupported_on_device),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            } else {
                Text(
                    text = valueText,
                    style = MonoReadoutStyle.copy(fontWeight = FontWeight.Bold),
                    color = if (value > 0f) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = isSupported,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(sliderTag),
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledThumbColor = MaterialTheme.colorScheme.outline,
                disabledActiveTrackColor = MaterialTheme.colorScheme.outline,
                disabledInactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        )
    }
}

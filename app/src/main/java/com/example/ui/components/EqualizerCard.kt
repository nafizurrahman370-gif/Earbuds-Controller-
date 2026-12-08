package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.EqBandInfo
import com.example.model.formatDb
import com.example.ui.theme.MonoReadoutStyle
import kotlin.math.roundToInt

@Composable
fun EqualizerCard(
    bands: List<EqBandInfo>,
    minBandLevelMb: Int,
    maxBandLevelMb: Int,
    isSupported: Boolean,
    isEngineActive: Boolean,
    onBandLevelChange: (bandIndex: Int, levelMb: Int) -> Unit,
    onResetClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cyan = MaterialTheme.colorScheme.primary
    val bassRed = MaterialTheme.colorScheme.secondary
    val outlineColor = MaterialTheme.colorScheme.outline
    val surfaceWell = MaterialTheme.colorScheme.surfaceContainerLowest

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, outlineColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("equalizer_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Card Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Equalizer,
                        contentDescription = null,
                        tint = if (isEngineActive && isSupported) cyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.eq_title).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (isSupported && bands.isNotEmpty()) {
                        val maxDb = (maxBandLevelMb / 100f).roundToInt()
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "${bands.size}-BAND • ±${maxDb}dB",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                if (isSupported && bands.isNotEmpty()) {
                    TextButton(
                        onClick = onResetClick,
                        modifier = Modifier.testTag("eq_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.eq_reset),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            // Unsupported or initializing hardware state
            if (!isSupported) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(surfaceWell),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Equalizer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = stringResource(R.string.unsupported_on_device),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (bands.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(surfaceWell),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Reading hardware DSP bands...",
                        style = MonoReadoutStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                // Interactive EQ Well with Live Response Curve Canvas + Vertical Faders
                val contentAlpha = if (isEngineActive) 1f else 0.55f

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(surfaceWell)
                        .padding(vertical = 14.dp, horizontal = 8.dp)
                        .alpha(contentAlpha)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Top Live dB Readout Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            bands.forEachIndexed { idx, band ->
                                val isBassBand = idx == 0 || band.centerFreqHz <= 120
                                val dbColor = when {
                                    band.levelMb > 0 && isBassBand -> bassRed
                                    band.levelMb > 0 -> cyan
                                    band.levelMb < 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                }
                                Text(
                                    text = formatDb(band.levelMb),
                                    style = MonoReadoutStyle.copy(
                                        fontWeight = if (band.levelMb != 0) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = dbColor,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // Fader Stage with Glowing Spline Curve Behind Sliders
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(184.dp)
                        ) {
                            EqCurveBackdropCanvas(
                                bands = bands,
                                minMb = minBandLevelMb,
                                maxMb = maxBandLevelMb,
                                accentCyan = cyan,
                                accentRed = bassRed,
                                gridColor = outlineColor,
                                modifier = Modifier.fillMaxSize()
                            )

                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                bands.forEachIndexed { idx, band ->
                                    val isBassBand = idx == 0 || band.centerFreqHz <= 120
                                    VerticalEqFader(
                                        band = band,
                                        minMb = minBandLevelMb,
                                        maxMb = maxBandLevelMb,
                                        activeColor = if (isBassBand && band.levelMb > 0) bassRed else cyan,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        thumbCenterColor = MaterialTheme.colorScheme.onSurface,
                                        onLevelChange = { newMb -> onBandLevelChange(band.index, newMb) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .testTag("eq_band_slider_${band.index}")
                                    )
                                }
                            }
                        }

                        // Bottom Hardware Frequency Labels
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            bands.forEach { band ->
                                Text(
                                    text = band.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EqCurveBackdropCanvas(
    bands: List<EqBandInfo>,
    minMb: Int,
    maxMb: Int,
    accentCyan: Color,
    accentRed: Color,
    gridColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (bands.isEmpty() || maxMb <= minMb) return@Canvas

        val padY = 14.dp.toPx()
        val usableHeight = (size.height - padY * 2f).coerceAtLeast(1f)
        val range = (maxMb - minMb).toFloat()

        // Horizontal dB grid lines
        val zeroFraction = (0f - minMb) / range
        val zeroY = padY + usableHeight * (1f - zeroFraction)

        listOf(0f, 0.25f, 0.75f, 1f).forEach { frac ->
            val y = padY + usableHeight * frac
            drawLine(
                color = gridColor.copy(alpha = 0.25f),
                start = Offset(12.dp.toPx(), y),
                end = Offset(size.width - 12.dp.toPx(), y),
                strokeWidth = 1.dp.toPx()
            )
        }
        // Highlighted 0 dB center line
        drawLine(
            color = gridColor.copy(alpha = 0.65f),
            start = Offset(8.dp.toPx(), zeroY),
            end = Offset(size.width - 8.dp.toPx(), zeroY),
            strokeWidth = 1.25.dp.toPx()
        )

        val stepX = size.width / bands.size.toFloat()
        val points = bands.mapIndexed { idx, band ->
            val x = stepX * idx + stepX * 0.5f
            val norm = ((band.levelMb - minMb) / range).coerceIn(0f, 1f)
            val y = padY + usableHeight * (1f - norm)
            Offset(x, y)
        }

        if (points.size >= 2) {
            val strokePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 0 until points.lastIndex) {
                    val p0 = points[i]
                    val p1 = points[i + 1]
                    val midX = (p0.x + p1.x) * 0.5f
                    cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                }
            }

            val fillPath = Path().apply {
                addPath(strokePath)
                lineTo(points.last().x, zeroY)
                lineTo(points.first().x, zeroY)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        accentRed.copy(alpha = 0.22f),
                        accentCyan.copy(alpha = 0.18f),
                        accentCyan.copy(alpha = 0.12f)
                    )
                )
            )

            drawPath(
                path = strokePath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        accentRed.copy(alpha = 0.85f),
                        accentCyan.copy(alpha = 0.85f)
                    )
                ),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun VerticalEqFader(
    band: EqBandInfo,
    minMb: Int,
    maxMb: Int,
    activeColor: Color,
    trackColor: Color,
    thumbCenterColor: Color,
    onLevelChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var heightPx by remember { mutableFloatStateOf(1f) }
    val range = (maxMb - minMb).coerceAtLeast(1)

    fun updateFromY(y: Float) {
        val pad = heightPx * 0.08f
        val usable = (heightPx - pad * 2f).coerceAtLeast(1f)
        val normalized = (1f - ((y - pad) / usable)).coerceIn(0f, 1f)
        val rawMb = minMb + (normalized * range).roundToInt()
        // Snap cleanly to 0 dB when very close to center for effortless flat tuning
        val snapped = if (kotlin.math.abs(rawMb) <= 35) 0 else rawMb
        onLevelChange(snapped.coerceIn(minMb, maxMb))
    }

    Box(
        modifier = modifier
            .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(band.index, minMb, maxMb) {
                detectTapGestures { offset ->
                    updateFromY(offset.y)
                }
            }
            .pointerInput(band.index, minMb, maxMb) {
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    updateFromY(change.position.y)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padY = 14.dp.toPx()
            val usableHeight = (size.height - padY * 2f).coerceAtLeast(1f)
            val centerX = size.width * 0.5f
            val trackWidth = 4.5.dp.toPx()

            val norm = ((band.levelMb - minMb).toFloat() / range.toFloat()).coerceIn(0f, 1f)
            val zeroNorm = ((0 - minMb).toFloat() / range.toFloat()).coerceIn(0f, 1f)

            val thumbY = padY + usableHeight * (1f - norm)
            val zeroY = padY + usableHeight * (1f - zeroNorm)

            // Recessed vertical track rail
            drawRoundRect(
                color = trackColor.copy(alpha = 0.85f),
                topLeft = Offset(centerX - trackWidth / 2f, padY),
                size = Size(trackWidth, usableHeight),
                cornerRadius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
            )

            // Active fill from 0 dB midline to thumb
            val fillTop = minOf(thumbY, zeroY)
            val fillHeight = kotlin.math.abs(thumbY - zeroY)
            if (fillHeight > 1f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(centerX - trackWidth / 2f, fillTop),
                    size = Size(trackWidth, fillHeight),
                    cornerRadius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
                )
            }

            // Soft glow halo around fader thumb
            drawCircle(
                color = activeColor.copy(alpha = 0.24f),
                radius = 14.dp.toPx(),
                center = Offset(centerX, thumbY)
            )

            // Machined capsule thumb
            val thumbW = 20.dp.toPx()
            val thumbH = 12.dp.toPx()
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(centerX - thumbW / 2f, thumbY - thumbH / 2f),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            )
            // Center precision grip line on thumb
            drawLine(
                color = thumbCenterColor,
                start = Offset(centerX - 5.dp.toPx(), thumbY),
                end = Offset(centerX + 5.dp.toPx(), thumbY),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

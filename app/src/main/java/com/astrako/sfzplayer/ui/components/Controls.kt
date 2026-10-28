package com.astrako.sfzplayer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun RotaryKnob(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    formatter: (Float) -> String,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    enabled: Boolean = true,
    knobSize: Dp = 54.dp
) {
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onChange)
    val haptics = LocalHapticFeedback.current
    val span = (range.endInclusive - range.start).coerceAtLeast(0.0001f)
    val normalized = ((value - range.start) / span).coerceIn(0f, 1f)
    val trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    val thumbCenter = MaterialTheme.colorScheme.surfaceContainerLowest

    Column(
        modifier = modifier
            .width(86.dp)
            .alpha(if (enabled) 1f else 0.5f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(
            modifier = Modifier
                .size(knobSize)
                .semantics {
                    contentDescription = label
                    stateDescription = formatter(value)
                    progressBarRangeInfo = ProgressBarRangeInfo(normalized, 0f..1f)
                    if (enabled) {
                        setProgress { target ->
                            currentOnChange(
                                (range.start + target.coerceIn(0f, 1f) * span)
                                    .coerceIn(range.start, range.endInclusive)
                            )
                            true
                        }
                    }
                }
                .pointerInput(range, enabled) {
                    if (!enabled) return@pointerInput
                    detectDragGestures(
                        onDragStart = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    ) { change, dragAmount ->
                        change.consume()
                        val delta = -dragAmount.y / (size.height * 1.8f)
                        val next = (currentValue + delta * span)
                            .coerceIn(range.start, range.endInclusive)
                        currentOnChange(next)
                    }
                }
        ) {
            val stroke = 4.dp.toPx()
            val inset = stroke / 2 + 5.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            val startAngle = 135f
            val sweep = 270f
            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            // Small ticks around the arc give the control a hardware feel.
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = arcSize.width / 2f
            for (i in 0..8) {
                val angle = (startAngle + sweep * i / 8f) * PI.toFloat() / 180f
                val outer = Offset(
                    center.x + cos(angle) * (radius + stroke * 1.5f),
                    center.y + sin(angle) * (radius + stroke * 1.5f)
                )
                val inner = Offset(
                    center.x + cos(angle) * (radius + stroke * 0.65f),
                    center.y + sin(angle) * (radius + stroke * 0.65f)
                )
                drawLine(tickColor, inner, outer, strokeWidth = 1.dp.toPx())
            }
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(accent.copy(alpha = 0.65f), accent),
                    center = center
                ),
                startAngle = startAngle,
                sweepAngle = sweep * normalized,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            val angle = (startAngle + sweep * normalized) * PI.toFloat() / 180f
            val thumb = Offset(
                center.x + cos(angle) * radius,
                center.y + sin(angle) * radius
            )
            drawCircle(accent.copy(alpha = 0.25f), radius = 7.dp.toPx(), center = thumb)
            drawCircle(thumbCenter, radius = 3.5.dp.toPx(), center = thumb)
            drawCircle(accent, radius = 2.2.dp.toPx(), center = thumb)
        }
        Text(
            text = formatter(value),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun LevelMeter(
    level: Float,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    val track = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f)
    Canvas(modifier = modifier) {
        val corner = androidx.compose.ui.geometry.CornerRadius(size.width / 2f, size.width / 2f)
        drawRoundRect(color = track, cornerRadius = corner)
        val clamped = level.coerceIn(0f, 1f)
        if (clamped > 0.001f) {
            val height = size.height * sqrt(clamped).coerceAtLeast(0.02f)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFF2C46B),
                        accent,
                        accent.copy(alpha = 0.85f)
                    ),
                    startY = size.height,
                    endY = size.height - height
                ),
                topLeft = Offset(0f, size.height - height),
                size = Size(size.width, height),
                cornerRadius = corner
            )
        }
        // Segment ticks make peaks easier to read.
        val segments = 8
        for (i in 1 until segments) {
            val y = size.height * i / segments
            drawLine(track, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        }
    }
}

@Composable
fun LevelBar(
    level: Float,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    val track = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f)
    Canvas(modifier = modifier) {
        val radius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = track, cornerRadius = radius)
        val clamped = level.coerceIn(0f, 1f)
        if (clamped > 0.001f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    listOf(accent, Color(0xFFF2C46B)),
                    endX = size.width * clamped
                ),
                size = Size(size.width * clamped, size.height),
                cornerRadius = radius
            )
        }
    }
}

@Composable
fun WaveformScope(
    waveform: FloatArray,
    running: Boolean,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    val grid = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.1f)
    val centerLine = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
    Canvas(modifier = modifier.fillMaxSize()) {
        val centerY = size.height / 2f
        val w = size.width
        val h = size.height
        for (i in 1 until 8) {
            val x = w * i / 8f
            drawLine(grid, Offset(x, 0f), Offset(x, h), strokeWidth = 1.dp.toPx())
        }
        for (i in 1 until 4) {
            val y = h * i / 4f
            drawLine(grid, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
        }
        drawLine(
            color = centerLine,
            start = Offset(0f, centerY),
            end = Offset(w, centerY),
            strokeWidth = 1.dp.toPx()
        )
        if (!running || waveform.isEmpty()) {
            drawLine(
                color = accent.copy(alpha = 0.25f),
                start = Offset(0f, centerY),
                end = Offset(w, centerY),
                strokeWidth = 1.5.dp.toPx()
            )
            return@Canvas
        }
        val path = Path()
        val fill = Path()
        fill.moveTo(0f, centerY)
        val count = waveform.size
        for (i in 0 until count) {
            val x = w * i / (count - 1).coerceAtLeast(1)
            val sample = waveform[i].coerceIn(-1f, 1f)
            val y = centerY - sample * h * 0.44f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            fill.lineTo(x, y)
        }
        fill.lineTo(w, centerY)
        fill.close()
        drawPath(
            path = fill,
            brush = Brush.verticalGradient(
                colors = listOf(
                    accent.copy(alpha = 0.22f),
                    accent.copy(alpha = 0.02f),
                    accent.copy(alpha = 0.22f)
                ),
                startY = 0f,
                endY = h
            )
        )
        drawPath(
            path = path,
            color = accent.copy(alpha = 0.9f),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
fun ScaleLabels(
    labels: List<String>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Column(
        modifier = modifier.height(96.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        labels.forEachIndexed { index, label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (index == 0) color.copy(alpha = 0.9f) else color.copy(alpha = 0.55f)
            )
        }
    }
}

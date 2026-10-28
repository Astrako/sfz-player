package com.astrako.sfzplayer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.model.EffectsState
import com.astrako.sfzplayer.model.formatDb
import com.astrako.sfzplayer.model.formatHzShort
import kotlin.math.roundToInt

data class EffectParam(
    val label: String,
    val value: Float,
    val range: ClosedFloatingPointRange<Float>,
    val formatter: (Float) -> String,
    val key: String
)

@Composable
fun EffectSection(
    title: String,
    subtitle: String,
    accent: Color,
    enabled: Boolean,
    icon: @Composable () -> Unit,
    params: List<EffectParam>,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    onParamChange: (String, Float) -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable ColumnScope.() -> Unit)? = null
) {
    SfzCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(
                        accent.copy(alpha = 0.13f),
                        MaterialTheme.shapes.medium
                    ),
                contentAlignment = Alignment.Center
            ) { icon() }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onReset, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Replay,
                    contentDescription = stringResource(R.string.effects_reset_effect),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(Modifier.width(2.dp))
            Switch(
                checked = enabled,
                onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = accent,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
            )
        }
        Spacer(Modifier.height(10.dp))
        DotDivider()
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            params.chunked(3).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { param ->
                        RotaryKnob(
                            label = param.label,
                            value = param.value,
                            range = param.range,
                            formatter = param.formatter,
                            onChange = { onParamChange(param.key, it) },
                            accent = accent,
                            enabled = enabled
                        )
                    }
                }
            }
        }
        if (footer != null) {
            Spacer(Modifier.height(4.dp))
            footer()
        }
        if (!enabled) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.effects_toggle_desc, title),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
fun MasterSection(
    effects: EffectsState,
    meterLeft: Float,
    meterRight: Float,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    SfzCard(modifier = modifier) {
        CardHeader(
            title = stringResource(R.string.perform_master),
            subtitle = stringResource(R.string.perform_master_desc),
            accent = MaterialTheme.colorScheme.secondary,
            icon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailing = {
                StatusChip(
                    text = formatDb(effects.masterGainDb),
                    accent = MaterialTheme.colorScheme.secondary
                )
            }
        )
        Spacer(Modifier.height(14.dp))
        Slider(
            value = effects.masterGainDb,
            onValueChange = onGainChange,
            valueRange = -24f..12f,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.secondary,
                activeTrackColor = MaterialTheme.colorScheme.secondary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "L",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LevelBar(
                level = meterLeft,
                modifier = Modifier
                    .weight(1f)
                    .height(5.dp),
                accent = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "R",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LevelBar(
                level = meterRight,
                modifier = Modifier
                    .weight(1f)
                    .height(5.dp),
                accent = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.effects_chain_caption),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

@Composable
fun EqualizerSection(
    effects: EffectsState,
    accent: Color,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    onBandChange: (Int, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    SfzCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(accent.copy(alpha = 0.13f), MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(21.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.effects_eq),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.effects_eq_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onReset, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Replay,
                    contentDescription = stringResource(R.string.effects_reset_effect),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(Modifier.width(2.dp))
            Switch(
                checked = effects.eqEnabled,
                onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = accent,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
            )
        }
        Spacer(Modifier.height(10.dp))
        DotDivider()
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Top
        ) {
            for (index in 0 until EffectsState.EQ_BANDS) {
                EqualizerFader(
                    frequency = EffectsState.EQ_FREQUENCIES[index],
                    value = effects.eqBand(index),
                    enabled = effects.eqEnabled,
                    accent = accent,
                    onChange = { onBandChange(index, it) },
                    modifier = Modifier.width(44.dp)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.effects_eq_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun EqualizerFader(
    frequency: Int,
    value: Float,
    enabled: Boolean,
    accent: Color,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onChange)
    val haptics = LocalHapticFeedback.current
    val trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.16f)
    val centerColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
    val thumbColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val activeColor = if (enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant
    val normalized = ((value + 12f) / 24f).coerceIn(0f, 1f)
    val eqDescription = stringResource(R.string.effects_eq) + " " +
        formatHzShort(frequency.toFloat()) + " Hz"

    Column(
        modifier = modifier.alpha(if (enabled) 1f else 0.5f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = formatEqGain(value),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .size(width = 38.dp, height = 132.dp)
                .semantics {
                    contentDescription = eqDescription
                    stateDescription = formatEqGain(value)
                    progressBarRangeInfo = ProgressBarRangeInfo(value, -12f..12f)
                    if (enabled) {
                        setProgress { target ->
                            currentOnChange(target.coerceIn(-12f, 12f))
                            true
                        }
                    }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectDragGestures(
                        onDragStart = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    ) { change, dragAmount ->
                        change.consume()
                        val delta = (-dragAmount.y / size.height) * 24f
                        currentOnChange((currentValue + delta).coerceIn(-12f, 12f))
                    }
                }
        ) {
            val cx = size.width / 2f
            val top = 6.dp.toPx()
            val bottom = size.height - 6.dp.toPx()
            val centerY = (top + bottom) / 2f
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(cx - 2.dp.toPx(), top),
                size = Size(4.dp.toPx(), bottom - top),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
            drawLine(
                color = centerColor,
                start = Offset(cx - 7.dp.toPx(), centerY),
                end = Offset(cx + 7.dp.toPx(), centerY),
                strokeWidth = 1.dp.toPx()
            )
            for (fraction in listOf(-0.75f, -0.5f, -0.25f, 0.25f, 0.5f, 0.75f)) {
                val y = centerY + fraction * (bottom - top) / 2f
                drawLine(
                    color = trackColor,
                    start = Offset(cx - 5.dp.toPx(), y),
                    end = Offset(cx + 5.dp.toPx(), y),
                    strokeWidth = 1.dp.toPx()
                )
            }
            val thumbY = bottom - normalized * (bottom - top)
            drawRoundRect(
                color = activeColor.copy(alpha = 0.55f),
                topLeft = Offset(cx - 3.dp.toPx(), minOf(centerY, thumbY)),
                size = Size(6.dp.toPx(), kotlin.math.abs(thumbY - centerY)),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
            drawCircle(activeColor.copy(alpha = 0.22f), radius = 7.dp.toPx(), center = Offset(cx, thumbY))
            drawCircle(thumbColor, radius = 4.dp.toPx(), center = Offset(cx, thumbY))
            drawCircle(activeColor, radius = 2.2.dp.toPx(), center = Offset(cx, thumbY))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = formatHzShort(frequency.toFloat()),
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        )
    }
}

private fun formatEqGain(value: Float): String {
    val rounded = value.roundToInt()
    return if (rounded > 0) "+$rounded" else "$rounded"
}

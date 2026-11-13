package com.astrako.sfzplayer.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.model.EffectsState
import androidx.compose.ui.res.stringResource

@Composable
fun SfzCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = MaterialTheme.shapes.large
    Surface(
        modifier = modifier,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
        ),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(padding),
            content = content
        )
    }
}

@Composable
fun CardHeader(
    title: String,
    subtitle: String? = null,
    icon: (@Composable () -> Unit)? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(accent.copy(alpha = 0.13f), RoundedCornerShape(14.dp))
                    .border(1.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                icon()
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            trailing()
        }
    }
}

@Composable
fun StatusChip(
    text: String,
    accent: Color = MaterialTheme.colorScheme.primary,
    dot: Boolean = true,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .background(accent.copy(alpha = 0.11f), RoundedCornerShape(100.dp))
            .border(1.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(100.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (dot) {
            Box(
                Modifier
                    .size(5.dp)
                    .background(accent, CircleShape)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accent
        )
    }
}

@Composable
fun Metric(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            maxLines = 1
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
fun InfoBanner(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.secondary,
    icon: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(accent.copy(alpha = 0.09f), RoundedCornerShape(14.dp))
            .border(1.dp, accent.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (icon != null) {
            Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) { icon() }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun PillSelector(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    Row(
        modifier = modifier
            .background(
                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                RoundedCornerShape(12.dp)
            )
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelected(index) },
                shape = RoundedCornerShape(9.dp),
                color = if (selected) {
                    accent.copy(alpha = 0.16f)
                } else {
                    Color.Transparent
                },
                contentColor = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                border = if (selected) {
                    BorderStroke(1.dp, accent.copy(alpha = 0.26f))
                } else {
                    null
                }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun ToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Spacer(Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@Composable
fun BrandMark(modifier: Modifier = Modifier, size: Int = 38) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    Canvas(modifier = modifier.size(size.dp)) {
        val width = this.size.width
        val height = this.size.height
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(primary.copy(alpha = 0.95f), tertiary.copy(alpha = 0.9f)),
                start = Offset.Zero,
                end = Offset(width, height)
            ),
            cornerRadius = CornerRadius(width * 0.3f, height * 0.3f)
        )
        val pad = width * 0.17f
        val keycapWidth = width - pad * 2f
        val keycapHeight = height - pad * 2f
        drawRoundRect(
            color = Color(0xFFF4F7FB),
            topLeft = Offset(pad, pad),
            size = Size(keycapWidth, keycapHeight),
            cornerRadius = CornerRadius(width * 0.10f, height * 0.10f)
        )
        val keyWidth = width * 0.085f
        val keyTop = pad
        val keyBottom = pad + keycapHeight * 0.52f
        for (x in listOf(0.36f, 0.51f, 0.66f)) {
            drawRoundRect(
                color = Color(0xFF101827),
                topLeft = Offset(width * x - keyWidth / 2f, keyTop),
                size = Size(keyWidth, keyBottom - keyTop),
                cornerRadius = CornerRadius(keyWidth * 0.25f, keyWidth * 0.25f)
            )
        }
        drawLine(
            color = Color(0xFF16A394),
            start = Offset(width * 0.31f, height * 0.70f),
            end = Offset(width * 0.69f, height * 0.70f),
            strokeWidth = width * 0.055f
        )
    }
}

@Composable
fun EffectSummary(
    effects: EffectsState,
    modifier: Modifier = Modifier,
    fallback: String = stringResource(R.string.presets_summary_none)
) {
    val labels = buildList {
        if (effects.filterEnabled) add(stringResource(R.string.effects_filter))
        if (effects.driveEnabled) add(stringResource(R.string.effects_drive))
        if (effects.lofiEnabled) add(stringResource(R.string.effects_lofi))
        if (effects.phaserEnabled) add(stringResource(R.string.effects_phaser))
        if (effects.tremoloEnabled) add(stringResource(R.string.effects_tremolo))
        if (effects.chorusEnabled) add(stringResource(R.string.effects_chorus))
        if (effects.delayEnabled) add(stringResource(R.string.effects_delay))
        if (effects.reverbEnabled) add(stringResource(R.string.effects_reverb))
        if (effects.eqEnabled) add(stringResource(R.string.effects_eq))
        if (effects.compressorEnabled) add(stringResource(R.string.effects_compressor))
        if (effects.limiterEnabled) add(stringResource(R.string.effects_limiter))
    }
    Text(
        text = if (labels.isEmpty()) fallback else labels.joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun DotDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    )
}

@Composable
fun StaggeredDot(accent: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(8.dp)) {
        drawCircle(accent)
        drawCircle(
            color = accent.copy(alpha = 0.25f),
            radius = size.minDimension * 0.9f,
            style = Stroke(width = size.minDimension * 0.12f)
        )
    }
}

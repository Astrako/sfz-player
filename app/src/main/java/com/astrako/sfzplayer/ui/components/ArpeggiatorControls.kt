package com.astrako.sfzplayer.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.model.formatPercent
import com.astrako.sfzplayer.settings.AppSettings
import kotlin.math.roundToInt

internal fun arpRateLabel(rate: Int): String =
    listOf("1/4", "1/8", "1/16", "1/32")[rate.coerceIn(0, 3)]

internal fun arpPatternSymbol(pattern: Int): String =
    listOf("↑", "↓", "↕", "?")[pattern.coerceIn(0, 3)]

internal fun arpSummary(settings: AppSettings): String? =
    if (!settings.arpEnabled) null
    else "${arpRateLabel(settings.arpRate)} ${arpPatternSymbol(settings.arpPattern)}"

@Composable
internal fun ArpeggiatorControls(
    settings: AppSettings,
    onEnabled: (Boolean) -> Unit,
    onRate: (Int) -> Unit,
    onPattern: (Int) -> Unit,
    onGate: (Float) -> Unit,
    onSwing: (Float) -> Unit,
    onProbability: (Float) -> Unit,
    onSteps: (Int) -> Unit,
    onLatch: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        ToggleRow(
            title = stringResource(R.string.settings_arp_enabled),
            subtitle = null,
            checked = settings.arpEnabled,
            onCheckedChange = onEnabled
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.settings_arp_rate),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(6.dp))
        PillSelector(
            options = listOf("1/4", "1/8", "1/16", "1/32"),
            selectedIndex = settings.arpRate.coerceIn(0, 3),
            onSelected = onRate,
            accent = MaterialTheme.colorScheme.tertiary
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.settings_arp_pattern),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(6.dp))
        PillSelector(
            options = listOf(
                stringResource(R.string.settings_arp_up),
                stringResource(R.string.settings_arp_down),
                stringResource(R.string.settings_arp_updown),
                stringResource(R.string.settings_arp_random)
            ),
            selectedIndex = settings.arpPattern.coerceIn(0, 3),
            onSelected = onPattern,
            accent = MaterialTheme.colorScheme.tertiary
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.settings_arp_gate),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            StatusChip(
                text = formatPercent(settings.arpGate),
                accent = MaterialTheme.colorScheme.tertiary
            )
        }
        Slider(
            value = settings.arpGate,
            onValueChange = onGate,
            valueRange = 0.05f..0.95f,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.tertiary,
                activeTrackColor = MaterialTheme.colorScheme.tertiary
            )
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.settings_arp_swing),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            StatusChip(
                text = formatPercent(settings.arpSwing / 0.75f),
                accent = MaterialTheme.colorScheme.tertiary
            )
        }
        Slider(
            value = settings.arpSwing,
            onValueChange = onSwing,
            valueRange = 0f..0.75f,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.tertiary,
                activeTrackColor = MaterialTheme.colorScheme.tertiary
            )
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.settings_arp_probability),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            StatusChip(
                text = formatPercent(settings.arpProbability),
                accent = MaterialTheme.colorScheme.tertiary
            )
        }
        Slider(
            value = settings.arpProbability,
            onValueChange = onProbability,
            valueRange = 0.1f..1f,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.tertiary,
                activeTrackColor = MaterialTheme.colorScheme.tertiary
            )
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.settings_arp_steps),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            StatusChip(
                text = if (settings.arpSteps == 0) {
                    stringResource(R.string.settings_arp_steps_all)
                } else {
                    settings.arpSteps.toString()
                },
                accent = MaterialTheme.colorScheme.tertiary
            )
        }
        Slider(
            value = settings.arpSteps.toFloat(),
            onValueChange = { onSteps(it.roundToInt()) },
            valueRange = 0f..8f,
            steps = 7,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.tertiary,
                activeTrackColor = MaterialTheme.colorScheme.tertiary
            )
        )
        ToggleRow(
            title = stringResource(R.string.settings_arp_latch),
            subtitle = stringResource(R.string.settings_arp_latch_desc),
            checked = settings.keyboardLatch,
            onCheckedChange = onLatch
        )
    }
}

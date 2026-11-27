package com.astrako.sfzplayer.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.midi.MidiDeviceDescriptor
import com.astrako.sfzplayer.midi.MidiTransport
import com.astrako.sfzplayer.model.MidiTarget
import com.astrako.sfzplayer.player.PlayerViewModel
import com.astrako.sfzplayer.settings.VelocityCurve
import com.astrako.sfzplayer.ui.components.CardHeader
import com.astrako.sfzplayer.ui.components.DotDivider
import com.astrako.sfzplayer.ui.components.InfoBanner
import com.astrako.sfzplayer.ui.components.Metric
import com.astrako.sfzplayer.ui.components.PillSelector
import com.astrako.sfzplayer.ui.components.SfzCard
import com.astrako.sfzplayer.ui.components.StatusChip
import com.astrako.sfzplayer.ui.components.ToggleRow
import kotlin.math.roundToInt

@Composable
fun MidiScreen(
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier
) {
    val devices by viewModel.midiDevices.collectAsStateWithLifecycle()
    val connected by viewModel.connectedMidi.collectAsStateWithLifecycle()
    val connecting by viewModel.connectingMidi.collectAsStateWithLifecycle()
    val lastMidi by viewModel.lastMidi.collectAsStateWithLifecycle()
    val midiMonitor by viewModel.midiMonitor.collectAsStateWithLifecycle()
    val midiClockBpm by viewModel.midiClockBpm.collectAsStateWithLifecycle()
    val sustain by viewModel.sustain.collectAsStateWithLifecycle()
    val midiControls by viewModel.midiControls.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val needsPermission by viewModel.needsBluetoothPermission.collectAsStateWithLifecycle()
    val supported by viewModel.midiSupported.collectAsStateWithLifecycle()
    val learnTarget by viewModel.midiLearnTarget.collectAsStateWithLifecycle()
    val mappings by viewModel.midiMappings.collectAsStateWithLifecycle()
    var showLearnTargets by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.onBluetoothPermissionResult() }

    if (showLearnTargets) {
        AlertDialog(
            onDismissRequest = { showLearnTargets = false },
            title = { Text(stringResource(R.string.midi_learn_choose)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    MidiTarget.entries.forEach { target ->
                        TextButton(
                            onClick = {
                                viewModel.startMidiLearn(target)
                                showLearnTargets = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(target.labelRes))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLearnTargets = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val scrollState = rememberScrollState()
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SfzCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.midi_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(12.dp))
                StatusChip(
                    text = if (connected.isEmpty()) {
                        stringResource(R.string.status_no_midi)
                    } else {
                        stringResource(R.string.status_midi_active)
                    },
                    accent = if (connected.isEmpty()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    dot = connected.isNotEmpty()
                )
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !needsPermission) {
            SfzCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .background(
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f),
                                RoundedCornerShape(14.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Bluetooth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.midi_bluetooth_permission_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.midi_bluetooth_permission_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 12.dp,
                            vertical = 8.dp
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.midi_grant_permission),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 2
                        )
                    }
                }
            }
        }

        SfzCard {
            CardHeader(
                title = stringResource(R.string.midi_devices),
                subtitle = when {
                    !supported -> stringResource(R.string.midi_no_devices_body)
                    devices.isEmpty() -> stringResource(R.string.midi_no_devices_body)
                    else -> stringResource(R.string.status_midi_count, devices.size)
                },
                icon = {
                    Icon(
                        Icons.Rounded.Usb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailing = {
                    IconButton(onClick = viewModel::refreshMidi, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_scan),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            )
            Spacer(Modifier.height(12.dp))
            if (devices.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Rounded.Usb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(38.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.midi_no_devices_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.midi_no_devices_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = viewModel::refreshMidi) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_scan))
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    devices.forEachIndexed { index, device ->
                        MidiDeviceRow(
                            device = device,
                            connected = device.id in connected,
                            connecting = device.id in connecting,
                            onConnect = { viewModel.connectMidi(device) },
                            onDisconnect = { viewModel.disconnectMidi(device) }
                        )
                        if (index != devices.lastIndex) DotDivider()
                    }
                }
            }
        }

        SfzCard {
            CardHeader(
                title = stringResource(R.string.midi_last_message),
                subtitle = stringResource(R.string.midi_performance),
                icon = {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailing = {
                    StatusChip(
                        text = if (sustain) stringResource(R.string.label_on) else stringResource(R.string.label_off),
                        accent = if (sustain) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        dot = false
                    )
                }
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = lastMidi ?: stringResource(R.string.midi_waiting),
                style = MaterialTheme.typography.titleMedium,
                color = if (lastMidi == null) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            DotDivider()
            ToggleRow(
                title = stringResource(R.string.midi_sustain),
                subtitle = stringResource(R.string.midi_sustain_desc),
                checked = sustain,
                onCheckedChange = viewModel::setSustain
            )
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = viewModel::panic,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.midi_panic))
            }
        }

        val panAmount = if (midiControls.pan < 64) {
            ((64 - midiControls.pan) * 100 / 64).coerceIn(0, 100)
        } else {
            ((midiControls.pan - 64) * 100 / 63).coerceIn(0, 100)
        }
        val panLabel = when {
            midiControls.pan == 64 -> stringResource(R.string.midi_cc_center)
            midiControls.pan < 64 -> stringResource(R.string.midi_cc_left, panAmount)
            else -> stringResource(R.string.midi_cc_right, panAmount)
        }
        SfzCard {
            CardHeader(
                title = stringResource(R.string.midi_cc_title),
                subtitle = stringResource(R.string.midi_cc_subtitle),
                icon = {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Metric(
                    value = midiControls.volume.toString(),
                    label = stringResource(R.string.midi_cc_volume),
                    modifier = Modifier.weight(1f)
                )
                Metric(
                    value = panLabel,
                    label = stringResource(R.string.midi_cc_pan),
                    modifier = Modifier.weight(1f)
                )
                Metric(
                    value = midiControls.expression.toString(),
                    label = stringResource(R.string.midi_cc_expression),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Metric(
                    value = midiControls.modulation.toString(),
                    label = stringResource(R.string.midi_cc_modulation),
                    modifier = Modifier.weight(1f)
                )
                Metric(
                    value = midiControls.brightness.toString(),
                    label = stringResource(R.string.midi_cc_brightness_hint),
                    modifier = Modifier.weight(1f)
                )
                Metric(
                    value = midiControls.resonance.toString(),
                    label = stringResource(R.string.midi_cc_resonance_hint),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.midi_cc_soft) + " · " +
                    stringResource(if (midiControls.softPedal) R.string.label_on else R.string.label_off),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SfzCard {
            CardHeader(
                title = stringResource(R.string.midi_learn_title),
                subtitle = stringResource(R.string.midi_learn_desc),
                icon = {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
            Spacer(Modifier.height(12.dp))
            if (learnTarget != null) {
                Text(
                    text = stringResource(R.string.midi_learn_waiting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = viewModel::cancelMidiLearn) {
                    Text(stringResource(R.string.midi_learn_cancel))
                }
            } else {
                Button(onClick = { showLearnTargets = true }) {
                    Text(stringResource(R.string.midi_learn_choose))
                }
            }
            Spacer(Modifier.height(10.dp))
            if (mappings.isEmpty()) {
                Text(
                    text = stringResource(R.string.midi_learn_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    mappings.forEach { mapping ->
                        val target = MidiTarget.fromKey(mapping.target)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(
                                    R.string.midi_learn_cc_target,
                                    mapping.controller,
                                    target?.let { stringResource(it.labelRes) } ?: mapping.target
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.deleteMidiMapping(mapping.controller) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = stringResource(R.string.midi_learn_remove),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        SfzCard {
            CardHeader(
                title = stringResource(R.string.midi_performance),
                subtitle = stringResource(R.string.settings_midi_section),
                icon = {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.midi_channel),
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ChannelChip(
                    label = stringResource(R.string.midi_channel_omni),
                    selected = settings.midiChannel == 0,
                    onClick = { viewModel.setMidiChannel(0) }
                )
                for (channel in 1..16) {
                    ChannelChip(
                        label = channel.toString(),
                        selected = settings.midiChannel == channel,
                        onClick = { viewModel.setMidiChannel(channel) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (settings.midiChannel == 0) {
                    stringResource(R.string.midi_channel_omni)
                } else {
                    stringResource(R.string.midi_channel_number, settings.midiChannel)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.midi_pitch_bend_range),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                StatusChip(
                    text = stringResource(R.string.midi_pitch_bend_value, settings.pitchBendRange),
                    accent = MaterialTheme.colorScheme.tertiary
                )
            }
            Slider(
                value = settings.pitchBendRange.toFloat(),
                onValueChange = { viewModel.setPitchBendRange(it.roundToInt()) },
                valueRange = 1f..24f,
                steps = 22,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.tertiary,
                    activeTrackColor = MaterialTheme.colorScheme.tertiary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            )
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                title = stringResource(R.string.midi_mpe),
                subtitle = stringResource(R.string.midi_mpe_desc),
                checked = settings.mpeEnabled,
                onCheckedChange = viewModel::setMpeEnabled
            )
            if (settings.mpeEnabled) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.midi_mpe_range),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    StatusChip(
                        text = stringResource(
                            R.string.midi_mpe_range_value,
                            settings.mpePitchBendRange
                        ),
                        accent = MaterialTheme.colorScheme.tertiary
                    )
                }
                Slider(
                    value = settings.mpePitchBendRange.toFloat(),
                    onValueChange = { viewModel.setMpePitchBendRange(it.roundToInt()) },
                    valueRange = 1f..96f,
                    steps = 94,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.tertiary,
                        activeTrackColor = MaterialTheme.colorScheme.tertiary,
                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                )
            }
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                title = stringResource(R.string.midi_clock_sync),
                subtitle = stringResource(R.string.midi_clock_sync_desc),
                checked = settings.midiClockSync,
                onCheckedChange = viewModel::setMidiClockSync
            )
            if (settings.midiClockSync && midiClockBpm > 0f) {
                Spacer(Modifier.height(4.dp))
                StatusChip(
                    text = stringResource(
                        R.string.midi_clock_bpm,
                        midiClockBpm.roundToInt()
                    ),
                    accent = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                title = stringResource(R.string.midi_clock_out),
                subtitle = stringResource(R.string.midi_clock_out_desc),
                checked = settings.midiClockOut,
                onCheckedChange = viewModel::setMidiClockOut
            )
            if (settings.midiClockOut) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = viewModel::sendMidiStart) {
                        Text(stringResource(R.string.midi_transport_start))
                    }
                    OutlinedButton(onClick = viewModel::sendMidiStop) {
                        Text(stringResource(R.string.midi_transport_stop))
                    }
                    OutlinedButton(onClick = viewModel::sendMidiContinue) {
                        Text(stringResource(R.string.midi_transport_continue))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.midi_velocity_curve),
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VelocityCurve.entries.forEach { curve ->
                    ChannelChip(
                        label = velocityCurveLabel(curve),
                        selected = settings.velocityCurve == curve,
                        onClick = { viewModel.setVelocityCurve(curve) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            ToggleRow(
                title = stringResource(R.string.midi_touch_velocity),
                subtitle = stringResource(R.string.midi_touch_velocity_desc),
                checked = settings.touchVelocity,
                onCheckedChange = viewModel::setTouchVelocity
            )
        }

        SfzCard {
            CardHeader(
                title = stringResource(R.string.midi_monitor),
                subtitle = stringResource(R.string.midi_monitor_desc),
                icon = {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailing = {
                    TextButton(onClick = viewModel::clearMidiMonitor) {
                        Text(stringResource(R.string.action_clear))
                    }
                }
            )
            Spacer(Modifier.height(10.dp))
            if (midiMonitor.isEmpty()) {
                Text(
                    text = stringResource(R.string.midi_monitor_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    midiMonitor.takeLast(18).reversed().forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun velocityCurveLabel(curve: VelocityCurve): String = when (curve) {
    VelocityCurve.VerySoft -> stringResource(R.string.midi_velocity_very_soft)
    VelocityCurve.Soft -> stringResource(R.string.midi_velocity_soft)
    VelocityCurve.Linear -> stringResource(R.string.midi_velocity_linear)
    VelocityCurve.Hard -> stringResource(R.string.midi_velocity_hard)
    VelocityCurve.VeryHard -> stringResource(R.string.midi_velocity_very_hard)
    VelocityCurve.SCurve -> stringResource(R.string.midi_velocity_scurve)
    VelocityCurve.Fixed -> stringResource(R.string.midi_velocity_fixed)
}

@Composable
private fun ChannelChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.tertiary
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(9.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f),
        contentColor = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        border = BorderStroke(
            1.dp,
            if (selected) accent.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun MidiDeviceRow(
    device: MidiDeviceDescriptor,
    connected: Boolean,
    connecting: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val accent = when (device.transport) {
        MidiTransport.Usb -> MaterialTheme.colorScheme.primary
        MidiTransport.Bluetooth -> MaterialTheme.colorScheme.tertiary
        MidiTransport.Virtual -> MaterialTheme.colorScheme.secondary
        MidiTransport.Unknown -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val transportLabel = when (device.transport) {
        MidiTransport.Usb -> stringResource(R.string.midi_type_usb)
        MidiTransport.Bluetooth -> stringResource(R.string.midi_type_bluetooth)
        MidiTransport.Virtual -> stringResource(R.string.midi_type_virtual)
        MidiTransport.Unknown -> stringResource(R.string.midi_type_unknown)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(accent.copy(alpha = 0.11f), RoundedCornerShape(12.dp))
                .border(1.dp, accent.copy(alpha = 0.2f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (device.transport == MidiTransport.Bluetooth) Icons.Rounded.Bluetooth else Icons.Rounded.Usb,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (connected) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Text(
                text = buildString {
                    append(transportLabel)
                    device.manufacturer?.let { append(" · ").append(it) }
                    device.portName?.let { append(" · ").append(it) }
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        when {
            connecting -> CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp
            )
            connected -> TextButton(onClick = onDisconnect) {
                Text(stringResource(R.string.midi_disconnect))
            }
            else -> FilledTonalButton(
                onClick = onConnect,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 12.dp,
                    vertical = 6.dp
                )
            ) {
                Text(stringResource(R.string.midi_connect))
            }
        }
    }
}

package com.astrako.sfzplayer.ui.screens

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AvTimer
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.player.MetronomeUiState
import com.astrako.sfzplayer.player.MidiPlaybackState
import com.astrako.sfzplayer.player.PlayerViewModel
import com.astrako.sfzplayer.player.RecorderUiState
import com.astrako.sfzplayer.recording.RecordingFile
import com.astrako.sfzplayer.settings.MetronomeSound
import com.astrako.sfzplayer.ui.components.CardHeader
import com.astrako.sfzplayer.ui.components.ConfirmDialog
import com.astrako.sfzplayer.ui.components.DotDivider
import com.astrako.sfzplayer.ui.components.PillSelector
import com.astrako.sfzplayer.ui.components.SfzCard
import com.astrako.sfzplayer.ui.components.StatusChip
import com.astrako.sfzplayer.ui.components.ToggleRow
import com.astrako.sfzplayer.ui.formatBytes
import com.astrako.sfzplayer.ui.formatDate
import com.astrako.sfzplayer.ui.theme.DelayAccent
import com.astrako.sfzplayer.ui.theme.FilterAccent
import com.astrako.sfzplayer.ui.theme.MeterRed
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun StudioScreen(
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier
) {
    val metronome by viewModel.metronome.collectAsStateWithLifecycle()
    val recorder by viewModel.recorder.collectAsStateWithLifecycle()
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val midiPlayback by viewModel.midiPlayback.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val status by viewModel.engineStatus.collectAsStateWithLifecycle()
    val locationLabel = remember(settings.recordingTreeUri) { viewModel.recordingFolderLabel() }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) viewModel.setRecordingTree(uri) }

    var pendingDelete by remember { mutableStateOf<RecordingFile?>(null) }
    pendingDelete?.let { recording ->
        ConfirmDialog(
            title = stringResource(R.string.recorder_delete_title),
            body = stringResource(R.string.recorder_delete_body, recording.name),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                viewModel.deleteRecording(recording)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        )
    }

    val scrollState = rememberScrollState()
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = if (wide) 24.dp else 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            StudioIntro(metronome = metronome, recorder = recorder, audioReady = status.running)
            if (wide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(Modifier.weight(1f)) {
                        MetronomeCard(
                            state = metronome,
                            onToggle = viewModel::setMetronomeEnabled,
                            onBpm = viewModel::setMetronomeBpm,
                            onBeats = viewModel::setMetronomeBeatsPerBar,
                            onSubdivision = viewModel::setMetronomeSubdivision,
                            onVolume = viewModel::setMetronomeVolume,
                            onSound = viewModel::setMetronomeSound,
                            onAccent = viewModel::setMetronomeAccent
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        RecorderCard(
                            state = recorder,
                            audioReady = status.running,
                            locationLabel = locationLabel,
                            hasCustomLocation = settings.recordingTreeUri != null,
                            onPickLocation = { folderLauncher.launch(null) },
                            onUseAppStorage = { viewModel.setRecordingTree(null) },
                            onAudioEnabled = viewModel::setRecordAudio,
                            onMidiEnabled = viewModel::setRecordMidi,
                            recordingFormat = settings.recordingFormat,
                            recordMetronome = settings.recordMetronome,
                            countInBars = settings.recordCountInBars,
                            maxMinutes = settings.recordMaxMinutes,
                            onFormat = viewModel::setRecordingFormat,
                            onRecordMetronome = viewModel::setRecordMetronome,
                            onCountIn = viewModel::setRecordCountInBars,
                            onMaxMinutes = viewModel::setRecordMaxMinutes,
                            onStart = viewModel::startRecording,
                            onStop = viewModel::stopRecording
                        )
                    }
                }
            } else {
                MetronomeCard(
                    state = metronome,
                    onToggle = viewModel::setMetronomeEnabled,
                    onBpm = viewModel::setMetronomeBpm,
                    onBeats = viewModel::setMetronomeBeatsPerBar,
                    onSubdivision = viewModel::setMetronomeSubdivision,
                    onVolume = viewModel::setMetronomeVolume,
                    onSound = viewModel::setMetronomeSound,
                    onAccent = viewModel::setMetronomeAccent
                )
                RecorderCard(
                    state = recorder,
                    audioReady = status.running,
                    locationLabel = locationLabel,
                    hasCustomLocation = settings.recordingTreeUri != null,
                    onPickLocation = { folderLauncher.launch(null) },
                    onUseAppStorage = { viewModel.setRecordingTree(null) },
                    onAudioEnabled = viewModel::setRecordAudio,
                    onMidiEnabled = viewModel::setRecordMidi,
                    recordingFormat = settings.recordingFormat,
                    recordMetronome = settings.recordMetronome,
                    countInBars = settings.recordCountInBars,
                    maxMinutes = settings.recordMaxMinutes,
                    onFormat = viewModel::setRecordingFormat,
                    onRecordMetronome = viewModel::setRecordMetronome,
                    onCountIn = viewModel::setRecordCountInBars,
                    onMaxMinutes = viewModel::setRecordMaxMinutes,
                    onStart = viewModel::startRecording,
                    onStop = viewModel::stopRecording
                )
            }
            RecordingsCard(
                recordings = recordings,
                playback = midiPlayback,
                onRefresh = viewModel::refreshRecordings,
                onShare = viewModel::shareRecording,
                onDelete = { pendingDelete = it },
                onPlayMidi = viewModel::playMidiRecording,
                onOpenAudio = viewModel::openAudioRecording,
                onStopPlayback = viewModel::stopMidiPlayback
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun StudioIntro(
    metronome: MetronomeUiState,
    recorder: RecorderUiState,
    audioReady: Boolean
) {
    SfzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.studio_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (recorder.active) {
                StatusChip(
                    text = stringResource(R.string.recorder_recording),
                    accent = MeterRed,
                    dot = true
                )
            } else {
                StatusChip(
                    text = stringResource(
                        if (metronome.enabled) R.string.metronome_running else R.string.metronome_stopped
                    ),
                    accent = if (metronome.enabled) FilterAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    dot = metronome.enabled
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusChip(
                text = stringResource(R.string.metronome_bpm_value, metronome.bpm),
                accent = FilterAccent,
                dot = false
            )
            StatusChip(
                text = stringResource(R.string.metronome_beats_value, metronome.beatsPerBar),
                accent = DelayAccent,
                dot = false
            )
            if (!audioReady) {
                StatusChip(
                    text = stringResource(R.string.studio_audio_offline),
                    accent = MaterialTheme.colorScheme.error,
                    dot = false
                )
            }
        }
    }
}

@Composable
private fun MetronomeCard(
    state: MetronomeUiState,
    onToggle: (Boolean) -> Unit,
    onBpm: (Int) -> Unit,
    onBeats: (Int) -> Unit,
    onSubdivision: (Int) -> Unit,
    onVolume: (Float) -> Unit,
    onSound: (MetronomeSound) -> Unit,
    onAccent: (Boolean) -> Unit
) {
    val accent = FilterAccent
    var tapTimes by remember { mutableStateOf<List<Long>>(emptyList()) }

    fun tap() {
        val now = SystemClock.elapsedRealtime()
        val recent = (tapTimes.filter { now - it < 2500L } + now).takeLast(5)
        tapTimes = recent
        if (recent.size >= 2) {
            val average = recent.zipWithNext { a, b -> b - a }.average()
            if (average > 0.0) {
                onBpm((60000.0 / average).roundToInt().coerceIn(30, 300))
            }
        }
    }

    SfzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(accent.copy(alpha = 0.13f), MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.AvTimer, contentDescription = null, tint = accent, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.metronome_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.metronome_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = state.enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = accent,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
            )
        }
        Spacer(Modifier.height(12.dp))
        DotDivider()
        Spacer(Modifier.height(14.dp))

        BeatDots(state)
        Spacer(Modifier.height(14.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.metronome_bpm),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = state.bpm.toString(),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accent
                )
            }
            OutlinedButton(onClick = ::tap) {
                Text(stringResource(R.string.metronome_tap))
            }
        }
        Slider(
            value = state.bpm.toFloat(),
            onValueChange = { onBpm(it.roundToInt()) },
            valueRange = 30f..300f,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "30",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "300",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(14.dp))

        Text(
            text = stringResource(R.string.metronome_beats),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onBeats(state.beatsPerBar - 1) },
                enabled = state.beatsPerBar > 1
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Text(
                text = stringResource(R.string.metronome_beats_value, state.beatsPerBar),
                style = MaterialTheme.typography.titleMedium,
                color = accent,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
            IconButton(
                onClick = { onBeats(state.beatsPerBar + 1) },
                enabled = state.beatsPerBar < 16
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.metronome_subdivision),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(8.dp))
        PillSelector(
            options = listOf(
                stringResource(R.string.subdivision_quarter),
                stringResource(R.string.subdivision_eighth),
                stringResource(R.string.subdivision_triplet),
                stringResource(R.string.subdivision_sixteenth)
            ),
            selectedIndex = state.subdivision - 1,
            onSelected = { onSubdivision(it + 1) },
            accent = accent
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.metronome_sound),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MetronomeSound.entries.forEach { sound ->
                SoundChip(
                    label = metronomeSoundLabel(sound),
                    selected = state.sound == sound,
                    accent = accent,
                    onClick = { onSound(sound) }
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Slider(
                value = state.volume,
                onValueChange = onVolume,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${(state.volume * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(38.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        ToggleRow(
            title = stringResource(R.string.metronome_accent),
            subtitle = stringResource(R.string.metronome_accent_desc),
            checked = state.accent,
            onCheckedChange = onAccent
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.metronome_tip),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun BeatDots(state: MetronomeUiState) {
    var pulseState by remember(state) { mutableStateOf(-1 to 0f) }
    LaunchedEffect(state) {
        while (true) {
            if (!state.enabled) {
                pulseState = -1 to 0f
            } else {
                val beatMs = 60000.0 / state.bpm.toDouble()
                val elapsed = (SystemClock.elapsedRealtime() - state.startedAtMs).coerceAtLeast(0L)
                val subdivision = state.subdivision.coerceAtLeast(1)
                val tickMs = beatMs / subdivision
                val tick = (elapsed / tickMs).toInt()
                val beat = (tick / subdivision) % state.beatsPerBar.coerceAtLeast(1)
                val fraction = ((elapsed % beatMs) / beatMs).toFloat()
                pulseState = beat to (1f - fraction)
            }
            delay(16)
        }
    }
    val current = pulseState.first
    val pulse = pulseState.second
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until state.beatsPerBar) {
            val active = state.enabled && i == current
            val size = if (active) 16.dp + (pulse * 5).dp else 12.dp
            val color = when {
                !state.enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                active -> FilterAccent
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            }
            Box(
                modifier = Modifier
                    .size(size)
                    .background(color, CircleShape)
            )
        }
    }
}

@Composable
private fun SoundChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f),
        contentColor = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        border = BorderStroke(
            1.dp,
            if (selected) accent.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun RecorderCard(
    state: RecorderUiState,
    audioReady: Boolean,
    locationLabel: String,
    hasCustomLocation: Boolean,
    onPickLocation: () -> Unit,
    onUseAppStorage: () -> Unit,
    onAudioEnabled: (Boolean) -> Unit,
    onMidiEnabled: (Boolean) -> Unit,
    recordingFormat: Int,
    recordMetronome: Boolean,
    countInBars: Int,
    maxMinutes: Int,
    onFormat: (Int) -> Unit,
    onRecordMetronome: (Boolean) -> Unit,
    onCountIn: (Int) -> Unit,
    onMaxMinutes: (Int) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    SfzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(MeterRed.copy(alpha = 0.13f), MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (state.active) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = MeterRed,
                    modifier = Modifier.size(21.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.recorder_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.recorder_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusChip(
                text = if (state.active) stringResource(R.string.recorder_recording)
                else stringResource(R.string.recorder_ready),
                accent = if (state.active) MeterRed else MaterialTheme.colorScheme.onSurfaceVariant,
                dot = state.active
            )
        }
        Spacer(Modifier.height(12.dp))
        DotDivider()
        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.recorder_location),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = locationLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onPickLocation,
                enabled = !state.active
            ) {
                Text(stringResource(R.string.recorder_location_change))
            }
        }
        if (hasCustomLocation) {
            TextButton(
                onClick = onUseAppStorage,
                enabled = !state.active,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
            ) {
                Text(
                    text = stringResource(R.string.recorder_location_reset),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        ToggleRow(
            title = stringResource(R.string.recorder_audio),
            subtitle = stringResource(R.string.recorder_audio_desc),
            checked = state.audioEnabled,
            onCheckedChange = onAudioEnabled,
            enabled = !state.active
        )
        ToggleRow(
            title = stringResource(R.string.recorder_midi),
            subtitle = stringResource(R.string.recorder_midi_desc),
            checked = state.midiEnabled,
            onCheckedChange = onMidiEnabled,
            enabled = !state.active
        )
        if (state.audioEnabled) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.recorder_format),
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(6.dp))
            val formatLabels = listOf(
                stringResource(R.string.recorder_format_16),
                stringResource(R.string.recorder_format_24),
                stringResource(R.string.recorder_format_float),
                stringResource(R.string.recorder_format_flac),
                stringResource(R.string.recorder_format_ogg)
            )
            PillSelector(
                options = formatLabels,
                selectedIndex = recordingFormat.coerceIn(0, 4),
                onSelected = onFormat,
                accent = MaterialTheme.colorScheme.tertiary
            )
            ToggleRow(
                title = stringResource(R.string.recorder_metronome),
                subtitle = stringResource(R.string.recorder_metronome_desc),
                checked = recordMetronome,
                onCheckedChange = onRecordMetronome,
                enabled = !state.active
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.recorder_count_in),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(6.dp))
        val countInLabels = listOf(
            stringResource(R.string.recorder_count_in_none),
            pluralStringResource(R.plurals.recorder_count_in_bars, 1, 1),
            pluralStringResource(R.plurals.recorder_count_in_bars, 2, 2),
            pluralStringResource(R.plurals.recorder_count_in_bars, 4, 4)
        )
        val countInValues = listOf(0, 1, 2, 4)
        PillSelector(
            options = countInLabels,
            selectedIndex = countInValues.indexOf(countInBars).coerceAtLeast(0),
            onSelected = { onCountIn(countInValues[it]) },
            accent = MaterialTheme.colorScheme.secondary
        )
        Text(
            text = stringResource(R.string.recorder_count_in_desc),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.recorder_max_duration),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(6.dp))
        val maxValues = listOf(0, 10, 30, 60)
        val maxLabels = listOf(
            stringResource(R.string.recorder_max_off),
            stringResource(R.string.recorder_minutes, 10),
            stringResource(R.string.recorder_minutes, 30),
            stringResource(R.string.recorder_minutes, 60)
        )
        PillSelector(
            options = maxLabels,
            selectedIndex = maxValues.indexOf(maxMinutes).coerceAtLeast(0),
            onSelected = { onMaxMinutes(maxValues[it]) },
            accent = MaterialTheme.colorScheme.tertiary
        )
        Text(
            text = stringResource(R.string.recorder_max_duration_desc),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (state.audioEnabled && !audioReady) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.recorder_audio_unavailable),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (state.countIn) {
                stringResource(
                    R.string.recorder_count_in_running,
                    state.countInRemainingMs / 1000.0
                )
            } else {
                formatElapsed(state.elapsedMs)
            },
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.SemiBold,
            color = if (state.active) MeterRed else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (state.audioEnabled) {
                StatusChip(text = "WAV", accent = FilterAccent, dot = state.audioRecording)
            }
            if (state.midiEnabled) {
                StatusChip(text = "MIDI", accent = DelayAccent, dot = state.midiRecording)
            }
        }
        Spacer(Modifier.height(12.dp))
        val recordingOrCounting = state.active || state.countIn
        Button(
            onClick = if (recordingOrCounting) onStop else onStart,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (recordingOrCounting) MeterRed else MaterialTheme.colorScheme.primary,
                contentColor = if (recordingOrCounting) Color.White else MaterialTheme.colorScheme.onPrimary
            ),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 13.dp)
        ) {
            Icon(
                if (recordingOrCounting) Icons.Rounded.Stop else Icons.Rounded.Mic,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(
                    if (recordingOrCounting) R.string.recorder_stop else R.string.recorder_start
                )
            )
        }
        if (!state.active && (state.audioFile != null || state.midiFile != null)) {
            Spacer(Modifier.height(8.dp))
            val fileName = state.audioFile ?: state.midiFile
            if (fileName != null) {
                Text(
                    text = fileName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.recorder_tip),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun RecordingsCard(
    recordings: List<RecordingFile>,
    playback: MidiPlaybackState,
    onRefresh: () -> Unit,
    onShare: (RecordingFile) -> Unit,
    onDelete: (RecordingFile) -> Unit,
    onPlayMidi: (RecordingFile) -> Unit,
    onOpenAudio: (RecordingFile) -> Unit,
    onStopPlayback: () -> Unit
) {
    SfzCard {
        CardHeader(
            title = stringResource(R.string.recorder_files),
            subtitle = stringResource(R.string.recorder_files_desc),
            icon = {
                Icon(
                    Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailing = {
                IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.action_refresh),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        )
        if (playback.active) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.09f),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = playback.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = {
                            if (playback.durationMs <= 0L) 0f
                            else (playback.elapsedMs.toFloat() / playback.durationMs)
                                .coerceIn(0f, 1f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${formatElapsed(playback.elapsedMs)} / ${formatElapsed(playback.durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onStopPlayback, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.Stop,
                        contentDescription = stringResource(R.string.recorder_stop_playback),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (recordings.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.3f),
                        RoundedCornerShape(14.dp)
                    )
                    .padding(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.recorder_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                recordings.forEach { recording ->
                    RecordingRow(
                        recording = recording,
                        playing = playback.active && playback.recordingKey == recording.key,
                        onPlay = {
                            when {
                                recording.audio -> onOpenAudio(recording)
                                playback.active && playback.recordingKey == recording.key ->
                                    onStopPlayback()
                                else -> onPlayMidi(recording)
                            }
                        },
                        onShare = { onShare(recording) },
                        onDelete = { onDelete(recording) }
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingRow(
    recording: RecordingFile,
    playing: Boolean,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = if (recording.audio) FilterAccent else DelayAccent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.28f),
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onPlay)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(accent.copy(alpha = 0.13f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (recording.audio) Icons.Rounded.GraphicEq else Icons.Rounded.AvTimer,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = recording.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${formatBytes(recording.sizeBytes)} · ${formatDate(recording.modifiedAt)} · ${recording.location}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onPlay, modifier = Modifier.size(34.dp)) {
            Icon(
                if (playing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(
                    when {
                        recording.audio -> R.string.recorder_open_audio
                        playing -> R.string.recorder_stop_playback
                        else -> R.string.recorder_play_midi
                    }
                ),
                tint = if (playing) MaterialTheme.colorScheme.primary else accent,
                modifier = Modifier.size(19.dp)
            )
        }
        IconButton(onClick = onShare, modifier = Modifier.size(34.dp)) {
            Icon(
                Icons.Rounded.Share,
                contentDescription = stringResource(R.string.recorder_share),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp)
            )
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
            Icon(
                Icons.Rounded.Delete,
                contentDescription = stringResource(R.string.action_delete),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun metronomeSoundLabel(sound: MetronomeSound): String = when (sound) {
    MetronomeSound.Click -> stringResource(R.string.metronome_sound_click)
    MetronomeSound.Beep -> stringResource(R.string.metronome_sound_beep)
    MetronomeSound.Wood -> stringResource(R.string.metronome_sound_wood)
    MetronomeSound.Rim -> stringResource(R.string.metronome_sound_rim)
    MetronomeSound.Cowbell -> stringResource(R.string.metronome_sound_cowbell)
    MetronomeSound.Synth -> stringResource(R.string.metronome_sound_synth)
    MetronomeSound.Mechanical -> stringResource(R.string.metronome_sound_mechanical)
}

private fun formatElapsed(millis: Long): String {
    val totalTenths = (millis / 100L).coerceAtLeast(0L)
    val minutes = totalTenths / 600L
    val seconds = (totalTenths / 10L) % 60L
    val tenths = totalTenths % 10L
    return String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
}

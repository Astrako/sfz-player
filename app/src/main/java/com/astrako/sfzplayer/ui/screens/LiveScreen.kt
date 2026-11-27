package com.astrako.sfzplayer.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.library.InstrumentEntry
import com.astrako.sfzplayer.model.Fx
import com.astrako.sfzplayer.player.PlayerViewModel
import com.astrako.sfzplayer.ui.components.KeyboardDock
import com.astrako.sfzplayer.ui.components.arpSummary
import com.astrako.sfzplayer.ui.components.SfzCard
import com.astrako.sfzplayer.ui.theme.ChorusAccent
import com.astrako.sfzplayer.ui.theme.CompressorAccent
import com.astrako.sfzplayer.ui.theme.DelayAccent
import com.astrako.sfzplayer.ui.theme.DriveAccent
import com.astrako.sfzplayer.ui.theme.FilterAccent
import com.astrako.sfzplayer.ui.theme.LimiterAccent
import com.astrako.sfzplayer.ui.theme.ReverbAccent

private data class LiveMacro(
    val key: String,
    val labelRes: Int,
    val accent: Color
)

@Composable
fun LiveScreen(
    viewModel: PlayerViewModel,
    onExit: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenArp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val current by viewModel.currentInstrument.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val effects by viewModel.effects.collectAsStateWithLifecycle()
    val metronome by viewModel.metronome.collectAsStateWithLifecycle()
    val recorder by viewModel.recorder.collectAsStateWithLifecycle()
    val instruments by viewModel.instruments.collectAsStateWithLifecycle()
    val octave by viewModel.octave.collectAsStateWithLifecycle()
    val sustain by viewModel.sustain.collectAsStateWithLifecycle()
    val keyboardVisible by viewModel.keyboardVisible.collectAsStateWithLifecycle()
    val midiActiveNotes by viewModel.midiActiveNotes.collectAsStateWithLifecycle()
    val currentChord by viewModel.currentChord.collectAsStateWithLifecycle()
    val currentKey by viewModel.currentKey.collectAsStateWithLifecycle()
    val chordProgression by viewModel.chordProgression.collectAsStateWithLifecycle()
    val macros = listOf(
        LiveMacro(Fx.FilterEnabled, R.string.effects_filter, FilterAccent),
        LiveMacro(Fx.DriveEnabled, R.string.effects_drive, DriveAccent),
        LiveMacro(Fx.CompressorEnabled, R.string.effects_compressor, CompressorAccent),
        LiveMacro(Fx.LimiterEnabled, R.string.effects_limiter, LimiterAccent),
        LiveMacro(Fx.DelayEnabled, R.string.effects_delay, DelayAccent),
        LiveMacro(Fx.ChorusEnabled, R.string.effects_chorus, ChorusAccent),
        LiveMacro(Fx.ReverbEnabled, R.string.effects_reverb, ReverbAccent)
    )
    val setlist = settings.setlistIds.mapNotNull { id ->
        instruments.firstOrNull { it.id == id }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onExit) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.live_exit)
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.live_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = current?.displayName ?: stringResource(R.string.perform_not_loaded),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onOpenLibrary) {
                Icon(
                    Icons.Rounded.LibraryMusic,
                    contentDescription = stringResource(R.string.live_open_library)
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(
                    Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.live_open_settings)
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (current == null) {
                SfzCard {
                    Text(
                        text = stringResource(R.string.perform_empty_body),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onOpenLibrary) {
                        Text(stringResource(R.string.live_open_library))
                    }
                }
            }
            SfzCard {
                Text(
                    text = stringResource(R.string.live_quick_effects),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    macros.forEach { macro ->
                        val enabled = effects.boolean(macro.key)
                        Surface(
                            modifier = Modifier
                                .clickable { viewModel.toggleEffect(macro.key) }
                                .width(108.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = if (enabled) {
                                macro.accent.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f)
                            },
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (enabled) macro.accent.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(
                                            if (enabled) macro.accent
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                            RoundedCornerShape(50)
                                        )
                                )
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    text = stringResource(macro.labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (enabled) macro.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
            SfzCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.live_master),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = com.astrako.sfzplayer.model.formatDb(effects.masterGainDb),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                Slider(
                    value = effects.masterGainDb,
                    onValueChange = { viewModel.setEffectParam(Fx.MasterGain, it) },
                    valueRange = -24f..12f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.secondary,
                        activeTrackColor = MaterialTheme.colorScheme.secondary
                    )
                )
            }
            SfzCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.live_setlist),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.loadSetlistRelative(-1) }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.setlist_previous)
                        )
                    }
                    IconButton(onClick = { viewModel.loadSetlistRelative(1) }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.setlist_next)
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
                if (setlist.isEmpty()) {
                    Text(
                        text = stringResource(R.string.live_no_setlist),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        setlist.forEach { entry ->
                            LiveSetlistChip(
                                entry = entry,
                                onClick = { viewModel.loadInstrument(entry) }
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { viewModel.setMetronomeEnabled(!metronome.enabled) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (metronome.enabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = if (metronome.enabled) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                ) {
                    Text(stringResource(R.string.live_metronome))
                }
                Button(
                    onClick = {
                        if (recorder.active || recorder.countIn) viewModel.stopRecording()
                        else viewModel.startRecording()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (recorder.active || recorder.countIn) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.secondary
                        }
                    )
                ) {
                    Icon(
                        if (recorder.active || recorder.countIn) Icons.Rounded.Stop
                        else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        stringResource(
                            if (recorder.active || recorder.countIn) R.string.live_stop
                            else R.string.live_record
                        )
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
        }
        KeyboardDock(
            visible = keyboardVisible,
            sustained = sustain,
            octave = octave,
            touchVelocity = settings.touchVelocity,
            externalActiveNotes = midiActiveNotes,
            onNoteOn = viewModel::touchNoteOn,
            onNoteOff = viewModel::touchNoteOff,
            onSustainChange = viewModel::setSustain,
            onOctaveChange = viewModel::shiftOctave,
            onToggleVisible = { viewModel.setKeyboardVisible(!keyboardVisible) },
            onHeightChange = viewModel::setKeyboardHeight,
            keyboardHeightDp = settings.keyboardHeightDp.coerceAtLeast(180),
            compact = false,
            wide = true,
            skin = settings.keyboardSkin,
            full88 = settings.keyboardFull88,
            noteLabels = settings.keyboardNoteLabels,
            zoom = settings.keyboardZoom,
            onZoomChange = viewModel::setKeyboardZoom,
            latch = settings.keyboardLatch,
            onLatchChange = viewModel::setKeyboardLatch,
            arpEnabled = settings.arpEnabled,
            arpSummary = arpSummary(settings),
            onOpenArp = onOpenArp,
            chordLabel = currentChord,
            keyLabel = currentKey,
            progressionLabel = chordProgression.joinToString("  ·  ")
        )
    }
}

@Composable
private fun LiveSetlistChip(entry: InstrumentEntry, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Text(
            text = entry.displayName,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

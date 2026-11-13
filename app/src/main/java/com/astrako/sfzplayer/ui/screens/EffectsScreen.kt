package com.astrako.sfzplayer.ui.screens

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AvTimer
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.model.EffectsState
import com.astrako.sfzplayer.model.Fx
import com.astrako.sfzplayer.model.formatDb
import com.astrako.sfzplayer.model.formatHertz
import com.astrako.sfzplayer.model.formatMilliseconds
import com.astrako.sfzplayer.model.formatMillisecondsValue
import com.astrako.sfzplayer.model.formatPercent
import com.astrako.sfzplayer.model.formatRatio
import com.astrako.sfzplayer.player.PlayerViewModel
import com.astrako.sfzplayer.ui.components.CardHeader
import com.astrako.sfzplayer.ui.components.EffectParam
import com.astrako.sfzplayer.ui.components.EffectSection
import com.astrako.sfzplayer.ui.components.EqualizerSection
import com.astrako.sfzplayer.ui.components.MasterSection
import com.astrako.sfzplayer.ui.components.PillSelector
import com.astrako.sfzplayer.ui.components.SfzCard
import com.astrako.sfzplayer.ui.components.StatusChip
import com.astrako.sfzplayer.ui.components.ToggleRow
import com.astrako.sfzplayer.ui.theme.ChorusAccent
import com.astrako.sfzplayer.ui.theme.CompressorAccent
import com.astrako.sfzplayer.ui.theme.DelayAccent
import com.astrako.sfzplayer.ui.theme.DriveAccent
import com.astrako.sfzplayer.ui.theme.EqAccent
import com.astrako.sfzplayer.ui.theme.FilterAccent
import com.astrako.sfzplayer.ui.theme.LimiterAccent
import com.astrako.sfzplayer.ui.theme.LoFiAccent
import com.astrako.sfzplayer.ui.theme.PhaserAccent
import com.astrako.sfzplayer.ui.theme.ReverbAccent
import com.astrako.sfzplayer.ui.theme.TremoloAccent
import kotlin.math.roundToInt

@Composable
fun EffectsScreen(
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier
) {
    val effects by viewModel.effects.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    val current by viewModel.currentInstrument.collectAsStateWithLifecycle()

    val scrollState = rememberScrollState()
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val twoColumns = maxWidth >= 840.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = if (twoColumns) 24.dp else 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            EffectsIntro(
                activeCount = effects.activeEffectCount,
                effects = effects,
                canUndo = canUndo,
                onUndo = viewModel::undoEffects
            )
            if (current == null) {
                SfzCard {
                    CardHeader(
                        title = stringResource(R.string.effects_title),
                        subtitle = stringResource(R.string.effects_no_instrument_hint),
                        icon = {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    )
                }
            }
            val leftEffects: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    EffectSection(
                        title = stringResource(R.string.effects_filter),
                        subtitle = stringResource(R.string.effects_filter_desc),
                        accent = FilterAccent,
                        enabled = effects.filterEnabled,
                        icon = {
                            Icon(
                                Icons.Rounded.FilterAlt,
                                contentDescription = null,
                                tint = FilterAccent,
                                modifier = Modifier.size(21.dp)
                            )
                        },
                        params = listOf(
                            EffectParam(
                                stringResource(R.string.param_cutoff),
                                effects.filterCutoff,
                                20f..18000f,
                                ::formatHertz,
                                Fx.FilterCutoff
                            ),
                            EffectParam(
                                stringResource(R.string.param_resonance),
                                effects.filterResonance,
                                0f..1f,
                                ::formatPercent,
                                Fx.FilterResonance
                            ),
                            EffectParam(
                                stringResource(R.string.param_mix),
                                effects.filterMix,
                                0f..1f,
                                ::formatPercent,
                                Fx.FilterMix
                            )
                        ),
                        onToggle = { viewModel.toggleEffect(Fx.FilterEnabled) },
                        onReset = { viewModel.resetEffect("filter") },
                        onParamChange = viewModel::setEffectParam,
                        footer = {
                            Column {
                                Text(
                                    text = stringResource(R.string.param_filter_mode),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(6.dp))
                                PillSelector(
                                    options = listOf(
                                        stringResource(R.string.filter_lowpass),
                                        stringResource(R.string.filter_highpass),
                                        stringResource(R.string.filter_bandpass)
                                    ),
                                    selectedIndex = effects.filterType,
                                    onSelected = {
                                        viewModel.setEffectParam(Fx.FilterType, it.toFloat())
                                    },
                                    accent = FilterAccent
                                )
                            }
                        }
                    )
                    EffectSection(
                        title = stringResource(R.string.effects_drive),
                        subtitle = stringResource(R.string.effects_drive_desc),
                        accent = DriveAccent,
                        enabled = effects.driveEnabled,
                        icon = {
                            Icon(
                                Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = DriveAccent,
                                modifier = Modifier.size(21.dp)
                            )
                        },
                        params = listOf(
                            EffectParam(
                                stringResource(R.string.param_mix),
                                effects.driveMix,
                                0f..1f,
                                ::formatPercent,
                                Fx.DriveMix
                            ),
                            EffectParam(
                                stringResource(R.string.param_drive),
                                effects.driveAmount,
                                0f..1f,
                                ::formatPercent,
                                Fx.DriveAmount
                            ),
                            EffectParam(
                                stringResource(R.string.param_tone),
                                effects.driveTone,
                                0f..1f,
                                ::formatPercent,
                                Fx.DriveTone
                            )
                        ),
                        onToggle = { viewModel.toggleEffect(Fx.DriveEnabled) },
                        onReset = { viewModel.resetEffect("drive") },
                        onParamChange = viewModel::setEffectParam
                    )
                    EffectSection(
                        title = stringResource(R.string.effects_lofi),
                        subtitle = stringResource(R.string.effects_lofi_desc),
                        accent = LoFiAccent,
                        enabled = effects.lofiEnabled,
                        icon = {
                            Icon(
                                Icons.Rounded.Grain,
                                contentDescription = null,
                                tint = LoFiAccent,
                                modifier = Modifier.size(21.dp)
                            )
                        },
                        params = listOf(
                            EffectParam(
                                stringResource(R.string.param_mix),
                                effects.lofiMix,
                                0f..1f,
                                ::formatPercent,
                                Fx.LoFiMix
                            ),
                            EffectParam(
                                stringResource(R.string.param_bits),
                                effects.lofiBits,
                                4f..16f,
                                { "${it.roundToInt()} bit" },
                                Fx.LoFiBits
                            ),
                            EffectParam(
                                stringResource(R.string.param_sample_rate),
                                effects.lofiRate,
                                0.05f..1f,
                                ::formatPercent,
                                Fx.LoFiRate
                            )
                        ),
                        onToggle = { viewModel.toggleEffect(Fx.LoFiEnabled) },
                        onReset = { viewModel.resetEffect("lofi") },
                        onParamChange = viewModel::setEffectParam
                    )
                    EffectSection(
                        title = stringResource(R.string.effects_phaser),
                        subtitle = stringResource(R.string.effects_phaser_desc),
                        accent = PhaserAccent,
                        enabled = effects.phaserEnabled,
                        icon = {
                            Icon(
                                Icons.Rounded.Waves,
                                contentDescription = null,
                                tint = PhaserAccent,
                                modifier = Modifier.size(21.dp)
                            )
                        },
                        params = listOf(
                            EffectParam(
                                stringResource(R.string.param_mix),
                                effects.phaserMix,
                                0f..1f,
                                ::formatPercent,
                                Fx.PhaserMix
                            ),
                            EffectParam(
                                stringResource(R.string.param_rate),
                                effects.phaserRate,
                                0.05f..5f,
                                ::formatHertz,
                                Fx.PhaserRate
                            ),
                            EffectParam(
                                stringResource(R.string.param_depth),
                                effects.phaserDepth,
                                0f..1f,
                                ::formatPercent,
                                Fx.PhaserDepth
                            ),
                            EffectParam(
                                stringResource(R.string.param_feedback),
                                effects.phaserFeedback,
                                0f..0.9f,
                                ::formatPercent,
                                Fx.PhaserFeedback
                            )
                        ),
                        onToggle = { viewModel.toggleEffect(Fx.PhaserEnabled) },
                        onReset = { viewModel.resetEffect("phaser") },
                        onParamChange = viewModel::setEffectParam
                    )
                    EffectSection(
                        title = stringResource(R.string.effects_tremolo),
                        subtitle = stringResource(R.string.effects_tremolo_desc),
                        accent = TremoloAccent,
                        enabled = effects.tremoloEnabled,
                        icon = {
                            Icon(
                                Icons.Rounded.Animation,
                                contentDescription = null,
                                tint = TremoloAccent,
                                modifier = Modifier.size(21.dp)
                            )
                        },
                        params = listOf(
                            EffectParam(
                                stringResource(R.string.param_rate),
                                effects.tremoloRate,
                                0.05f..14f,
                                ::formatHertz,
                                Fx.TremoloRate
                            ),
                            EffectParam(
                                stringResource(R.string.param_depth),
                                effects.tremoloDepth,
                                0f..1f,
                                ::formatPercent,
                                Fx.TremoloDepth
                            ),
                            EffectParam(
                                stringResource(R.string.param_stereo),
                                effects.tremoloStereo,
                                0f..1f,
                                ::formatPercent,
                                Fx.TremoloStereo
                            )
                        ),
                        onToggle = { viewModel.toggleEffect(Fx.TremoloEnabled) },
                        onReset = { viewModel.resetEffect("tremolo") },
                        onParamChange = viewModel::setEffectParam
                    )
                }
            }
            val rightEffects: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    EffectSection(
                        title = stringResource(R.string.effects_chorus),
                        subtitle = stringResource(R.string.effects_chorus_desc),
                        accent = ChorusAccent,
                        enabled = effects.chorusEnabled,
                        icon = {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = ChorusAccent,
                                modifier = Modifier.size(21.dp)
                            )
                        },
                        params = listOf(
                            EffectParam(
                                stringResource(R.string.param_mix),
                                effects.chorusMix,
                                0f..1f,
                                ::formatPercent,
                                Fx.ChorusMix
                            ),
                            EffectParam(
                                stringResource(R.string.param_rate),
                                effects.chorusRate,
                                0.05f..5f,
                                ::formatHertz,
                                Fx.ChorusRate
                            ),
                            EffectParam(
                                stringResource(R.string.param_depth),
                                effects.chorusDepth,
                                0f..1f,
                                ::formatPercent,
                                Fx.ChorusDepth
                            )
                        ),
                        onToggle = { viewModel.toggleEffect(Fx.ChorusEnabled) },
                        onReset = { viewModel.resetEffect("chorus") },
                        onParamChange = viewModel::setEffectParam
                    )
                    EffectSection(
                        title = stringResource(R.string.effects_delay),
                        subtitle = stringResource(R.string.effects_delay_desc),
                        accent = DelayAccent,
                        enabled = effects.delayEnabled,
                        icon = {
                            Icon(
                                Icons.Rounded.AvTimer,
                                contentDescription = null,
                                tint = DelayAccent,
                                modifier = Modifier.size(21.dp)
                            )
                        },
                        params = listOf(
                            EffectParam(
                                stringResource(R.string.param_mix),
                                effects.delayMix,
                                0f..1f,
                                ::formatPercent,
                                Fx.DelayMix
                            ),
                            EffectParam(
                                stringResource(R.string.param_time),
                                effects.delayTime,
                                0.02f..1.9f,
                                ::formatMilliseconds,
                                Fx.DelayTime
                            ),
                            EffectParam(
                                stringResource(R.string.param_feedback),
                                effects.delayFeedback,
                                0f..0.95f,
                                ::formatPercent,
                                Fx.DelayFeedback
                            ),
                            EffectParam(
                                stringResource(R.string.param_damping),
                                effects.delayDamp,
                                0f..1f,
                                ::formatPercent,
                                Fx.DelayDamp
                            )
                        ),
                        onToggle = { viewModel.toggleEffect(Fx.DelayEnabled) },
                        onReset = { viewModel.resetEffect("delay") },
                        onParamChange = viewModel::setEffectParam,
                        footer = {
                            ToggleRow(
                                title = stringResource(R.string.param_pingpong),
                                subtitle = stringResource(R.string.effects_delay_desc),
                                checked = effects.delayPingPong,
                                onCheckedChange = {
                                    viewModel.setEffectParam(
                                        Fx.DelayPingPong,
                                        if (it) 1f else 0f
                                    )
                                },
                                enabled = effects.delayEnabled
                            )
                        }
                    )
                    EffectSection(
                        title = stringResource(R.string.effects_reverb),
                        subtitle = stringResource(R.string.effects_reverb_desc),
                        accent = ReverbAccent,
                        enabled = effects.reverbEnabled,
                        icon = {
                            Icon(
                                Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = ReverbAccent,
                                modifier = Modifier.size(21.dp)
                            )
                        },
                        params = listOf(
                            EffectParam(
                                stringResource(R.string.param_mix),
                                effects.reverbMix,
                                0f..1f,
                                ::formatPercent,
                                Fx.ReverbMix
                            ),
                            EffectParam(
                                stringResource(R.string.param_size),
                                effects.reverbSize,
                                0f..1f,
                                ::formatPercent,
                                Fx.ReverbSize
                            ),
                            EffectParam(
                                stringResource(R.string.param_damping),
                                effects.reverbDamp,
                                0f..1f,
                                ::formatPercent,
                                Fx.ReverbDamp
                            ),
                            EffectParam(
                                stringResource(R.string.param_width),
                                effects.reverbWidth,
                                0f..1f,
                                ::formatPercent,
                                Fx.ReverbWidth
                            ),
                            EffectParam(
                                stringResource(R.string.param_predelay),
                                effects.reverbPreDelay,
                                0f..0.2f,
                                ::formatMilliseconds,
                                Fx.ReverbPreDelay
                            )
                        ),
                        onToggle = { viewModel.toggleEffect(Fx.ReverbEnabled) },
                        onReset = { viewModel.resetEffect("reverb") },
                        onParamChange = viewModel::setEffectParam
                    )
                }
            }
            if (twoColumns) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(Modifier.weight(1f)) { leftEffects() }
                    Box(Modifier.weight(1f)) { rightEffects() }
                }
            } else {
                leftEffects()
                rightEffects()
            }
            EqualizerSection(
                effects = effects,
                accent = EqAccent,
                onToggle = { viewModel.toggleEffect(Fx.EqEnabled) },
                onReset = { viewModel.resetEffect("eq") },
                onBandChange = { index, value ->
                    viewModel.setEffectParam(Fx.eqBand(index), value)
                }
            )
            if (twoColumns) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(Modifier.weight(1f)) {
                        CompressorSection(
                            effects = effects,
                            onToggle = { viewModel.toggleEffect(Fx.CompressorEnabled) },
                            onReset = { viewModel.resetEffect("compressor") },
                            onParamChange = viewModel::setEffectParam
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        LimiterSection(
                            effects = effects,
                            onToggle = { viewModel.toggleEffect(Fx.LimiterEnabled) },
                            onReset = { viewModel.resetEffect("limiter") },
                            onParamChange = viewModel::setEffectParam
                        )
                    }
                }
            } else {
                CompressorSection(
                    effects = effects,
                    onToggle = { viewModel.toggleEffect(Fx.CompressorEnabled) },
                    onReset = { viewModel.resetEffect("compressor") },
                    onParamChange = viewModel::setEffectParam
                )
                LimiterSection(
                    effects = effects,
                    onToggle = { viewModel.toggleEffect(Fx.LimiterEnabled) },
                    onReset = { viewModel.resetEffect("limiter") },
                    onParamChange = viewModel::setEffectParam
                )
            }
            LiveMasterSection(
                viewModel = viewModel,
                effects = effects,
                onGainChange = { viewModel.setEffectParam(Fx.MasterGain, it) }
            )
            SfzCard {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.effects_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveMasterSection(
    viewModel: PlayerViewModel,
    effects: EffectsState,
    onGainChange: (Float) -> Unit
) {
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    MasterSection(
        effects = effects,
        meterLeft = telemetry.meterLeft,
        meterRight = telemetry.meterRight,
        onGainChange = onGainChange
    )
}

@Composable
private fun CompressorSection(
    effects: EffectsState,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    onParamChange: (String, Float) -> Unit
) {
    EffectSection(
        title = stringResource(R.string.effects_compressor),
        subtitle = stringResource(R.string.effects_compressor_desc),
        accent = CompressorAccent,
        enabled = effects.compressorEnabled,
        icon = {
            Icon(
                Icons.Rounded.Compress,
                contentDescription = null,
                tint = CompressorAccent,
                modifier = Modifier.size(21.dp)
            )
        },
        params = listOf(
            EffectParam(
                stringResource(R.string.param_threshold),
                effects.compressorThresholdDb,
                -60f..0f,
                ::formatDb,
                Fx.CompressorThreshold
            ),
            EffectParam(
                stringResource(R.string.param_ratio),
                effects.compressorRatio,
                1f..20f,
                ::formatRatio,
                Fx.CompressorRatio
            ),
            EffectParam(
                stringResource(R.string.param_attack),
                effects.compressorAttackMs,
                0.1f..100f,
                ::formatMillisecondsValue,
                Fx.CompressorAttack
            ),
            EffectParam(
                stringResource(R.string.param_release),
                effects.compressorReleaseMs,
                10f..1000f,
                ::formatMillisecondsValue,
                Fx.CompressorRelease
            ),
            EffectParam(
                stringResource(R.string.param_makeup),
                effects.compressorMakeupDb,
                0f..24f,
                ::formatDb,
                Fx.CompressorMakeup
            )
        ),
        onToggle = onToggle,
        onReset = onReset,
        onParamChange = onParamChange
    )
}

@Composable
private fun LimiterSection(
    effects: EffectsState,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    onParamChange: (String, Float) -> Unit
) {
    EffectSection(
        title = stringResource(R.string.effects_limiter),
        subtitle = stringResource(R.string.effects_limiter_desc),
        accent = LimiterAccent,
        enabled = effects.limiterEnabled,
        icon = {
            Icon(
                Icons.Rounded.Shield,
                contentDescription = null,
                tint = LimiterAccent,
                modifier = Modifier.size(21.dp)
            )
        },
        params = listOf(
            EffectParam(
                stringResource(R.string.param_ceiling),
                effects.limiterCeilingDb,
                -12f..0f,
                ::formatDb,
                Fx.LimiterCeiling
            ),
            EffectParam(
                stringResource(R.string.param_release),
                effects.limiterReleaseMs,
                10f..1000f,
                ::formatMillisecondsValue,
                Fx.LimiterRelease
            ),
            EffectParam(
                stringResource(R.string.param_lookahead),
                effects.limiterLookaheadMs,
                0f..5f,
                ::formatMillisecondsValue,
                Fx.LimiterLookahead
            )
        ),
        onToggle = onToggle,
        onReset = onReset,
        onParamChange = onParamChange
    )
}

@Composable
private fun EffectsIntro(
    activeCount: kotlin.Int,
    effects: EffectsState,
    canUndo: Boolean,
    onUndo: () -> Unit
) {
    val chain = listOf(
        Triple(stringResource(R.string.effects_filter), effects.filterEnabled, FilterAccent),
        Triple(stringResource(R.string.effects_drive), effects.driveEnabled, DriveAccent),
        Triple(stringResource(R.string.effects_lofi), effects.lofiEnabled, LoFiAccent),
        Triple(stringResource(R.string.effects_phaser), effects.phaserEnabled, PhaserAccent),
        Triple(stringResource(R.string.effects_tremolo), effects.tremoloEnabled, TremoloAccent),
        Triple(stringResource(R.string.effects_chorus), effects.chorusEnabled, ChorusAccent),
        Triple(stringResource(R.string.effects_delay), effects.delayEnabled, DelayAccent),
        Triple(stringResource(R.string.effects_reverb), effects.reverbEnabled, ReverbAccent),
        Triple(stringResource(R.string.effects_eq), effects.eqEnabled, EqAccent),
        Triple(stringResource(R.string.effects_compressor), effects.compressorEnabled, CompressorAccent),
        Triple(stringResource(R.string.effects_limiter), effects.limiterEnabled, LimiterAccent)
    )
    SfzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.effects_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(10.dp))
            IconButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = stringResource(R.string.effects_undo),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusChip(
                text = pluralStringResource(R.plurals.effects_active_count, activeCount, activeCount),
                accent = if (activeCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                dot = activeCount > 0
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            chain.forEach { (name, enabled, accent) ->
                StatusChip(
                    text = name,
                    accent = accent.copy(alpha = if (enabled) 1f else 0.45f),
                    dot = enabled
                )
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(12.dp)
                )
            }
            StatusChip(
                text = stringResource(R.string.effects_master_section),
                accent = MaterialTheme.colorScheme.secondary,
                dot = false
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.effects_chain_caption),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
        )
    }
}

package com.astrako.sfzplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.AvTimer
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.model.CurrentInstrument
import com.astrako.sfzplayer.model.EffectsState
import com.astrako.sfzplayer.model.EngineStatus
import com.astrako.sfzplayer.model.Fx
import com.astrako.sfzplayer.model.formatDb
import com.astrako.sfzplayer.model.formatPercent
import com.astrako.sfzplayer.model.formatRatio
import com.astrako.sfzplayer.player.PlayerViewModel
import com.astrako.sfzplayer.ui.formatBytes
import com.astrako.sfzplayer.ui.components.BrandMark
import com.astrako.sfzplayer.ui.components.CardHeader
import com.astrako.sfzplayer.ui.components.InfoBanner
import com.astrako.sfzplayer.ui.components.InstrumentInfoDialog
import com.astrako.sfzplayer.ui.components.LevelMeter
import com.astrako.sfzplayer.ui.components.LoadReportDialog
import com.astrako.sfzplayer.ui.components.MasterSection
import com.astrako.sfzplayer.ui.components.Metric
import com.astrako.sfzplayer.ui.components.Sf2PresetDialog
import com.astrako.sfzplayer.ui.components.SfzCard
import com.astrako.sfzplayer.ui.components.StatusChip
import com.astrako.sfzplayer.ui.components.WaveformScope
import com.astrako.sfzplayer.ui.theme.ChorusAccent
import com.astrako.sfzplayer.ui.theme.CompressorAccent
import com.astrako.sfzplayer.ui.theme.DelayAccent
import com.astrako.sfzplayer.ui.theme.DriveAccent
import com.astrako.sfzplayer.ui.theme.FilterAccent
import com.astrako.sfzplayer.ui.theme.LimiterAccent
import com.astrako.sfzplayer.ui.theme.LoFiAccent
import com.astrako.sfzplayer.ui.theme.ReverbAccent
import com.astrako.sfzplayer.ui.theme.TremoloAccent
import kotlin.math.log10

@Composable
fun PerformScreen(
    viewModel: PlayerViewModel,
    onOpenLibrary: () -> Unit,
    onOpenEffects: () -> Unit,
    onImportFolder: () -> Unit,
    onImportFile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val current by viewModel.currentInstrument.collectAsStateWithLifecycle()
    val entry by viewModel.currentEntry.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val loadProgress by viewModel.loadProgress.collectAsStateWithLifecycle()
    val loadError by viewModel.loadError.collectAsStateWithLifecycle()
    val status by viewModel.engineStatus.collectAsStateWithLifecycle()
    val effects by viewModel.effects.collectAsStateWithLifecycle()
    val demoBusy by viewModel.demoBusy.collectAsStateWithLifecycle()
    val instrumentCount by viewModel.instruments.collectAsStateWithLifecycle()
    val sf2Presets by viewModel.sf2Presets.collectAsStateWithLifecycle()
    val sf2PresetIndex by viewModel.sf2PresetIndex.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val dashboard = settings.dashboardCards
    val showInstrument = "instrument" in dashboard
    val showSignal = "signal" in dashboard
    val showQuickEffects = "quick_effects" in dashboard
    val showMaster = "master" in dashboard
    val showFooter = "footer" in dashboard
    val hasLeftDashboard = showInstrument || showSignal
    val hasRightDashboard = showQuickEffects || showMaster || showFooter

    var reportWarnings by remember { mutableStateOf<List<String>?>(null) }
    var showPresetDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }

    val infoCurrent = current
    if (showInfoDialog && infoCurrent != null) {
        InstrumentInfoDialog(
            current = infoCurrent,
            onDismiss = { showInfoDialog = false }
        )
    }
    if (reportWarnings != null) {
        LoadReportDialog(
            warnings = reportWarnings ?: emptyList(),
            onDismiss = { reportWarnings = null }
        )
    }
    if (showPresetDialog) {
        Sf2PresetDialog(
            presets = sf2Presets,
            selectedIndex = sf2PresetIndex,
            onSelect = viewModel::selectSf2Preset,
            onDismiss = { showPresetDialog = false }
        )
    }

    val scrollState = rememberScrollState()
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val wideLayout = maxWidth >= 760.dp
        val content = current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = if (wideLayout) 24.dp else 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!status.running) {
                InfoBanner(
                    text = status.error?.let { stringResource(R.string.perform_no_audio) }
                        ?: stringResource(R.string.engine_starting),
                    accent = MaterialTheme.colorScheme.error,
                    icon = {
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
            if (loadError != null) {
                InfoBanner(
                    text = loadError ?: "",
                    accent = MaterialTheme.colorScheme.error,
                    icon = {
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }

            if (content == null) {
                EmptyPerform(
                    loading = loading,
                    demoBusy = demoBusy,
                    noAudio = status.error != null && !status.running,
                    onImportFolder = onImportFolder,
                    onImportFile = onImportFile,
                    onInstallDemo = viewModel::installDemo,
                    onOpenLibrary = onOpenLibrary
                )
            } else if (wideLayout) {
                val instrumentCard: @Composable () -> Unit = {
                    InstrumentCard(
                        current = content,
                        status = status,
                        viewModel = viewModel,
                        loading = loading,
                        loadProgress = loadProgress,
                        onReload = viewModel::reloadCurrent,
                        onOpenLibrary = onOpenLibrary,
                        onShowInfo = { showInfoDialog = true },
                        onShowWarnings = { reportWarnings = content.warnings },
                        presets = sf2Presets,
                        selectedPreset = sf2PresetIndex,
                        onChoosePreset = { showPresetDialog = true }
                    )
                }
                val signalCard: @Composable () -> Unit = {
                    SignalCard(
                        viewModel = viewModel,
                        status = status,
                        onShowWarnings = { reportWarnings = content.warnings },
                        warnings = content.warnings.size
                    )
                }
                val quickEffects: @Composable () -> Unit = {
                    QuickEffectsCard(
                        effects = effects,
                        onToggle = viewModel::toggleEffect,
                        onOpenEffects = onOpenEffects
                    )
                }
                val masterCard: @Composable () -> Unit = {
                    LiveMasterSection(
                        viewModel = viewModel,
                        effects = effects,
                        onGainChange = { viewModel.setEffectParam(Fx.MasterGain, it) }
                    )
                }
                val footerCard: @Composable () -> Unit = {
                    FooterHint(instrumentCount = instrumentCount.size, onOpenLibrary = onOpenLibrary)
                }
                val cardMap: Map<String, @Composable () -> Unit> = mapOf(
                    "instrument" to instrumentCard,
                    "signal" to signalCard,
                    "quick_effects" to quickEffects,
                    "master" to masterCard,
                    "footer" to footerCard
                )
                val activeCards = settings.dashboardCards
                    .distinct()
                    .mapNotNull { id -> cardMap[id]?.let { id to it } }
                if (activeCards.size > 1) {
                    val split = (activeCards.size + 1) / 2
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1.15f),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            activeCards.take(split).forEach { (id, card) ->
                                key(id) { card() }
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            activeCards.drop(split).forEach { (id, card) ->
                                key(id) { card() }
                            }
                        }
                    }
                } else {
                    activeCards.forEach { (id, card) -> key(id) { card() } }
                }
            } else {
                val instrumentCard: @Composable () -> Unit = {
                    InstrumentCard(
                        current = content,
                        status = status,
                        viewModel = viewModel,
                        loading = loading,
                        loadProgress = loadProgress,
                        onReload = viewModel::reloadCurrent,
                        onOpenLibrary = onOpenLibrary,
                        onShowInfo = { showInfoDialog = true },
                        onShowWarnings = { reportWarnings = content.warnings },
                        presets = sf2Presets,
                        selectedPreset = sf2PresetIndex,
                        onChoosePreset = { showPresetDialog = true }
                    )
                }
                val signalCard: @Composable () -> Unit = {
                    SignalCard(
                        viewModel = viewModel,
                        status = status,
                        onShowWarnings = { reportWarnings = content.warnings },
                        warnings = content.warnings.size
                    )
                }
                val quickEffects: @Composable () -> Unit = {
                    QuickEffectsCard(
                        effects = effects,
                        onToggle = viewModel::toggleEffect,
                        onOpenEffects = onOpenEffects
                    )
                }
                val masterCard: @Composable () -> Unit = {
                    LiveMasterSection(
                        viewModel = viewModel,
                        effects = effects,
                        onGainChange = { viewModel.setEffectParam(Fx.MasterGain, it) }
                    )
                }
                val footerCard: @Composable () -> Unit = {
                    FooterHint(instrumentCount = instrumentCount.size, onOpenLibrary = onOpenLibrary)
                }
                val cardMap: Map<String, @Composable () -> Unit> = mapOf(
                    "instrument" to instrumentCard,
                    "signal" to signalCard,
                    "quick_effects" to quickEffects,
                    "master" to masterCard,
                    "footer" to footerCard
                )
                settings.dashboardCards.distinct().forEach { id ->
                    cardMap[id]?.let { card -> key(id) { card() } }
                }
            }
            Spacer(Modifier.height(2.dp))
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
private fun ActiveVoicesMetric(
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier
) {
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    Metric(
        value = telemetry.activeVoices.toString(),
        label = pluralStringResource(
            R.plurals.status_voices,
            telemetry.activeVoices,
            telemetry.activeVoices
        ),
        modifier = modifier
    )
}

@Composable
private fun EmptyPerform(
    loading: Boolean,
    demoBusy: Boolean,
    noAudio: Boolean,
    onImportFolder: () -> Unit,
    onImportFile: () -> Unit,
    onInstallDemo: () -> Unit,
    onOpenLibrary: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SfzCard(padding = androidx.compose.foundation.layout.PaddingValues(24.dp)) {
            BrandMark(size = 54)
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.perform_empty_title),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.perform_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onImportFolder,
                    modifier = Modifier.weight(1f),
                    enabled = !loading && !demoBusy,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 14.dp,
                        vertical = 13.dp
                    )
                ) {
                    Icon(
                        Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = stringResource(R.string.action_import_folder),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onImportFile,
                    modifier = Modifier.weight(1f),
                    enabled = !loading && !demoBusy,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 14.dp,
                        vertical = 13.dp
                    )
                ) {
                    Icon(
                        Icons.Rounded.GridView,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = stringResource(R.string.action_import_file),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.perform_import_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.perform_supported_formats),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (noAudio) {
            InfoBanner(
                text = stringResource(R.string.perform_no_audio),
                accent = MaterialTheme.colorScheme.error
            )
        }

        SfzCard(
            onClick = if (!demoBusy && !loading) onInstallDemo else null,
            padding = androidx.compose.foundation.layout.PaddingValues(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .background(
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.13f),
                            RoundedCornerShape(15.dp)
                        )
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.24f),
                            RoundedCornerShape(15.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.perform_demo),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = stringResource(R.string.demo_instrument_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(10.dp))
                if (demoBusy || loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        SfzCard(padding = androidx.compose.foundation.layout.PaddingValues(18.dp)) {
            Text(
                text = stringResource(R.string.library_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = stringResource(R.string.library_empty_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            TextButton(
                onClick = onOpenLibrary,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
            ) {
                Text(stringResource(R.string.action_open_library))
            }
        }
    }
}

@Composable
private fun InstrumentCard(
    current: CurrentInstrument,
    status: EngineStatus,
    viewModel: PlayerViewModel,
    loading: Boolean,
    loadProgress: Float,
    onReload: () -> Unit,
    onOpenLibrary: () -> Unit,
    onShowInfo: () -> Unit,
    onShowWarnings: () -> Unit,
    presets: List<com.astrako.sfzplayer.model.Sf2Preset>,
    selectedPreset: Int,
    onChoosePreset: () -> Unit
) {
    SfzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)
                            )
                        ),
                        RoundedCornerShape(17.dp)
                    )
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                        RoundedCornerShape(17.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(25.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = current.displayName,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append(current.format.ifBlank { "—" })
                        if (current.fileSize > 0L) {
                            append(" · ")
                            append(formatBytes(current.fileSize))
                        }
                        if (current.presetName.isNotBlank()) {
                            append(" · ")
                            append(current.presetName)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = current.sfzFile,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(4.dp))
            StatusChip(text = stringResource(R.string.perform_loaded))
            IconButton(onClick = onShowInfo) {
                Icon(
                    Icons.Rounded.Info,
                    contentDescription = stringResource(R.string.instrument_info_open),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        if (loading) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { loadProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = stringResource(R.string.perform_loading_instrument),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Metric(
                value = current.regions.toString(),
                label = stringResource(R.string.label_regions),
                modifier = Modifier.weight(1f)
            )
            Metric(
                value = current.samples.toString(),
                label = stringResource(R.string.label_samples),
                modifier = Modifier.weight(1f)
            )
            Metric(
                value = status.latencyLabel,
                label = stringResource(R.string.status_low_latency),
                accent = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1.1f)
            )
            ActiveVoicesMetric(
                viewModel = viewModel,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onReload,
                enabled = !loading,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 12.dp,
                    vertical = 8.dp
                )
            ) {
                Icon(
                    Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_reload))
            }
            OutlinedButton(
                onClick = onOpenLibrary,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 12.dp,
                    vertical = 8.dp
                )
            ) {
                Icon(
                    Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_library))
            }
            Spacer(Modifier.weight(1f))
            if (current.warnings.isNotEmpty()) {
                Surface(
                    onClick = onShowWarnings,
                    shape = RoundedCornerShape(100.dp),
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.11f),
                    contentColor = MaterialTheme.colorScheme.secondary,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = stringResource(
                                R.string.perform_warnings,
                                current.warnings.size
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
        if (presets.size > 1) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onChoosePreset,
                enabled = !loading,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 12.dp,
                    vertical = 8.dp
                )
            ) {
                Icon(
                    Icons.Rounded.Bookmarks,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.sf2_preset_button),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = presets.getOrNull(selectedPreset)?.name
                            ?: stringResource(R.string.sf2_preset_choose),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SignalCard(
    viewModel: PlayerViewModel,
    status: EngineStatus,
    onShowWarnings: () -> Unit,
    warnings: Int
) {
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    SfzCard {
        CardHeader(
            title = stringResource(R.string.perform_scope),
            subtitle = if (telemetry.running) {
                stringResource(R.string.perform_scope_hint)
            } else {
                stringResource(R.string.engine_offline)
            },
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
                    text = status.audioApi.ifBlank { "Audio" },
                    accent = MaterialTheme.colorScheme.primary,
                    dot = status.running
                )
            }
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 112.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(112.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f)
                    )
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        RoundedCornerShape(14.dp)
                    )
            ) {
                WaveformScope(
                    waveform = telemetry.waveform,
                    running = telemetry.running,
                    modifier = Modifier.fillMaxSize(),
                    accent = MaterialTheme.colorScheme.primary
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MeterColumn(
                    label = "L",
                    level = telemetry.meterLeft,
                    modifier = Modifier.height(112.dp)
                )
                MeterColumn(
                    label = "R",
                    level = telemetry.meterRight,
                    modifier = Modifier.height(112.dp)
                )
            }
        }
        Spacer(Modifier.height(13.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Metric(
                value = if (status.sampleRate > 0) String.format("%.1f kHz", status.sampleRate / 1000f) else "—",
                label = stringResource(R.string.settings_sample_rate),
                modifier = Modifier.weight(1f)
            )
            Metric(
                value = if (status.bufferFrames > 0) "${status.bufferFrames}" else "—",
                label = stringResource(R.string.settings_buffer),
                modifier = Modifier.weight(1f)
            )
            Metric(
                value = status.xRuns.toString(),
                label = stringResource(R.string.label_dropouts),
                accent = if (status.xRuns > 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (warnings > 0) {
                TextButton(
                    onClick = onShowWarnings,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                ) {
                    Text(
                        text = stringResource(R.string.perform_warnings, warnings),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val truePeak = maxOf(telemetry.truePeakLeft, telemetry.truePeakRight)
            Metric(
                value = if (truePeak > 0f) {
                    String.format("%.1f dBTP", 20f * log10(truePeak))
                } else {
                    "—"
                },
                label = stringResource(R.string.label_true_peak),
                modifier = Modifier.weight(1f)
            )
            Metric(
                value = if (telemetry.running) {
                    String.format("%.1f LUFS", telemetry.lufs)
                } else {
                    "—"
                },
                label = stringResource(R.string.label_lufs),
                modifier = Modifier.weight(1f)
            )
            Metric(
                value = telemetry.activeVoices.toString(),
                label = stringResource(R.string.label_voices),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun MeterColumn(label: String, level: Float, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LevelMeter(
            level = level,
            modifier = Modifier
                .width(8.dp)
                .weight(1f),
            accent = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "${(level.coerceIn(0f, 1f) * 100).toInt()}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        )
    }
}

private data class QuickEffect(
    val key: String,
    val titleRes: Int,
    val enabled: Boolean,
    val detail: String,
    val accent: Color,
    val icon: @Composable () -> Unit
)

@Composable
private fun QuickEffectsCard(
    effects: EffectsState,
    onToggle: (String) -> Unit,
    onOpenEffects: () -> Unit
) {
    val items = listOf(
        QuickEffect(
            key = Fx.FilterEnabled,
            titleRes = R.string.effects_filter,
            enabled = effects.filterEnabled,
            detail = stringResource(R.string.param_mix) + " " + formatPercent(effects.filterMix),
            accent = FilterAccent,
            icon = { Icon(Icons.Rounded.FilterAlt, null, tint = FilterAccent, modifier = Modifier.size(17.dp)) }
        ),
        QuickEffect(
            key = Fx.DriveEnabled,
            titleRes = R.string.effects_drive,
            enabled = effects.driveEnabled,
            detail = stringResource(R.string.param_mix) + " " + formatPercent(effects.driveMix),
            accent = DriveAccent,
            icon = { Icon(Icons.Rounded.Bolt, null, tint = DriveAccent, modifier = Modifier.size(17.dp)) }
        ),
        QuickEffect(
            key = Fx.LoFiEnabled,
            titleRes = R.string.effects_lofi,
            enabled = effects.lofiEnabled,
            detail = stringResource(R.string.param_mix) + " " + formatPercent(effects.lofiMix),
            accent = LoFiAccent,
            icon = { Icon(Icons.Rounded.Grain, null, tint = LoFiAccent, modifier = Modifier.size(17.dp)) }
        ),
        QuickEffect(
            key = Fx.CompressorEnabled,
            titleRes = R.string.effects_compressor,
            enabled = effects.compressorEnabled,
            detail = formatDb(effects.compressorThresholdDb) + " · " + formatRatio(effects.compressorRatio),
            accent = CompressorAccent,
            icon = { Icon(Icons.Rounded.Compress, null, tint = CompressorAccent, modifier = Modifier.size(17.dp)) }
        ),
        QuickEffect(
            key = Fx.LimiterEnabled,
            titleRes = R.string.effects_limiter,
            enabled = effects.limiterEnabled,
            detail = formatDb(effects.limiterCeilingDb),
            accent = LimiterAccent,
            icon = { Icon(Icons.Rounded.Shield, null, tint = LimiterAccent, modifier = Modifier.size(17.dp)) }
        ),
        QuickEffect(
            key = Fx.TremoloEnabled,
            titleRes = R.string.effects_tremolo,
            enabled = effects.tremoloEnabled,
            detail = stringResource(R.string.param_mix) + " " + formatPercent(effects.tremoloDepth),
            accent = TremoloAccent,
            icon = { Icon(Icons.Rounded.Animation, null, tint = TremoloAccent, modifier = Modifier.size(17.dp)) }
        ),
        QuickEffect(
            key = Fx.ChorusEnabled,
            titleRes = R.string.effects_chorus,
            enabled = effects.chorusEnabled,
            detail = stringResource(R.string.param_mix) + " " + formatPercent(effects.chorusMix),
            accent = ChorusAccent,
            icon = { Icon(Icons.Rounded.AutoAwesome, null, tint = ChorusAccent, modifier = Modifier.size(17.dp)) }
        ),
        QuickEffect(
            key = Fx.DelayEnabled,
            titleRes = R.string.effects_delay,
            enabled = effects.delayEnabled,
            detail = stringResource(R.string.param_mix) + " " + formatPercent(effects.delayMix),
            accent = DelayAccent,
            icon = { Icon(Icons.Rounded.AvTimer, null, tint = DelayAccent, modifier = Modifier.size(17.dp)) }
        ),
        QuickEffect(
            key = Fx.ReverbEnabled,
            titleRes = R.string.effects_reverb,
            enabled = effects.reverbEnabled,
            detail = stringResource(R.string.param_mix) + " " + formatPercent(effects.reverbMix),
            accent = ReverbAccent,
            icon = { Icon(Icons.Rounded.GraphicEq, null, tint = ReverbAccent, modifier = Modifier.size(17.dp)) }
        )
    )
    SfzCard {
        CardHeader(
            title = stringResource(R.string.perform_quick_effects),
            subtitle = stringResource(R.string.effects_chain_caption),
            icon = {
                Icon(
                    Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailing = {
                TextButton(
                    onClick = onOpenEffects,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 6.dp,
                        vertical = 2.dp
                    )
                ) {
                    Text(
                        text = stringResource(R.string.perform_open_effects),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        )
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.chunked(2).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { item ->
                        QuickEffectTile(
                            item = item,
                            modifier = Modifier.weight(1f),
                            onClick = { onToggle(item.key) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickEffectTile(
    item: QuickEffect,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val activeColor = if (item.enabled) item.accent else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        modifier = modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (item.enabled) {
            item.accent.copy(alpha = 0.1f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f)
        },
        contentColor = if (item.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (item.enabled) item.accent.copy(alpha = 0.28f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(activeColor.copy(alpha = 0.12f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center
            ) {
                item.icon()
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(item.titleRes),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (item.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = if (item.enabled) item.detail else stringResource(R.string.label_off),
                    style = MaterialTheme.typography.labelSmall,
                    color = activeColor.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                Modifier
                    .size(7.dp)
                    .background(
                        if (item.enabled) item.accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                        RoundedCornerShape(50)
                    )
            )
        }
    }
}

@Composable
private fun FooterHint(instrumentCount: Int, onOpenLibrary: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f),
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onOpenLibrary)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            Icons.Rounded.GraphicEq,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = stringResource(R.string.perform_latency_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        if (instrumentCount > 1) {
            Text(
                text = pluralStringResource(R.plurals.library_count, instrumentCount, instrumentCount),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

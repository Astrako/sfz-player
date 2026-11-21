package com.astrako.sfzplayer.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrako.sfzplayer.BuildConfig
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.audio.AudioCapabilities
import com.astrako.sfzplayer.audio.AudioOutputRoute
import com.astrako.sfzplayer.audio.AudioRouteKind
import com.astrako.sfzplayer.model.EngineStatus
import com.astrako.sfzplayer.model.formatPercent
import com.astrako.sfzplayer.player.PlayerViewModel
import com.astrako.sfzplayer.settings.AppSettings
import com.astrako.sfzplayer.settings.CustomThemeColors
import com.astrako.sfzplayer.settings.DefaultDashboardCards
import com.astrako.sfzplayer.settings.KeyboardSkin
import com.astrako.sfzplayer.settings.SavedTheme
import com.astrako.sfzplayer.settings.ThemeMode
import com.astrako.sfzplayer.settings.ThemeVariant
import com.astrako.sfzplayer.settings.UiDensity
import com.astrako.sfzplayer.settings.UiFontFamily
import com.astrako.sfzplayer.settings.UiMode
import com.astrako.sfzplayer.ui.components.CardHeader
import com.astrako.sfzplayer.ui.components.ConfirmDialog
import com.astrako.sfzplayer.ui.components.DotDivider
import com.astrako.sfzplayer.ui.components.InstrumentInfoDialog
import com.astrako.sfzplayer.ui.components.LoadReportDialog
import com.astrako.sfzplayer.ui.components.NameDialog
import com.astrako.sfzplayer.ui.components.PillSelector
import com.astrako.sfzplayer.ui.components.SfzCard
import com.astrako.sfzplayer.ui.components.StatusChip
import com.astrako.sfzplayer.ui.components.ToggleRow
import kotlin.math.roundToInt

private fun settingsMatches(query: String, keywords: String): Boolean {
    val tokens = query.trim().split(' ').filter { it.isNotBlank() }
    return tokens.isEmpty() || tokens.all { keywords.contains(it, ignoreCase = true) }
}

@Composable
fun SettingsScreen(
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val status by viewModel.engineStatus.collectAsStateWithLifecycle()
    val current by viewModel.currentInstrument.collectAsStateWithLifecycle()
    val secondary by viewModel.secondaryEntry.collectAsStateWithLifecycle()
    val instruments by viewModel.instruments.collectAsStateWithLifecycle()
    val audioCapabilities by viewModel.audioCapabilities.collectAsStateWithLifecycle()
    val savedThemes by viewModel.savedThemes.collectAsStateWithLifecycle()
    var search by remember { mutableStateOf("") }
    var resetDialog by remember { mutableStateOf(false) }
    var reportDialog by remember { mutableStateOf(false) }
    var showSecondaryPicker by remember { mutableStateOf(false) }
    var saveThemeDialog by remember { mutableStateOf(false) }
    var themeToDelete by remember { mutableStateOf<SavedTheme?>(null) }
    val importThemes = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importThemes) }
    val exportThemes = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(viewModel::exportThemes) }
    val importBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importBackup) }
    val exportBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(viewModel::exportBackup) }

    if (resetDialog) {
        ConfirmDialog(
            title = stringResource(R.string.settings_reset_title),
            body = stringResource(R.string.settings_reset_body),
            confirmLabel = stringResource(R.string.action_reset),
            destructive = true,
            onConfirm = { viewModel.resetSettings() },
            onDismiss = { resetDialog = false }
        )
    }
    if (reportDialog) {
        val instrument = current
        if (instrument != null) {
            InstrumentInfoDialog(
                current = instrument,
                onDismiss = { reportDialog = false }
            )
        } else {
            LoadReportDialog(
                warnings = emptyList(),
                onDismiss = { reportDialog = false }
            )
        }
    }
    if (showSecondaryPicker) {
        SecondaryInstrumentDialog(
            instruments = instruments,
            selectedId = secondary?.id,
            onSelect = {
                viewModel.setSecondaryInstrument(it)
                showSecondaryPicker = false
            },
            onClear = {
                viewModel.setSecondaryInstrument(null)
                showSecondaryPicker = false
            },
            onDismiss = { showSecondaryPicker = false }
        )
    }
    if (saveThemeDialog) {
        NameDialog(
            title = stringResource(R.string.settings_theme_save),
            label = stringResource(R.string.settings_theme_name),
            placeholder = stringResource(R.string.settings_theme_name),
            initialValue = "",
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = {
                viewModel.saveCustomTheme(it, settings.customTheme)
                saveThemeDialog = false
            },
            onDismiss = { saveThemeDialog = false }
        )
    }
    themeToDelete?.let { theme ->
        ConfirmDialog(
            title = stringResource(R.string.settings_theme_delete),
            body = theme.name,
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                viewModel.deleteSavedTheme(theme)
                themeToDelete = null
            },
            onDismiss = { themeToDelete = null }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back)
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            singleLine = true,
            placeholder = { Text(stringResource(R.string.settings_search_hint)) },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null)
            },
            trailingIcon = if (search.isNotEmpty()) {
                {
                    IconButton(onClick = { search = "" }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_clear)
                        )
                    }
                }
            } else {
                null
            }
        )
        val visible = listOf(
            "audio sample rate buffer latency focus background sonido muestreo latencia fondo enfoque",
            "performance polyphony layers split transpose mode rendimiento polifonía capas transponer modo",
            "theme color appearance dynamic screen tema color apariencia pantalla",
            "interface density font typography interfaz densidad fuente tipografía",
            "keyboard skin zoom labels octave teclado etiquetas octava",
            "arpeggiator arp swing probability gate latch pattern arpegiador probabilidad patrón",
            "dashboard cards panel panel tarjetas",
            "backup restore import export copia restaurar importar exportar",
            "about version license developer acerca versión licencia desarrollador",
            "report diagnostics reset statistics informe diagnóstico restablecer estadísticas"
        ).any { settingsMatches(search, it) }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!visible) {
                Text(
                    text = stringResource(R.string.settings_search_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (settingsMatches(search, "audio sample rate buffer latency focus background sonido muestreo latencia fondo enfoque")) {
                AudioSettingsCard(
                    settings = settings,
                    status = status,
                    capabilities = audioCapabilities,
                    onSampleRate = viewModel::setSampleRate,
                    onBuffer = viewModel::setBufferFrames,
                    onRestart = viewModel::restartAudio,
                    onBackgroundAudio = viewModel::setBackgroundAudio,
                    onAudioFocus = viewModel::setAudioFocus,
                    onResetStats = viewModel::resetAudioStats
                )
            }
            if (settingsMatches(search, "performance polyphony layers split transpose mode rendimiento polifonía capas transponer modo")) {
                PerformanceCard(
                    settings = settings,
                    status = status,
                    secondaryEntry = secondary,
                    onPolyphony = viewModel::setPolyphony,
                    onMaxLayers = viewModel::setMaxLayersPerNote,
                    onMode = viewModel::setPerformanceMode,
                    onChooseSecondary = { showSecondaryPicker = true },
                    onSplit = viewModel::setSplitNote,
                    onPrimaryTranspose = viewModel::setPrimaryTranspose,
                    onSecondaryVolume = viewModel::setSecondaryVolume,
                    onSecondaryTranspose = viewModel::setSecondaryTranspose,
                    onPerInstrument = viewModel::setPerInstrumentSettings
                )
            }
            if (settingsMatches(search, "theme color appearance dynamic screen tema color apariencia pantalla")) {
                AppearanceCard(
                    settings = settings,
                    savedThemes = savedThemes,
                    onTheme = viewModel::setTheme,
                    onThemeVariant = viewModel::setThemeVariant,
                    onDynamicColor = viewModel::setDynamicColor,
                    onCustomTheme = viewModel::setCustomTheme,
                    onSaveTheme = { saveThemeDialog = true },
                    onApplyTheme = viewModel::applySavedTheme,
                    onDeleteTheme = { themeToDelete = it },
                    onImportThemes = { importThemes.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    onExportThemes = { exportThemes.launch("sfz-player-themes.json") },
                    onKeepScreenOn = viewModel::setKeepScreenOn
                )
            }
            if (settingsMatches(search, "interface density font typography interfaz densidad fuente tipografía")) {
                InterfaceCard(
                    settings = settings,
                    onUiMode = viewModel::setUiMode,
                    onDensity = viewModel::setUiDensity,
                    onFontScale = viewModel::setUiFontScale,
                    onFontFamily = viewModel::setUiFontFamily
                )
            }
            if (settingsMatches(search, "keyboard skin zoom labels octave teclado etiquetas octava")) {
                KeyboardSettingsCard(
                    settings = settings,
                    onSkin = viewModel::setKeyboardSkin,
                    onFull88 = viewModel::setKeyboardFull88,
                    onNoteLabels = viewModel::setKeyboardNoteLabels,
                    onZoom = viewModel::setKeyboardZoom
                )
            }
            if (settingsMatches(search, "arpeggiator arp swing probability gate latch pattern arpegiador probabilidad patrón")) {
                ArpeggiatorCard(
                    settings = settings,
                    onEnabled = viewModel::setArpEnabled,
                    onRate = viewModel::setArpRate,
                    onPattern = viewModel::setArpPattern,
                    onGate = viewModel::setArpGate,
                    onSwing = viewModel::setArpSwing,
                    onProbability = viewModel::setArpProbability,
                    onSteps = viewModel::setArpSteps,
                    onLatch = viewModel::setKeyboardLatch
                )
            }
            if (settingsMatches(search, "dashboard cards panel panel tarjetas")) {
                DashboardSettingsCard(
                    settings = settings,
                    onCards = viewModel::setDashboardCards
                )
            }
            if (settingsMatches(search, "backup restore import export copia restaurar importar exportar")) {
                BackupSettingsCard(
                    onImport = { importBackup.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    onExport = { exportBackup.launch("sfz-player-backup.json") }
                )
            }
            if (settingsMatches(search, "about version license developer acerca versión licencia desarrollador")) {
                SfzCard {
                    CardHeader(
                        title = stringResource(R.string.settings_about),
                        subtitle = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                        icon = {
                            Icon(
                                Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.settings_about_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.settings_engine_info),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_licenses_body),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.settings_developer),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (settingsMatches(search, "report diagnostics reset statistics informe diagnóstico restablecer estadísticas")) {
                SettingsActionCard(
                    onShowReport = { reportDialog = true },
                    onReset = { resetDialog = true },
                    onExportDiagnostics = viewModel::exportDiagnostics,
                    hasReport = current != null
                )            }

            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun AudioSettingsCard(
    settings: AppSettings,
    status: EngineStatus,
    capabilities: AudioCapabilities,
    onSampleRate: (Int) -> Unit,
    onBuffer: (Int) -> Unit,
    onRestart: () -> Unit,
    onBackgroundAudio: (Boolean) -> Unit,
    onAudioFocus: (Boolean) -> Unit,
    onResetStats: () -> Unit
) {
    val supportedRates = capabilities.supportedSampleRates.ifEmpty { listOf(44100, 48000) }
    val rateValues = listOf(0) + supportedRates
    val rateLabels = listOf(stringResource(R.string.settings_auto)) +
        supportedRates.map(::sampleRateLabel)
    val bufferValues = listOf(-1, 0, 64, 128, 256)
    val bufferLabels = listOf(
        stringResource(R.string.settings_buffer_minimum),
        stringResource(R.string.settings_auto),
        "64",
        "128",
        "256"
    )
    SfzCard {
        CardHeader(
            title = stringResource(R.string.settings_audio),
            subtitle = stringResource(R.string.settings_audio_desc),
            icon = {
                Icon(
                    Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.settings_audio_output),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = audioRouteLabel(capabilities.activeRoute),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (capabilities.hasUsb) {
                StatusChip(text = stringResource(R.string.settings_audio_usb))
            }
            if (capabilities.maxSampleRate > 0) {
                StatusChip(
                    text = stringResource(
                        R.string.settings_audio_output_max,
                        sampleRateLabel(capabilities.maxSampleRate)
                    ),
                    accent = MaterialTheme.colorScheme.tertiary,
                    dot = false
                )
            }
        }
        capabilities.activeRoute?.bitDepthLabel?.takeIf { it.isNotBlank() }?.let { bits ->
            Spacer(Modifier.height(4.dp))
            Text(
                text = bits,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(
                R.string.settings_audio_output_rates,
                supportedRates.joinToString(" · ", transform = ::sampleRateLabel)
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_audio_output_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.settings_sample_rate),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(8.dp))
        SampleRateSelector(
            values = rateValues,
            labels = rateLabels,
            selectedValue = settings.sampleRate,
            onSelected = onSampleRate
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.settings_buffer),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(8.dp))
        PillSelector(
            options = bufferLabels,
            selectedIndex = bufferValues.indexOf(settings.bufferFrames).coerceAtLeast(0),
            onSelected = { onBuffer(bufferValues[it]) },
            accent = MaterialTheme.colorScheme.tertiary
        )
        Spacer(Modifier.height(16.dp))
        DotDivider()
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.settings_audio_status),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip(
                text = if (status.sampleRate > 0) {
                    stringResource(R.string.status_sample_rate, status.sampleRate)
                } else {
                    "—"
                },
                accent = MaterialTheme.colorScheme.primary
            )
            StatusChip(
                text = if (status.bufferFrames > 0) {
                    stringResource(R.string.settings_frames, status.bufferFrames)
                } else {
                    "—"
                },
                accent = MaterialTheme.colorScheme.tertiary
            )
            StatusChip(
                text = status.latencyLabel,
                accent = MaterialTheme.colorScheme.secondary,
                dot = false
            )
        }
        if (status.bufferFrames > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "${status.audioApi} · ${status.framesPerBurst} frames/burst",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.settings_latency_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(
                R.string.settings_stats,
                status.xRuns,
                status.callbackP99Us / 1000.0,
                status.callbackMaxUs / 1000.0
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = stringResource(
                R.string.settings_stats_detail,
                status.sharingMode.ifBlank { "—" },
                if (status.performanceHint) stringResource(R.string.label_on)
                else stringResource(R.string.label_off),
                status.audioApi.ifBlank { "—" }
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = onResetStats, contentPadding = PaddingValues(0.dp)) {
            Text(stringResource(R.string.settings_stats_reset))
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onRestart, modifier = Modifier.fillMaxWidth()) {
            Icon(
                Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.settings_audio_restart))
        }
        Spacer(Modifier.height(10.dp))
        ToggleRow(
            title = stringResource(R.string.settings_audio_focus),
            subtitle = stringResource(R.string.settings_audio_focus_desc),
            checked = settings.audioFocus,
            onCheckedChange = onAudioFocus
        )
        ToggleRow(
            title = stringResource(R.string.settings_background_audio),
            subtitle = stringResource(R.string.settings_background_audio_desc),
            checked = settings.backgroundAudio,
            onCheckedChange = onBackgroundAudio
        )
    }
}

private fun sampleRateLabel(rate: Int): String {
    if (rate <= 0) return "—"
    val whole = rate / 1000
    val fraction = (rate % 1000) / 100
    return if (fraction == 0) "$whole kHz" else "$whole.$fraction kHz"
}

@Composable
private fun audioRouteLabel(route: AudioOutputRoute?): String {
    if (route == null) return stringResource(R.string.settings_audio_route_other)
    if (route.kind == AudioRouteKind.Usb ||
        route.kind == AudioRouteKind.Bluetooth
    ) {
        route.productName?.takeIf { it.isNotBlank() }?.let { return it }
    }
    return when (route.kind) {
        AudioRouteKind.Speaker -> stringResource(R.string.settings_audio_route_speaker)
        AudioRouteKind.Earpiece -> stringResource(R.string.settings_audio_route_earpiece)
        AudioRouteKind.WiredHeadphones -> stringResource(R.string.settings_audio_route_wired_headphones)
        AudioRouteKind.WiredHeadset -> stringResource(R.string.settings_audio_route_wired_headset)
        AudioRouteKind.Usb -> stringResource(R.string.settings_audio_usb)
        AudioRouteKind.Bluetooth -> stringResource(R.string.settings_audio_route_bluetooth)
        AudioRouteKind.Hdmi -> stringResource(R.string.settings_audio_route_hdmi)
        AudioRouteKind.Dock -> stringResource(R.string.settings_audio_route_dock)
        AudioRouteKind.Line -> stringResource(R.string.settings_audio_route_line)
        AudioRouteKind.Other -> stringResource(R.string.settings_audio_route_other)
    }
}

@Composable
private fun PerformanceCard(
    settings: AppSettings,
    status: EngineStatus,
    secondaryEntry: com.astrako.sfzplayer.library.InstrumentEntry?,
    onPolyphony: (Int) -> Unit,
    onMaxLayers: (Int) -> Unit,
    onMode: (Int) -> Unit,
    onChooseSecondary: () -> Unit,
    onSplit: (Int) -> Unit,
    onPrimaryTranspose: (Int) -> Unit,
    onSecondaryVolume: (Float) -> Unit,
    onSecondaryTranspose: (Int) -> Unit,
    onPerInstrument: (Boolean) -> Unit
) {
    SfzCard {
        CardHeader(
            title = stringResource(R.string.settings_performance),
            subtitle = stringResource(R.string.perform_latency_desc),
            icon = {
                Icon(
                    Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.settings_performance_mode),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(8.dp))
        val modeLabels = listOf(
            stringResource(R.string.settings_mode_single),
            stringResource(R.string.settings_mode_layer),
            stringResource(R.string.settings_mode_split)
        )
        PillSelector(
            options = modeLabels,
            selectedIndex = settings.performanceMode.coerceIn(0, 2),
            onSelected = onMode,
            accent = MaterialTheme.colorScheme.primary
        )
        if (settings.performanceMode != 0) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.settings_secondary_instrument),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onChooseSecondary) {
                    Text(
                        text = secondaryEntry?.displayName
                            ?: stringResource(R.string.settings_secondary_none),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (settings.performanceMode == 2) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_split_point),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    StatusChip(
                        text = PlayerViewModel.noteName(settings.splitNote),
                        accent = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = settings.splitNote.toFloat(),
                    onValueChange = { onSplit(it.roundToInt()) },
                    valueRange = 21f..108f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.settings_secondary_volume),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                StatusChip(
                    text = String.format("%.1f dB", settings.secondaryVolumeDb),
                    accent = MaterialTheme.colorScheme.tertiary
                )
            }
            Slider(
                value = settings.secondaryVolumeDb,
                onValueChange = onSecondaryVolume,
                valueRange = -24f..12f,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.tertiary,
                    activeTrackColor = MaterialTheme.colorScheme.tertiary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.settings_secondary_transpose),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                StatusChip(
                    text = "${settings.secondaryTranspose} st",
                    accent = MaterialTheme.colorScheme.secondary
                )
            }
            Slider(
                value = settings.secondaryTranspose.toFloat(),
                onValueChange = { onSecondaryTranspose(it.roundToInt()) },
                valueRange = -24f..24f,
                steps = 47,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.secondary,
                    activeTrackColor = MaterialTheme.colorScheme.secondary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.settings_primary_transpose),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            StatusChip(
                text = "${settings.primaryTranspose} st",
                accent = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = settings.primaryTranspose.toFloat(),
            onValueChange = { onPrimaryTranspose(it.roundToInt()) },
            valueRange = -24f..24f,
            steps = 47,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        )
        ToggleRow(
            title = stringResource(R.string.settings_per_instrument),
            subtitle = stringResource(R.string.settings_per_instrument_desc),
            checked = settings.perInstrumentSettings,
            onCheckedChange = onPerInstrument
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.settings_polyphony),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            StatusChip(
                text = stringResource(R.string.settings_polyphony_value, settings.polyphony),
                accent = MaterialTheme.colorScheme.secondary
            )
        }
        Slider(
            value = settings.polyphony.toFloat(),
            onValueChange = { onPolyphony(it.roundToInt()) },
            valueRange = 8f..128f,
            steps = 60,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.secondary,
                activeTrackColor = MaterialTheme.colorScheme.secondary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        )
        Text(
            text = stringResource(R.string.settings_polyphony_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.settings_max_layers),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            StatusChip(
                text = stringResource(R.string.settings_max_layers_value, settings.maxLayersPerNote),
                accent = MaterialTheme.colorScheme.tertiary
            )
        }
        Slider(
            value = settings.maxLayersPerNote.toFloat(),
            onValueChange = { onMaxLayers(it.roundToInt()) },
            valueRange = 8f..128f,
            steps = 14,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.tertiary,
                activeTrackColor = MaterialTheme.colorScheme.tertiary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        )
        Text(
            text = stringResource(R.string.settings_max_layers_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (status.effectivePolyphony > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    R.string.settings_adaptive_limit,
                    status.effectivePolyphony,
                    status.dspLoad * 100f
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_engine_info),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AppearanceCard(
    settings: AppSettings,
    savedThemes: List<SavedTheme>,
    onTheme: (ThemeMode) -> Unit,
    onThemeVariant: (ThemeVariant) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onCustomTheme: (CustomThemeColors) -> Unit,
    onSaveTheme: () -> Unit,
    onApplyTheme: (SavedTheme) -> Unit,
    onDeleteTheme: (SavedTheme) -> Unit,
    onImportThemes: () -> Unit,
    onExportThemes: () -> Unit,
    onKeepScreenOn: (Boolean) -> Unit
) {
    SfzCard {
        CardHeader(
            title = stringResource(R.string.settings_appearance),
            subtitle = null,
            icon = {
                Icon(
                    Icons.Rounded.Palette,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp)
                )
            }
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.settings_theme),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(8.dp))
        ThemeSelector(
            selected = settings.theme,
            onSelected = onTheme
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.settings_theme_variant),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(6.dp))
        PillSelector(
            options = listOf(
                stringResource(R.string.settings_theme_variant_auto),
                stringResource(R.string.settings_theme_variant_light),
                stringResource(R.string.settings_theme_variant_dark)
            ),
            selectedIndex = settings.themeVariant.ordinal,
            onSelected = { onThemeVariant(ThemeVariant.entries[it]) },
            accent = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(8.dp))
        ToggleRow(
            title = stringResource(R.string.settings_dynamic_color),
            subtitle = stringResource(R.string.settings_dynamic_color_desc),
            checked = settings.dynamicColor,
            onCheckedChange = onDynamicColor
        )
        Spacer(Modifier.height(10.dp))
        ThemePreview()
        if (settings.theme == ThemeMode.Custom) {
            Spacer(Modifier.height(14.dp))
            CustomThemeEditor(
                colors = settings.customTheme,
                onColors = onCustomTheme
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onSaveTheme) {
                    Text(stringResource(R.string.settings_theme_save))
                }
                OutlinedButton(onClick = onImportThemes) {
                    Text(stringResource(R.string.settings_theme_import))
                }
                OutlinedButton(onClick = onExportThemes) {
                    Text(stringResource(R.string.settings_theme_export))
                }
            }
        }
        if (savedThemes.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.settings_theme_saved_themes),
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                savedThemes.forEach { theme ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .background(Color(theme.colors.primary), CircleShape)
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = theme.name,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        TextButton(onClick = { onApplyTheme(theme) }) {
                            Text(stringResource(R.string.settings_theme_apply))
                        }
                        IconButton(
                            onClick = { onDeleteTheme(theme) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.settings_theme_delete),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        ToggleRow(
            title = stringResource(R.string.settings_keep_screen_on),
            subtitle = stringResource(R.string.settings_keep_screen_on_desc),
            checked = settings.keepScreenOn,
            onCheckedChange = onKeepScreenOn
        )
    }
}

@Composable
private fun ThemePreview() {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.settings_theme_preview),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                listOf(
                    MaterialTheme.colorScheme.primary,
                    MaterialTheme.colorScheme.secondary,
                    MaterialTheme.colorScheme.tertiary
                ).forEach { color ->
                    Box(
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(14.dp)
                            .background(color, CircleShape)
                    )
                }
            }
            Text(
                text = "Aa  SFZ Player",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(9) { index ->
                    Box(
                        modifier = Modifier
                            .height(28.dp)
                            .weight(if (index == 4) 1.4f else 1f)
                            .background(
                                if (index == 4) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                RoundedCornerShape(5.dp)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun InterfaceCard(
    settings: AppSettings,
    onUiMode: (UiMode) -> Unit,
    onDensity: (UiDensity) -> Unit,
    onFontScale: (Float) -> Unit,
    onFontFamily: (UiFontFamily) -> Unit
) {
    SfzCard {
        CardHeader(
            title = stringResource(R.string.settings_interface),
            subtitle = stringResource(R.string.settings_ui_mode_desc),
            icon = {
                Icon(
                    Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.settings_ui_mode),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(6.dp))
        PillSelector(
            options = listOf(
                stringResource(R.string.settings_ui_mode_studio),
                stringResource(R.string.settings_ui_mode_live)
            ),
            selectedIndex = settings.uiMode.ordinal,
            onSelected = { onUiMode(UiMode.entries[it]) },
            accent = MaterialTheme.colorScheme.secondary
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.settings_ui_density),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(6.dp))
        PillSelector(
            options = listOf(
                stringResource(R.string.settings_ui_density_compact),
                stringResource(R.string.settings_ui_density_comfortable),
                stringResource(R.string.settings_ui_density_spacious)
            ),
            selectedIndex = settings.uiDensity.ordinal,
            onSelected = { onDensity(UiDensity.entries[it]) },
            accent = MaterialTheme.colorScheme.secondary
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.settings_font_scale),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            StatusChip(
                text = "${(settings.uiFontScale * 100).roundToInt()}%",
                accent = MaterialTheme.colorScheme.secondary
            )
        }
        Slider(
            value = settings.uiFontScale,
            onValueChange = onFontScale,
            valueRange = 0.8f..1.4f,
            steps = 5,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.secondary,
                activeTrackColor = MaterialTheme.colorScheme.secondary
            )
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.settings_font_family),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(6.dp))
        PillSelector(
            options = listOf(
                stringResource(R.string.settings_font_family_sans),
                stringResource(R.string.settings_font_family_serif),
                stringResource(R.string.settings_font_family_mono)
            ),
            selectedIndex = settings.uiFontFamily.ordinal,
            onSelected = { onFontFamily(UiFontFamily.entries[it]) },
            accent = MaterialTheme.colorScheme.secondary
        )
    }
}

@Composable
private fun KeyboardSettingsCard(
    settings: AppSettings,
    onSkin: (KeyboardSkin) -> Unit,
    onFull88: (Boolean) -> Unit,
    onNoteLabels: (Boolean) -> Unit,
    onZoom: (Float) -> Unit
) {
    SfzCard {
        CardHeader(
            title = stringResource(R.string.settings_keyboard_section),
            subtitle = stringResource(R.string.keyboard_velocity_desc),
            icon = {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.settings_keyboard_skin),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(6.dp))
        PillSelector(
            options = listOf(
                stringResource(R.string.settings_keyboard_skin_classic),
                stringResource(R.string.settings_keyboard_skin_ivory),
                stringResource(R.string.settings_keyboard_skin_wood),
                stringResource(R.string.settings_keyboard_skin_neon),
                stringResource(R.string.settings_keyboard_skin_minimal)
            ),
            selectedIndex = settings.keyboardSkin.ordinal,
            onSelected = { onSkin(KeyboardSkin.entries[it]) },
            accent = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.settings_keyboard_width),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            StatusChip(
                text = "${(settings.keyboardZoom * 100).roundToInt()}%",
                accent = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = settings.keyboardZoom,
            onValueChange = onZoom,
            valueRange = 0.75f..2f,
            steps = 4,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary
            )
        )
        Text(
            text = stringResource(R.string.settings_keyboard_width_desc),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ToggleRow(
            title = stringResource(R.string.settings_keyboard_full_88),
            subtitle = stringResource(R.string.settings_keyboard_full_88_desc),
            checked = settings.keyboardFull88,
            onCheckedChange = onFull88
        )
        ToggleRow(
            title = stringResource(R.string.settings_keyboard_note_labels),
            subtitle = stringResource(R.string.settings_keyboard_note_labels_desc),
            checked = settings.keyboardNoteLabels,
            onCheckedChange = onNoteLabels
        )
    }
}

@Composable
private fun ArpeggiatorCard(
    settings: AppSettings,
    onEnabled: (Boolean) -> Unit,
    onRate: (Int) -> Unit,
    onPattern: (Int) -> Unit,
    onGate: (Float) -> Unit,
    onSwing: (Float) -> Unit,
    onProbability: (Float) -> Unit,
    onSteps: (Int) -> Unit,
    onLatch: (Boolean) -> Unit
) {
    SfzCard {
        CardHeader(
            title = stringResource(R.string.settings_arp),
            subtitle = stringResource(R.string.settings_arp_desc),
            icon = {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp)
                )
            }
        )
        Spacer(Modifier.height(12.dp))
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

@Composable
private fun BackupSettingsCard(
    onImport: () -> Unit,
    onExport: () -> Unit
) {
    SfzCard {
        CardHeader(
            title = stringResource(R.string.settings_backup),
            subtitle = stringResource(R.string.settings_backup_desc),
            icon = {
                Icon(
                    Icons.Rounded.Backup,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onImport) {
                Text(stringResource(R.string.settings_backup_import))
            }
            OutlinedButton(onClick = onExport) {
                Text(stringResource(R.string.settings_backup_export))
            }
        }
    }
}

@Composable
private fun DashboardSettingsCard(
    settings: AppSettings,
    onCards: (List<String>) -> Unit
) {
    val labels = mapOf(
        "instrument" to R.string.settings_dashboard_instrument,
        "quick_effects" to R.string.settings_dashboard_quick_effects,
        "master" to R.string.settings_dashboard_master,
        "signal" to R.string.settings_dashboard_signal,
        "footer" to R.string.settings_dashboard_footer
    )
    val ordered = settings.dashboardCards + DefaultDashboardCards.filterNot {
        it in settings.dashboardCards
    }
    SfzCard {
        CardHeader(
            title = stringResource(R.string.settings_dashboard),
            subtitle = stringResource(R.string.settings_dashboard_desc),
            icon = {
                Icon(
                    Icons.Rounded.GridView,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailing = {
                TextButton(onClick = { onCards(DefaultDashboardCards) }) {
                    Text(stringResource(R.string.settings_dashboard_reset))
                }
            }
        )
        Spacer(Modifier.height(10.dp))
        ordered.forEach { id ->
            val enabled = id in settings.dashboardCards
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(labels[id] ?: R.string.settings_dashboard),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                if (enabled) {
                    val index = settings.dashboardCards.indexOf(id)
                    IconButton(
                        onClick = {
                            if (index > 0) {
                                val list = settings.dashboardCards.toMutableList()
                                val item = list.removeAt(index)
                                list.add(index - 1, item)
                                onCards(list)
                            }
                        },
                        enabled = index > 0,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowUp, null, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            if (index < settings.dashboardCards.lastIndex) {
                                val list = settings.dashboardCards.toMutableList()
                                val item = list.removeAt(index)
                                list.add(index + 1, item)
                                onCards(list)
                            }
                        },
                        enabled = index < settings.dashboardCards.lastIndex,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowDown, null, modifier = Modifier.size(18.dp))
                    }
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { checked ->
                        val list = settings.dashboardCards.toMutableList()
                        if (checked) list.add(id) else list.remove(id)
                        onCards(list)
                    }
                )
            }
        }
    }
}

private enum class CustomColorTarget(
    val labelRes: Int
) {
    Primary(R.string.settings_color_accent),
    Secondary(R.string.settings_color_secondary),
    Background(R.string.settings_color_background),
    Surface(R.string.settings_color_surface)
}

@Composable
private fun CustomThemeEditor(
    colors: CustomThemeColors,
    onColors: (CustomThemeColors) -> Unit
) {
    var editing by remember { mutableStateOf<CustomColorTarget?>(null) }
    editing?.let { target ->
        val initial = when (target) {
            CustomColorTarget.Primary -> colors.primary
            CustomColorTarget.Secondary -> colors.secondary
            CustomColorTarget.Background -> colors.background
            CustomColorTarget.Surface -> colors.surface
        }
        ColorPickerDialog(
            title = stringResource(R.string.settings_pick_color),
            initial = Color(initial),
            onConfirm = { picked ->
                val argb = picked.toArgb()
                onColors(
                    when (target) {
                        CustomColorTarget.Primary -> colors.copy(primary = argb)
                        CustomColorTarget.Secondary -> colors.copy(secondary = argb)
                        CustomColorTarget.Background -> colors.copy(background = argb)
                        CustomColorTarget.Surface -> colors.copy(surface = argb)
                    }
                )
                editing = null
            },
            onDismiss = { editing = null }
        )
    }

    Text(
        text = stringResource(R.string.settings_custom_colors),
        style = MaterialTheme.typography.titleSmall
    )
    Spacer(Modifier.height(8.dp))
    PillSelector(
        options = listOf(
            stringResource(R.string.settings_custom_dark),
            stringResource(R.string.settings_custom_light)
        ),
        selectedIndex = if (colors.dark) 0 else 1,
        onSelected = { index ->
            val light = index == 1
            if (light != !colors.dark) {
                onColors(
                    colors.copy(
                        dark = !light,
                        background = adjustForMode(colors.background, light),
                        surface = adjustForMode(colors.surface, light)
                    )
                )
            }
        },
        accent = Color(colors.primary)
    )
    Spacer(Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        CustomColorTarget.entries.forEach { target ->
            val value = when (target) {
                CustomColorTarget.Primary -> colors.primary
                CustomColorTarget.Secondary -> colors.secondary
                CustomColorTarget.Background -> colors.background
                CustomColorTarget.Surface -> colors.surface
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { editing = target }
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(Color(value), RoundedCornerShape(9.dp))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(9.dp)
                        )
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(target.labelRes),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = colorHex(value),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    Spacer(Modifier.height(4.dp))
    Text(
        text = stringResource(R.string.settings_custom_colors_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ColorPickerDialog(
    title: String,
    initial: Color,
    onConfirm: (Color) -> Unit,
    onDismiss: () -> Unit
) {
    val initialHsv = remember(initial) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) }
    }
    var hue by remember(initial) { mutableStateOf(initialHsv[0]) }
    var saturation by remember(initial) { mutableStateOf(initialHsv[1]) }
    var value by remember(initial) { mutableStateOf(initialHsv[2]) }
    val picked = Color(
        android.graphics.Color.HSVToColor(
            floatArrayOf(hue, saturation.coerceIn(0f, 1f), value.coerceIn(0f, 1f))
        )
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .background(picked, RoundedCornerShape(12.dp))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(12.dp)
                        )
                )
                Text(
                    text = stringResource(R.string.settings_color_hue),
                    style = MaterialTheme.typography.labelSmall
                )
                Slider(
                    value = hue,
                    onValueChange = { hue = it },
                    valueRange = 0f..360f
                )
                Text(
                    text = stringResource(R.string.settings_color_saturation),
                    style = MaterialTheme.typography.labelSmall
                )
                Slider(
                    value = saturation,
                    onValueChange = { saturation = it },
                    valueRange = 0f..1f
                )
                Text(
                    text = stringResource(R.string.settings_color_brightness),
                    style = MaterialTheme.typography.labelSmall
                )
                Slider(
                    value = value,
                    onValueChange = { value = it },
                    valueRange = 0f..1f
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        Color(0xFF78E0CB),
                        Color(0xFFFFB877),
                        Color(0xFFB7C3FF),
                        Color(0xFFFF8FA3),
                        Color(0xFF9ED4A4),
                        Color(0xFFFFD166),
                        Color(0xFF7FD1FF),
                        Color(0xFFD8A6FF)
                    ).forEach { preset ->
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .background(preset, RoundedCornerShape(8.dp))
                                .clickable {
                                    val hsv = FloatArray(3)
                                    android.graphics.Color.colorToHSV(preset.toArgb(), hsv)
                                    hue = hsv[0]
                                    saturation = hsv[1]
                                    value = hsv[2]
                                }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(picked) }) {
                Text(stringResource(R.string.action_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

private fun colorHex(argb: Int): String =
    String.format("#%06X", 0xFFFFFF and argb)

private fun adjustForMode(argb: Int, light: Boolean): Int {
    val color = Color(argb)
    val target = if (light) Color.White else Color.Black
    val amount = if (light) 0.88f else 0.86f
    return Color(
        red = color.red + (target.red - color.red) * amount,
        green = color.green + (target.green - color.green) * amount,
        blue = color.blue + (target.blue - color.blue) * amount,
        alpha = 1f
    ).toArgb()
}

@Composable
private fun SampleRateSelector(
    values: List<Int>,
    labels: List<String>,
    selectedValue: Int,
    onSelected: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        values.forEachIndexed { index, value ->
            val selected = value == selectedValue ||
                (value == 0 && selectedValue !in values)
            Surface(
                modifier = Modifier.clickable { onSelected(value) },
                shape = RoundedCornerShape(10.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f)
                },
                contentColor = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                border = BorderStroke(
                    1.dp,
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
            ) {
                Text(
                    text = labels[index],
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ThemeSelector(
    selected: ThemeMode,
    onSelected: (ThemeMode) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ThemeMode.entries.chunked(3).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                row.forEach { mode ->
                    ThemeChip(
                        mode = mode,
                        selected = mode == selected,
                        onClick = { onSelected(mode) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(3 - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ThemeChip(
    mode: ThemeMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = themeSwatch(mode)
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            accent.copy(alpha = 0.15f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f)
        },
        contentColor = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        border = BorderStroke(
            1.dp,
            if (selected) accent.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(accent, CircleShape)
            )
            Text(
                text = themeLabel(mode),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun themeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.System -> stringResource(R.string.settings_theme_system)
    ThemeMode.MaterialYou -> stringResource(R.string.settings_theme_material_you)
    ThemeMode.Dark -> stringResource(R.string.settings_theme_dark)
    ThemeMode.Light -> stringResource(R.string.settings_theme_light)
    ThemeMode.Midnight -> stringResource(R.string.settings_theme_midnight)
    ThemeMode.Nord -> stringResource(R.string.settings_theme_nord)
    ThemeMode.Sunset -> stringResource(R.string.settings_theme_sunset)
    ThemeMode.Ocean -> stringResource(R.string.settings_theme_ocean)
    ThemeMode.Forest -> stringResource(R.string.settings_theme_forest)
    ThemeMode.Neon -> stringResource(R.string.settings_theme_neon)
    ThemeMode.Sepia -> stringResource(R.string.settings_theme_sepia)
    ThemeMode.Ember -> stringResource(R.string.settings_theme_ember)
    ThemeMode.Twilight -> stringResource(R.string.settings_theme_twilight)
    ThemeMode.Blossom -> stringResource(R.string.settings_theme_blossom)
    ThemeMode.Sage -> stringResource(R.string.settings_theme_sage)
    ThemeMode.VintageAmp -> stringResource(R.string.settings_theme_vintage_amp)
    ThemeMode.StudioConsole -> stringResource(R.string.settings_theme_studio_console)
    ThemeMode.Synthwave -> stringResource(R.string.settings_theme_synthwave)
    ThemeMode.PaperScore -> stringResource(R.string.settings_theme_paper_score)
    ThemeMode.OledBlack -> stringResource(R.string.settings_theme_oled_black)
    ThemeMode.HighContrast -> stringResource(R.string.settings_theme_high_contrast)
    ThemeMode.Custom -> stringResource(R.string.settings_theme_custom)
}

private fun themeSwatch(mode: ThemeMode): Color = when (mode) {
    ThemeMode.System -> Color(0xFF7D8794)
    ThemeMode.MaterialYou -> Color(0xFF6750A4)
    ThemeMode.Dark -> Color(0xFF78E0CB)
    ThemeMode.Light -> Color(0xFF146C5F)
    ThemeMode.Midnight -> Color(0xFF8FCBFF)
    ThemeMode.Nord -> Color(0xFF3B6E8F)
    ThemeMode.Sunset -> Color(0xFFFFB877)
    ThemeMode.Ocean -> Color(0xFF6FE7E0)
    ThemeMode.Forest -> Color(0xFF2E6B4F)
    ThemeMode.Neon -> Color(0xFFFF6EC7)
    ThemeMode.Sepia -> Color(0xFF7A5230)
    ThemeMode.Ember -> Color(0xFFFF9E6D)
    ThemeMode.Twilight -> Color(0xFFB7A6FF)
    ThemeMode.Blossom -> Color(0xFFB2456E)
    ThemeMode.Sage -> Color(0xFF4C6B52)
    ThemeMode.VintageAmp -> Color(0xFFC97B32)
    ThemeMode.StudioConsole -> Color(0xFFFF5A5F)
    ThemeMode.Synthwave -> Color(0xFFFF5FD2)
    ThemeMode.PaperScore -> Color(0xFF7A2E3A)
    ThemeMode.OledBlack -> Color(0xFF7DF9FF)
    ThemeMode.HighContrast -> Color(0xFFFFEB3B)
    ThemeMode.Custom -> Color(0xFF9A8CFF)
}

@Composable
private fun SecondaryInstrumentDialog(
    instruments: List<com.astrako.sfzplayer.library.InstrumentEntry>,
    selectedId: String?,
    onSelect: (com.astrako.sfzplayer.library.InstrumentEntry) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_choose_instrument)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                TextButton(onClick = onClear) {
                    Text(stringResource(R.string.settings_secondary_none))
                }
                instruments.forEach { entry ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(entry) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (entry.id == selectedId) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        } else {
                            Color.Transparent
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = entry.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun SettingsActionCard(
    onShowReport: () -> Unit,
    onReset: () -> Unit,
    onExportDiagnostics: () -> Unit,
    hasReport: Boolean
) {
    SfzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.settings_show_load_report),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onShowReport) {
                Text(stringResource(R.string.action_load))
            }
        }
        Spacer(Modifier.height(4.dp))
        DotDivider()
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_diagnostics),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = stringResource(R.string.settings_diagnostics_desc),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onExportDiagnostics) {
                Text(stringResource(R.string.action_save))
            }
        }
        Spacer(Modifier.height(4.dp))
        DotDivider()
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Memory,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.settings_reset),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onReset) {
                Text(
                    text = stringResource(R.string.action_reset),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

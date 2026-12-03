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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!visible) item {
                Text(
                    text = stringResource(R.string.settings_search_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (settingsMatches(search, "audio sample rate buffer latency focus background sonido muestreo latencia fondo enfoque")) item {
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
            if (settingsMatches(search, "performance polyphony layers split transpose mode rendimiento polifonía capas transponer modo")) item {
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
            if (settingsMatches(search, "theme color appearance dynamic screen tema color apariencia pantalla")) item {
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
            if (settingsMatches(search, "interface density font typography interfaz densidad fuente tipografía")) item {
                InterfaceCard(
                    settings = settings,
                    onUiMode = viewModel::setUiMode,
                    onDensity = viewModel::setUiDensity,
                    onFontScale = viewModel::setUiFontScale,
                    onFontFamily = viewModel::setUiFontFamily
                )
            }
            if (settingsMatches(search, "keyboard skin zoom labels octave teclado etiquetas octava")) item {
                KeyboardSettingsCard(
                    settings = settings,
                    onSkin = viewModel::setKeyboardSkin,
                    onFull88 = viewModel::setKeyboardFull88,
                    onNoteLabels = viewModel::setKeyboardNoteLabels,
                    onZoom = viewModel::setKeyboardZoom
                )
            }
            if (settingsMatches(search, "arpeggiator arp swing probability gate latch pattern arpegiador probabilidad patrón")) item {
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
            if (settingsMatches(search, "dashboard cards panel panel tarjetas")) item {
                DashboardSettingsCard(
                    settings = settings,
                    onCards = viewModel::setDashboardCards
                )
            }
            if (settingsMatches(search, "backup restore import export copia restaurar importar exportar")) item {
                BackupSettingsCard(
                    onImport = { importBackup.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    onExport = { exportBackup.launch("sfz-player-backup.json") },
                    onOptimize = viewModel::optimizeLibrary
                )
            }
            if (settingsMatches(search, "about version license developer acerca versión licencia desarrollador")) item {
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
            if (settingsMatches(search, "report diagnostics reset statistics informe diagnóstico restablecer estadísticas")) item {
                SettingsActionCard(
                    onShowReport = { reportDialog = true },
                    onReset = { resetDialog = true },
                    onExportDiagnostics = viewModel::exportDiagnostics,
                    hasReport = current != null
                )            }

            item { Spacer(Modifier.height(18.dp)) }
        }
    }
}

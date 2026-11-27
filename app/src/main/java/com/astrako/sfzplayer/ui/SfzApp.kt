package com.astrako.sfzplayer.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.model.EngineStatus
import com.astrako.sfzplayer.model.Fx
import com.astrako.sfzplayer.player.PlayerViewModel
import com.astrako.sfzplayer.settings.UiMode
import com.astrako.sfzplayer.ui.components.ArpeggiatorSheet
import com.astrako.sfzplayer.ui.components.BrandMark
import com.astrako.sfzplayer.ui.components.ImportProgressDialog
import com.astrako.sfzplayer.ui.components.arpSummary
import com.astrako.sfzplayer.ui.components.KeyboardDock
import com.astrako.sfzplayer.ui.components.StatusChip
import com.astrako.sfzplayer.ui.screens.EffectsScreen
import com.astrako.sfzplayer.ui.screens.LibraryScreen
import com.astrako.sfzplayer.ui.screens.LiveScreen
import com.astrako.sfzplayer.ui.screens.MidiScreen
import com.astrako.sfzplayer.ui.screens.PerformScreen
import com.astrako.sfzplayer.ui.screens.PresetsScreen
import com.astrako.sfzplayer.ui.screens.SettingsScreen
import com.astrako.sfzplayer.ui.screens.StudioScreen
import kotlinx.coroutines.flow.collect

private enum class MainTab(val labelRes: Int, val icon: ImageVector) {
    Perform(R.string.nav_perform, Icons.Rounded.MusicNote),
    Studio(R.string.nav_studio, Icons.Rounded.Mic),
    Effects(R.string.nav_effects, Icons.Rounded.Tune),
    Midi(R.string.nav_midi, Icons.Rounded.Usb),
    Presets(R.string.nav_presets, Icons.Rounded.Bookmarks)
}

private enum class Overlay { Library, Settings }

@Composable
fun SfzApp(viewModel: PlayerViewModel) {
    val current by viewModel.currentInstrument.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val status by viewModel.engineStatus.collectAsStateWithLifecycle()
    val effects by viewModel.effects.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val sustain by viewModel.sustain.collectAsStateWithLifecycle()
    val octave by viewModel.octave.collectAsStateWithLifecycle()
    val keyboardVisible by viewModel.keyboardVisible.collectAsStateWithLifecycle()
    val connectedMidi by viewModel.connectedMidi.collectAsStateWithLifecycle()
    val midiActiveNotes by viewModel.midiActiveNotes.collectAsStateWithLifecycle()
    val currentChord by viewModel.currentChord.collectAsStateWithLifecycle()
    val currentKey by viewModel.currentKey.collectAsStateWithLifecycle()
    val chordProgression by viewModel.chordProgression.collectAsStateWithLifecycle()
    val presets by viewModel.presets.collectAsStateWithLifecycle()
    val activePresetId by viewModel.activePresetId.collectAsStateWithLifecycle()

    var tabName by rememberSaveable { mutableStateOf(MainTab.Perform.name) }
    var overlayName by rememberSaveable { mutableStateOf<String?>(null) }
    var showArpSheet by rememberSaveable { mutableStateOf(false) }
    val tab = runCatching { MainTab.valueOf(tabName) }.getOrDefault(MainTab.Perform)
    val overlay = overlayName?.let { runCatching { Overlay.valueOf(it) }.getOrNull() }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) viewModel.importFolder(uri) }
    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importUri(uri) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }
    BackHandler(enabled = overlay != null) { overlayName = null }

    fun openLibrary() { overlayName = Overlay.Library.name }
    fun openSettings() { overlayName = Overlay.Settings.name }
    fun pickFolder() {
        folderLauncher.launch(null)
    }
    fun pickFile() {
        fileLauncher.launch(
            arrayOf(
                "application/zip",
                "application/x-zip-compressed",
                "application/octet-stream",
                "audio/soundfont",
                "application/x-soundfont",
                "*/*"
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AppBackdrop()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            when (overlay) {
                Overlay.Library -> LibraryScreen(
                    viewModel = viewModel,
                    onBack = { overlayName = null },
                    onImportFolder = ::pickFolder,
                    onImportFile = ::pickFile,
                    onLoadEntry = {
                        viewModel.loadInstrument(it)
                        tabName = MainTab.Perform.name
                        overlayName = null
                    }
                )
                Overlay.Settings -> SettingsScreen(
                    viewModel = viewModel,
                    onBack = { overlayName = null }
                )
                null -> if (settings.uiMode == UiMode.Live) {
                    LiveScreen(
                        viewModel = viewModel,
                        onExit = { viewModel.setUiMode(UiMode.Studio) },
                        onOpenLibrary = ::openLibrary,
                        onOpenSettings = ::openSettings,
                        onOpenArp = { showArpSheet = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else MainShell(
                    viewModel = viewModel,
                    tab = tab,
                    onTab = { tabName = it.name },
                    currentName = current?.displayName,
                    status = status,
                    activeEffects = effects.activeEffectCount,
                    midiCount = connectedMidi.size,
                    activePresetName = presets.firstOrNull { it.id == activePresetId }?.name,
                    keyboardVisible = keyboardVisible,
                    keyboardHeightDp = settings.keyboardHeightDp,
                    keyboardSkin = settings.keyboardSkin,
                    keyboardFull88 = settings.keyboardFull88,
                    keyboardNoteLabels = settings.keyboardNoteLabels,
                    keyboardZoom = settings.keyboardZoom,
                    onKeyboardZoom = viewModel::setKeyboardZoom,
                    keyboardLatch = settings.keyboardLatch,
                    onKeyboardLatch = viewModel::setKeyboardLatch,
                    arpEnabled = settings.arpEnabled,
                    arpSummary = arpSummary(settings),
                    onOpenArp = { showArpSheet = true },
                    chordLabel = currentChord,
                    keyLabel = currentKey,
                    progressionLabel = chordProgression.joinToString("  ·  "),
                    sustain = sustain,
                    octave = octave,
                    touchVelocity = settings.touchVelocity,
                    midiActiveNotes = midiActiveNotes,
                    onImportFolder = ::pickFolder,
                    onImportFile = ::pickFile,
                    onLibrary = ::openLibrary,
                    onSettings = ::openSettings
                )
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(top = 74.dp, start = 16.dp, end = 16.dp)
        )
    }

    ImportProgressDialog(
        state = importState,
        onCancel = viewModel::cancelImport
    )

    if (showArpSheet) {
        ArpeggiatorSheet(
            settings = settings,
            onEnabled = viewModel::setArpEnabled,
            onRate = viewModel::setArpRate,
            onPattern = viewModel::setArpPattern,
            onGate = viewModel::setArpGate,
            onSwing = viewModel::setArpSwing,
            onProbability = viewModel::setArpProbability,
            onSteps = viewModel::setArpSteps,
            onLatch = viewModel::setKeyboardLatch,
            onDismiss = { showArpSheet = false }
        )
    }
}

@Composable
private fun AppBackdrop() {
    val background = MaterialTheme.colorScheme.background
    val surface = MaterialTheme.colorScheme.surfaceContainerLowest
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    Canvas(Modifier.fillMaxSize()) {
        drawRect(
            Brush.verticalGradient(
                colors = listOf(background, surface)
            )
        )
        drawCircle(
            color = primary.copy(alpha = 0.055f),
            radius = size.minDimension * 0.75f,
            center = Offset(size.width * 0.92f, -size.height * 0.08f)
        )
        drawCircle(
            color = tertiary.copy(alpha = 0.045f),
            radius = size.minDimension * 0.55f,
            center = Offset(-size.width * 0.1f, size.height * 0.82f)
        )
    }
}

@Composable
private fun MainShell(
    viewModel: PlayerViewModel,
    tab: MainTab,
    onTab: (MainTab) -> Unit,
    currentName: String?,
    status: EngineStatus,
    activeEffects: Int,
    midiCount: Int,
    activePresetName: String?,
    keyboardVisible: Boolean,
    keyboardHeightDp: Int,
    keyboardSkin: com.astrako.sfzplayer.settings.KeyboardSkin,
    keyboardFull88: Boolean,
    keyboardNoteLabels: Boolean,
    keyboardZoom: Float,
    onKeyboardZoom: (Float) -> Unit,
    keyboardLatch: Boolean,
    onKeyboardLatch: (Boolean) -> Unit,
    arpEnabled: Boolean,
    arpSummary: String?,
    onOpenArp: () -> Unit,
    chordLabel: String?,
    keyLabel: String?,
    progressionLabel: String?,
    sustain: Boolean,
    octave: Int,
    touchVelocity: Boolean,
    midiActiveNotes: Set<Int>,
    onImportFolder: () -> Unit,
    onImportFile: () -> Unit,
    onLibrary: () -> Unit,
    onSettings: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        val compactKeyboard = maxHeight < 600.dp
        val title = stringResource(tab.labelRes)
        val subtitle = when (tab) {
            MainTab.Perform -> currentName ?: stringResource(R.string.perform_not_loaded)
            MainTab.Studio -> stringResource(R.string.studio_topbar)
            MainTab.Effects -> if (activeEffects == 0) {
                stringResource(R.string.presets_summary_none)
            } else {
                pluralStringResource(R.plurals.effects_active_count, activeEffects, activeEffects)
            }
            MainTab.Midi -> if (midiCount == 0) {
                stringResource(R.string.status_no_midi)
            } else {
                stringResource(R.string.status_midi_active)
            }
            MainTab.Presets -> activePresetName ?: stringResource(R.string.presets_current)
        }
        val screen: @Composable (Modifier) -> Unit = { modifier ->
            when (tab) {
                MainTab.Perform -> PerformScreen(
                    viewModel = viewModel,
                    onOpenLibrary = onLibrary,
                    onOpenEffects = { onTab(MainTab.Effects) },
                    onImportFolder = onImportFolder,
                    onImportFile = onImportFile,
                    modifier = modifier
                )
                MainTab.Studio -> StudioScreen(viewModel = viewModel, modifier = modifier)
                MainTab.Effects -> EffectsScreen(viewModel = viewModel, modifier = modifier)
                MainTab.Midi -> MidiScreen(viewModel = viewModel, modifier = modifier)
                MainTab.Presets -> PresetsScreen(viewModel = viewModel, modifier = modifier)
            }
        }
        val keyboard: @Composable () -> Unit = {
            KeyboardDock(
                visible = keyboardVisible,
                sustained = sustain,
                octave = octave,
                touchVelocity = touchVelocity,
                externalActiveNotes = midiActiveNotes,
                onNoteOn = viewModel::touchNoteOn,
                onNoteOff = viewModel::touchNoteOff,
                onSustainChange = viewModel::setSustain,
                onOctaveChange = viewModel::shiftOctave,
                onToggleVisible = { viewModel.setKeyboardVisible(!keyboardVisible) },
                onHeightChange = viewModel::setKeyboardHeight,
                keyboardHeightDp = keyboardHeightDp,
                compact = compactKeyboard,
                wide = maxWidth >= 700.dp,
                skin = keyboardSkin,
                full88 = keyboardFull88,
                noteLabels = keyboardNoteLabels,
                zoom = keyboardZoom,
                onZoomChange = onKeyboardZoom,
                latch = keyboardLatch,
                onLatchChange = onKeyboardLatch,
                arpEnabled = arpEnabled,
                arpSummary = arpSummary,
                onOpenArp = onOpenArp,
                chordLabel = chordLabel,
                keyLabel = keyLabel,
                progressionLabel = progressionLabel
            )
        }
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                NavigationRail(
                    tab = tab,
                    onTab = onTab,
                    status = status,
                    onLibrary = onLibrary,
                    onSettings = onSettings
                )
                Column(Modifier.fillMaxSize()) {
                    AppTopBar(
                        title = title,
                        subtitle = subtitle,
                        status = status,
                        wide = true,
                        onLibrary = onLibrary,
                        onSettings = onSettings
                    )
                    Box(Modifier.weight(1f)) { screen(Modifier.fillMaxSize()) }
                    keyboard()
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                AppTopBar(
                    title = title,
                    subtitle = subtitle,
                    status = status,
                    wide = false,
                    onLibrary = onLibrary,
                    onSettings = onSettings
                )
                Box(Modifier.weight(1f)) { screen(Modifier.fillMaxSize()) }
                keyboard()
                BottomNav(tab = tab, onTab = onTab)
            }
        }
    }
}

@Composable
private fun AppTopBar(
    title: String,
    subtitle: String,
    status: EngineStatus,
    wide: Boolean,
    onLibrary: () -> Unit,
    onSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BrandMark(size = 34)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (wide && status.running) {
            StatusChip(
                text = status.latencyLabel,
                accent = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 6.dp)
            )
            Spacer(Modifier.width(2.dp))
        }
        IconButton(onClick = onLibrary) {
            Icon(
                Icons.Rounded.LibraryMusic,
                contentDescription = stringResource(R.string.action_library),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onSettings) {
            Icon(
                Icons.Rounded.Settings,
                contentDescription = stringResource(R.string.action_settings),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BottomNav(
    tab: MainTab,
    onTab: (MainTab) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp
    ) {
        MainTab.entries.forEach { item ->
            NavigationBarItem(
                selected = tab == item,
                onClick = { onTab(item) },
                icon = {
                    Icon(
                        item.icon,
                        contentDescription = null,
                        modifier = Modifier.size(21.dp)
                    )
                },
                label = {
                    Text(
                        text = stringResource(item.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

@Composable
private fun NavigationRail(
    tab: MainTab,
    onTab: (MainTab) -> Unit,
    status: EngineStatus,
    onLibrary: () -> Unit,
    onSettings: () -> Unit
) {
    Surface(
        modifier = Modifier
            .width(86.dp)
            .fillMaxHeight(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BrandMark(size = 38)
            Spacer(Modifier.height(22.dp))
            MainTab.entries.forEach { item ->
                RailItem(
                    label = stringResource(item.labelRes),
                    icon = item.icon,
                    selected = tab == item,
                    onClick = { onTab(item) }
                )
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.weight(1f))
            RailItem(
                label = stringResource(R.string.action_library),
                icon = Icons.Rounded.LibraryMusic,
                selected = false,
                onClick = onLibrary
            )
            Spacer(Modifier.height(4.dp))
            RailItem(
                label = stringResource(R.string.action_settings),
                icon = Icons.Rounded.Settings,
                selected = false,
                onClick = onSettings
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(
                        if (status.running) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error,
                        RoundedCornerShape(50)
                    )
            )
        }
    }
}

@Composable
private fun RailItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accent = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.11f)
        } else {
            Color.Transparent
        },
        contentColor = accent
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                maxLines = 1
            )
        }
    }
}

package com.astrako.sfzplayer.player

import android.Manifest
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.astrako.sfzplayer.AppContainer
import com.astrako.sfzplayer.SfzApplication
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.audio.AudioFocusManager
import com.astrako.sfzplayer.audio.AudioKeepAliveService
import com.astrako.sfzplayer.audio.AudioRouteKind
import com.astrako.sfzplayer.audio.AudioRouteMonitor
import com.astrako.sfzplayer.audio.NativeEngine
import com.astrako.sfzplayer.library.ImportException
import com.astrako.sfzplayer.library.ImportFailure
import com.astrako.sfzplayer.library.ImportProgress
import com.astrako.sfzplayer.library.InstrumentEntry
import com.astrako.sfzplayer.midi.MidiClockTracker
import com.astrako.sfzplayer.midi.MidiController
import com.astrako.sfzplayer.midi.MidiDeviceDescriptor
import com.astrako.sfzplayer.midi.MidiEvent
import com.astrako.sfzplayer.midi.MidiTransport
import com.astrako.sfzplayer.model.CurrentInstrument
import com.astrako.sfzplayer.model.EffectsState
import com.astrako.sfzplayer.model.EngineStatus
import com.astrako.sfzplayer.model.Fx
import com.astrako.sfzplayer.model.InstrumentLoadResult
import com.astrako.sfzplayer.model.MidiTarget
import com.astrako.sfzplayer.model.Sf2Preset
import com.astrako.sfzplayer.preset.Preset
import com.astrako.sfzplayer.recording.MidiRecorder
import com.astrako.sfzplayer.recording.MidiFileParser
import com.astrako.sfzplayer.recording.MidiPlaybackEvent
import com.astrako.sfzplayer.recording.RecordingFile
import com.astrako.sfzplayer.recording.RecordingStore
import com.astrako.sfzplayer.settings.CustomThemeColors
import com.astrako.sfzplayer.settings.InstrumentProfile
import com.astrako.sfzplayer.settings.MetronomeSound
import com.astrako.sfzplayer.settings.MidiMapping
import com.astrako.sfzplayer.settings.SavedTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicLongArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

data class Telemetry(
    val meterLeft: Float = 0f,
    val meterRight: Float = 0f,
    val waveform: FloatArray = FloatArray(WAVEFORM_POINTS),
    val activeVoices: Int = 0,
    val running: Boolean = false
) {
    companion object {
        const val WAVEFORM_POINTS = 96
    }
}

data class MidiControlState(
    val volume: Int = 127,
    val pan: Int = 64,
    val expression: Int = 127,
    val modulation: Int = 0,
    val softPedal: Boolean = false,
    val brightness: Int = 64,
    val resonance: Int = 64
)

data class ImportUiState(
    val active: Boolean = false,
    val zip: Boolean = false,
    val files: Int = 0,
    val bytes: Long = 0,
    val done: Int = 0,
    val total: Int = 0,
    val currentName: String? = null
)

private data class ArpHeldNote(
    val note: Int,
    val velocity: Int,
    val channel: Int
)

data class RecorderUiState(
    val active: Boolean = false,
    val audioEnabled: Boolean = true,
    val midiEnabled: Boolean = true,
    val audioRecording: Boolean = false,
    val midiRecording: Boolean = false,
    val startedAtMs: Long = 0L,
    val elapsedMs: Long = 0L,
    val countIn: Boolean = false,
    val countInRemainingMs: Long = 0L,
    val audioFile: String? = null,
    val midiFile: String? = null
)

data class MidiPlaybackState(
    val active: Boolean = false,
    val recordingKey: String? = null,
    val name: String = "",
    val elapsedMs: Long = 0L,
    val durationMs: Long = 0L
)

class PlayerViewModel(application: Application) :
    AndroidViewModel(application), MidiController.Listener {

    private val container: AppContainer = (application as SfzApplication).container
    private val context = application.applicationContext
    private val engine = NativeEngine()
    private val audioRoutes = AudioRouteMonitor(context)
    private val midi = MidiController(context).also { it.listener = this }

    val audioCapabilities: StateFlow<com.astrako.sfzplayer.audio.AudioCapabilities> =
        audioRoutes.capabilities

    val settings: StateFlow<com.astrako.sfzplayer.settings.AppSettings> =
        container.settings.settings

    private val _engineStatus = MutableStateFlow(
        EngineStatus(error = if (engine.available) null else "Native audio engine unavailable")
    )
    val engineStatus: StateFlow<EngineStatus> = _engineStatus.asStateFlow()

    private val _telemetry = MutableStateFlow(Telemetry())
    val telemetry: StateFlow<Telemetry> = _telemetry.asStateFlow()

    private val _currentEntry = MutableStateFlow<InstrumentEntry?>(null)
    val currentEntry: StateFlow<InstrumentEntry?> = _currentEntry.asStateFlow()

    private val _currentInstrument = MutableStateFlow<CurrentInstrument?>(null)
    val currentInstrument: StateFlow<CurrentInstrument?> = _currentInstrument.asStateFlow()

    private val _secondaryEntry = MutableStateFlow<InstrumentEntry?>(null)
    val secondaryEntry: StateFlow<InstrumentEntry?> = _secondaryEntry.asStateFlow()

    private val _secondaryInstrument = MutableStateFlow<CurrentInstrument?>(null)
    val secondaryInstrument: StateFlow<CurrentInstrument?> = _secondaryInstrument.asStateFlow()

    private val _sf2Presets = MutableStateFlow<List<Sf2Preset>>(emptyList())
    val sf2Presets: StateFlow<List<Sf2Preset>> = _sf2Presets.asStateFlow()

    private val _sf2PresetIndex = MutableStateFlow(-1)
    val sf2PresetIndex: StateFlow<Int> = _sf2PresetIndex.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _loadProgress = MutableStateFlow(0f)
    val loadProgress: StateFlow<Float> = _loadProgress.asStateFlow()

    private val _loadError = MutableStateFlow<String?>(null)
    val loadError: StateFlow<String?> = _loadError.asStateFlow()

    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    private val _demoBusy = MutableStateFlow(false)
    val demoBusy: StateFlow<Boolean> = _demoBusy.asStateFlow()

    val instruments: StateFlow<List<InstrumentEntry>> = container.instruments.entries
    val presets: StateFlow<List<Preset>> = container.presets.presets
    val savedThemes: StateFlow<List<SavedTheme>> = container.themes.themes

    private val _effects = MutableStateFlow(container.settings.loadEffects())
    val effects: StateFlow<EffectsState> = _effects.asStateFlow()
    private val effectsHistory = EffectsHistory()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val recordingStore = RecordingStore(context)
    private val midiRecorder = MidiRecorder()

    private val _recordings = MutableStateFlow<List<RecordingFile>>(emptyList())
    val recordings: StateFlow<List<RecordingFile>> = _recordings.asStateFlow()

    private val metronomeController =
        MetronomeController(viewModelScope, container.settings, engine)
    val metronome: StateFlow<MetronomeUiState> = metronomeController.state

    private val _recorder = MutableStateFlow(
        RecorderUiState(
            audioEnabled = settings.value.recordAudio,
            midiEnabled = settings.value.recordMidi
        )
    )
    val recorder: StateFlow<RecorderUiState> = _recorder.asStateFlow()

    private val _midiPlayback = MutableStateFlow(MidiPlaybackState())
    val midiPlayback: StateFlow<MidiPlaybackState> = _midiPlayback.asStateFlow()

    private val _activePresetId = MutableStateFlow<String?>(null)
    val activePresetId: StateFlow<String?> = _activePresetId.asStateFlow()

    private val _baseEffects = MutableStateFlow(_effects.value)
    val baseEffects: StateFlow<EffectsState> = _baseEffects.asStateFlow()

    private val _sustain = MutableStateFlow(false)
    val sustain: StateFlow<Boolean> = _sustain.asStateFlow()

    private val _midiControls = MutableStateFlow(MidiControlState())
    val midiControls: StateFlow<MidiControlState> = _midiControls.asStateFlow()

    private val _keyboardVisible = MutableStateFlow(true)
    val keyboardVisible: StateFlow<Boolean> = _keyboardVisible.asStateFlow()

    private val _octave = MutableStateFlow(3)
    val octave: StateFlow<Int> = _octave.asStateFlow()

    private val _lastMidi = MutableStateFlow<String?>(null)
    val lastMidi: StateFlow<String?> = _lastMidi.asStateFlow()
    private val _midiMonitor = MutableStateFlow<List<String>>(emptyList())
    val midiMonitor: StateFlow<List<String>> = _midiMonitor.asStateFlow()
    private val _currentChord = MutableStateFlow<String?>(null)
    val currentChord: StateFlow<String?> = _currentChord.asStateFlow()
    private val chordInputCounts = mutableMapOf<Int, Int>()

    private val midiClockTracker = MidiClockTracker()
    private var midiClockPulseCount = 0
    private val _midiClockBpm = MutableStateFlow(0f)
    val midiClockBpm: StateFlow<Float> = _midiClockBpm.asStateFlow()

    private val _midiLearnTarget = MutableStateFlow<String?>(null)
    val midiLearnTarget: StateFlow<String?> = _midiLearnTarget.asStateFlow()
    private val _midiMappings = MutableStateFlow(container.settings.settings.value.midiMappings)
    val midiMappings: StateFlow<List<MidiMapping>> = _midiMappings.asStateFlow()

    private val _needsBluetoothPermission = MutableStateFlow(checkBluetoothPermission())
    val needsBluetoothPermission: StateFlow<Boolean> = _needsBluetoothPermission.asStateFlow()

    private val _midiSupported = MutableStateFlow(midi.isAvailable)
    val midiSupported: StateFlow<Boolean> = _midiSupported.asStateFlow()

    val midiDevices: StateFlow<List<MidiDeviceDescriptor>> = midi.devices
    val connectedMidi: StateFlow<Set<String>> = midi.connected
    val connectingMidi: StateFlow<Set<String>> = midi.connecting

    private val _midiActiveNotes = MutableStateFlow<Set<Int>>(emptySet())
    val midiActiveNotes: StateFlow<Set<Int>> = _midiActiveNotes.asStateFlow()

    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = messageChannel.receiveAsFlow()

    private var loadJob: Job? = null
    private var importJob: Job? = null
    private var effectsSaveJob: Job? = null
    private var profileSaveJob: Job? = null
    private var recorderTimerJob: Job? = null
    private var countInJob: Job? = null
    private val countInMetronomeGuard = CountInMetronomeGuard()
    private var audioJob: Job? = null
    private val arpHeld = mutableMapOf<Int, ArpHeldNote>()
    private val physicalHeld = mutableSetOf<Int>()
    private var arpJob: Job? = null
    private var arpNote: ArpHeldNote? = null
    private val arpRandom = Random(System.nanoTime())
    private var pendingAudioTemp: File? = null
    private var pendingAudioExtension = "wav"
    private var pendingMidiTemp: File? = null
    private var pendingBaseName: String = ""
    private var midiPlaybackJob: Job? = null
    private var midiPlaybackTicker: Job? = null
    private var playbackGeneration = 0
    private val playbackNotes = mutableSetOf<Int>()
    private val playbackSustainChannels = mutableSetOf<Int>()
    private var lastAudioRouteId: Int? = null
    private var lastAudioRouteKnown = false
    private var applyingInstrumentProfile = false
    private var secondaryLoadJob: Job? = null

    private val meterBuffer = FloatArray(2)
    private val waveformA = FloatArray(Telemetry.WAVEFORM_POINTS)
    private val waveformB = FloatArray(Telemetry.WAVEFORM_POINTS)
    private var waveformUseA = true
    private val midiActiveMask = AtomicLongArray(2)
    private var lastMidiMask0 = 0L
    private var lastMidiMask1 = 0L
    private val audioFocus = AudioFocusManager(context) { lost ->
        if (lost) {
            engine.allSoundOff()
            _sustain.value = false
            messageChannel.trySend(context.getString(R.string.audio_focus_lost))
        }
    }

    init {
        midi.refresh()
        _needsBluetoothPermission.value = checkBluetoothPermission()
        ensureLastMidiConnected()
        if (settings.value.audioFocus) audioFocus.request()
        startAudioEngine()
        restoreLastInstrument()
        refreshRecordings()
        viewModelScope.launch { pollTelemetry() }
        viewModelScope.launch {
            while (isActive) {
                delay(33)
                publishMidiActiveNotes()
            }
        }
        viewModelScope.launch {
            audioRoutes.capabilities.collect { capabilities ->
                val selected = settings.value.sampleRate
                val rateNoLongerSupported = selected > 0 &&
                    (selected > capabilities.maxSampleRate ||
                        selected !in capabilities.supportedSampleRates)
                if (rateNoLongerSupported) {
                    container.settings.update { it.copy(sampleRate = 0) }
                    messageChannel.trySend(context.getString(R.string.settings_audio_output_changed))
                }
                val routeId = capabilities.activeRoute?.id
                val routeChanged = lastAudioRouteKnown && routeId != lastAudioRouteId
                lastAudioRouteId = routeId
                lastAudioRouteKnown = true
                if (rateNoLongerSupported || routeChanged) restartAudio()
            }
        }
        viewModelScope.launch {
            midi.devices.collect {
                ensureLastMidiConnected()
            }
        }
        viewModelScope.launch {
            midi.connected.collect { ids ->
                if (ids.isEmpty()) {
                    _midiActiveNotes.value = emptySet()
                }
            }
        }
    }

    // ---------------------------------------------------------------- audio

    private fun startAudioEngine() {
        audioJob?.cancel()
        audioJob = viewModelScope.launch {
            if (!engine.available) {
                _engineStatus.value = EngineStatus(error = "Native audio engine unavailable")
                audioFocus.abandon()
                return@launch
            }
            val current = settings.value
            val capabilities = audioRoutes.capabilities.value
            var requestedRate = current.sampleRate
            if (requestedRate > 0 &&
                (requestedRate > capabilities.maxSampleRate ||
                    requestedRate !in capabilities.supportedSampleRates)
            ) {
                requestedRate = 0
                container.settings.update { it.copy(sampleRate = 0) }
            }
            // Let Android choose the default route for the built-in speaker,
            // earpiece and Bluetooth. Only force the device id for USB, where
            // multiple outputs can otherwise leave the interface silent.
            val requestedDeviceId =
                if (capabilities.activeRoute?.kind == AudioRouteKind.Usb) {
                    capabilities.activeRoute?.id ?: 0
                } else {
                    0
                }
            val status = withContext(Dispatchers.IO) {
                engine.start(
                    requestedRate,
                    current.bufferFrames,
                    capabilities.maxSampleRate,
                    requestedDeviceId
                )
            }
            _engineStatus.value = status
            _midiControls.value = MidiControlState()
            _sustain.value = false
            if (status.running) {
                engine.applyEffects(_effects.value)
                engine.setPolyphony(current.polyphony)
                engine.setMaxLayersPerNote(current.maxLayersPerNote)
                engine.setPitchBendRange(current.pitchBendRange.toFloat())
                applyMpePitchBendRanges()
                engine.setRecordMetronome(current.recordMetronome)
                applyPerformanceSettings()
                metronomeController.apply()
                if (current.audioFocus) audioFocus.request()
            } else if (status.error != null) {
                messageChannel.trySend(context.getString(R.string.perform_no_audio))
            }
            syncBackgroundAudio()
        }
    }

    private fun applyPerformanceSettings() {
        val current = settings.value
        engine.setPerformanceMode(current.performanceMode)
        engine.setSplitNote(current.splitNote)
        engine.setSlotVolume(0, 0f)
        engine.setSlotVolume(1, current.secondaryVolumeDb)
        engine.setSlotTranspose(0, current.primaryTranspose)
        engine.setSlotTranspose(1, current.secondaryTranspose)
    }

    private fun syncBackgroundAudio() {
        val shouldStayResident = settings.value.backgroundAudio &&
            _currentInstrument.value != null &&
            _engineStatus.value.running
        if (shouldStayResident) {
            AudioKeepAliveService.start(context)
        } else {
            AudioKeepAliveService.stop(context)
        }
    }

    fun setBackgroundAudio(enabled: Boolean) {
        container.settings.update { it.copy(backgroundAudio = enabled) }
        syncBackgroundAudio()
    }

    fun restartAudio() {
        if (_recorder.value.active) stopRecording()
        countInJob?.cancel()
        countInJob = null
        _recorder.update { it.copy(countIn = false, countInRemainingMs = 0L) }
        stopCountInMetronomeIfNeeded()
        startAudioEngine()
        messageChannel.trySend(context.getString(R.string.settings_audio_restarted))
    }

    fun refreshAudioCapabilities() {
        audioRoutes.refresh()
    }

    private suspend fun pollTelemetry() {
        var tick = 0
        while (viewModelScope.isActive) {
            if (engine.available && _engineStatus.value.running) {
                engine.getMeters(meterBuffer)
                val waveform = if (waveformUseA) waveformA else waveformB
                waveformUseA = !waveformUseA
                engine.getWaveform(waveform)
                _telemetry.value = Telemetry(
                    meterLeft = meterBuffer[0],
                    meterRight = meterBuffer[1],
                    waveform = waveform,
                    activeVoices = _engineStatus.value.activeVoices,
                    running = true
                )
                if (tick % 12 == 0) {
                    val status = engine.status()
                    _engineStatus.value = status
                    _telemetry.update { it.copy(activeVoices = status.activeVoices, running = status.running) }
                    if (settings.value.bufferFrames == -1 && status.running && status.xRuns > 0) {
                        container.settings.update { it.copy(bufferFrames = 0) }
                        messageChannel.trySend(context.getString(R.string.settings_buffer_fallback))
                        restartAudio()
                    }
                }
            } else if (_telemetry.value.running) {
                _telemetry.value = Telemetry()
            }
            tick++
            delay(33)
        }
    }

    // ---------------------------------------------------------- instruments

    private fun restoreLastInstrument() {
        val id = settings.value.lastInstrumentId ?: return
        val entry = container.instruments.find(id)
        if (entry == null) {
            container.settings.setLastInstrument(null)
            return
        }
        loadInstrument(entry)
    }

    fun loadInstrument(entry: InstrumentEntry, presetIndex: Int = -1, slot: Int = 0) {
        val targetSlot = slot.coerceIn(0, 1)
        if (targetSlot == 0) {
            effectsSaveJob?.cancel()
            profileSaveJob?.cancel()
            saveCurrentProfileNow()
            loadJob?.cancel()
            stopMidiPlayback()
            _midiActiveNotes.value = emptySet()
            loadJob = viewModelScope.launch {
                loadInstrumentInternal(entry, presetIndex, targetSlot)
            }
        } else {
            secondaryLoadJob?.cancel()
            secondaryLoadJob = viewModelScope.launch {
                loadInstrumentInternal(entry, presetIndex, targetSlot)
            }
        }
    }

    private suspend fun loadInstrumentInternal(
        entry: InstrumentEntry,
        presetIndex: Int,
        slot: Int
    ) {
        _loading.value = true
        _loadError.value = null
        _loadProgress.value = 0f
        engine.setPolyphony(settings.value.polyphony)
        engine.setMaxLayersPerNote(settings.value.maxLayersPerNote)
        val sfzPath = entry.sfzFile(context).absolutePath
        val searchRoot = entry.folderFile(context).absolutePath
        val result: InstrumentLoadResult = withContext(Dispatchers.IO) {
            val progressTicker = launch {
                while (isActive) {
                    _loadProgress.value = engine.loadProgress()
                    delay(100)
                }
            }
            try {
                engine.loadInstrument(sfzPath, presetIndex, searchRoot, slot)
            } finally {
                progressTicker.cancel()
            }
        }
        if (result.ok) {
            android.util.Log.i(
                "SfzPlayer",
                "Loaded slot $slot ${entry.displayName}: ${result.regions} regions, ${result.samples} samples"
            )
            _loadProgress.value = 1f
            val instrumentFile = java.io.File(sfzPath)
            val loaded = CurrentInstrument(
                entryId = entry.id,
                displayName = entry.displayName,
                sfzFile = entry.sfzPath,
                regions = result.regions,
                samples = result.samples,
                warnings = result.warnings,
                filePath = result.path.ifBlank { sfzPath },
                fileSize = instrumentFile.length().takeIf { it > 0L } ?: 0L,
                format = result.format.ifBlank {
                    if (sfzPath.endsWith(".sf2", ignoreCase = true)) "SoundFont2" else "SFZ"
                },
                presetName = result.presetName,
                maxAttackRegionsPerNote = result.maxAttackRegionsPerNote,
                maxReleaseRegionsPerNote = result.maxReleaseRegionsPerNote,
                loadMs = result.loadMs,
                usedOpcodes = result.opcodes,
                unsupportedOpcodes = result.unsupportedOpcodes,
                loadedAt = System.currentTimeMillis()
            )
            if (slot == 0) {
                _currentEntry.value = entry
                _currentInstrument.value = loaded
                container.settings.setLastInstrument(entry.id)
                applyInstrumentProfile(entry.id)
                engine.applyEffects(_effects.value)
                engine.setPolyphony(settings.value.polyphony)
                engine.setMaxLayersPerNote(settings.value.maxLayersPerNote)
                if (sfzPath.endsWith(".sf2", ignoreCase = true)) {
                    val presets = withContext(Dispatchers.IO) {
                        engine.listSf2Presets(sfzPath)
                    }
                    _sf2Presets.value = presets
                    _sf2PresetIndex.value = when {
                        result.presetIndex >= 0 -> result.presetIndex
                        else -> presets.indexOfFirst { it.bank == 0 && it.program == 0 }
                            .coerceAtLeast(0)
                    }
                } else {
                    _sf2Presets.value = emptyList()
                    _sf2PresetIndex.value = -1
                }
                if (settings.value.performanceMode != 0) restoreSecondaryFromSettings()
            } else {
                _secondaryEntry.value = entry
                _secondaryInstrument.value = loaded
            }
            applyPerformanceSettings()
            syncBackgroundAudio()
        } else {
            android.util.Log.e("SfzPlayer", "Load failed for ${entry.sfzPath}: ${result.error}")
            _loadError.value = result.error ?: context.getString(R.string.perform_load_failed)
            _loadProgress.value = 0f
        }
        _loading.value = false
    }

    private fun restoreSecondaryFromSettings() {
        if (settings.value.performanceMode == 0) return
        val id = settings.value.secondaryInstrumentId ?: return
        val entry = container.instruments.find(id) ?: return
        if (_secondaryEntry.value?.id == entry.id) return
        loadInstrument(entry, slot = 1)
    }

    private fun applyInstrumentProfile(id: String) {
        if (!settings.value.perInstrumentSettings) return
        val profile = container.settings.loadInstrumentProfile(id) ?: return
        applyingInstrumentProfile = true
        try {
            val effects = profile.effectsJson.takeIf { it.isNotBlank() }
                ?.let { runCatching { EffectsState.fromJson(JSONObject(it)) }.getOrNull() }
            if (effects != null) {
                _effects.value = effects
                effectsHistory.clear()
                _canUndo.value = false
                _baseEffects.value = effects
                engine.applyEffects(effects)
                container.settings.saveEffects(effects)
            }
            container.settings.update {
                it.copy(
                    polyphony = profile.polyphony,
                    maxLayersPerNote = profile.maxLayersPerNote,
                    velocityCurve = profile.velocityCurve,
                    touchVelocity = profile.touchVelocity,
                    primaryTranspose = profile.transpose
                )
            }
            engine.setPolyphony(profile.polyphony)
            engine.setMaxLayersPerNote(profile.maxLayersPerNote)
            engine.setSlotTranspose(0, profile.transpose)
        } finally {
            applyingInstrumentProfile = false
        }
    }

    private fun saveCurrentProfileNow() {
        if (!settings.value.perInstrumentSettings || applyingInstrumentProfile) return
        val id = _currentEntry.value?.id ?: return
        val current = settings.value
        container.settings.saveInstrumentProfile(
            id,
            InstrumentProfile(
                effectsJson = _effects.value.toJson().toString(),
                polyphony = current.polyphony,
                maxLayersPerNote = current.maxLayersPerNote,
                velocityCurve = current.velocityCurve,
                touchVelocity = current.touchVelocity,
                transpose = current.primaryTranspose
            )
        )
    }

    private fun scheduleProfileSave() {
        if (!settings.value.perInstrumentSettings || applyingInstrumentProfile) return
        profileSaveJob?.cancel()
        profileSaveJob = viewModelScope.launch {
            delay(350)
            saveCurrentProfileNow()
        }
    }

    fun reloadCurrent() {
        val entry = _currentEntry.value ?: return
        val preset = if (_sf2Presets.value.isNotEmpty()) _sf2PresetIndex.value else -1
        loadInstrument(entry, preset)
        messageChannel.trySend(context.getString(R.string.perform_reload_success))
    }

    fun selectSf2Preset(index: Int) {
        val entry = _currentEntry.value ?: return
        if (index < 0 || index >= _sf2Presets.value.size) return
        if (index == _sf2PresetIndex.value) return
        loadInstrument(entry, index)
    }

    fun unloadInstrument() {
        effectsSaveJob?.cancel()
        profileSaveJob?.cancel()
        saveCurrentProfileNow()
        loadJob?.cancel()
        secondaryLoadJob?.cancel()
        stopMidiPlayback()
        engine.allSoundOff()
        _midiActiveNotes.value = emptySet()
        engine.unloadInstrument()
        _currentEntry.value = null
        _currentInstrument.value = null
        _secondaryEntry.value = null
        _secondaryInstrument.value = null
        _sf2Presets.value = emptyList()
        _sf2PresetIndex.value = -1
        _loadError.value = null
        _loading.value = false
        _loadProgress.value = 0f
        container.settings.setLastInstrument(null)
        container.settings.update { it.copy(secondaryInstrumentId = null) }
        syncBackgroundAudio()
        messageChannel.trySend(context.getString(R.string.library_unloaded))
    }

    fun deleteInstrument(entry: InstrumentEntry) {
        stopMidiPlayback()
        if (_currentEntry.value?.id == entry.id) {
            saveCurrentProfileNow()
            loadJob?.cancel()
            engine.unloadInstrument(0)
            _currentEntry.value = null
            _currentInstrument.value = null
            _sf2Presets.value = emptyList()
            _sf2PresetIndex.value = -1
            container.settings.setLastInstrument(null)
            syncBackgroundAudio()
        }
        if (_secondaryEntry.value?.id == entry.id) {
            secondaryLoadJob?.cancel()
            engine.unloadInstrument(1)
            _secondaryEntry.value = null
            _secondaryInstrument.value = null
            container.settings.update { it.copy(secondaryInstrumentId = null) }
        }
        container.settings.deleteInstrumentProfile(entry.id)
        container.instruments.delete(entry)
        messageChannel.trySend(context.getString(R.string.library_deleted))
    }

    fun renameInstrument(entry: InstrumentEntry, name: String) {
        container.instruments.rename(entry, name)
        val clean = name.trim()
        if (clean.isNotEmpty() && _currentEntry.value?.id == entry.id) {
            _currentEntry.value = _currentEntry.value?.copy(displayName = clean)
            _currentInstrument.value = _currentInstrument.value?.copy(displayName = clean)
        }
        if (clean.isNotEmpty() && _secondaryEntry.value?.id == entry.id) {
            _secondaryEntry.value = _secondaryEntry.value?.copy(displayName = clean)
            _secondaryInstrument.value = _secondaryInstrument.value?.copy(displayName = clean)
        }
        messageChannel.trySend(context.getString(R.string.library_renamed))
    }

    fun installDemo() {
        if (_demoBusy.value) return
        _demoBusy.value = true
        viewModelScope.launch {
            try {
                val entry = withContext(Dispatchers.IO) {
                    container.instruments.installDemo()
                }
                loadInstrument(entry)
                messageChannel.trySend(context.getString(R.string.perform_demo_installed))
            } catch (t: Throwable) {
                messageChannel.trySend(
                    context.getString(
                        R.string.library_import_failed,
                        t.message ?: context.getString(R.string.error_generic)
                    )
                )
            } finally {
                _demoBusy.value = false
            }
        }
    }

    // --------------------------------------------------------------- import

    fun importFolder(uri: Uri) {
        android.util.Log.i("SfzPlayer", "Folder selected: $uri")
        beginImport(zip = false) { report ->
            container.instruments.importFolder(uri, report)
        }
    }

    fun importZip(uri: Uri) {
        if (_importState.value.active) return
        android.util.Log.i("SfzPlayer", "ZIP selected: $uri")
        beginImport(zip = true) { report ->
            container.instruments.importZip(uri, report)
        }
    }

    fun importUri(uri: Uri) {
        beginImport(zip = false) { report ->
            container.instruments.importUri(uri, report)
        }
    }

    private fun beginImport(
        zip: Boolean,
        block: suspend ((ImportProgress) -> Unit) -> List<InstrumentEntry>
    ) {
        if (_importState.value.active) return
        android.util.Log.i("SfzPlayer", "Import start: zip=$zip")
        importJob = viewModelScope.launch {
            _importState.value = ImportUiState(active = true, zip = zip)
            val report: (ImportProgress) -> Unit = { progress ->
                _importState.update {
                    it.copy(
                        files = progress.filesCopied,
                        bytes = progress.bytesCopied,
                        done = progress.entriesDone,
                        total = progress.entriesTotal,
                        currentName = progress.currentName
                    )
                }
            }
            try {
                val entries = block(report)
                android.util.Log.i("SfzPlayer", "Import complete: ${entries.size} entries")
                _importState.update { it.copy(active = false) }
                if (entries.isEmpty()) {
                    messageChannel.trySend(context.getString(R.string.library_import_empty))
                } else {
                    messageChannel.trySend(
                        context.resources.getQuantityString(R.plurals.library_import_complete, entries.size, entries.size)
                    )
                    loadInstrument(entries.first())
                }
            } catch (_: CancellationException) {
                _importState.update { it.copy(active = false) }
                messageChannel.trySend(context.getString(R.string.library_import_cancelled))
            } catch (t: Throwable) {
                android.util.Log.e("SfzPlayer", "Import failed", t)
                _importState.update { it.copy(active = false) }
                messageChannel.trySend(importErrorMessage(t))
            }
        }
    }

    fun cancelImport() {
        importJob?.cancel()
    }

    private fun importErrorMessage(t: Throwable): String {
        val failure = (t as? ImportException)?.failure ?: ImportFailure.ReadError
        return when (failure) {
            ImportFailure.Empty -> context.getString(R.string.library_import_empty)
            ImportFailure.NoSfz -> context.getString(R.string.library_import_no_sfz)
            ImportFailure.Unsupported -> context.getString(R.string.library_import_unsupported)
            ImportFailure.TooLarge -> context.getString(R.string.library_import_too_large)
            ImportFailure.LowSpace -> context.getString(R.string.library_import_low_space)
            ImportFailure.Cancelled -> context.getString(R.string.library_import_cancelled)
            ImportFailure.ReadError -> context.getString(
                R.string.library_import_failed,
                t.message ?: context.getString(R.string.library_load_error)
            )
        }
    }

    // -------------------------------------------------------------- effects

    fun setEffectParam(key: String, value: Float) {
        rememberEffectsForUndo(key)
        val updated = _effects.value.update(key, value)
        _effects.value = updated
        if (key == Fx.MasterGain) {
            engine.setMasterGain(updated.masterGainDb)
        } else {
            engine.setEffect(key, updated.float(key))
        }
        scheduleEffectsSave(updated)
    }

    private fun rememberEffectsForUndo(key: String) {
        effectsHistory.record(_effects.value, key, SystemClock.elapsedRealtime())
        _canUndo.value = effectsHistory.canUndo
    }

    fun undoEffects() {
        val previous = effectsHistory.undo() ?: return
        _effects.value = previous
        engine.applyEffects(previous)
        container.settings.saveEffects(previous)
        saveCurrentProfileNow()
        _canUndo.value = effectsHistory.canUndo
        messageChannel.trySend(context.getString(R.string.effects_undone))
    }

    fun toggleEffect(key: String) {
        val current = _effects.value
        setEffectParam(key, if (current.boolean(key)) 0f else 1f)
    }

    fun resetEffect(group: String) {
        rememberEffectsForUndo("reset:$group")
        val d = EffectsState()
        val e = _effects.value
        val updated = when (group) {
            "reverb" -> e.copy(
                reverbEnabled = d.reverbEnabled,
                reverbMix = d.reverbMix,
                reverbSize = d.reverbSize,
                reverbDamp = d.reverbDamp,
                reverbWidth = d.reverbWidth,
                reverbPreDelay = d.reverbPreDelay
            )
            "chorus" -> e.copy(
                chorusEnabled = d.chorusEnabled,
                chorusMix = d.chorusMix,
                chorusRate = d.chorusRate,
                chorusDepth = d.chorusDepth
            )
            "delay" -> e.copy(
                delayEnabled = d.delayEnabled,
                delayMix = d.delayMix,
                delayTime = d.delayTime,
                delayFeedback = d.delayFeedback,
                delayDamp = d.delayDamp,
                delayPingPong = d.delayPingPong
            )
            "drive" -> e.copy(
                driveEnabled = d.driveEnabled,
                driveMix = d.driveMix,
                driveAmount = d.driveAmount,
                driveTone = d.driveTone
            )
            "lofi" -> e.copy(
                lofiEnabled = d.lofiEnabled,
                lofiMix = d.lofiMix,
                lofiBits = d.lofiBits,
                lofiRate = d.lofiRate
            )
            "filter" -> e.copy(
                filterEnabled = d.filterEnabled,
                filterType = d.filterType,
                filterCutoff = d.filterCutoff,
                filterResonance = d.filterResonance,
                filterMix = d.filterMix
            )
            "phaser" -> e.copy(
                phaserEnabled = d.phaserEnabled,
                phaserMix = d.phaserMix,
                phaserRate = d.phaserRate,
                phaserDepth = d.phaserDepth,
                phaserFeedback = d.phaserFeedback
            )
            "tremolo" -> e.copy(
                tremoloEnabled = d.tremoloEnabled,
                tremoloRate = d.tremoloRate,
                tremoloDepth = d.tremoloDepth,
                tremoloStereo = d.tremoloStereo
            )
            "eq" -> e.copy(
                eqEnabled = d.eqEnabled,
                eqBands = d.eqBands
            )
            "compressor" -> e.copy(
                compressorEnabled = d.compressorEnabled,
                compressorThresholdDb = d.compressorThresholdDb,
                compressorRatio = d.compressorRatio,
                compressorAttackMs = d.compressorAttackMs,
                compressorReleaseMs = d.compressorReleaseMs,
                compressorMakeupDb = d.compressorMakeupDb
            )
            "limiter" -> e.copy(
                limiterEnabled = d.limiterEnabled,
                limiterCeilingDb = d.limiterCeilingDb,
                limiterReleaseMs = d.limiterReleaseMs,
                limiterLookaheadMs = d.limiterLookaheadMs
            )
            else -> e
        }
        _effects.value = updated
        engine.applyEffects(updated)
        scheduleEffectsSave(updated)
    }

    private fun scheduleEffectsSave(state: EffectsState) {
        effectsSaveJob?.cancel()
        effectsSaveJob = viewModelScope.launch {
            delay(350)
            container.settings.saveEffects(state)
            saveCurrentProfileNow()
        }
    }

    // ------------------------------------------------------------ metronome

    fun setMetronomeEnabled(enabled: Boolean) = metronomeController.setEnabled(enabled)

    fun setMetronomeBpm(bpm: Int) = metronomeController.setBpm(bpm)

    fun setMetronomeBeatsPerBar(beats: Int) = metronomeController.setBeatsPerBar(beats)

    fun setMetronomeSubdivision(subdivision: Int) = metronomeController.setSubdivision(subdivision)

    fun setMetronomeVolume(volume: Float) = metronomeController.setVolume(volume)

    fun setMetronomeSound(sound: MetronomeSound) = metronomeController.setSound(sound)

    fun setMetronomeAccent(enabled: Boolean) = metronomeController.setAccent(enabled)

    // ------------------------------------------------------------- recorder

    fun setRecordAudio(enabled: Boolean) {
        if (_recorder.value.active) return
        _recorder.update { it.copy(audioEnabled = enabled) }
        container.settings.update { it.copy(recordAudio = enabled) }
    }

    fun setRecordMidi(enabled: Boolean) {
        if (_recorder.value.active) return
        _recorder.update { it.copy(midiEnabled = enabled) }
        container.settings.update { it.copy(recordMidi = enabled) }
    }

    fun refreshRecordings() {
        viewModelScope.launch(Dispatchers.IO) {
            val tree = settings.value.recordingTreeUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
            _recordings.value = recordingStore.list(tree)
        }
    }

    fun recordingFolderLabel(): String {
        val tree = settings.value.recordingTreeUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        return recordingStore.folderLabel(tree)
    }

    fun deleteRecording(recording: RecordingFile) {
        if (_midiPlayback.value.recordingKey == recording.key) stopMidiPlayback()
        viewModelScope.launch(Dispatchers.IO) {
            val deleted = recordingStore.delete(recording)
            val tree = settings.value.recordingTreeUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
            _recordings.value = recordingStore.list(tree)
            if (deleted) {
                _recorder.update {
                    it.copy(
                        audioFile = it.audioFile?.takeUnless { file -> file == recording.name },
                        midiFile = it.midiFile?.takeUnless { file -> file == recording.name }
                    )
                }
            }
            messageChannel.trySend(
                context.getString(
                    if (deleted) R.string.recorder_deleted else R.string.recorder_delete_failed
                )
            )
        }
    }

    fun startRecording() {
        val current = _recorder.value
        if (current.active || current.countIn) return
        countInMetronomeGuard.clear()
        if (!current.audioEnabled && !current.midiEnabled) {
            messageChannel.trySend(context.getString(R.string.recorder_select_track))
            return
        }
        val countInBars = settings.value.recordCountInBars
        if (countInBars > 0) {
            val metronome = metronomeController.state.value
            if (countInMetronomeGuard.begin(metronome.enabled)) {
                setMetronomeEnabled(true)
            }
            val beatMs = 60000L / metronome.bpm.coerceAtLeast(30)
            val totalMs = beatMs * metronome.beatsPerBar.coerceAtLeast(1) * countInBars
            countInJob?.cancel()
            countInJob = viewModelScope.launch {
                val start = SystemClock.elapsedRealtime()
                _recorder.update {
                    it.copy(countIn = true, countInRemainingMs = totalMs)
                }
                while (isActive) {
                    val elapsed = SystemClock.elapsedRealtime() - start
                    val remaining = (totalMs - elapsed).coerceAtLeast(0L)
                    _recorder.update {
                        it.copy(countIn = remaining > 0, countInRemainingMs = remaining)
                    }
                    if (remaining <= 0L) break
                    delay(50)
                }
                _recorder.update { it.copy(countIn = false, countInRemainingMs = 0L) }
                startRecordingNow()
            }
            return
        }
        startRecordingNow()
    }

    private fun startRecordingNow() {
        val current = _recorder.value
        if (current.active) return

        val audioWanted = current.audioEnabled
        val midiWanted = current.midiEnabled
        val engineReady = _engineStatus.value.running && engine.available
        val baseName = recordingStore.newBaseName()
        pendingBaseName = baseName
        pendingAudioTemp = null
        pendingAudioExtension = "wav"
        pendingMidiTemp = null
        var audioStarted = false
        var midiStarted = false
        var audioPath: String? = null
        var midiPath: String? = null

        if (audioWanted) {
            if (!engineReady) {
                messageChannel.trySend(context.getString(R.string.recorder_audio_unavailable))
            } else {
                val format = com.astrako.sfzplayer.recording.AudioRecordingFormat.fromIndex(
                    settings.value.recordingFormat
                )
                pendingAudioExtension = format.extension
                val temp = recordingStore.newTempFile(format.extension)
                engine.setRecordMetronome(settings.value.recordMetronome)
                val result = engine.startRecording(temp.absolutePath, format.index)
                if (result.ok) {
                    audioStarted = true
                    pendingAudioTemp = temp
                    audioPath = "$baseName.${format.extension}"
                } else {
                    temp.delete()
                    messageChannel.trySend(
                        context.getString(
                            R.string.recorder_audio_failed,
                            result.error ?: context.getString(R.string.error_generic)
                        )
                    )
                }
            }
        }

        if (midiWanted) {
            val temp = recordingStore.newTempFile("mid")
            midiRecorder.start(metronomeController.state.value.bpm)
            midiStarted = true
            pendingMidiTemp = temp
            midiPath = "$baseName.mid"
        }

        if (!audioStarted && !midiStarted) {
            pendingAudioTemp?.delete()
            pendingMidiTemp?.delete()
            pendingAudioTemp = null
            pendingMidiTemp = null
            pendingBaseName = ""
            stopCountInMetronomeIfNeeded()
            return
        }

        val startedAt = SystemClock.elapsedRealtime()
        _recorder.value = current.copy(
            active = true,
            audioRecording = audioStarted,
            midiRecording = midiStarted,
            startedAtMs = startedAt,
            elapsedMs = 0L,
            audioFile = audioPath,
            midiFile = midiPath
        )
        recorderTimerJob?.cancel()
        recorderTimerJob = viewModelScope.launch {
            while (isActive) {
                delay(100)
                if (!_recorder.value.active) break
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                _recorder.update { it.copy(elapsedMs = elapsed) }
                val maxMinutes = settings.value.recordMaxMinutes
                if (maxMinutes > 0 && elapsed >= maxMinutes * 60_000L) {
                    stopRecording()
                    break
                }
            }
        }
        messageChannel.trySend(context.getString(R.string.recorder_started))
    }

    private fun stopCountInMetronomeIfNeeded() {
        if (!countInMetronomeGuard.takeStopRequest()) return
        setMetronomeEnabled(false)
    }

    fun stopRecording() {
        val current = _recorder.value
        if (current.countIn) {
            countInJob?.cancel()
            countInJob = null
            _recorder.update { it.copy(countIn = false, countInRemainingMs = 0L) }
            stopCountInMetronomeIfNeeded()
            return
        }
        if (!current.active) return
        stopCountInMetronomeIfNeeded()
        countInJob?.cancel()
        countInJob = null
        recorderTimerJob?.cancel()
        recorderTimerJob = null
        val elapsedMs = SystemClock.elapsedRealtime() - current.startedAtMs
        var seconds = elapsedMs / 1000.0
        var audioItem: RecordingFile? = null
        var midiItem: RecordingFile? = null

        if (current.audioRecording) {
            val result = engine.stopRecording()
            if (result.ok) {
                seconds = result.seconds
                val temp = pendingAudioTemp
                if (temp != null) {
                    val tree = settings.value.recordingTreeUri
                        ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                    audioItem = recordingStore.saveFromTemp(
                        temp,
                        pendingBaseName,
                        pendingAudioExtension,
                        tree
                    )
                }
            }
        }
        if (current.midiRecording) {
            val temp = pendingMidiTemp
            if (temp != null && midiRecorder.stop(temp, MidiRecorder.readableName("$pendingBaseName.mid"))) {
                val tree = settings.value.recordingTreeUri
                    ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                midiItem = recordingStore.saveFromTemp(
                    temp,
                    pendingBaseName,
                    "mid",
                    tree
                )
            }
        }
        pendingAudioTemp?.delete()
        pendingMidiTemp?.delete()
        pendingAudioTemp = null
        pendingAudioExtension = "wav"
        pendingMidiTemp = null
        pendingBaseName = ""

        val audioSaved = audioItem != null
        val midiSaved = midiItem != null
        _recorder.update {
            it.copy(
                active = false,
                audioRecording = false,
                midiRecording = false,
                elapsedMs = elapsedMs,
                audioFile = audioItem?.name ?: it.audioFile,
                midiFile = midiItem?.name ?: it.midiFile
            )
        }
        refreshRecordings()
        val message = when {
            audioSaved || midiSaved -> context.getString(R.string.recorder_saved, seconds)
            current.audioRecording || current.midiRecording -> context.getString(R.string.recorder_save_failed)
            else -> context.getString(R.string.recorder_save_failed)
        }
        messageChannel.trySend(message)
    }

    // ------------------------------------------------------ playback

    fun playMidiRecording(recording: RecordingFile) {
        if (recording.audio) return
        android.util.Log.i("SfzPlayer", "MIDI playback requested: ${recording.name}")
        if (_currentInstrument.value == null) {
            messageChannel.trySend(context.getString(R.string.midi_playback_no_instrument))
            return
        }
        if (!_engineStatus.value.running) {
            messageChannel.trySend(context.getString(R.string.perform_no_audio))
            return
        }
        stopMidiPlayback()
        val generation = ++playbackGeneration
        midiPlaybackJob = viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { recordingStore.readBytes(recording) }
            if (bytes == null) {
                android.util.Log.e("SfzPlayer", "MIDI playback: could not read ${recording.name}")
                messageChannel.trySend(context.getString(R.string.midi_playback_failed))
                return@launch
            }
            val sequence = try {
                withContext(Dispatchers.Default) { MidiFileParser.parse(bytes) }
            } catch (t: Throwable) {
                android.util.Log.e("SfzPlayer", "MIDI parse failed", t)
                null
            }
            if (sequence == null) {
                android.util.Log.e("SfzPlayer", "MIDI playback: parse returned null (${bytes.size} bytes)")
                messageChannel.trySend(context.getString(R.string.midi_playback_failed))
                return@launch
            }
            android.util.Log.i(
                "SfzPlayer",
                "MIDI playback: ${sequence.events.size} events, ${sequence.durationMs} ms"
            )
            val startedAt = SystemClock.elapsedRealtime()
            _midiPlayback.value = MidiPlaybackState(
                active = true,
                recordingKey = recording.key,
                name = recording.displayName,
                elapsedMs = 0L,
                durationMs = sequence.durationMs
            )
            midiPlaybackTicker = launch {
                while (isActive) {
                    delay(100)
                    val elapsed = (SystemClock.elapsedRealtime() - startedAt)
                        .coerceIn(0L, sequence.durationMs)
                    _midiPlayback.update { it.copy(elapsedMs = elapsed) }
                }
            }
            try {
                for (event in sequence.events) {
                    val remaining = startedAt + event.timeMs - SystemClock.elapsedRealtime()
                    if (remaining > 0L) delay(remaining)
                    if (generation != playbackGeneration) break
                    dispatchPlaybackEvent(event)
                }
                delay(120)
            } finally {
                midiPlaybackTicker?.cancel()
                midiPlaybackTicker = null
                if (generation == playbackGeneration) {
                    releasePlaybackNotes()
                    _midiPlayback.value = MidiPlaybackState()
                    midiPlaybackJob = null
                }
            }
        }
    }

    fun stopMidiPlayback() {
        playbackGeneration++
        midiPlaybackJob?.cancel()
        midiPlaybackJob = null
        midiPlaybackTicker?.cancel()
        midiPlaybackTicker = null
        releasePlaybackNotes()
        _midiPlayback.value = MidiPlaybackState()
    }

    fun openAudioRecording(recording: RecordingFile) {
        if (!recording.audio) return
        val uri = recordingStore.uriFor(recording)
        if (uri == null) {
            messageChannel.trySend(context.getString(R.string.recorder_open_failed))
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "audio/wav")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            messageChannel.trySend(context.getString(R.string.recorder_open_failed))
        } catch (_: SecurityException) {
            messageChannel.trySend(context.getString(R.string.recorder_open_failed))
        }
    }

    fun shareRecording(recording: RecordingFile) {
        val uri = recordingStore.uriFor(recording) ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = recordingStore.mimeType(recording)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, null).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            messageChannel.trySend(context.getString(R.string.recorder_share_failed))
        }
    }

    private fun dispatchPlaybackEvent(event: MidiPlaybackEvent) {
        val channel = event.status and 0x0f
        when (event.status and 0xf0) {
            0x90 -> {
                if (event.data2 == 0) {
                    engine.noteOff(event.data1, channel)
                    playbackNotes.remove(channel * 128 + event.data1)
                    setMidiActiveNote(event.data1, false)
                } else {
                    engine.noteOn(event.data1, event.data2, channel)
                    playbackNotes.add(channel * 128 + event.data1)
                    setMidiActiveNote(event.data1, true)
                }
            }
            0x80 -> {
                engine.noteOff(event.data1, channel)
                playbackNotes.remove(channel * 128 + event.data1)
                setMidiActiveNote(event.data1, false)
            }
            0xB0 -> {
                engine.controlChange(channel, event.data1, event.data2)
                if (event.data1 == 120 || event.data1 == 123) {
                    playbackNotes.removeAll { (it / 128) == channel }
                    clearMidiActiveNotes()
                }
                if (event.data1 == 64) {
                    if (event.data2 >= 64) {
                        playbackSustainChannels.add(channel)
                    } else {
                        playbackSustainChannels.remove(channel)
                    }
                    _sustain.value = event.data2 >= 64
                }
            }
            0xE0 -> {
                engine.pitchBend(channel, event.data1 or (event.data2 shl 7))
            }
        }
    }

    private fun releasePlaybackNotes() {
        for (key in playbackNotes) {
            val channel = key / 128
            val note = key % 128
            engine.noteOff(note, channel)
            _midiActiveNotes.update { it - note }
        }
        playbackNotes.clear()
        for (channel in playbackSustainChannels) {
            engine.controlChange(channel, 64, 0)
        }
        if (playbackSustainChannels.isNotEmpty()) {
            playbackSustainChannels.clear()
            _sustain.value = false
        }
    }


    fun loadPreset(preset: Preset) {
        rememberEffectsForUndo("preset:${preset.id}")
        _effects.value = preset.effects
        _baseEffects.value = preset.effects
        _activePresetId.value = preset.id
        engine.applyEffects(preset.effects)
        container.settings.saveEffects(preset.effects)
        messageChannel.trySend(context.getString(R.string.presets_loaded, preset.name))
    }

    fun savePreset(name: String) {
        if (name.isBlank()) {
            messageChannel.trySend(context.getString(R.string.presets_name_required))
            return
        }
        val preset = container.presets.save(name, _effects.value)
        _activePresetId.value = preset.id
        _baseEffects.value = preset.effects
        messageChannel.trySend(context.getString(R.string.presets_saved))
    }

    fun deletePreset(preset: Preset) {
        if (preset.factory) {
            messageChannel.trySend(context.getString(R.string.presets_factory_readonly))
            return
        }
        container.presets.delete(preset)
        if (_activePresetId.value == preset.id) {
            _activePresetId.value = null
            _baseEffects.value = _effects.value
        }
        messageChannel.trySend(context.getString(R.string.presets_deleted))
    }

    fun exportPresets(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val exported = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(container.presets.exportJson().toByteArray(Charsets.UTF_8))
                } != null
            }.getOrDefault(false)
            messageChannel.trySend(
                context.getString(
                    if (exported) R.string.presets_exported
                    else R.string.presets_export_failed
                )
            )
        }
    }

    fun importPresets(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            val imported = raw?.let { container.presets.importJson(it) } ?: 0
            messageChannel.trySend(
                context.getString(
                    if (imported > 0) R.string.presets_imported
                    else R.string.presets_import_failed
                )
            )
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val exported = runCatching {
                val root = JSONObject().apply {
                    put("version", 1)
                    put("settings", container.settings.exportJson())
                    put("presets", JSONObject(container.presets.exportJson()))
                    put("themes", JSONObject(container.themes.exportJson()))
                }
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(root.toString(2).toByteArray(Charsets.UTF_8))
                } != null
            }.getOrDefault(false)
            messageChannel.trySend(
                context.getString(
                    if (exported) R.string.backup_exported else R.string.backup_export_failed
                )
            )
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val root = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                    JSONObject(it.readText())
                }
            }.getOrNull()
            val imported = root != null && runCatching {
                root.optJSONObject("settings")?.let { container.settings.importJson(it) }
                root.optJSONObject("presets")?.let { container.presets.importJson(it.toString()) }
                root.optJSONObject("themes")?.let { container.themes.importJson(it.toString()) }
                true
            }.getOrDefault(false)
            if (imported) {
                withContext(Dispatchers.Main) {
                    val restored = container.settings.settings.value
                    val effects = container.settings.loadEffects()
                    _effects.value = effects
                    _baseEffects.value = effects
                    _activePresetId.value = null
                    engine.applyEffects(effects)
                    metronomeController.reset(restored)
                    applyMpePitchBendRanges()
                    startAudioEngine()
                    syncBackgroundAudio()
                }
            }
            messageChannel.trySend(
                context.getString(
                    if (imported) R.string.backup_imported else R.string.backup_import_failed
                )
            )
        }
    }

    // ---------------------------------------------------------------- MIDI

    fun refreshMidi() {
        _midiSupported.value = midi.isAvailable
        _needsBluetoothPermission.value = checkBluetoothPermission()
        midi.refresh()
        ensureLastMidiConnected()
    }

    fun onBluetoothPermissionResult() {
        _needsBluetoothPermission.value = checkBluetoothPermission()
        midi.refresh()
        ensureLastMidiConnected()
    }

    fun connectMidi(descriptor: MidiDeviceDescriptor) {
        container.settings.setLastMidiDevice(descriptor.id, descriptor.name)
        midi.connect(descriptor)
    }

    fun disconnectMidi(descriptor: MidiDeviceDescriptor) {
        midi.disconnect(descriptor.id)
        if (settings.value.lastMidiDeviceId == descriptor.id ||
            settings.value.lastMidiDeviceName == descriptor.name
        ) {
            val remaining = midi.connected.value - descriptor.id
            val nextId = remaining.firstOrNull()
            val nextName = nextId?.let { id -> midi.devices.value.firstOrNull { it.id == id }?.name }
            container.settings.setLastMidiDevice(nextId, nextName)
        }
        _midiActiveNotes.value = emptySet()
        clearChordNotes()
    }

    /**
     * Reconnects the last selected device after launch, a device callback or
     * an app resume. The ID is preferred, but a device whose Android ID changed
     * is matched by its stable display name.
     */
    fun ensureLastMidiConnected() {
        val current = settings.value
        val lastId = current.lastMidiDeviceId
        val lastName = current.lastMidiDeviceName
        if (lastId == null && lastName == null) return
        if (lastId != null && (lastId in midi.connected.value || lastId in midi.connecting.value)) {
            return
        }
        val device = midi.devices.value.firstOrNull { lastId != null && it.id == lastId }
            ?: midi.devices.value.firstOrNull {
                lastName != null && it.name.equals(lastName, ignoreCase = true)
            }
            ?: return
        if (device.id in midi.connected.value || device.id in midi.connecting.value) return
        if (device.transport == MidiTransport.Bluetooth && !checkBluetoothPermission()) return
        container.settings.setLastMidiDevice(device.id, device.name)
        midi.connect(device)
    }

    fun setMidiChannel(channel: Int) {
        container.settings.update { it.copy(midiChannel = channel.coerceIn(0, 16)) }
    }

    fun setPitchBendRange(semitones: Int) {
        val value = semitones.coerceIn(1, 24)
        container.settings.update { it.copy(pitchBendRange = value) }
        engine.setPitchBendRange(value.toFloat())
        applyMpePitchBendRanges()
    }

    fun setMpeEnabled(enabled: Boolean) {
        container.settings.update { it.copy(mpeEnabled = enabled) }
        applyMpePitchBendRanges()
    }

    fun setMpePitchBendRange(semitones: Int) {
        val value = semitones.coerceIn(1, 96)
        container.settings.update { it.copy(mpePitchBendRange = value) }
        applyMpePitchBendRanges()
    }

    fun setMidiClockSync(enabled: Boolean) {
        container.settings.update { it.copy(midiClockSync = enabled) }
        if (!enabled) {
            midiClockTracker.reset()
            midiClockPulseCount = 0
            _midiClockBpm.value = 0f
        }
    }

    private fun applyMpePitchBendRanges() {
        val current = settings.value
        for (channel in 0 until 16) {
            val semitones = if (current.mpeEnabled && channel != 0) {
                current.mpePitchBendRange
            } else {
                current.pitchBendRange
            }
            engine.setChannelPitchBendRange(channel, semitones.toFloat())
        }
    }

    fun setVelocityCurve(curve: com.astrako.sfzplayer.settings.VelocityCurve) {
        container.settings.update { it.copy(velocityCurve = curve) }
        scheduleProfileSave()
    }

    fun setTouchVelocity(enabled: Boolean) {
        container.settings.update { it.copy(touchVelocity = enabled) }
        scheduleProfileSave()
    }

    override fun onMidiRealtime(message: Int) {
        if (!settings.value.midiClockSync) return
        when (message) {
            0xF8 -> {
                midiClockPulseCount++
                val bpm = midiClockTracker.pulse(System.nanoTime()) ?: return
                if (midiClockPulseCount % 6 == 0) {
                    _midiClockBpm.value = bpm.toFloat()
                }
                if (midiClockPulseCount % 24 == 0) {
                    setMetronomeBpm(bpm.roundToInt())
                }
            }
            0xFA, 0xFB -> {
                midiClockTracker.reset()
                midiClockPulseCount = 0
            }
            0xFC -> {
                midiClockTracker.reset()
                midiClockPulseCount = 0
                _midiClockBpm.value = 0f
            }
        }
    }

    override fun onMidiEvent(event: MidiEvent) {
        if (!channelAllowed(event.channel)) return
        logMidiEvent(event)
        when (event) {
            is MidiEvent.NoteOn -> {
                val velocity = settings.value.velocityCurve.apply(event.velocity)
                addChordNote(event.note)
                if (settings.value.arpEnabled) {
                    arpNoteOn(event.note, velocity, event.channel)
                } else {
                    engine.noteOn(event.note, velocity, event.channel)
                    if (event.velocity <= 0) {
                        midiRecorder.noteOff(event.note, event.channel)
                    } else {
                        midiRecorder.noteOn(event.note, event.velocity, event.channel)
                    }
                }
                ensureMidiNoteVisible(event.note)
                setMidiActiveNote(event.note, true)
                _lastMidi.value = context.getString(
                    R.string.midi_note_on,
                    noteName(event.note),
                    velocity
                )
            }
            is MidiEvent.NoteOff -> {
                removeChordNote(event.note)
                if (settings.value.arpEnabled) {
                    arpNoteOff(event.note)
                } else {
                    engine.noteOff(event.note, event.channel)
                    midiRecorder.noteOff(event.note, event.channel)
                }
                setMidiActiveNote(event.note, false)
                _lastMidi.value = context.getString(R.string.midi_note_off, noteName(event.note))
            }
            is MidiEvent.ControlChange -> {
                engine.controlChange(event.channel, event.controller, event.value)
                midiRecorder.controlChange(event.controller, event.value, event.channel)
                updateMidiControls(event.controller, event.value)
                handleMidiLearn(event.controller, event.value)
                applyMidiMappings(event.controller, event.value)
                if (event.controller == 120 || event.controller == 123) {
                    clearMidiActiveNotes()
                }
                if (event.controller == 64) {
                    _sustain.value = event.value >= 64
                    _lastMidi.value = context.getString(
                        if (event.value >= 64) R.string.midi_sustain_on else R.string.midi_sustain_off
                    )
                } else {
                    _lastMidi.value = context.getString(
                        R.string.midi_cc,
                        event.controller,
                        event.value
                    )
                }
            }
            is MidiEvent.ProgramChange -> {
                _lastMidi.value = context.getString(R.string.midi_program_change, event.program + 1)
                loadSetlistProgram(event.program)
            }
            is MidiEvent.ChannelPressure -> {
                engine.controlChange(event.channel, 1, event.pressure)
                engine.channelPressure(event.channel, event.pressure)
                updateMidiControls(1, event.pressure)
                _lastMidi.value = context.getString(R.string.midi_aftertouch, event.pressure)
            }
            is MidiEvent.PolyPressure -> {
                engine.controlChange(event.channel, 1, event.pressure)
                engine.polyPressure(event.note, event.pressure, event.channel)
                updateMidiControls(1, event.pressure)
                _lastMidi.value = context.getString(
                    R.string.midi_poly_aftertouch,
                    noteName(event.note),
                    event.pressure
                )
            }
            is MidiEvent.PitchBend -> {
                engine.pitchBend(event.channel, event.value)
                midiRecorder.pitchBend(event.value, event.channel)
                _lastMidi.value = context.getString(R.string.midi_pitch_bend, event.value - 8192)
            }
        }
    }

    private fun logMidiEvent(event: MidiEvent) {
        val channel = event.channel + 1
        val line = when (event) {
            is MidiEvent.NoteOn -> "Note On  ${noteName(event.note)}  v${event.velocity}  ch$channel"
            is MidiEvent.NoteOff -> "Note Off ${noteName(event.note)}  ch$channel"
            is MidiEvent.ControlChange ->
                "CC${event.controller} = ${event.value}  ch$channel"
            is MidiEvent.ProgramChange -> "Program ${event.program + 1}  ch$channel"
            is MidiEvent.ChannelPressure -> "Channel pressure ${event.pressure}  ch$channel"
            is MidiEvent.PolyPressure ->
                "Poly pressure ${noteName(event.note)} = ${event.pressure}  ch$channel"
            is MidiEvent.PitchBend -> "Pitch bend ${event.value - 8192}  ch$channel"
        }
        _midiMonitor.update { (it + line).takeLast(40) }
    }

    fun clearMidiMonitor() {
        _midiMonitor.value = emptyList()
    }

    override fun onMidiError(message: String) {
        clearMidiActiveNotes()
        clearChordNotes()
        messageChannel.trySend(message)
    }

    private fun setMidiActiveNote(note: Int, active: Boolean) {
        if (note !in 0..127) return
        val index = note / 64
        val bit = 1L shl (note % 64)
        while (true) {
            val current = midiActiveMask.get(index)
            val updated = if (active) current or bit else current and bit.inv()
            if (midiActiveMask.compareAndSet(index, current, updated)) return
        }
    }

    private fun clearMidiActiveNotes() {
        midiActiveMask.set(0, 0L)
        midiActiveMask.set(1, 0L)
    }

    private fun publishMidiActiveNotes() {
        val mask0 = midiActiveMask.get(0)
        val mask1 = midiActiveMask.get(1)
        if (mask0 == lastMidiMask0 && mask1 == lastMidiMask1) return
        lastMidiMask0 = mask0
        lastMidiMask1 = mask1
        val notes = HashSet<Int>()
        var bits = mask0
        while (bits != 0L) {
            val bit = java.lang.Long.numberOfTrailingZeros(bits)
            notes.add(bit)
            bits = bits and (bits - 1)
        }
        bits = mask1
        while (bits != 0L) {
            val bit = java.lang.Long.numberOfTrailingZeros(bits)
            notes.add(64 + bit)
            bits = bits and (bits - 1)
        }
        _midiActiveNotes.value = notes
    }

    private fun updateMidiControls(controller: Int, value: Int) {
        _midiControls.update { current ->
            when (controller) {
                1 -> current.copy(modulation = value)
                7 -> current.copy(volume = value)
                10 -> current.copy(pan = value)
                11 -> current.copy(expression = value)
                67 -> current.copy(softPedal = value >= 64)
                71 -> current.copy(resonance = value)
                74 -> current.copy(brightness = value)
                121 -> MidiControlState()
                else -> current
            }
        }
    }

    fun startMidiLearn(target: MidiTarget) {
        _midiLearnTarget.value = target.key
        messageChannel.trySend(context.getString(R.string.midi_learn_waiting))
    }

    fun cancelMidiLearn() {
        _midiLearnTarget.value = null
    }

    fun deleteMidiMapping(controller: Int) {
        val updated = settings.value.midiMappings.filterNot { it.controller == controller }
        container.settings.update { it.copy(midiMappings = updated) }
        _midiMappings.value = updated
    }

    private fun handleMidiLearn(controller: Int, value: Int) {
        val target = _midiLearnTarget.value ?: return
        if (controller < 0 || controller > 127) return
        // Ignore the sustain/all-notes controllers so a learn action does not
        // accidentally steal a performance pedal.
        if (controller == 64 || controller == 120 || controller == 121 || controller == 123) return
        val updated = settings.value.midiMappings
            .filterNot { it.controller == controller } + MidiMapping(controller, target)
        container.settings.update { it.copy(midiMappings = updated) }
        _midiMappings.value = updated
        _midiLearnTarget.value = null
        messageChannel.trySend(context.getString(R.string.midi_learn_done, controller))
        applyMidiMappings(controller, value)
    }

    private fun applyMidiMappings(controller: Int, value: Int) {
        val mappings = settings.value.midiMappings
        if (mappings.isEmpty()) return
        val normalized = value.coerceIn(0, 127) / 127f
        for (mapping in mappings) {
            if (mapping.controller != controller) continue
            val target = MidiTarget.fromKey(mapping.target) ?: continue
            val targetValue = when (target) {
                MidiTarget.FilterCutoff -> 20f * (18000f / 20f).pow(normalized)
                MidiTarget.FilterResonance,
                MidiTarget.FilterMix,
                MidiTarget.ReverbMix,
                MidiTarget.DelayMix,
                MidiTarget.DriveAmount,
                MidiTarget.ChorusMix,
                MidiTarget.PhaserMix,
                MidiTarget.TremoloDepth -> normalized
                MidiTarget.MasterGain -> -24f + normalized * 36f
                MidiTarget.CompressorThreshold -> -60f + normalized * 60f
                MidiTarget.CompressorMakeup -> normalized * 24f
                MidiTarget.LimiterCeiling -> -12f + normalized * 12f
                MidiTarget.EqLow,
                MidiTarget.EqMid,
                MidiTarget.EqHigh -> -12f + normalized * 24f
                MidiTarget.FilterEnabled,
                MidiTarget.ReverbEnabled,
                MidiTarget.DelayEnabled,
                MidiTarget.DriveEnabled,
                MidiTarget.CompressorEnabled,
                MidiTarget.LimiterEnabled -> if (value >= 64) 1f else 0f
            }
            setEffectParam(target.key, targetValue)
        }
    }

    private fun loadSetlistProgram(program: Int) {
        val ids = settings.value.setlistIds
        if (program !in ids.indices) return
        val entry = container.instruments.find(ids[program]) ?: return
        loadInstrument(entry, slot = 0)
        messageChannel.trySend(context.getString(R.string.midi_program_loaded, entry.displayName))
    }

    fun loadSetlistRelative(delta: Int) {
        val ids = settings.value.setlistIds
        if (ids.isEmpty()) return
        val currentId = _currentEntry.value?.id
        val current = currentId?.let { ids.indexOf(it) }?.takeIf { it >= 0 } ?: 0
        val next = (current + delta).mod(ids.size)
        val entry = container.instruments.find(ids[next]) ?: return
        loadInstrument(entry, slot = 0)
        messageChannel.trySend(context.getString(R.string.midi_program_loaded, entry.displayName))
    }

    private fun channelAllowed(channel: Int): Boolean {
        if (settings.value.mpeEnabled) return true
        val selected = settings.value.midiChannel
        return selected == 0 || channel == selected - 1
    }

    // ------------------------------------------------------------- keyboard

    fun setSustain(on: Boolean) {
        _sustain.value = on
        engine.controlChange(0, 64, if (on) 127 else 0)
        midiRecorder.controlChange(64, if (on) 127 else 0, 0)
    }

    fun toggleSustain() = setSustain(!_sustain.value)

    private fun addChordNote(note: Int) {
        chordInputCounts[note] = (chordInputCounts[note] ?: 0) + 1
        refreshChord()
    }

    private fun removeChordNote(note: Int) {
        val count = chordInputCounts[note] ?: return
        if (count <= 1) chordInputCounts.remove(note) else chordInputCounts[note] = count - 1
        refreshChord()
    }

    private fun refreshChord() {
        val notes = if (settings.value.arpEnabled) arpHeld.keys else chordInputCounts.keys
        _currentChord.value = ChordDetector.display(notes)
    }

    private fun clearChordNotes() {
        chordInputCounts.clear()
        _currentChord.value = null
    }

    private fun releaseArpNote() {
        val note = arpNote ?: return
        arpNote = null
        engine.noteOff(note.note, note.channel)
        midiRecorder.noteOff(note.note, note.channel)
    }

    private fun stopArp(clearHeld: Boolean = true) {
        arpJob?.cancel()
        arpJob = null
        releaseArpNote()
        if (clearHeld) {
            arpHeld.clear()
            physicalHeld.clear()
        }
        refreshChord()
    }

    private fun arpNoteOn(note: Int, velocity: Int, channel: Int) {
        val current = settings.value
        if (current.arpEnabled) {
            if (current.keyboardLatch && physicalHeld.isEmpty() && arpHeld.isNotEmpty()) {
                releaseArpNote()
                arpHeld.clear()
            }
            physicalHeld.add(note)
            arpHeld[note] = ArpHeldNote(note, velocity, channel)
            refreshChord()
            if (arpJob?.isActive != true) startArp()
        }
    }

    private fun arpNoteOff(note: Int) {
        physicalHeld.remove(note)
        if (!settings.value.keyboardLatch) arpHeld.remove(note)
        if (arpHeld.isEmpty()) stopArp(clearHeld = false) else refreshChord()
    }

    private fun startArp() {
        arpJob = viewModelScope.launch {
            var step = 0
            try {
                while (isActive && arpHeld.isNotEmpty()) {
                    val notes = arpHeld.values.sortedBy { it.note }
                    if (notes.isEmpty()) break
                    val pattern = settings.value.arpPattern
                    val index = Arpeggiator.index(
                        pattern, step, notes.size
                    ) { arpRandom.nextInt(notes.size) }
                    val beatMs = 60000.0 /
                        metronomeController.state.value.bpm.coerceAtLeast(30)
                    val divisor = when (settings.value.arpRate) {
                        0 -> 1.0
                        1 -> 2.0
                        2 -> 4.0
                        else -> 8.0
                    }
                    val stepMs = (beatMs / divisor).roundToInt().coerceAtLeast(20)
                    val gateMs = (stepMs * settings.value.arpGate)
                        .roundToInt()
                        .coerceIn(5, stepMs - 1)
                    val selected = notes[index]
                    releaseArpNote()
                    arpNote = selected
                    engine.noteOn(selected.note, selected.velocity, selected.channel)
                    midiRecorder.noteOn(selected.note, selected.velocity, selected.channel)
                    delay(gateMs.toLong())
                    releaseArpNote()
                    delay((stepMs - gateMs).coerceAtLeast(1).toLong())
                    step++
                }
            } finally {
                releaseArpNote()
            }
        }
    }

    fun touchNoteOn(note: Int, rawVelocity: Int) {
        val shaped = settings.value.velocityCurve.apply(rawVelocity)
        addChordNote(note)
        if (settings.value.arpEnabled) {
            arpNoteOn(note, shaped, 0)
            return
        }
        engine.noteOn(note, shaped, 0)
        midiRecorder.noteOn(note, shaped, 0)
    }

    fun touchNoteOff(note: Int) {
        removeChordNote(note)
        if (settings.value.arpEnabled) {
            arpNoteOff(note)
            return
        }
        engine.noteOff(note, 0)
        midiRecorder.noteOff(note, 0)
    }

    fun panic() {
        stopArp()
        clearChordNotes()
        stopMidiPlayback()
        for (channel in 0 until 16) {
            engine.controlChange(channel, 121, 0)
            midiRecorder.allNotesOff(channel)
            midiRecorder.controlChange(123, 0, channel)
        }
        engine.allSoundOff()
        _sustain.value = false
        _lastMidi.value = null
        clearMidiActiveNotes()
        _midiActiveNotes.value = emptySet()
        _midiControls.value = MidiControlState()
    }

    fun setKeyboardVisible(visible: Boolean) {
        _keyboardVisible.value = visible
    }

    fun shiftOctave(delta: Int) {
        _octave.update { (it + delta).coerceIn(0, 7) }
    }

    private fun ensureMidiNoteVisible(note: Int) {
        val base = (_octave.value + 1) * 12
        if (note < base || note > base + 24) {
            _octave.value = (note / 12 - 1).coerceIn(0, 7)
        }
    }

    // ------------------------------------------------------------- settings

    fun setPerformanceMode(mode: Int) {
        val value = mode.coerceIn(0, 2)
        container.settings.update { it.copy(performanceMode = value) }
        engine.setPerformanceMode(value)
        if (value != 0) restoreSecondaryFromSettings()
    }

    fun setSecondaryInstrument(entry: InstrumentEntry?) {
        if (entry == null) {
            secondaryLoadJob?.cancel()
            engine.unloadInstrument(1)
            _secondaryEntry.value = null
            _secondaryInstrument.value = null
            container.settings.update { it.copy(secondaryInstrumentId = null) }
            return
        }
        container.settings.update { it.copy(secondaryInstrumentId = entry.id) }
        loadInstrument(entry, slot = 1)
    }

    fun setSplitNote(note: Int) {
        val value = note.coerceIn(0, 127)
        container.settings.update { it.copy(splitNote = value) }
        engine.setSplitNote(value)
    }

    fun setSecondaryVolume(db: Float) {
        val value = db.coerceIn(-60f, 12f)
        container.settings.update { it.copy(secondaryVolumeDb = value) }
        engine.setSlotVolume(1, value)
    }

    fun setSecondaryTranspose(semitones: Int) {
        val value = semitones.coerceIn(-48, 48)
        container.settings.update { it.copy(secondaryTranspose = value) }
        engine.setSlotTranspose(1, value)
    }

    fun setPrimaryTranspose(semitones: Int) {
        val value = semitones.coerceIn(-48, 48)
        container.settings.update { it.copy(primaryTranspose = value) }
        engine.setSlotTranspose(0, value)
        scheduleProfileSave()
    }

    fun toggleFavorite(id: String) {
        val current = settings.value.favoriteIds
        val updated = if (id in current) current - id else current + id
        container.settings.update { it.copy(favoriteIds = updated) }
    }

    fun toggleSetlist(id: String) {
        val current = settings.value.setlistIds
        val updated = if (id in current) current - id else current + id
        container.settings.update { it.copy(setlistIds = updated) }
    }

    fun setAudioFocus(enabled: Boolean) {
        container.settings.update { it.copy(audioFocus = enabled) }
        if (enabled) {
            if (!audioFocus.request()) {
                messageChannel.trySend(context.getString(R.string.audio_focus_unavailable))
            }
        } else {
            audioFocus.abandon()
        }
    }

    fun setPerInstrumentSettings(enabled: Boolean) {
        container.settings.update { it.copy(perInstrumentSettings = enabled) }
        if (enabled) saveCurrentProfileNow()
    }

    fun setRecordingFormat(format: Int) {
        if (_recorder.value.active) return
        container.settings.update { it.copy(recordingFormat = format.coerceIn(0, 4)) }
    }

    fun setRecordMetronome(enabled: Boolean) {
        if (_recorder.value.active) return
        container.settings.update { it.copy(recordMetronome = enabled) }
        engine.setRecordMetronome(enabled)
    }

    fun setRecordCountInBars(bars: Int) {
        if (_recorder.value.active) return
        container.settings.update { it.copy(recordCountInBars = bars.coerceIn(0, 4)) }
    }

    fun setRecordMaxMinutes(minutes: Int) {
        if (_recorder.value.active) return
        container.settings.update { it.copy(recordMaxMinutes = minutes.coerceIn(0, 240)) }
    }

    fun resetAudioStats() {
        engine.resetAudioStats()
        _engineStatus.value = engine.status()
        messageChannel.trySend(context.getString(R.string.settings_stats_reset))
    }

    fun exportDiagnostics() {
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val root = context.getExternalFilesDir(null) ?: context.filesDir
                val dir = File(root, "diagnostics").apply { mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                val file = File(dir, "sfz-player-diagnostics-$stamp.txt")
                val status = engine.status()
                val current = settings.value
                val text = buildString {
                    appendLine("SFZ Player diagnostics")
                    appendLine("Generated: ${Date()}")
                    appendLine("Package: ${context.packageName}")
                    appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                    appendLine()
                    appendLine("Audio status:")
                    appendLine("Engine model: running=${status.running} rate=${status.sampleRate} burst=${status.framesPerBurst} buffer=${status.bufferFrames} latency=${status.latencyMs}ms api=${status.audioApi} sharing=${status.sharingMode} xRuns=${status.xRuns}")
                    appendLine("DSP load=${status.dspLoad} p99=${status.callbackP99Us}us max=${status.callbackMaxUs}us hint=${status.performanceHint}")
                    appendLine()
                    appendLine("Settings:")
                    appendLine("bufferFrames=${current.bufferFrames} polyphony=${current.polyphony} maxLayers=${current.maxLayersPerNote}")
                    appendLine("performanceMode=${current.performanceMode} split=${current.splitNote} secondary=${current.secondaryInstrumentId}")
                    appendLine("secondaryVolume=${current.secondaryVolumeDb} secondaryTranspose=${current.secondaryTranspose}")
                    appendLine("sampleRate=${current.sampleRate} midiChannel=${current.midiChannel} velocityCurve=${current.velocityCurve}")
                    appendLine("recordingFormat=${current.recordingFormat} recordMetronome=${current.recordMetronome} countIn=${current.recordCountInBars}")
                    appendLine("audioFocus=${current.audioFocus} perInstrument=${current.perInstrumentSettings}")
                    appendLine()
                    appendLine("Primary instrument: ${_currentInstrument.value?.displayName ?: "none"}")
                    appendLine("Secondary instrument: ${_secondaryInstrument.value?.displayName ?: "none"}")
                    appendLine()
                    appendLine("Load report:")
                    appendLine(engine.loadReportJson())
                    appendLine()
                    appendLine("Effects:")
                    appendLine(_effects.value.toJson().toString(2))
                    appendLine()
                    appendLine("MIDI mappings:")
                    current.midiMappings.forEach { appendLine("CC ${it.controller} -> ${it.target}") }
                }
                file.writeText(text)
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "SFZ Player diagnostics")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val chooser = Intent.createChooser(intent, "SFZ Player diagnostics").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
            if (result.isFailure) {
                messageChannel.trySend(context.getString(R.string.settings_diagnostics_failed))
            }
        }
    }

    fun setSampleRate(rate: Int) {
        val capabilities = audioRoutes.capabilities.value
        val allowed = rate <= 0 ||
            (rate <= capabilities.maxSampleRate && rate in capabilities.supportedSampleRates)
        container.settings.update { it.copy(sampleRate = if (allowed) rate else 0) }
        restartAudio()
    }

    fun setBufferFrames(frames: Int) {
        container.settings.update { it.copy(bufferFrames = frames) }
        restartAudio()
    }

    fun setPolyphony(voices: Int) {
        val value = voices.coerceIn(8, 128)
        container.settings.update { it.copy(polyphony = value) }
        engine.setPolyphony(value)
        scheduleProfileSave()
    }

    fun setMaxLayersPerNote(layers: Int) {
        val value = layers.coerceIn(1, 128)
        container.settings.update { it.copy(maxLayersPerNote = value) }
        engine.setMaxLayersPerNote(value)
        scheduleProfileSave()
    }

    fun setKeepScreenOn(enabled: Boolean) {
        container.settings.update { it.copy(keepScreenOn = enabled) }
    }

    fun setTheme(mode: com.astrako.sfzplayer.settings.ThemeMode) {
        container.settings.update { it.copy(theme = mode) }
    }

    fun setCustomTheme(colors: com.astrako.sfzplayer.settings.CustomThemeColors) {
        container.settings.update { it.copy(customTheme = colors) }
    }

    fun saveCustomTheme(name: String, colors: CustomThemeColors) {
        val theme = container.themes.save(name, colors)
        container.settings.update {
            it.copy(theme = com.astrako.sfzplayer.settings.ThemeMode.Custom, customTheme = theme.colors)
        }
        messageChannel.trySend(context.getString(R.string.settings_theme_saved, theme.name))
    }

    fun applySavedTheme(theme: SavedTheme) {
        container.settings.update {
            it.copy(
                theme = com.astrako.sfzplayer.settings.ThemeMode.Custom,
                customTheme = theme.colors
            )
        }
    }

    fun deleteSavedTheme(theme: SavedTheme) {
        container.themes.delete(theme)
        messageChannel.trySend(context.getString(R.string.settings_theme_deleted))
    }

    fun exportThemes(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val exported = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(container.themes.exportJson().toByteArray(Charsets.UTF_8))
                } != null
            }.getOrDefault(false)
            messageChannel.trySend(
                context.getString(
                    if (exported) R.string.settings_themes_exported
                    else R.string.settings_themes_export_failed
                )
            )
        }
    }

    fun importThemes(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            val imported = raw?.let { container.themes.importJson(it) } ?: 0
            messageChannel.trySend(
                context.getString(
                    if (imported > 0) R.string.settings_themes_imported
                    else R.string.settings_themes_import_failed
                )
            )
        }
    }

    fun setThemeVariant(variant: com.astrako.sfzplayer.settings.ThemeVariant) {
        container.settings.update { it.copy(themeVariant = variant) }
    }

    fun setDynamicColor(enabled: Boolean) {
        container.settings.update { it.copy(dynamicColor = enabled) }
    }

    fun setUiMode(mode: com.astrako.sfzplayer.settings.UiMode) {
        container.settings.update { it.copy(uiMode = mode) }
    }

    fun setUiFontScale(scale: Float) {
        container.settings.update { it.copy(uiFontScale = scale.coerceIn(0.8f, 1.4f)) }
    }

    fun setUiFontFamily(family: com.astrako.sfzplayer.settings.UiFontFamily) {
        container.settings.update { it.copy(uiFontFamily = family) }
    }

    fun setUiDensity(density: com.astrako.sfzplayer.settings.UiDensity) {
        container.settings.update { it.copy(uiDensity = density) }
    }

    fun setKeyboardSkin(skin: com.astrako.sfzplayer.settings.KeyboardSkin) {
        container.settings.update { it.copy(keyboardSkin = skin) }
    }

    fun setKeyboardFull88(enabled: Boolean) {
        container.settings.update { it.copy(keyboardFull88 = enabled) }
    }

    fun setKeyboardNoteLabels(enabled: Boolean) {
        container.settings.update { it.copy(keyboardNoteLabels = enabled) }
    }

    fun setKeyboardLatch(enabled: Boolean) {
        container.settings.update { it.copy(keyboardLatch = enabled) }
        if (!enabled) {
            arpHeld.keys.retainAll(physicalHeld)
            if (arpHeld.isEmpty()) stopArp(clearHeld = false)
        }
        refreshChord()
    }

    fun setArpEnabled(enabled: Boolean) {
        container.settings.update { it.copy(arpEnabled = enabled) }
        if (!enabled) stopArp() else refreshChord()
    }

    fun setArpRate(rate: Int) {
        container.settings.update { it.copy(arpRate = rate.coerceIn(0, 3)) }
    }

    fun setArpPattern(pattern: Int) {
        container.settings.update { it.copy(arpPattern = pattern.coerceIn(0, 3)) }
    }

    fun setArpGate(gate: Float) {
        container.settings.update { it.copy(arpGate = gate.coerceIn(0.05f, 0.95f)) }
    }

    fun setDashboardCards(cards: List<String>) {
        container.settings.update {
            it.copy(
                dashboardCards = cards.distinct().ifEmpty {
                    com.astrako.sfzplayer.settings.DefaultDashboardCards
                }
            )
        }
    }

    fun setKeyboardHeight(dp: Int) {
        container.settings.update { it.copy(keyboardHeightDp = dp.coerceIn(0, 320)) }
    }

    fun setKeyboardZoom(zoom: Float) {
        container.settings.update { it.copy(keyboardZoom = zoom.coerceIn(0.75f, 2f)) }
    }

    fun setRecordingTree(uri: Uri?) {
        if (uri == null) {
            container.settings.update { it.copy(recordingTreeUri = null) }
            refreshRecordings()
            return
        }
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: SecurityException) {
        }
        container.settings.update { it.copy(recordingTreeUri = uri.toString()) }
        refreshRecordings()
    }

    fun resetSettings() {
        stopArp()
        val currentId = _currentEntry.value?.id
        container.settings.reset()
        if (currentId != null) container.settings.setLastInstrument(currentId)
        val defaults = container.settings.settings.value
        metronomeController.reset(defaults)
        _recorder.update {
            it.copy(
                audioEnabled = defaults.recordAudio,
                midiEnabled = defaults.recordMidi,
                countIn = false,
                countInRemainingMs = 0L
            )
        }
        _midiMappings.value = emptyList()
        _midiLearnTarget.value = null
        clearMidiActiveNotes()
        _secondaryEntry.value = null
        _secondaryInstrument.value = null
        engine.unloadInstrument(1)
        engine.setPolyphony(settings.value.polyphony)
        engine.setMaxLayersPerNote(settings.value.maxLayersPerNote)
        engine.setPitchBendRange(settings.value.pitchBendRange.toFloat())
        engine.setRecordMetronome(defaults.recordMetronome)
        applyPerformanceSettings()
        if (defaults.audioFocus) audioFocus.request() else audioFocus.abandon()
        startAudioEngine()
        syncBackgroundAudio()
        messageChannel.trySend(context.getString(R.string.settings_reset_done))
    }

    fun onAppPaused() {
        saveCurrentProfileNow()
        stopMidiPlayback()
        engine.allSoundOff()
        _sustain.value = false
        engine.controlChange(0, 64, 0)
        clearMidiActiveNotes()
        clearChordNotes()
        countInJob?.cancel()
        countInJob = null
        if (!_recorder.value.active) stopCountInMetronomeIfNeeded()
        _recorder.update { it.copy(countIn = false, countInRemainingMs = 0L) }
    }

    fun checkBluetoothPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun onCleared() {
        super.onCleared()
        saveCurrentProfileNow()
        profileSaveJob?.cancel()
        stopArp()
        clearChordNotes()
        stopMidiPlayback()
        if (_recorder.value.active) stopRecording()
        countInJob?.cancel()
        stopCountInMetronomeIfNeeded()
        recorderTimerJob?.cancel()
        loadJob?.cancel()
        secondaryLoadJob?.cancel()
        importJob?.cancel()
        midi.close()
        audioRoutes.close()
        audioFocus.abandon()
        AudioKeepAliveService.stop(context)
        engine.allSoundOff()
        engine.destroy()
    }

    companion object {
        fun noteName(note: Int): String {
            val names = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
            val octave = note / 12 - 1
            return "${names[note.mod(12)]}$octave"
        }
    }
}

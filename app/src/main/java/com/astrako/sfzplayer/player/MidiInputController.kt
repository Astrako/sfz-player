package com.astrako.sfzplayer.player

import android.content.Context
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.audio.NativeEngine
import com.astrako.sfzplayer.midi.MidiClockTracker
import com.astrako.sfzplayer.midi.MidiController
import com.astrako.sfzplayer.midi.MidiDeviceDescriptor
import com.astrako.sfzplayer.midi.MidiEvent
import com.astrako.sfzplayer.midi.MidiTransport
import com.astrako.sfzplayer.model.MidiTarget
import com.astrako.sfzplayer.settings.MidiMapping
import com.astrako.sfzplayer.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLongArray
import java.util.concurrent.locks.LockSupport
import kotlin.math.pow
import kotlin.math.roundToInt

internal interface MidiInputHost {
    fun onMidiNoteOn(note: Int, shapedVelocity: Int, rawVelocity: Int, channel: Int)
    fun onMidiNoteOff(note: Int, channel: Int)
    fun onMidiControlChange(controller: Int, value: Int, channel: Int)
    fun onMidiProgramChange(program: Int, channel: Int)
    fun onMidiChannelPressure(pressure: Int, channel: Int)
    fun onMidiPolyPressure(note: Int, pressure: Int, channel: Int)
    fun onMidiPitchBend(value: Int, channel: Int)
    fun onMidiSustain(pedal: Boolean)
    fun onMidiClockTempo(bpm: Int)
    fun onMidiEffectParam(key: String, value: Float)
    fun onMidiDisconnected()
    fun onMidiError(message: String)
}

/**
 * Owns MIDI device discovery/connection state, the live monitor, clock sync,
 * MIDI Learn mappings and active-note tracking. Channel events are forwarded
 * to the ViewModel, which remains responsible for instrument/arp/engine work.
 */
internal class MidiInputController(
    private val scope: CoroutineScope,
    private val context: Context,
    private val settings: SettingsRepository,
    private val engine: NativeEngine,
    private val bpm: () -> Int,
    private val checkBluetoothPermission: () -> Boolean,
    private val messages: (String) -> Unit,
    private val host: MidiInputHost
) : MidiController.Listener {
    private val midi = MidiController(context)

    val midiDevices: StateFlow<List<MidiDeviceDescriptor>> = midi.devices
    val connectedMidi: StateFlow<Set<String>> = midi.connected
    val connectingMidi: StateFlow<Set<String>> = midi.connecting

    private val _needsBluetoothPermission = MutableStateFlow(checkBluetoothPermission())
    val needsBluetoothPermission: StateFlow<Boolean> =
        _needsBluetoothPermission.asStateFlow()

    private val _midiSupported = MutableStateFlow(midi.isAvailable)
    val midiSupported: StateFlow<Boolean> = _midiSupported.asStateFlow()

    private val _lastMidi = MutableStateFlow<String?>(null)
    val lastMidi: StateFlow<String?> = _lastMidi.asStateFlow()

    private val _midiMonitor = MutableStateFlow<List<String>>(emptyList())
    val midiMonitor: StateFlow<List<String>> = _midiMonitor.asStateFlow()

    private val _midiControls = MutableStateFlow(MidiControlState())
    val midiControls: StateFlow<MidiControlState> = _midiControls.asStateFlow()

    private val _midiClockBpm = MutableStateFlow(0f)
    val midiClockBpm: StateFlow<Float> = _midiClockBpm.asStateFlow()

    private val _midiLearnTarget = MutableStateFlow<String?>(null)
    val midiLearnTarget: StateFlow<String?> = _midiLearnTarget.asStateFlow()

    private val _midiMappings = MutableStateFlow(settings.settings.value.midiMappings)
    val midiMappings: StateFlow<List<MidiMapping>> = _midiMappings.asStateFlow()

    private val _midiActiveNotes = MutableStateFlow<Set<Int>>(emptySet())
    val midiActiveNotes: StateFlow<Set<Int>> = _midiActiveNotes.asStateFlow()

    private val midiClockTracker = MidiClockTracker()
    private var midiClockPulseCount = 0
    private val clockOutRunning = AtomicBoolean(false)
    private var clockOutThread: Thread? = null
    private val midiActiveMask = AtomicLongArray(2)
    private var lastMidiMask0 = 0L
    private var lastMidiMask1 = 0L

    init {
        midi.listener = this
        refresh()
        scope.launch {
            midi.devices.collect { ensureLastMidiConnected() }
        }
        scope.launch {
            midi.connected.collect { ids ->
                if (ids.isEmpty()) clearMidiActiveNotes()
                if (ids.isNotEmpty() && settings.settings.value.midiClockOut) {
                    startClockOut()
                }
            }
        }
        if (settings.settings.value.midiClockOut) startClockOut()
    }

    fun setMidiClockOut(enabled: Boolean) {
        settings.update { it.copy(midiClockOut = enabled) }
        if (enabled) startClockOut() else stopClockOut()
    }

    fun sendMidiStart() {
        midi.sendToAll(byteArrayOf(0xFA.toByte()))
    }

    fun sendMidiStop() {
        midi.sendToAll(byteArrayOf(0xFC.toByte()))
    }

    fun sendMidiContinue() {
        midi.sendToAll(byteArrayOf(0xFB.toByte()))
    }

    private fun startClockOut() {
        if (clockOutThread?.isAlive == true) return
        if (!midi.hasSendPorts()) {
            messages(context.getString(R.string.midi_clock_out_no_port))
            return
        }
        clockOutRunning.set(true)
        val thread = Thread {
            midi.sendToAll(byteArrayOf(0xFA.toByte()))
            var next = System.nanoTime()
            while (clockOutRunning.get()) {
                midi.sendToAll(byteArrayOf(0xF8.toByte()))
                val interval = 60_000_000_000L / bpm().coerceIn(30, 300) / 24
                next += interval
                val sleep = next - System.nanoTime()
                if (sleep > 0) {
                    LockSupport.parkNanos(sleep)
                } else {
                    next = System.nanoTime()
                }
            }
            midi.sendToAll(byteArrayOf(0xFC.toByte()))
        }
        thread.name = "sfz-midi-clock-out"
        thread.isDaemon = true
        thread.priority = Thread.NORM_PRIORITY
        clockOutThread = thread
        thread.start()
    }

    private fun stopClockOut() {
        clockOutRunning.set(false)
        val thread = clockOutThread
        clockOutThread = null
        thread?.interrupt()
        thread?.join(1000)
    }

    fun refresh() {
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

    fun connect(descriptor: MidiDeviceDescriptor) {
        settings.setLastMidiDevice(descriptor.id, descriptor.name)
        midi.connect(descriptor)
    }

    fun disconnect(descriptor: MidiDeviceDescriptor) {
        midi.disconnect(descriptor.id)
        val current = settings.settings.value
        if (current.lastMidiDeviceId == descriptor.id ||
            current.lastMidiDeviceName == descriptor.name
        ) {
            val remaining = midi.connected.value - descriptor.id
            val nextId = remaining.firstOrNull()
            val nextName = nextId?.let { id ->
                midi.devices.value.firstOrNull { it.id == id }?.name
            }
            settings.setLastMidiDevice(nextId, nextName)
        }
        clearMidiActiveNotes()
        host.onMidiDisconnected()
    }

    fun ensureLastMidiConnected() {
        val current = settings.settings.value
        val lastId = current.lastMidiDeviceId
        val lastName = current.lastMidiDeviceName
        if (lastId == null && lastName == null) return
        if (lastId != null &&
            (lastId in midi.connected.value || lastId in midi.connecting.value)
        ) {
            return
        }
        val device = midi.devices.value.firstOrNull { lastId != null && it.id == lastId }
            ?: midi.devices.value.firstOrNull {
                lastName != null && it.name.equals(lastName, ignoreCase = true)
            }
            ?: return
        if (device.id in midi.connected.value || device.id in midi.connecting.value) return
        if (device.transport == MidiTransport.Bluetooth && !checkBluetoothPermission()) return
        settings.setLastMidiDevice(device.id, device.name)
        midi.connect(device)
    }

    fun setMidiChannel(channel: Int) {
        settings.update { it.copy(midiChannel = channel.coerceIn(0, 16)) }
    }

    fun setPitchBendRange(semitones: Int) {
        val value = semitones.coerceIn(1, 24)
        settings.update { it.copy(pitchBendRange = value) }
        engine.setPitchBendRange(value.toFloat())
        applyMpePitchBendRanges()
    }

    fun setMpeEnabled(enabled: Boolean) {
        settings.update { it.copy(mpeEnabled = enabled) }
        applyMpePitchBendRanges()
    }

    fun setMpePitchBendRange(semitones: Int) {
        val value = semitones.coerceIn(1, 96)
        settings.update { it.copy(mpePitchBendRange = value) }
        applyMpePitchBendRanges()
    }

    fun setMidiClockSync(enabled: Boolean) {
        settings.update { it.copy(midiClockSync = enabled) }
        if (!enabled) {
            midiClockTracker.reset()
            midiClockPulseCount = 0
            _midiClockBpm.value = 0f
        }
    }

    fun applyMpePitchBendRanges() {
        val current = settings.settings.value
        for (channel in 0 until 16) {
            val semitones = if (current.mpeEnabled && channel != 0) {
                current.mpePitchBendRange
            } else {
                current.pitchBendRange
            }
            engine.setChannelPitchBendRange(channel, semitones.toFloat())
        }
    }

    override fun onMidiRealtime(message: Int) {
        if (!settings.settings.value.midiClockSync) return
        when (message) {
            0xF8 -> {
                midiClockPulseCount++
                val bpm = midiClockTracker.pulse(System.nanoTime()) ?: return
                if (midiClockPulseCount % 6 == 0) {
                    _midiClockBpm.value = bpm.toFloat()
                }
                if (midiClockPulseCount % 24 == 0) {
                    host.onMidiClockTempo(bpm.roundToInt())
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
                val velocity = settings.settings.value.velocityCurve.apply(event.velocity)
                setMidiActiveNote(event.note, true)
                host.onMidiNoteOn(event.note, velocity, event.velocity, event.channel)
                _lastMidi.value = context.getString(
                    R.string.midi_note_on,
                    noteName(event.note),
                    velocity
                )
            }
            is MidiEvent.NoteOff -> {
                setMidiActiveNote(event.note, false)
                host.onMidiNoteOff(event.note, event.channel)
                _lastMidi.value = context.getString(R.string.midi_note_off, noteName(event.note))
            }
            is MidiEvent.ControlChange -> {
                host.onMidiControlChange(event.controller, event.value, event.channel)
                updateMidiControls(event.controller, event.value)
                handleMidiLearn(event.controller, event.value)
                applyMidiMappings(event.controller, event.value)
                if (event.controller == 120 || event.controller == 123) {
                    clearMidiActiveNotes()
                }
                if (event.controller == 64) {
                    host.onMidiSustain(event.value >= 64)
                    _lastMidi.value = context.getString(
                        if (event.value >= 64) R.string.midi_sustain_on
                        else R.string.midi_sustain_off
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
                _lastMidi.value =
                    context.getString(R.string.midi_program_change, event.program + 1)
                host.onMidiProgramChange(event.program, event.channel)
            }
            is MidiEvent.ChannelPressure -> {
                host.onMidiChannelPressure(event.pressure, event.channel)
                updateMidiControls(1, event.pressure)
                _lastMidi.value =
                    context.getString(R.string.midi_aftertouch, event.pressure)
            }
            is MidiEvent.PolyPressure -> {
                host.onMidiPolyPressure(event.note, event.pressure, event.channel)
                updateMidiControls(1, event.pressure)
                _lastMidi.value = context.getString(
                    R.string.midi_poly_aftertouch,
                    noteName(event.note),
                    event.pressure
                )
            }
            is MidiEvent.PitchBend -> {
                host.onMidiPitchBend(event.value, event.channel)
                _lastMidi.value =
                    context.getString(R.string.midi_pitch_bend, event.value - 8192)
            }
        }
    }

    override fun onMidiError(message: String) {
        clearMidiActiveNotes()
        host.onMidiError(message)
    }

    private fun logMidiEvent(event: MidiEvent) {
        val channel = event.channel + 1
        val line = when (event) {
            is MidiEvent.NoteOn ->
                "Note On  ${noteName(event.note)}  v${event.velocity}  ch$channel"
            is MidiEvent.NoteOff -> "Note Off ${noteName(event.note)}  ch$channel"
            is MidiEvent.ControlChange ->
                "CC${event.controller} = ${event.value}  ch$channel"
            is MidiEvent.ProgramChange -> "Program ${event.program + 1}  ch$channel"
            is MidiEvent.ChannelPressure ->
                "Channel pressure ${event.pressure}  ch$channel"
            is MidiEvent.PolyPressure ->
                "Poly pressure ${noteName(event.note)} = ${event.pressure}  ch$channel"
            is MidiEvent.PitchBend -> "Pitch bend ${event.value - 8192}  ch$channel"
        }
        _midiMonitor.update { (it + line).takeLast(40) }
    }

    fun clearMidiMonitor() {
        _midiMonitor.value = emptyList()
    }

    fun resetControls() {
        _midiControls.value = MidiControlState()
    }

    fun clearLastMidi() {
        _lastMidi.value = null
    }

    fun resetMappings() {
        _midiMappings.value = emptyList()
        _midiLearnTarget.value = null
    }

    fun setMidiActiveNote(note: Int, active: Boolean) {
        if (note !in 0..127) return
        val index = note / 64
        val bit = 1L shl (note % 64)
        while (true) {
            val current = midiActiveMask.get(index)
            val updated = if (active) current or bit else current and bit.inv()
            if (midiActiveMask.compareAndSet(index, current, updated)) break
        }
        publishMidiActiveNotes()
    }

    fun clearMidiActiveNotes() {
        midiActiveMask.set(0, 0L)
        midiActiveMask.set(1, 0L)
        lastMidiMask0 = 0L
        lastMidiMask1 = 0L
        _midiActiveNotes.value = emptySet()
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
        messages(context.getString(R.string.midi_learn_waiting))
    }

    fun cancelMidiLearn() {
        _midiLearnTarget.value = null
    }

    fun deleteMidiMapping(controller: Int) {
        val updated = settings.settings.value.midiMappings
            .filterNot { it.controller == controller }
        settings.update { it.copy(midiMappings = updated) }
        _midiMappings.value = updated
    }

    private fun handleMidiLearn(controller: Int, value: Int) {
        val target = _midiLearnTarget.value ?: return
        if (controller < 0 || controller > 127) return
        // Ignore the sustain/all-notes controllers so a learn action does not
        // accidentally steal a performance pedal.
        if (controller == 64 || controller == 120 || controller == 121 || controller == 123) {
            return
        }
        val updated = settings.settings.value.midiMappings
            .filterNot { it.controller == controller } + MidiMapping(controller, target)
        settings.update { it.copy(midiMappings = updated) }
        _midiMappings.value = updated
        _midiLearnTarget.value = null
        messages(context.getString(R.string.midi_learn_done, controller))
        applyMidiMappings(controller, value)
    }

    private fun applyMidiMappings(controller: Int, value: Int) {
        val mappings = settings.settings.value.midiMappings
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
            host.onMidiEffectParam(target.key, targetValue)
        }
    }

    private fun channelAllowed(channel: Int): Boolean {
        val current = settings.settings.value
        if (current.mpeEnabled) return true
        val selected = current.midiChannel
        return selected == 0 || channel == selected - 1
    }

    fun close() {
        stopClockOut()
        midi.close()
    }

    private fun noteName(note: Int): String {
        val names = arrayOf(
            "C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"
        )
        return "${names[note.mod(12)]}${note / 12 - 1}"
    }
}

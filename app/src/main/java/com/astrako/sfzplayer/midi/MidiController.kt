package com.astrako.sfzplayer.midi

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiDeviceStatus
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MidiTransport {
    Usb,
    Bluetooth,
    Virtual,
    Unknown
}

data class MidiDeviceDescriptor(
    val id: String,
    val name: String,
    val manufacturer: String?,
    val transport: MidiTransport,
    val portName: String?,
    val info: MidiDeviceInfo,
    val portIndex: Int,
    val inputPortIndex: Int = -1
)

sealed interface MidiEvent {
    val channel: Int

    data class NoteOn(val note: Int, val velocity: Int, override val channel: Int) : MidiEvent
    data class NoteOff(val note: Int, override val channel: Int) : MidiEvent
    data class ControlChange(val controller: Int, val value: Int, override val channel: Int) : MidiEvent
    data class ProgramChange(val program: Int, override val channel: Int) : MidiEvent
    data class ChannelPressure(val pressure: Int, override val channel: Int) : MidiEvent
    data class PolyPressure(
        val note: Int,
        val pressure: Int,
        override val channel: Int
    ) : MidiEvent
    data class PitchBend(val value: Int, override val channel: Int) : MidiEvent
}

/**
 * Discovers hardware MIDI outputs and attaches a lightweight running-status
 * parser to each connection. USB devices work without permissions; Bluetooth
 * LE MIDI additionally needs BLUETOOTH_CONNECT on Android 12+.
 */
class MidiController(private val context: Context) {
    interface Listener {
        fun onMidiEvent(event: MidiEvent)
        fun onMidiError(message: String)
        fun onMidiRealtime(message: Int) {}
    }

    var listener: Listener? = null

    private val manager: MidiManager? =
        runCatching { context.getSystemService(MidiManager::class.java) }.getOrNull()
    private val handler = Handler(Looper.getMainLooper())

    private val _devices = MutableStateFlow<List<MidiDeviceDescriptor>>(emptyList())
    val devices: StateFlow<List<MidiDeviceDescriptor>> = _devices.asStateFlow()

    private val _connected = MutableStateFlow<Set<String>>(emptySet())
    val connected: StateFlow<Set<String>> = _connected.asStateFlow()

    private val _connecting = MutableStateFlow<Set<String>>(emptySet())
    val connecting: StateFlow<Set<String>> = _connecting.asStateFlow()

    private val connections = mutableMapOf<String, Connection>()
    private var registered = false

    private val deviceCallback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(device: MidiDeviceInfo) = refresh()
        override fun onDeviceRemoved(device: MidiDeviceInfo) {
            val stale = connections.filterValues { it.info.id == device.id }.keys
            stale.forEach(::disconnectById)
            refresh()
        }
        override fun onDeviceStatusChanged(status: MidiDeviceStatus) = refresh()
    }

    val isAvailable: Boolean
        get() = manager != null

    init {
        try {
            manager?.registerDeviceCallback(deviceCallback, handler)
            registered = manager != null
        } catch (_: Throwable) {
            registered = false
        }
        refresh()
    }

    fun refresh() {
        val midiManager = manager ?: run {
            _devices.value = emptyList()
            return
        }
        val result = mutableListOf<MidiDeviceDescriptor>()
        try {
            for (info in midiManager.getDevices()) {
                if (info.outputPortCount <= 0) continue
                val properties = info.properties
                val baseName = sequenceOf(
                    properties.getString(MidiDeviceInfo.PROPERTY_PRODUCT),
                    properties.getString(MidiDeviceInfo.PROPERTY_NAME)
                ).firstOrNull { !it.isNullOrBlank() } ?: "MIDI device"
                val manufacturer = properties.getString(MidiDeviceInfo.PROPERTY_MANUFACTURER)
                val transport = when (info.type) {
                    MidiDeviceInfo.TYPE_USB -> MidiTransport.Usb
                    MidiDeviceInfo.TYPE_BLUETOOTH -> MidiTransport.Bluetooth
                    MidiDeviceInfo.TYPE_VIRTUAL -> MidiTransport.Virtual
                    else -> MidiTransport.Unknown
                }
                val inputPorts = info.ports.withIndex()
                    .filter { it.value.type == MidiDeviceInfo.PortInfo.TYPE_INPUT }
                    .map { it.index }
                var outputIndex = 0
                for (port in info.ports) {
                    if (port.type != MidiDeviceInfo.PortInfo.TYPE_OUTPUT) continue
                    val portName = port.name?.takeIf { it.isNotBlank() }
                    result += MidiDeviceDescriptor(
                        id = "device-${info.id}-port-$outputIndex",
                        name = baseName,
                        manufacturer = manufacturer?.takeIf { it.isNotBlank() },
                        transport = transport,
                        portName = portName,
                        info = info,
                        portIndex = outputIndex,
                        inputPortIndex = inputPorts.getOrNull(outputIndex)
                            ?: inputPorts.firstOrNull() ?: -1
                    )
                    outputIndex++
                }
            }
            _devices.value = result
            val availableIds = result.map { it.id }.toSet()
            _connected.value = _connected.value.intersect(availableIds)
        } catch (t: Throwable) {
            _devices.value = emptyList()
            listener?.onMidiError(t.message ?: "MIDI discovery failed")
        }
    }

    fun connect(descriptor: MidiDeviceDescriptor) {
        val midiManager = manager
        if (midiManager == null) {
            listener?.onMidiError("MIDI is not available on this device")
            return
        }
        if (descriptor.id in _connected.value || descriptor.id in _connecting.value) return
        _connecting.value = _connecting.value + descriptor.id
        try {
            midiManager.openDevice(
                descriptor.info,
                { device ->
                    _connecting.value = _connecting.value - descriptor.id
                    if (device == null) {
                        listener?.onMidiError("Could not open ${descriptor.name}")
                        return@openDevice
                    }
                    openPort(descriptor, device)
                },
                handler
            )
        } catch (t: Throwable) {
            _connecting.value = _connecting.value - descriptor.id
            listener?.onMidiError(t.message ?: "Could not open ${descriptor.name}")
        }
    }

    private fun openPort(descriptor: MidiDeviceDescriptor, device: MidiDevice) {
        var outputPort: MidiOutputPort? = null
        var inputPort: MidiInputPort? = null
        try {
            outputPort = device.openOutputPort(descriptor.portIndex)
            if (descriptor.inputPortIndex >= 0) {
                inputPort = runCatching {
                    device.openInputPort(descriptor.inputPortIndex)
                }.getOrNull()
            }
            if (outputPort == null) {
                device.close()
                listener?.onMidiError("No MIDI input on ${descriptor.name}")
                return
            }
            val receiver = object : MidiReceiver(1024) {
                private val parser = MidiByteParser(
                    onEvent = { event -> listener?.onMidiEvent(event) },
                    onRealtime = { message -> listener?.onMidiRealtime(message) }
                )
                override fun onSend(data: ByteArray, offset: Int, count: Int, timestamp: Long) {
                    parser.feed(data, offset, count)
                }
            }
            outputPort.connect(receiver)
            connections[descriptor.id] = Connection(
                info = descriptor.info,
                device = device,
                outputPort = outputPort,
                inputPort = inputPort,
                receiver = receiver
            )
            _connected.value = _connected.value + descriptor.id
        } catch (t: Throwable) {
            runCatching { outputPort?.close() }
            runCatching { inputPort?.close() }
            runCatching { device.close() }
            listener?.onMidiError(t.message ?: "Could not open ${descriptor.name}")
        }
    }

    fun disconnect(descriptorId: String) = disconnectById(descriptorId)

    private fun disconnectById(id: String) {
        val connection = connections.remove(id) ?: return
        _connected.value = _connected.value - id
        runCatching { connection.outputPort.disconnect(connection.receiver) }
        runCatching { connection.outputPort.close() }
        runCatching { connection.inputPort?.close() }
        runCatching { connection.device.close() }
    }

    fun hasSendPorts(): Boolean = connections.values.any { it.inputPort != null }

    fun sendToAll(bytes: ByteArray): Boolean {
        var sent = false
        for (connection in connections.values) {
            val port = connection.inputPort ?: continue
            val ok = runCatching {
                port.onSend(bytes, 0, bytes.size, System.nanoTime())
            }.isSuccess
            sent = sent || ok
        }
        return sent
    }

    fun disconnectAll() {
        connections.keys.toList().forEach(::disconnectById)
    }

    fun close() {
        disconnectAll()
        if (registered) {
            runCatching { manager?.unregisterDeviceCallback(deviceCallback) }
            registered = false
        }
        listener = null
    }

    private data class Connection(
        val info: MidiDeviceInfo,
        val device: MidiDevice,
        val outputPort: MidiOutputPort,
        val inputPort: MidiInputPort?,
        val receiver: MidiReceiver
    )
}

/**
 * Parses a raw MIDI byte stream with running status. SysEx is ignored,
 * realtime messages are forwarded separately and channel voice messages are
 * forwarded to the listener.
 */
internal class MidiByteParser(
    private val onRealtime: (Int) -> Unit = {},
    private val onEvent: (MidiEvent) -> Unit
) {
    private var status = 0
    private var needed = 0
    private var received = 0
    private val data = IntArray(2)
    private var inSysEx = false

    fun feed(bytes: ByteArray, offset: Int, count: Int) {
        var index = offset
        val end = (offset + count).coerceAtMost(bytes.size)
        while (index < end) {
            val value = bytes[index].toInt() and 0xFF
            index++
            if (value >= 0xF8) {
                onRealtime(value)
                continue
            }
            if (inSysEx) {
                if (value == 0xF7) inSysEx = false
                continue
            }
            if (value and 0x80 != 0) {
                when {
                    value == 0xF0 -> {
                        inSysEx = true
                        status = 0
                        received = 0
                    }
                    value in 0x80..0xEF -> {
                        status = value
                        received = 0
                        needed = when (value and 0xF0) {
                            0xC0, 0xD0 -> 1
                            else -> 2
                        }
                    }
                    else -> {
                        status = 0
                        received = 0
                        needed = 0
                    }
                }
                continue
            }
            if (status == 0) continue
            data[received++] = value
            if (received >= needed) {
                dispatch(status, data[0], data[1])
                received = 0
            }
        }
    }

    private fun dispatch(status: Int, first: Int, second: Int) {
        val channel = status and 0x0F
        when (status and 0xF0) {
            0x80 -> onEvent(MidiEvent.NoteOff(first, channel))
            0x90 -> if (second == 0) {
                onEvent(MidiEvent.NoteOff(first, channel))
            } else {
                onEvent(MidiEvent.NoteOn(first, second, channel))
            }
            0xA0 -> onEvent(MidiEvent.PolyPressure(first, second, channel))
            0xB0 -> onEvent(MidiEvent.ControlChange(first, second, channel))
            0xC0 -> onEvent(MidiEvent.ProgramChange(first, channel))
            0xD0 -> onEvent(MidiEvent.ChannelPressure(first, channel))
            0xE0 -> onEvent(MidiEvent.PitchBend(first or (second shl 7), channel))
        }
    }
}

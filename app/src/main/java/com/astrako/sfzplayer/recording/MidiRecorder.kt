package com.astrako.sfzplayer.recording

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

/**
 * Small Standard MIDI File writer used by the optional MIDI recorder. Events
 * are stored with wall-clock timestamps and converted to a fixed 120 BPM,
 * 480 PPQN timeline. That keeps the original performance timing when the file
 * is opened in a DAW, even though the sampler itself has no transport.
 */
class MidiRecorder {
    private data class Event(val timeNanos: Long, val bytes: ByteArray)

    private val events = mutableListOf<Event>()
    private val heldNotes = mutableSetOf<Int>()
    private var startNanos = 0L
    private var active = false
    private var tempoBpm = 120

    val isRecording: Boolean
        get() = active

    fun start(bpm: Int = 120) {
        events.clear()
        heldNotes.clear()
        tempoBpm = bpm.coerceIn(30, 300)
        startNanos = System.nanoTime()
        active = true
    }

    fun noteOn(note: Int, velocity: Int, channel: Int) {
        if (!active || velocity <= 0) return
        record(0x90 or (channel and 0x0f), note, velocity)
        heldNotes.add((channel shl 8) or note)
    }

    fun noteOff(note: Int, channel: Int) {
        if (!active) return
        record(0x80 or (channel and 0x0f), note, 64)
        heldNotes.remove((channel shl 8) or note)
    }

    fun controlChange(controller: Int, value: Int, channel: Int) {
        if (!active) return
        record(0xB0 or (channel and 0x0f), controller, value)
    }

    fun pitchBend(value: Int, channel: Int) {
        if (!active) return
        val clamped = value.coerceIn(0, 16383)
        record(
            0xE0 or (channel and 0x0f),
            clamped and 0x7f,
            (clamped shr 7) and 0x7f
        )
    }

    fun allNotesOff(channel: Int) {
        if (!active) return
        val prefix = (channel shl 8)
        for (key in heldNotes.filter { (it and 0xff00) == prefix }) {
            noteOff(key and 0xff, channel)
        }
    }

    /**
     * Writes a valid SMF type-0 file. Returns true on success.
     */
    fun stop(file: File, title: String): Boolean {
        if (!active) return false
        active = false
        val now = System.nanoTime()
        // Close any notes still held so the file never leaves a hanging note.
        for (key in heldNotes.toList()) {
            val channel = (key shr 8) and 0x0f
            val note = key and 0xff
            events += Event(now - startNanos, byteArrayOf((0x80 or channel).toByte(), note.toByte(), 64))
        }
        heldNotes.clear()
        return try {
            file.parentFile?.mkdirs()
            file.writeBytes(buildFile(title, now - startNanos))
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun record(status: Int, data1: Int, data2: Int) {
        val timestamp = System.nanoTime() - startNanos
        events += Event(
            timestamp,
            byteArrayOf(status.toByte(), (data1 and 0x7f).toByte(), (data2 and 0x7f).toByte())
        )
    }

    private fun buildFile(title: String, endNanos: Long): ByteArray {
        val out = ByteArrayOutputStream()
        writeAscii(out, "MThd")
        writeInt(out, 6)
        writeShort(out, 0) // format 0
        writeShort(out, 1) // one track
        writeShort(out, PPQN)
        writeAscii(out, "MTrk")
        val track = ByteArrayOutputStream()
        // Tempo meta event. The recorder uses the current metronome tempo so a
        // MIDI file lines up with the click track when opened in a DAW.
        val microsecondsPerQuarter = 60_000_000 / tempoBpm.coerceIn(30, 300)
        writeVarInt(track, 0)
        track.write(0xFF)
        track.write(0x51)
        track.write(0x03)
        track.write((microsecondsPerQuarter ushr 16) and 0xff)
        track.write((microsecondsPerQuarter ushr 8) and 0xff)
        track.write(microsecondsPerQuarter and 0xff)
        if (title.isNotBlank()) {
            writeVarInt(track, 0)
            track.write(0xFF)
            track.write(0x03)
            val name = title.toByteArray(Charsets.UTF_8)
            writeVarInt(track, name.size)
            track.write(name)
        }
        var previousTick = 0L
        for (event in events) {
            val tick = nanosToTicks(event.timeNanos)
            val delta = (tick - previousTick).coerceAtLeast(0L)
            writeVarInt(track, delta.toInt())
            track.write(event.bytes)
            previousTick = tick
        }
        val endTick = nanosToTicks(endNanos)
        writeVarInt(track, (endTick - previousTick).coerceAtLeast(0L).toInt())
        track.write(0xFF)
        track.write(0x2F)
        track.write(0x00)
        writeInt(out, track.size())
        out.write(track.toByteArray())
        return out.toByteArray()
    }

    private fun nanosToTicks(nanos: Long): Long {
        val ticksPerSecond = tempoBpm.coerceIn(30, 300) / 60.0 * PPQN
        return (nanos.coerceAtLeast(0L) / 1_000_000_000.0 * ticksPerSecond).toLong()
    }

    private fun writeAscii(out: ByteArrayOutputStream, text: String) {
        out.write(text.toByteArray(Charsets.US_ASCII))
    }

    private fun writeInt(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xff)
        out.write((value ushr 16) and 0xff)
        out.write((value ushr 8) and 0xff)
        out.write(value and 0xff)
    }

    private fun writeShort(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 8) and 0xff)
        out.write(value and 0xff)
    }

    private fun writeVarInt(out: ByteArrayOutputStream, value: Int) {
        var v = value.coerceAtLeast(0)
        var buffer = v and 0x7f
        v = v ushr 7
        while (v > 0) {
            buffer = (buffer shl 8) or ((v and 0x7f) or 0x80)
            v = v ushr 7
        }
        while (true) {
            out.write(buffer and 0xff)
            if (buffer and 0x80 != 0) {
                buffer = buffer ushr 8
            } else {
                break
            }
        }
    }

    companion object {
        private const val PPQN = 480

        fun readableName(file: File): String = readableName(file.name)

        fun readableName(name: String): String {
            val base = name.substringBeforeLast('.', name)
            return base.replace('_', ' ').ifBlank {
                name.lowercase(Locale.US)
            }
        }
    }
}

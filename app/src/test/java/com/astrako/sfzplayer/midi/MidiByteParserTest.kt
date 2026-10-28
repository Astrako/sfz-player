package com.astrako.sfzplayer.midi

import org.junit.Assert.assertEquals
import org.junit.Test

class MidiByteParserTest {
    @Test
    fun parsesRunningStatusAndProgramChange() {
        val events = mutableListOf<MidiEvent>()
        val parser = MidiByteParser { events.add(it) }
        parser.feed(
            byteArrayOf(
                0x90.toByte(), 60, 100,
                62, 110,
                0x80.toByte(), 60, 0,
                0xC0.toByte(), 7,
                0xB0.toByte(), 74, 64,
                0xE0.toByte(), 0, 64
            ),
            0,
            13
        )
        assertEquals(5, events.size)
        assertEquals(MidiEvent.NoteOn(60, 100, 0), events[0])
        assertEquals(MidiEvent.NoteOn(62, 110, 0), events[1])
        assertEquals(MidiEvent.NoteOff(60, 0), events[2])
        assertEquals(MidiEvent.ProgramChange(7, 0), events[3])
        assertEquals(MidiEvent.ControlChange(74, 64, 0), events[4])
    }

    @Test
    fun skipsSysExAndForwardsRealtime() {
        val events = mutableListOf<MidiEvent>()
        val realtime = mutableListOf<Int>()
        val parser = MidiByteParser(
            onEvent = { events.add(it) },
            onRealtime = { realtime.add(it) }
        )
        parser.feed(
            byteArrayOf(
                0xF0.toByte(), 1, 2, 0xF7.toByte(),
                0xF8.toByte(),
                0x91.toByte(), 64, 80,
                0xFA.toByte(),
                0xF8.toByte()
            ),
            0,
            10
        )
        assertEquals(1, events.size)
        assertEquals(MidiEvent.NoteOn(64, 80, 1), events[0])
        assertEquals(listOf(0xF8, 0xFA, 0xF8), realtime)
    }
}

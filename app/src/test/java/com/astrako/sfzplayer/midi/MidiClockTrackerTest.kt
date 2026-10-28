package com.astrako.sfzplayer.midi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MidiClockTrackerTest {
    @Test
    fun computesTempoFromClockPulses() {
        val tracker = MidiClockTracker()
        val interval = 60_000_000_000L / (120 * 24)
        var now = 1_000_000_000L
        var bpm: Double? = null
        repeat(48) {
            now += interval
            bpm = tracker.pulse(now)
        }
        assertEquals(120.0, bpm ?: 0.0, 0.5)
    }

    @Test
    fun followsTempoChange() {
        val tracker = MidiClockTracker()
        var now = 1_000_000_000L
        val fast = 60_000_000_000L / (60 * 24)
        repeat(48) {
            now += fast
            tracker.pulse(now)
        }
        val slow = 60_000_000_000L / (90 * 24)
        var bpm: Double? = null
        repeat(48) {
            now += slow
            bpm = tracker.pulse(now)
        }
        assertEquals(90.0, bpm ?: 0.0, 0.5)
    }

    @Test
    fun resetsOnInvalidGap() {
        val tracker = MidiClockTracker()
        assertNull(tracker.pulse(1_000_000_000L))
        assertNull(tracker.pulse(2_000_000_000L))
        tracker.reset()
        assertNull(tracker.pulse(3_000_000_000L))
    }
}

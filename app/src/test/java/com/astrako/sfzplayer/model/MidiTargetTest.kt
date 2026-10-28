package com.astrako.sfzplayer.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MidiTargetTest {
    @Test
    fun dynamicsTargetsAreAvailable() {
        assertEquals(
            MidiTarget.CompressorThreshold,
            MidiTarget.fromKey(Fx.CompressorThreshold)
        )
        assertEquals(MidiTarget.CompressorEnabled, MidiTarget.fromKey(Fx.CompressorEnabled))
        assertEquals(MidiTarget.LimiterCeiling, MidiTarget.fromKey(Fx.LimiterCeiling))
        assertEquals(MidiTarget.LimiterEnabled, MidiTarget.fromKey(Fx.LimiterEnabled))
    }

    @Test
    fun onlySwitchesAreMarkedAsToggles() {
        assertTrue(MidiTarget.CompressorEnabled.isToggle)
        assertTrue(MidiTarget.LimiterEnabled.isToggle)
        assertFalse(MidiTarget.CompressorThreshold.isToggle)
        assertFalse(MidiTarget.LimiterCeiling.isToggle)
    }
}

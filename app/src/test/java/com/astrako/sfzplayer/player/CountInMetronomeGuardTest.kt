package com.astrako.sfzplayer.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CountInMetronomeGuardTest {
    @Test
    fun autoEnabledMetronomeIsStoppedOnce() {
        val guard = CountInMetronomeGuard()
        assertTrue(guard.begin(metronomeAlreadyEnabled = false))
        assertTrue(guard.takeStopRequest())
        assertFalse(guard.takeStopRequest())
    }

    @Test
    fun userEnabledMetronomeIsLeftAlone() {
        val guard = CountInMetronomeGuard()
        assertFalse(guard.begin(metronomeAlreadyEnabled = true))
        assertFalse(guard.takeStopRequest())
    }

    @Test
    fun clearCancelsPendingStop() {
        val guard = CountInMetronomeGuard()
        assertTrue(guard.begin(metronomeAlreadyEnabled = false))
        guard.clear()
        assertFalse(guard.takeStopRequest())
    }
}

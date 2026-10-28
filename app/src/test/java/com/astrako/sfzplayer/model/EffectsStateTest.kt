package com.astrako.sfzplayer.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectsStateTest {
    @Test
    fun compressorParametersAreClamped() {
        val state = EffectsState()
        assertEquals(
            -60f,
            state.update(Fx.CompressorThreshold, -100f).compressorThresholdDb,
            0f
        )
        assertEquals(
            20f,
            state.update(Fx.CompressorRatio, 50f).compressorRatio,
            0f
        )
        assertEquals(
            0.1f,
            state.update(Fx.CompressorAttack, 0f).compressorAttackMs,
            0f
        )
        assertEquals(
            1000f,
            state.update(Fx.CompressorRelease, 5000f).compressorReleaseMs,
            0f
        )
        assertEquals(
            24f,
            state.update(Fx.CompressorMakeup, 40f).compressorMakeupDb,
            0f
        )
    }

    @Test
    fun limiterParametersAreClamped() {
        val state = EffectsState()
        assertEquals(
            -12f,
            state.update(Fx.LimiterCeiling, -40f).limiterCeilingDb,
            0f
        )
        assertEquals(
            0f,
            state.update(Fx.LimiterCeiling, 6f).limiterCeilingDb,
            0f
        )
        assertEquals(
            10f,
            state.update(Fx.LimiterRelease, 1f).limiterReleaseMs,
            0f
        )
        assertEquals(
            1000f,
            state.update(Fx.LimiterRelease, 5000f).limiterReleaseMs,
            0f
        )
        assertEquals(
            0f,
            state.update(Fx.LimiterLookahead, -1f).limiterLookaheadMs,
            0f
        )
        assertEquals(
            5f,
            state.update(Fx.LimiterLookahead, 9f).limiterLookaheadMs,
            0f
        )
    }

    @Test
    fun dynamicsTogglesAndActiveCount() {
        val dry = EffectsState(reverbEnabled = false, limiterEnabled = false)
        assertFalse(dry.boolean(Fx.CompressorEnabled))
        assertFalse(dry.boolean(Fx.LimiterEnabled))
        assertEquals(0, dry.activeEffectCount)

        val enabled = dry
            .update(Fx.CompressorEnabled, 1f)
            .update(Fx.LimiterEnabled, 1f)
        assertTrue(enabled.compressorEnabled)
        assertTrue(enabled.limiterEnabled)
        assertEquals(2, enabled.activeEffectCount)
        assertEquals(1f, enabled.float(Fx.LimiterEnabled), 0f)
    }
}

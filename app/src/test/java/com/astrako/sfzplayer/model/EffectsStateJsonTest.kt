package com.astrako.sfzplayer.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectsStateJsonTest {
    @Test
    fun dynamicsSurviveJsonRoundTrip() {
        val state = EffectsState(
            compressorEnabled = true,
            compressorThresholdDb = -31.5f,
            compressorRatio = 7.5f,
            compressorAttackMs = 2.5f,
            compressorReleaseMs = 180f,
            compressorMakeupDb = 4.5f,
            limiterEnabled = false,
            limiterCeilingDb = -1.2f,
            limiterReleaseMs = 90f,
            limiterLookaheadMs = 2.5f
        )
        val restored = EffectsState.fromJson(state.toJson())
        assertTrue(restored.compressorEnabled)
        assertEquals(-31.5f, restored.compressorThresholdDb, 0.001f)
        assertEquals(7.5f, restored.compressorRatio, 0.001f)
        assertEquals(2.5f, restored.compressorAttackMs, 0.001f)
        assertEquals(180f, restored.compressorReleaseMs, 0.001f)
        assertEquals(4.5f, restored.compressorMakeupDb, 0.001f)
        assertEquals(false, restored.limiterEnabled)
        assertEquals(-1.2f, restored.limiterCeilingDb, 0.001f)
        assertEquals(90f, restored.limiterReleaseMs, 0.001f)
        assertEquals(2.5f, restored.limiterLookaheadMs, 0.001f)
    }
}

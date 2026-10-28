package com.astrako.sfzplayer.player

import com.astrako.sfzplayer.model.EffectsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectsHistoryTest {
    @Test
    fun coalescesRepeatedControlChanges() {
        val history = EffectsHistory(coalesceMs = 500L)
        val first = EffectsState(masterGainDb = -6f)
        val second = EffectsState(masterGainDb = -3f)
        history.record(first, "masterGainDb", 1_000L)
        history.record(second, "masterGainDb", 1_200L)
        assertTrue(history.canUndo)
        assertEquals(first, history.undo())
        assertNull(history.undo())
    }

    @Test
    fun separateChangesCreateSeparateSteps() {
        val history = EffectsHistory(coalesceMs = 500L)
        val first = EffectsState(driveEnabled = false)
        val second = EffectsState(driveEnabled = true)
        history.record(first, "driveEnabled", 1_000L)
        history.record(second, "reverbMix", 2_000L)
        assertEquals(second, history.undo())
        assertEquals(first, history.undo())
    }

    @Test
    fun historyIsBounded() {
        val history = EffectsHistory(limit = 2, coalesceMs = 0L)
        history.record(EffectsState(masterGainDb = -1f), "a", 1L)
        history.record(EffectsState(masterGainDb = -2f), "b", 2L)
        history.record(EffectsState(masterGainDb = -3f), "c", 3L)
        assertEquals(-3f, history.undo()?.masterGainDb ?: 0f, 0f)
        assertEquals(-2f, history.undo()?.masterGainDb ?: 0f, 0f)
        assertNull(history.undo())
    }
}

package com.astrako.sfzplayer.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ArpeggiatorTest {
    @Test
    fun upAndDownPatternsWrapAround() {
        assertEquals(0, Arpeggiator.index(0, 0, 3) { 0 })
        assertEquals(1, Arpeggiator.index(0, 1, 3) { 0 })
        assertEquals(2, Arpeggiator.index(0, 2, 3) { 0 })
        assertEquals(0, Arpeggiator.index(0, 3, 3) { 0 })
        assertEquals(2, Arpeggiator.index(1, 0, 3) { 0 })
        assertEquals(1, Arpeggiator.index(1, 1, 3) { 0 })
        assertEquals(0, Arpeggiator.index(1, 2, 3) { 0 })
    }

    @Test
    fun upDownPatternTurnsAtTheEdges() {
        val values = (0 until 6).map { Arpeggiator.index(2, it, 3) { 0 } }
        assertEquals(listOf(0, 1, 2, 1, 0, 1), values)
    }

    @Test
    fun randomAndSingleNoteStayInRange() {
        assertEquals(0, Arpeggiator.index(2, 5, 1) { 0 })
        assertEquals(1, Arpeggiator.index(3, 0, 3) { 1 })
        assertEquals(2, Arpeggiator.index(3, 0, 3) { 9 })
    }
}

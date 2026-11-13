package com.astrako.sfzplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChordDetectorTest {
    @Test
    fun recognizesTriadsAndSevenths() {
        assertEquals("C", ChordDetector.display(listOf(60, 64, 67)))
        assertEquals("Cm", ChordDetector.display(listOf(60, 63, 67)))
        assertEquals("C7", ChordDetector.display(listOf(60, 64, 67, 70)))
        assertEquals("Cmaj7", ChordDetector.display(listOf(60, 64, 67, 71)))
        assertEquals("Cm7", ChordDetector.display(listOf(60, 63, 67, 70)))
    }

    @Test
    fun recognizesInversionsAndSlashChords() {
        assertEquals("C/E", ChordDetector.display(listOf(64, 67, 72)))
        assertEquals("Am7", ChordDetector.display(listOf(57, 60, 64, 67)))
        assertEquals("C6", ChordDetector.display(listOf(60, 64, 67, 69)))
    }

    @Test
    fun handlesSingleNotesEmptyAndUnknownSets() {
        assertEquals("C", ChordDetector.display(listOf(60)))
        assertNull(ChordDetector.display(emptyList()))
        assertEquals("C D", ChordDetector.display(listOf(60, 62)))
    }
}

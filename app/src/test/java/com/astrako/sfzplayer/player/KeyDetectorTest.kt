package com.astrako.sfzplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyDetectorTest {
    private fun chord(vararg notes: Int): DetectedChord =
        ChordDetector.detect(notes.toList())!!

    @Test
    fun estimatesMajorAndMinorKeys() {
        val cMajor = listOf(
            chord(60, 64, 67),
            chord(65, 69, 72),
            chord(67, 71, 74),
            chord(57, 60, 64)
        )
        val major = KeyDetector.detect(cMajor)
        assertEquals(0, major?.root)
        assertFalse(major?.minor ?: true)

        val aMinor = listOf(
            chord(57, 60, 64),
            chord(50, 53, 57),
            chord(52, 56, 59)
        )
        val minor = KeyDetector.detect(aMinor)
        assertEquals(9, minor?.root)
        assertTrue(minor?.minor ?: false)
    }

    @Test
    fun buildsRomanNumeralsForMajorAndMinor() {
        val cMajor = KeyInfo(0, minor = false)
        assertEquals("I", RomanNumerals.of(chord(60, 64, 67), cMajor))
        assertEquals("V", RomanNumerals.of(chord(67, 71, 74), cMajor))
        assertEquals("vi", RomanNumerals.of(chord(57, 60, 64), cMajor))
        assertEquals("IV", RomanNumerals.of(chord(65, 69, 72), cMajor))
        assertEquals("I/E", RomanNumerals.of(chord(64, 67, 72), cMajor))
        assertEquals("V7", RomanNumerals.of(chord(67, 71, 74, 77), cMajor))

        val aMinor = KeyInfo(9, minor = true)
        assertEquals("i", RomanNumerals.of(chord(57, 60, 64), aMinor))
        assertEquals("iv", RomanNumerals.of(chord(50, 53, 57), aMinor))
        assertEquals("V", RomanNumerals.of(chord(52, 56, 59), aMinor))
        assertEquals("VII", RomanNumerals.of(chord(55, 59, 62), aMinor))
    }
}

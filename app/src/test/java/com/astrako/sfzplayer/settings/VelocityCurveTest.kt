package com.astrako.sfzplayer.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VelocityCurveTest {
    @Test
    fun curvesStayInMidiRange() {
        for (curve in VelocityCurve.entries) {
            for (velocity in 1..127) {
                val shaped = curve.apply(velocity)
                assertTrue("$curve($velocity) = $shaped", shaped in 1..127)
            }
        }
    }

    @Test
    fun linearAndFixed() {
        assertEquals(64, VelocityCurve.Linear.apply(64))
        assertEquals(100, VelocityCurve.Fixed.apply(1))
        assertEquals(100, VelocityCurve.Fixed.apply(127))
    }

    @Test
    fun softIsLouderThanHardAtSameInput() {
        assertTrue(VelocityCurve.Soft.apply(40) > VelocityCurve.Hard.apply(40))
    }
}

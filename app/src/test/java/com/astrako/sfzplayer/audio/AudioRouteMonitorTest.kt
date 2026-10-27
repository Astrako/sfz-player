package com.astrako.sfzplayer.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioRouteMonitorTest {
    private fun route(
        id: Int,
        kind: AudioRouteKind,
        rates: List<Int> = listOf(48000)
    ) = AudioOutputRoute(
        id = id,
        kind = kind,
        productName = null,
        sampleRates = rates,
        encodings = emptySet()
    )

    @Test
    fun prefersMainSpeakerOverEarpiece() {
        val earpiece = route(1, AudioRouteKind.Earpiece)
        val speaker = route(2, AudioRouteKind.Speaker)
        val selected = chooseActiveRoute(listOf(earpiece, speaker), 48000)
        assertEquals(speaker, selected)
    }

    @Test
    fun stillPrefersUsbAndWiredRoutes() {
        val speaker = route(2, AudioRouteKind.Speaker)
        val usb = route(3, AudioRouteKind.Usb)
        assertEquals(usb, chooseActiveRoute(listOf(speaker, usb), 48000))

        val wired = route(4, AudioRouteKind.WiredHeadphones)
        assertEquals(wired, chooseActiveRoute(listOf(speaker, wired), 48000))
    }

    @Test
    fun earpieceIsOnlyFallbackWhenNoOtherBuiltInOutputExists() {
        val earpiece = route(1, AudioRouteKind.Earpiece)
        assertEquals(earpiece, chooseActiveRoute(listOf(earpiece), 48000))
    }
}

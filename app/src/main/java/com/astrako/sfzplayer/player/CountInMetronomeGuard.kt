package com.astrako.sfzplayer.player

/**
 * Remembers whether a recording count-in switched the metronome on, so it can
 * be switched off again without disturbing a metronome the user enabled.
 */
internal class CountInMetronomeGuard {
    private var armed = false

    /** Returns true when the count-in should enable the metronome. */
    fun begin(metronomeAlreadyEnabled: Boolean): Boolean {
        armed = !metronomeAlreadyEnabled
        return armed
    }

    /** Consumes the pending stop request. */
    fun takeStopRequest(): Boolean {
        if (!armed) return false
        armed = false
        return true
    }

    fun clear() {
        armed = false
    }
}

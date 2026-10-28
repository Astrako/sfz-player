package com.astrako.sfzplayer.midi

/**
 * Converts 24-PPQN MIDI clock pulses into a smoothed BPM value. All timing is
 * based on a monotonic nanosecond source owned by the caller.
 */
internal class MidiClockTracker(private val windowSize: Int = 24) {
    private val intervals = LongArray(windowSize.coerceAtLeast(2))
    private var index = 0
    private var count = 0
    private var sum = 0L
    private var lastPulseNanos = 0L

    fun pulse(nowNanos: Long): Double? {
        if (lastPulseNanos > 0L) {
            val delta = nowNanos - lastPulseNanos
            if (delta in MIN_INTERVAL_NANOS..MAX_INTERVAL_NANOS) {
                add(delta)
            } else {
                reset()
            }
        }
        lastPulseNanos = nowNanos
        if (count < 2) return null
        val average = sum.toDouble() / count.toDouble()
        return 60_000_000_000.0 / (average * PULSES_PER_QUARTER)
    }

    fun reset() {
        index = 0
        count = 0
        sum = 0L
        lastPulseNanos = 0L
    }

    private fun add(delta: Long) {
        if (count == intervals.size) {
            sum -= intervals[index]
        } else {
            count++
        }
        intervals[index] = delta
        sum += delta
        index = (index + 1) % intervals.size
    }

    private companion object {
        const val PULSES_PER_QUARTER = 24.0
        const val MIN_INTERVAL_NANOS = 1_000_000L
        const val MAX_INTERVAL_NANOS = 500_000_000L
    }
}

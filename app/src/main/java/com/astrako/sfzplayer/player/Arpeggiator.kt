package com.astrako.sfzplayer.player

internal object Arpeggiator {
    /**
     * Resolves a step to a note index. Pattern values are:
     * 0 up, 1 down, 2 up/down and 3 random.
     */
    fun index(pattern: Int, step: Int, size: Int, random: () -> Int): Int {
        if (size <= 0) return 0
        return when (pattern) {
            1 -> (size - 1) - step.mod(size)
            2 -> {
                if (size <= 1) {
                    0
                } else {
                    val cycle = size * 2 - 2
                    val position = step.mod(cycle)
                    if (position < size) position else cycle - position
                }
            }
            3 -> random().coerceIn(0, size - 1)
            else -> step.mod(size)
        }
    }
}

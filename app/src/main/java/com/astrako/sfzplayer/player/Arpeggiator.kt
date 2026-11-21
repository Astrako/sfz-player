package com.astrako.sfzplayer.player

import kotlin.math.roundToInt

internal data class ArpStepTiming(
    val preDelayMs: Int,
    val gateMs: Int,
    val postDelayMs: Int
)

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

    fun timing(stepMs: Int, gate: Float, swing: Float, step: Int): ArpStepTiming {
        val safeStep = stepMs.coerceAtLeast(20)
        val preDelay = if (step % 2 == 1) {
            (safeStep * swing.coerceIn(0f, 0.75f) * 0.5f).roundToInt()
        } else {
            0
        }
        val gateMs = (safeStep * gate.coerceIn(0.05f, 0.95f))
            .roundToInt()
            .coerceIn(5, (safeStep - preDelay).coerceAtLeast(6))
        val postDelay = (safeStep - gateMs - preDelay).coerceAtLeast(1)
        return ArpStepTiming(preDelay, gateMs, postDelay)
    }
}

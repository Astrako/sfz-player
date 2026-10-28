package com.astrako.sfzplayer.player

import com.astrako.sfzplayer.model.EffectsState

/**
 * Bounded undo history for effect edits. Repeated changes to the same control
 * are coalesced into one entry so a knob drag does not fill the stack.
 */
internal class EffectsHistory(
    private val limit: Int = 30,
    private val coalesceMs: Long = 600L
) {
    private val stack = ArrayDeque<EffectsState>()
    private var lastKey: String? = null
    private var lastChangeAt = 0L

    val canUndo: Boolean
        get() = stack.isNotEmpty()

    fun record(previous: EffectsState, key: String, now: Long) {
        if (key != lastKey || now - lastChangeAt > coalesceMs) {
            stack.addLast(previous)
            while (stack.size > limit) stack.removeFirst()
        }
        lastKey = key
        lastChangeAt = now
    }

    fun undo(): EffectsState? {
        if (stack.isEmpty()) return null
        lastKey = null
        return stack.removeLast()
    }

    fun clear() {
        stack.clear()
        lastKey = null
        lastChangeAt = 0L
    }
}

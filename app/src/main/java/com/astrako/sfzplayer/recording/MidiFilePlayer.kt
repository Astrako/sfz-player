package com.astrako.sfzplayer.recording

data class MidiPlaybackEvent(
    val timeMs: Long,
    val status: Int,
    val data1: Int,
    val data2: Int
)

data class MidiSequence(
    val events: List<MidiPlaybackEvent>,
    val durationMs: Long
)

/**
 * Minimal Standard MIDI File reader for in-app playback. It supports format 0
 * and 1, running status, tempo changes and the channel messages produced by
 * the app recorder (notes, CC and pitch bend).
 */
object MidiFileParser {
    private data class RawEvent(
        val tick: Long,
        val order: Int,
        val status: Int,
        val data1: Int,
        val data2: Int
    )

    private data class TempoChange(val tick: Long, val microseconds: Int)

    fun parse(bytes: ByteArray): MidiSequence? {
        if (bytes.size < 14) return null
        if (bytes[0] != 'M'.code.toByte() || bytes[1] != 'T'.code.toByte() ||
            bytes[2] != 'h'.code.toByte() || bytes[3] != 'd'.code.toByte()
        ) {
            return null
        }
        val headerLength = readInt(bytes, 4) ?: return null
        val format = readShort(bytes, 8) ?: return null
        val trackCount = readShort(bytes, 10) ?: return null
        val division = readShort(bytes, 12) ?: return null
        if (format !in 0..1 || trackCount <= 0 || division <= 0 || division and 0x8000 != 0) {
            return null
        }

        val rawEvents = mutableListOf<RawEvent>()
        val tempoChanges = mutableListOf<TempoChange>()
        var position = 8 + headerLength
        var order = 0
        repeat(trackCount) {
            if (position + 8 > bytes.size) return@repeat
            if (bytes[position] != 'M'.code.toByte() || bytes[position + 1] != 'T'.code.toByte() ||
                bytes[position + 2] != 'r'.code.toByte() || bytes[position + 3] != 'k'.code.toByte()
            ) {
                return null
            }
            val trackLength = readInt(bytes, position + 4) ?: return null
            val end = (position + 8 + trackLength).coerceAtMost(bytes.size)
            position += 8
            var tick = 0L
            var runningStatus = 0
            while (position < end) {
                val delta = readVarInt(bytes, position, end) ?: return null
                position = delta.second
                tick += delta.first
                if (position >= end) break
                var status = bytes[position].toInt() and 0xff
                if (status < 0x80) {
                    if (runningStatus == 0) return null
                    status = runningStatus
                } else {
                    position++
                    if (status < 0xF0) runningStatus = status else runningStatus = 0
                }
                when {
                    status == 0xFF -> {
                        if (position >= end) break
                        val metaType = bytes[position].toInt() and 0xff
                        position++
                        val length = readVarInt(bytes, position, end) ?: return null
                        position = length.second
                        val metaEnd = (position + length.first).coerceAtMost(end)
                        if (metaType == 0x51 && position + length.first <= end &&
                            length.first >= 3
                        ) {
                            val us = ((bytes[position].toInt() and 0xff) shl 16) or
                                ((bytes[position + 1].toInt() and 0xff) shl 8) or
                                (bytes[position + 2].toInt() and 0xff)
                            if (us > 0) tempoChanges += TempoChange(tick, us)
                        }
                        position = metaEnd
                    }
                    status == 0xF0 || status == 0xF7 -> {
                        val length = readVarInt(bytes, position, end) ?: return null
                        position = (length.second + length.first).coerceAtMost(end)
                    }
                    status >= 0xF1 -> {
                        // System common messages are not used by the recorder.
                        if (position < end) position++
                    }
                    else -> {
                        val high = status and 0xf0
                        val dataCount = if (high == 0xC0 || high == 0xD0) 1 else 2
                        if (position + dataCount > end) break
                        val data1 = bytes[position].toInt() and 0x7f
                        val data2 = if (dataCount == 2) bytes[position + 1].toInt() and 0x7f else 0
                        position += dataCount
                        if (high == 0x90 || high == 0x80 || high == 0xB0 || high == 0xE0) {
                            rawEvents += RawEvent(tick, order++, status, data1, data2)
                        }
                    }
                }
            }
            position = end
        }

        if (rawEvents.isEmpty()) return null
        val sortedTempos = tempoChanges.sortedBy { it.tick }
        fun tickToMs(tick: Long): Long {
            var lastTick = 0L
            var accumulatedUs = 0L
            var tempo = 500_000
            for (change in sortedTempos) {
                if (change.tick > tick) break
                if (change.tick > lastTick) {
                    accumulatedUs += (change.tick - lastTick) * tempo / division
                    lastTick = change.tick
                }
                tempo = change.microseconds
            }
            accumulatedUs += (tick - lastTick) * tempo / division
            return accumulatedUs / 1000L
        }

        val events = rawEvents
            .sortedWith(compareBy({ it.tick }, { it.order }))
            .map {
                MidiPlaybackEvent(
                    timeMs = tickToMs(it.tick),
                    status = it.status,
                    data1 = it.data1,
                    data2 = it.data2
                )
            }
        val duration = events.maxOfOrNull { it.timeMs }?.coerceAtLeast(500L) ?: 500L
        return MidiSequence(events, duration)
    }

    private fun readInt(bytes: ByteArray, offset: Int): Int? {
        if (offset + 4 > bytes.size) return null
        return ((bytes[offset].toInt() and 0xff) shl 24) or
            ((bytes[offset + 1].toInt() and 0xff) shl 16) or
            ((bytes[offset + 2].toInt() and 0xff) shl 8) or
            (bytes[offset + 3].toInt() and 0xff)
    }

    private fun readShort(bytes: ByteArray, offset: Int): Int? {
        if (offset + 2 > bytes.size) return null
        return ((bytes[offset].toInt() and 0xff) shl 8) or
            (bytes[offset + 1].toInt() and 0xff)
    }

    private fun readVarInt(bytes: ByteArray, start: Int, end: Int): Pair<Int, Int>? {
        var value = 0
        var position = start
        var count = 0
        while (position < end && count < 4) {
            val byte = bytes[position].toInt() and 0xff
            position++
            value = (value shl 7) or (byte and 0x7f)
            count++
            if (byte and 0x80 == 0) return value to position
        }
        return null
    }
}

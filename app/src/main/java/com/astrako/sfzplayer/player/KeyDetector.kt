package com.astrako.sfzplayer.player

import kotlin.math.sqrt

internal data class KeyInfo(
    val root: Int,
    val minor: Boolean
) {
    val label: String
        get() = "${ChordDetector.noteName(root)} ${if (minor) "minor" else "major"}"
}

/**
 * Krumhansl-Schmuckler key estimation. It works on a pitch-class histogram
 * built from the current notes and the chords played recently, so it can
 * suggest a key while a progression is being performed.
 */
internal object KeyDetector {
    private val majorProfile = doubleArrayOf(
        6.35, 2.23, 3.48, 2.33, 4.38, 4.09,
        2.52, 5.19, 2.39, 3.66, 2.29, 2.88
    )
    private val minorProfile = doubleArrayOf(
        6.33, 2.68, 3.52, 5.38, 2.60, 3.53,
        2.54, 4.75, 3.98, 2.69, 3.34, 3.17
    )

    fun detect(chords: List<DetectedChord>, notes: Collection<Int> = emptyList()): KeyInfo? {
        val histogram = DoubleArray(12)
        var weight = 0.0
        for (chord in chords) {
            for (pitchClass in chord.pitchClasses) {
                histogram[pitchClass] += if (pitchClass == chord.root) 2.0 else 1.0
                weight += if (pitchClass == chord.root) 2.0 else 1.0
            }
        }
        for (note in notes) {
            if (note !in 0..127) continue
            histogram[note % 12] += 0.75
            weight += 0.75
        }
        if (weight <= 0.0) return null

        var best: KeyInfo? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for (root in 0 until 12) {
            val majorScore = correlation(histogram, majorProfile, root)
            if (majorScore > bestScore) {
                bestScore = majorScore
                best = KeyInfo(root, minor = false)
            }
            val minorScore = correlation(histogram, minorProfile, root)
            if (minorScore > bestScore) {
                bestScore = minorScore
                best = KeyInfo(root, minor = true)
            }
        }
        return best
    }

    private fun correlation(histogram: DoubleArray, profile: DoubleArray, root: Int): Double {
        var sumX = 0.0
        var sumY = 0.0
        for (i in 0 until 12) {
            sumX += histogram[(root + i) % 12]
            sumY += profile[i]
        }
        val meanX = sumX / 12.0
        val meanY = sumY / 12.0
        var numerator = 0.0
        var denominatorX = 0.0
        var denominatorY = 0.0
        for (i in 0 until 12) {
            val x = histogram[(root + i) % 12] - meanX
            val y = profile[i] - meanY
            numerator += x * y
            denominatorX += x * x
            denominatorY += y * y
        }
        val denominator = sqrt(denominatorX * denominatorY)
        return if (denominator > 1.0e-12) numerator / denominator else Double.NEGATIVE_INFINITY
    }
}

internal object RomanNumerals {
    private val numerals = arrayOf("I", "II", "III", "IV", "V", "VI", "VII")
    private val majorDegrees = arrayOf(
        1 to "", 2 to "b", 2 to "", 3 to "b", 3 to "", 4 to "",
        5 to "b", 5 to "", 6 to "b", 6 to "", 7 to "b", 7 to ""
    )
    private val minorDegrees = arrayOf(
        1 to "", 2 to "b", 2 to "", 3 to "", 3 to "#", 4 to "",
        4 to "#", 5 to "", 6 to "", 6 to "#", 7 to "", 7 to "#"
    )

    fun of(chord: DetectedChord, key: KeyInfo): String {
        val interval = (chord.root - key.root + 12) % 12
        val degree = if (key.minor) minorDegrees[interval] else majorDegrees[interval]
        val minorQuality = chord.quality == "m" ||
            chord.quality == "m6" ||
            chord.quality == "m7" ||
            chord.quality == "m7b5" ||
            chord.quality == "m9" ||
            chord.quality == "mMaj7" ||
            chord.quality == "dim" ||
            chord.quality == "dim7"
        var numeral = numerals[degree.first - 1]
        numeral = if (minorQuality) numeral.lowercase() else numeral.uppercase()
        val suffix = when (chord.quality) {
            "", "m" -> ""
            "dim" -> "°"
            "dim7" -> "°7"
            "aug" -> "+"
            "m7b5" -> "ø7"
            "mMaj7" -> "maj7"
            "m6" -> "6"
            "m7" -> "7"
            "m9" -> "9"
            else -> chord.quality
        }
        val base = degree.second + numeral + suffix
        return if (chord.bass == chord.root) {
            base
        } else {
            "$base/${ChordDetector.noteName(chord.bass)}"
        }
    }
}

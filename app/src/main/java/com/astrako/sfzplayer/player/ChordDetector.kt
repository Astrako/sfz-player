package com.astrako.sfzplayer.player

internal data class DetectedChord(
    val root: Int,
    val quality: String,
    val bass: Int,
    val pitchClasses: Set<Int>
) {
    val label: String
        get() {
            val base = "${ChordDetector.noteName(root)}$quality"
            return if (bass == root) base else "$base/${ChordDetector.noteName(bass)}"
        }
}

/**
 * Lightweight exact pitch-class chord recognizer. It reports English note
 * names, common triads/sevenths and slash-chord inversions.
 */
internal object ChordDetector {
    private val noteNames = arrayOf(
        "C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"
    )

    private data class Pattern(val intervals: Set<Int>, val quality: String)

    private val patterns = listOf(
        Pattern(setOf(0, 4, 7), ""),
        Pattern(setOf(0, 3, 7), "m"),
        Pattern(setOf(0, 3, 6), "dim"),
        Pattern(setOf(0, 4, 8), "aug"),
        Pattern(setOf(0, 2, 7), "sus2"),
        Pattern(setOf(0, 5, 7), "sus4"),
        Pattern(setOf(0, 7), "5"),
        Pattern(setOf(0, 4, 7, 9), "6"),
        Pattern(setOf(0, 3, 7, 9), "m6"),
        Pattern(setOf(0, 4, 7, 10), "7"),
        Pattern(setOf(0, 4, 7, 11), "maj7"),
        Pattern(setOf(0, 3, 7, 10), "m7"),
        Pattern(setOf(0, 3, 6, 10), "m7b5"),
        Pattern(setOf(0, 3, 6, 9), "dim7"),
        Pattern(setOf(0, 3, 7, 11), "mMaj7"),
        Pattern(setOf(0, 2, 4, 7), "add9"),
        Pattern(setOf(0, 2, 4, 7, 10), "9"),
        Pattern(setOf(0, 2, 4, 7, 11), "maj9"),
        Pattern(setOf(0, 2, 3, 7, 10), "m9"),
        Pattern(setOf(0, 5, 7, 10), "7sus4"),
        Pattern(setOf(0, 2, 4, 7, 9), "6/9")
    )

    fun noteName(pitchClass: Int): String = noteNames[pitchClass.mod(12)]

    fun detect(notes: Collection<Int>): DetectedChord? {
        val pitches = notes.filter { it in 0..127 }.distinct()
        if (pitches.size < 2) return null
        val pitchClasses = pitches.map { it % 12 }.toSet()
        val bass = pitches.minOrNull()!! % 12
        val candidates = mutableListOf<Pair<Int, Pattern>>()
        for (root in 0 until 12) {
            val intervals = pitchClasses.map { (it - root + 12) % 12 }.toSet()
            patterns.firstOrNull { it.intervals == intervals }?.let {
                candidates += root to it
            }
        }
        val match = candidates
            .sortedWith(
                compareByDescending<Pair<Int, Pattern>> { it.second.intervals.size }
                    .thenBy { if (it.first == bass) 0 else 1 }
                    .thenBy { it.first }
            )
            .firstOrNull() ?: return null
        return DetectedChord(
            root = match.first,
            quality = match.second.quality,
            bass = bass,
            pitchClasses = pitchClasses
        )
    }

    fun display(notes: Collection<Int>): String? {
        val pitches = notes.filter { it in 0..127 }.distinct()
        if (pitches.isEmpty()) return null
        if (pitches.size == 1) return noteNames[pitches.first() % 12]
        return detect(pitches)?.label
            ?: pitches.sorted().joinToString(" ") { noteNames[it % 12] }
    }
}

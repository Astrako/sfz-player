package com.astrako.sfzplayer.recording

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioRecordingFormatTest {
    @Test
    fun mapsCompressedFormatsToTheirRealExtension() {
        assertEquals("flac", AudioRecordingFormat.fromIndex(3).extension)
        assertEquals("audio/flac", AudioRecordingFormat.fromIndex(3).mimeType)
        assertEquals("ogg", AudioRecordingFormat.fromIndex(4).extension)
        assertEquals("audio/ogg", AudioRecordingFormat.fromIndex(4).mimeType)
    }

    @Test
    fun fallsBackToWav16ForUnknownIndexes() {
        assertEquals(AudioRecordingFormat.Wav16, AudioRecordingFormat.fromIndex(-1))
        assertEquals(AudioRecordingFormat.Wav16, AudioRecordingFormat.fromIndex(99))
    }
}

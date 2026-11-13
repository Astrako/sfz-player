package com.astrako.sfzplayer.recording

/**
 * Maps the persisted recording-format index to the file extension and MIME
 * type used by the storage layer. Keep this in one place so a compressed
 * recording can never be published with a WAV extension.
 */
enum class AudioRecordingFormat(
    val index: Int,
    val extension: String,
    val mimeType: String
) {
    Wav16(0, "wav", "audio/wav"),
    Wav24(1, "wav", "audio/wav"),
    WavFloat32(2, "wav", "audio/wav"),
    Flac(3, "flac", "audio/flac"),
    OggVorbis(4, "ogg", "audio/ogg");

    companion object {
        fun fromIndex(index: Int): AudioRecordingFormat =
            entries.firstOrNull { it.index == index } ?: Wav16

        fun fromExtension(extension: String): AudioRecordingFormat? =
            entries.firstOrNull { it.extension.equals(extension, ignoreCase = true) }
    }
}

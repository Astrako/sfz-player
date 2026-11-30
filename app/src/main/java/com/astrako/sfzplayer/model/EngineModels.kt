package com.astrako.sfzplayer.model

import androidx.compose.runtime.Immutable

@Immutable
data class EngineStatus(
    val running: Boolean = false,
    val sampleRate: Int = 0,
    val framesPerBurst: Int = 0,
    val bufferFrames: Int = 0,
    val latencyMs: Float = 0f,
    val xRuns: Int = 0,
    val activeVoices: Int = 0,
    val effectivePolyphony: Int = 0,
    val maxLayersPerNote: Int = 0,
    val dspLoad: Float = 0f,
    val callbackMaxUs: Int = 0,
    val callbackP99Us: Int = 0,
    val sharingMode: String = "",
    val deviceId: Int = 0,
    val performanceHint: Boolean = false,
    val slot0Voices: Int = 0,
    val slot1Voices: Int = 0,
    val audioApi: String = "",
    val error: String? = null
) {
    val latencyLabel: String
        get() = if (latencyMs > 0f) String.format("%.1f ms", latencyMs) else "—"
}

data class LoadWarningReport(
    val instrumentName: String = "",
    val regions: Int = 0,
    val samples: Int = 0,
    val warnings: List<String> = emptyList(),
    val loadedAt: Long = 0L
)

@Immutable
data class InstrumentLoadResult(
    val ok: Boolean,
    val regions: Int = 0,
    val samples: Int = 0,
    val warnings: List<String> = emptyList(),
    val error: String? = null,
    val presetIndex: Int = -1,
    val presetName: String = "",
    val path: String = "",
    val format: String = "",
    val maxAttackRegionsPerNote: Int = 0,
    val maxReleaseRegionsPerNote: Int = 0,
    val loadMs: Long = 0L,
    val mappedBytes: Long = 0L,
    val ownedBytes: Long = 0L,
    val opcodes: List<String> = emptyList(),
    val unsupportedOpcodes: List<String> = emptyList()
)

@Immutable
data class Sf2Preset(
    val name: String,
    val bank: Int,
    val program: Int
)

@Immutable
data class RecordingResult(
    val ok: Boolean,
    val error: String? = null,
    val frames: Long = 0L,
    val seconds: Double = 0.0,
    val dropped: Long = 0L,
    val sampleRate: Int = 0
)

@Immutable
data class CurrentInstrument(
    val entryId: String,
    val displayName: String,
    val sfzFile: String,
    val regions: Int,
    val samples: Int,
    val warnings: List<String> = emptyList(),
    val filePath: String = "",
    val fileSize: Long = 0L,
    val format: String = "",
    val presetName: String = "",
    val maxAttackRegionsPerNote: Int = 0,
    val maxReleaseRegionsPerNote: Int = 0,
    val loadMs: Long = 0L,
    val mappedBytes: Long = 0L,
    val ownedBytes: Long = 0L,
    val usedOpcodes: List<String> = emptyList(),
    val unsupportedOpcodes: List<String> = emptyList(),
    val loadedAt: Long = 0L
)

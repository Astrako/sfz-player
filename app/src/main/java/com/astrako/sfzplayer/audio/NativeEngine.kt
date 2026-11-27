package com.astrako.sfzplayer.audio

import com.astrako.sfzplayer.model.EffectsState
import com.astrako.sfzplayer.model.EngineStatus
import com.astrako.sfzplayer.model.InstrumentLoadResult
import com.astrako.sfzplayer.model.RecordingResult
import com.astrako.sfzplayer.model.Sf2Preset
import org.json.JSONArray
import org.json.JSONObject

/**
 * Thin JNI facade. The native side owns an Oboe output stream, the sampler and
 * the effect chain. All calls are safe to make from different threads.
 */
class NativeEngine {
    private var handle: Long = try {
        nativeCreate()
    } catch (_: Throwable) {
        0L
    }

    val available: Boolean
        get() = handle != 0L

    fun start(
        sampleRate: Int,
        bufferFrames: Int,
        maxSampleRate: Int = 0,
        deviceId: Int = 0
    ): EngineStatus {
        if (handle == 0L) return EngineStatus(error = "Native engine unavailable")
        return parseStatus(nativeStart(handle, sampleRate, bufferFrames, maxSampleRate, deviceId))
    }

    fun stop() {
        if (handle != 0L) nativeStop(handle)
    }

    fun loadInstrument(
        path: String,
        presetIndex: Int = -1,
        searchRoot: String = "",
        slot: Int = 0
    ): InstrumentLoadResult {
        if (handle == 0L) return InstrumentLoadResult(false, error = "Native engine unavailable")
        return if (presetIndex >= 0) {
            parseLoadResult(nativeLoadInstrumentPreset(handle, path, presetIndex, slot))
        } else {
            parseLoadResult(nativeLoadInstrument(handle, path, searchRoot, slot))
        }
    }

    fun listSf2Presets(path: String): List<Sf2Preset> {
        if (handle == 0L) return emptyList()
        return try {
            val root = JSONObject(nativeListSf2Presets(handle, path))
            if (!root.optBoolean("ok", false)) return emptyList()
            val array: JSONArray = root.optJSONArray("presets") ?: return emptyList()
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    add(
                        Sf2Preset(
                            name = item.optString("name", "Preset ${i + 1}"),
                            bank = item.optInt("bank", 0),
                            program = item.optInt("program", 0)
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun unloadInstrument(slot: Int = -1) {
        if (handle != 0L) nativeUnloadInstrument(handle, slot)
    }

    fun setPerformanceMode(mode: Int) {
        if (handle != 0L) nativeSetPerformanceMode(handle, mode)
    }

    fun setSplitNote(note: Int) {
        if (handle != 0L) nativeSetSplitNote(handle, note)
    }

    fun setSlotVolume(slot: Int, db: Float) {
        if (handle != 0L) nativeSetSlotVolume(handle, slot, db)
    }

    fun setSlotTranspose(slot: Int, semitones: Int) {
        if (handle != 0L) nativeSetSlotTranspose(handle, slot, semitones)
    }

    fun resetAudioStats() {
        if (handle != 0L) nativeResetAudioStats(handle)
    }

    fun trimMemory() {
        if (handle != 0L) nativeTrimMemory(handle)
    }

    fun status(): EngineStatus {
        if (handle == 0L) return EngineStatus(error = "Native engine unavailable")
        return parseStatus(nativeGetStatus(handle))
    }

    fun loadReportJson(): String {
        if (handle == 0L) return "{}"
        return nativeGetLoadReport(handle)
    }

    fun loadProgress(): Float = if (handle == 0L) 0f else nativeGetLoadProgress(handle)

    fun noteOn(note: Int, velocity: Int, channel: Int) {
        if (handle != 0L) nativeNoteOn(handle, note, velocity, channel)
    }

    fun noteOff(note: Int, channel: Int) {
        if (handle != 0L) nativeNoteOff(handle, note, channel)
    }

    fun controlChange(channel: Int, controller: Int, value: Int) {
        if (handle != 0L) nativeControlChange(handle, channel, controller, value)
    }

    fun pitchBend(channel: Int, value: Int) {
        if (handle != 0L) nativePitchBend(handle, channel, value)
    }

    fun channelPressure(channel: Int, value: Int) {
        if (handle != 0L) nativeChannelPressure(handle, channel, value)
    }

    fun polyPressure(note: Int, value: Int, channel: Int) {
        if (handle != 0L) nativePolyPressure(handle, note, value, channel)
    }

    fun allNotesOff() {
        if (handle != 0L) nativeAllNotesOff(handle)
    }

    fun allSoundOff() {
        if (handle != 0L) nativeAllSoundOff(handle)
    }

    fun setMasterGain(db: Float) {
        if (handle != 0L) nativeSetMasterGain(handle, db)
    }

    fun setPitchBendRange(semitones: Float) {
        if (handle != 0L) nativeSetPitchBendRange(handle, semitones)
    }

    fun setChannelPitchBendRange(channel: Int, semitones: Float) {
        if (handle != 0L) nativeSetChannelPitchBendRange(handle, channel, semitones)
    }

    fun setPolyphony(voices: Int) {
        if (handle != 0L) nativeSetPolyphony(handle, voices)
    }

    fun setMaxLayersPerNote(layers: Int) {
        if (handle != 0L) nativeSetMaxLayersPerNote(handle, layers)
    }

    fun setEffect(name: String, value: Float) {
        if (handle != 0L) nativeSetEffect(handle, name, value)
    }

    fun setMetronomeParam(name: String, value: Float) {
        if (handle != 0L) nativeSetMetronomeParam(handle, name, value)
    }

    fun startRecording(path: String, format: Int = 0): RecordingResult {
        if (handle == 0L) return RecordingResult(false, error = "Native engine unavailable")
        return parseRecordingResult(nativeStartRecording(handle, path, format))
    }

    fun setRecordMetronome(enabled: Boolean) {
        if (handle != 0L) nativeSetRecordMetronome(handle, enabled)
    }

    fun stopRecording(): RecordingResult {
        if (handle == 0L) return RecordingResult(false, error = "Native engine unavailable")
        return parseRecordingResult(nativeStopRecording(handle))
    }

    fun applyEffects(state: EffectsState) {
        if (handle == 0L) return
        nativeSetEffect(handle, "reverbEnabled", if (state.reverbEnabled) 1f else 0f)
        nativeSetEffect(handle, "reverbMix", state.reverbMix)
        nativeSetEffect(handle, "reverbSize", state.reverbSize)
        nativeSetEffect(handle, "reverbDamp", state.reverbDamp)
        nativeSetEffect(handle, "reverbWidth", state.reverbWidth)
        nativeSetEffect(handle, "reverbPreDelay", state.reverbPreDelay)
        nativeSetEffect(handle, "chorusEnabled", if (state.chorusEnabled) 1f else 0f)
        nativeSetEffect(handle, "chorusMix", state.chorusMix)
        nativeSetEffect(handle, "chorusRate", state.chorusRate)
        nativeSetEffect(handle, "chorusDepth", state.chorusDepth)
        nativeSetEffect(handle, "delayEnabled", if (state.delayEnabled) 1f else 0f)
        nativeSetEffect(handle, "delayMix", state.delayMix)
        nativeSetEffect(handle, "delayTime", state.delayTime)
        nativeSetEffect(handle, "delayFeedback", state.delayFeedback)
        nativeSetEffect(handle, "delayDamp", state.delayDamp)
        nativeSetEffect(handle, "delayPingPong", if (state.delayPingPong) 1f else 0f)
        nativeSetEffect(handle, "driveEnabled", if (state.driveEnabled) 1f else 0f)
        nativeSetEffect(handle, "driveMix", state.driveMix)
        nativeSetEffect(handle, "driveAmount", state.driveAmount)
        nativeSetEffect(handle, "driveTone", state.driveTone)
        nativeSetEffect(handle, "lofiEnabled", if (state.lofiEnabled) 1f else 0f)
        nativeSetEffect(handle, "lofiMix", state.lofiMix)
        nativeSetEffect(handle, "lofiBits", state.lofiBits)
        nativeSetEffect(handle, "lofiRate", state.lofiRate)
        nativeSetEffect(handle, "filterEnabled", if (state.filterEnabled) 1f else 0f)
        nativeSetEffect(handle, "filterType", state.filterType.toFloat())
        nativeSetEffect(handle, "filterCutoff", state.filterCutoff)
        nativeSetEffect(handle, "filterResonance", state.filterResonance)
        nativeSetEffect(handle, "filterMix", state.filterMix)
        nativeSetEffect(handle, "phaserEnabled", if (state.phaserEnabled) 1f else 0f)
        nativeSetEffect(handle, "phaserMix", state.phaserMix)
        nativeSetEffect(handle, "phaserRate", state.phaserRate)
        nativeSetEffect(handle, "phaserDepth", state.phaserDepth)
        nativeSetEffect(handle, "phaserFeedback", state.phaserFeedback)
        nativeSetEffect(handle, "tremoloEnabled", if (state.tremoloEnabled) 1f else 0f)
        nativeSetEffect(handle, "tremoloRate", state.tremoloRate)
        nativeSetEffect(handle, "tremoloDepth", state.tremoloDepth)
        nativeSetEffect(handle, "tremoloStereo", state.tremoloStereo)
        nativeSetEffect(handle, "eqEnabled", if (state.eqEnabled) 1f else 0f)
        for (i in 0 until EffectsState.EQ_BANDS) {
            nativeSetEffect(handle, "eqBand$i", state.eqBand(i))
        }
        nativeSetEffect(handle, "compressorEnabled", if (state.compressorEnabled) 1f else 0f)
        nativeSetEffect(handle, "compressorThresholdDb", state.compressorThresholdDb)
        nativeSetEffect(handle, "compressorRatio", state.compressorRatio)
        nativeSetEffect(handle, "compressorAttackMs", state.compressorAttackMs)
        nativeSetEffect(handle, "compressorReleaseMs", state.compressorReleaseMs)
        nativeSetEffect(handle, "compressorMakeupDb", state.compressorMakeupDb)
        nativeSetEffect(handle, "limiterEnabled", if (state.limiterEnabled) 1f else 0f)
        nativeSetEffect(handle, "limiterCeilingDb", state.limiterCeilingDb)
        nativeSetEffect(handle, "limiterReleaseMs", state.limiterReleaseMs)
        nativeSetEffect(handle, "limiterLookaheadMs", state.limiterLookaheadMs)
        nativeSetMasterGain(handle, state.masterGainDb)
    }

    fun getMeters(out: FloatArray) {
        if (handle != 0L) nativeGetMeters(handle, out)
    }

    fun getWaveform(out: FloatArray) {
        if (handle != 0L) nativeGetWaveform(handle, out)
    }

    fun destroy() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    private fun parseStatus(json: String): EngineStatus {
        return try {
            val obj = JSONObject(json)
            EngineStatus(
                running = obj.optBoolean("running", false),
                sampleRate = obj.optInt("sampleRate", 0),
                framesPerBurst = obj.optInt("framesPerBurst", 0),
                bufferFrames = obj.optInt("bufferFrames", 0),
                latencyMs = obj.optDouble("latencyMs", 0.0).toFloat(),
                xRuns = obj.optInt("xRuns", 0),
                activeVoices = obj.optInt("activeVoices", 0),
                effectivePolyphony = obj.optInt("effectivePolyphony", 0),
                maxLayersPerNote = obj.optInt("maxLayersPerNote", 0),
                dspLoad = obj.optDouble("dspLoad", 0.0).toFloat(),
                callbackMaxUs = obj.optInt("callbackMaxUs", 0),
                callbackP99Us = obj.optInt("callbackP99Us", 0),
                sharingMode = obj.optString("sharingMode", ""),
                deviceId = obj.optInt("deviceId", 0),
                performanceHint = obj.optBoolean("performanceHint", false),
                slot0Voices = obj.optInt("slot0Voices", 0),
                slot1Voices = obj.optInt("slot1Voices", 0),
                audioApi = obj.optString("audioApi", ""),
                error = obj.optString("error", "").takeIf { it.isNotBlank() }
            )
        } catch (t: Throwable) {
            EngineStatus(error = t.message ?: "Invalid engine response")
        }
    }

    private fun readStringArray(obj: JSONObject, key: String): List<String> {
        val array = obj.optJSONArray(key) ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val value = array.optString(i)
                if (value.isNotBlank()) add(value)
            }
        }
    }

    private fun parseLoadResult(json: String): InstrumentLoadResult {
        return try {
            val obj = JSONObject(json)
            InstrumentLoadResult(
                ok = obj.optBoolean("ok", false),
                regions = obj.optInt("regions", 0),
                samples = obj.optInt("samples", 0),
                warnings = readStringArray(obj, "warnings"),
                error = obj.optString("error", "").takeIf { it.isNotBlank() },
                presetIndex = obj.optInt("presetIndex", -1),
                presetName = obj.optString("presetName", ""),
                path = obj.optString("path", ""),
                format = obj.optString("format", ""),
                maxAttackRegionsPerNote = obj.optInt("maxAttackRegionsPerNote", 0),
                maxReleaseRegionsPerNote = obj.optInt("maxReleaseRegionsPerNote", 0),
                loadMs = obj.optLong("loadMs", 0L),
                mappedBytes = obj.optLong("mappedBytes", 0L),
                ownedBytes = obj.optLong("ownedBytes", 0L),
                opcodes = readStringArray(obj, "opcodes"),
                unsupportedOpcodes = readStringArray(obj, "unsupportedOpcodes")
            )
        } catch (t: Throwable) {
            InstrumentLoadResult(false, error = t.message ?: "Invalid load response")
        }
    }

    private fun parseRecordingResult(json: String): RecordingResult {
        return try {
            val obj = JSONObject(json)
            RecordingResult(
                ok = obj.optBoolean("ok", false),
                error = obj.optString("error", "").takeIf { it.isNotBlank() },
                frames = obj.optLong("frames", 0L),
                seconds = obj.optDouble("seconds", 0.0),
                dropped = obj.optLong("dropped", 0L),
                sampleRate = obj.optInt("sampleRate", 0)
            )
        } catch (t: Throwable) {
            RecordingResult(false, error = t.message ?: "Invalid recording response")
        }
    }

    private external fun nativeCreate(): Long
    private external fun nativeDestroy(handle: Long)
    private external fun nativeStart(
        handle: Long,
        sampleRate: Int,
        bufferFrames: Int,
        maxSampleRate: Int,
        deviceId: Int
    ): String
    private external fun nativeStop(handle: Long)
    private external fun nativeLoadInstrument(
        handle: Long,
        path: String,
        searchRoot: String,
        slot: Int
    ): String
    private external fun nativeLoadInstrumentPreset(
        handle: Long,
        path: String,
        presetIndex: Int,
        slot: Int
    ): String
    private external fun nativeListSf2Presets(handle: Long, path: String): String
    private external fun nativeUnloadInstrument(handle: Long, slot: Int)
    private external fun nativeGetStatus(handle: Long): String
    private external fun nativeGetLoadReport(handle: Long): String
    private external fun nativeGetLoadProgress(handle: Long): Float
    private external fun nativeNoteOn(handle: Long, note: Int, velocity: Int, channel: Int)
    private external fun nativeNoteOff(handle: Long, note: Int, channel: Int)
    private external fun nativeControlChange(handle: Long, channel: Int, controller: Int, value: Int)
    private external fun nativePitchBend(handle: Long, channel: Int, value: Int)
    private external fun nativeChannelPressure(handle: Long, channel: Int, value: Int)
    private external fun nativePolyPressure(handle: Long, note: Int, value: Int, channel: Int)
    private external fun nativeAllNotesOff(handle: Long)
    private external fun nativeAllSoundOff(handle: Long)
    private external fun nativeSetMasterGain(handle: Long, db: Float)
    private external fun nativeSetPitchBendRange(handle: Long, semitones: Float)
    private external fun nativeSetChannelPitchBendRange(
        handle: Long,
        channel: Int,
        semitones: Float
    )
    private external fun nativeSetPolyphony(handle: Long, voices: Int)
    private external fun nativeSetMaxLayersPerNote(handle: Long, layers: Int)
    private external fun nativeSetPerformanceMode(handle: Long, mode: Int)
    private external fun nativeSetSplitNote(handle: Long, note: Int)
    private external fun nativeSetSlotVolume(handle: Long, slot: Int, db: Float)
    private external fun nativeSetSlotTranspose(handle: Long, slot: Int, semitones: Int)
    private external fun nativeResetAudioStats(handle: Long)
    private external fun nativeTrimMemory(handle: Long)
    private external fun nativeSetEffect(handle: Long, name: String, value: Float)
    private external fun nativeSetMetronomeParam(handle: Long, name: String, value: Float)
    private external fun nativeStartRecording(handle: Long, path: String, format: Int): String
    private external fun nativeSetRecordMetronome(handle: Long, enabled: Boolean)
    private external fun nativeStopRecording(handle: Long): String
    private external fun nativeGetMeters(handle: Long, out: FloatArray)
    private external fun nativeGetWaveform(handle: Long, out: FloatArray)

    companion object {
        private var loadError: String? = null

        init {
            try {
                System.loadLibrary("sfzplayer")
            } catch (t: Throwable) {
                loadError = t.message ?: "Could not load native engine"
            }
        }

        val unavailableReason: String?
            get() = loadError
    }
}

package com.astrako.sfzplayer.player

import androidx.compose.runtime.Immutable

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.audio.NativeEngine
import com.astrako.sfzplayer.recording.MidiRecorder
import com.astrako.sfzplayer.recording.RecordingFile
import com.astrako.sfzplayer.recording.RecordingStore
import com.astrako.sfzplayer.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

@Immutable
data class RecorderUiState(
    val active: Boolean = false,
    val audioEnabled: Boolean = true,
    val midiEnabled: Boolean = true,
    val audioRecording: Boolean = false,
    val midiRecording: Boolean = false,
    val startedAtMs: Long = 0L,
    val elapsedMs: Long = 0L,
    val countIn: Boolean = false,
    val countInRemainingMs: Long = 0L,
    val audioFile: String? = null,
    val midiFile: String? = null
)

/**
 * Owns the WAV/FLAC/OGG + MIDI recording lifecycle, count-in, temporary files
 * and the recordings library. PlayerViewModel keeps only delegation methods so
 * recording bugs no longer live next to instrument loading and MIDI routing.
 */
internal class RecorderController(
    private val scope: CoroutineScope,
    private val context: Context,
    private val settings: StateFlow<AppSettings>,
    private val updateSettings: ((AppSettings) -> AppSettings) -> Unit,
    private val engine: NativeEngine,
    private val recordingStore: RecordingStore,
    private val midiRecorder: MidiRecorder,
    private val metronome: MetronomeController,
    private val engineReady: () -> Boolean,
    private val messages: (String) -> Unit,
    private val onBeforeDelete: (RecordingFile) -> Unit = {}
) {
    private val _recorder = MutableStateFlow(
        RecorderUiState(
            audioEnabled = settings.value.recordAudio,
            midiEnabled = settings.value.recordMidi
        )
    )
    val recorder: StateFlow<RecorderUiState> = _recorder.asStateFlow()

    private val _recordings = MutableStateFlow<List<RecordingFile>>(emptyList())
    val recordings: StateFlow<List<RecordingFile>> = _recordings.asStateFlow()

    private var timerJob: Job? = null
    private var countInJob: Job? = null
    private val countInMetronomeGuard = CountInMetronomeGuard()
    private var pendingAudioTemp: File? = null
    private var pendingAudioExtension = "wav"
    private var pendingMidiTemp: File? = null
    private var pendingBaseName = ""

    fun setRecordAudio(enabled: Boolean) {
        if (_recorder.value.active) return
        _recorder.update { it.copy(audioEnabled = enabled) }
        updateSettings { it.copy(recordAudio = enabled) }
    }

    fun setRecordMidi(enabled: Boolean) {
        if (_recorder.value.active) return
        _recorder.update { it.copy(midiEnabled = enabled) }
        updateSettings { it.copy(recordMidi = enabled) }
    }

    fun refreshRecordings() {
        scope.launch(Dispatchers.IO) {
            val tree = recordingTree()
            _recordings.value = recordingStore.list(tree)
        }
    }

    fun recordingFolderLabel(): String {
        return recordingStore.folderLabel(recordingTree())
    }

    fun deleteRecording(recording: RecordingFile) {
        onBeforeDelete(recording)
        scope.launch(Dispatchers.IO) {
            val deleted = recordingStore.delete(recording)
            _recordings.value = recordingStore.list(recordingTree())
            if (deleted) {
                _recorder.update {
                    it.copy(
                        audioFile = it.audioFile?.takeUnless { file -> file == recording.name },
                        midiFile = it.midiFile?.takeUnless { file -> file == recording.name }
                    )
                }
            }
            messages(
                context.getString(
                    if (deleted) R.string.recorder_deleted else R.string.recorder_delete_failed
                )
            )
        }
    }

    fun startRecording() {
        val current = _recorder.value
        if (current.active || current.countIn) return
        countInMetronomeGuard.clear()
        if (!current.audioEnabled && !current.midiEnabled) {
            messages(context.getString(R.string.recorder_select_track))
            return
        }
        val countInBars = settings.value.recordCountInBars
        if (countInBars > 0) {
            val state = metronome.state.value
            if (countInMetronomeGuard.begin(state.enabled)) {
                metronome.setEnabled(true)
            }
            val beatMs = 60000L / state.bpm.coerceAtLeast(30)
            val totalMs = beatMs * state.beatsPerBar.coerceAtLeast(1) * countInBars
            countInJob?.cancel()
            countInJob = scope.launch {
                val start = SystemClock.elapsedRealtime()
                _recorder.update {
                    it.copy(countIn = true, countInRemainingMs = totalMs)
                }
                while (isActive) {
                    val elapsed = SystemClock.elapsedRealtime() - start
                    val remaining = (totalMs - elapsed).coerceAtLeast(0L)
                    _recorder.update {
                        it.copy(countIn = remaining > 0, countInRemainingMs = remaining)
                    }
                    if (remaining <= 0L) break
                    delay(50)
                }
                _recorder.update { it.copy(countIn = false, countInRemainingMs = 0L) }
                startRecordingNow()
            }
            return
        }
        startRecordingNow()
    }

    private fun startRecordingNow() {
        val current = _recorder.value
        if (current.active) return

        val audioWanted = current.audioEnabled
        val midiWanted = current.midiEnabled
        val baseName = recordingStore.newBaseName()
        pendingBaseName = baseName
        pendingAudioTemp = null
        pendingAudioExtension = "wav"
        pendingMidiTemp = null
        var audioStarted = false
        var midiStarted = false
        var audioPath: String? = null
        var midiPath: String? = null

        if (audioWanted) {
            if (!engineReady()) {
                messages(context.getString(R.string.recorder_audio_unavailable))
            } else {
                val format = com.astrako.sfzplayer.recording.AudioRecordingFormat.fromIndex(
                    settings.value.recordingFormat
                )
                pendingAudioExtension = format.extension
                val temp = recordingStore.newTempFile(format.extension)
                engine.setRecordMetronome(settings.value.recordMetronome)
                val result = engine.startRecording(temp.absolutePath, format.index)
                if (result.ok) {
                    audioStarted = true
                    pendingAudioTemp = temp
                    audioPath = "$baseName.${format.extension}"
                } else {
                    temp.delete()
                    messages(
                        context.getString(
                            R.string.recorder_audio_failed,
                            result.error ?: context.getString(R.string.error_generic)
                        )
                    )
                }
            }
        }

        if (midiWanted) {
            val temp = recordingStore.newTempFile("mid")
            midiRecorder.start(metronome.state.value.bpm)
            midiStarted = true
            pendingMidiTemp = temp
            midiPath = "$baseName.mid"
        }

        if (!audioStarted && !midiStarted) {
            pendingAudioTemp?.delete()
            pendingMidiTemp?.delete()
            pendingAudioTemp = null
            pendingMidiTemp = null
            pendingBaseName = ""
            stopCountInMetronomeIfNeeded()
            return
        }

        val startedAt = SystemClock.elapsedRealtime()
        _recorder.value = current.copy(
            active = true,
            audioRecording = audioStarted,
            midiRecording = midiStarted,
            startedAtMs = startedAt,
            elapsedMs = 0L,
            audioFile = audioPath,
            midiFile = midiPath
        )
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(100)
                if (!_recorder.value.active) break
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                _recorder.update { it.copy(elapsedMs = elapsed) }
                val maxMinutes = settings.value.recordMaxMinutes
                if (maxMinutes > 0 && elapsed >= maxMinutes * 60_000L) {
                    stopRecording()
                    break
                }
            }
        }
        messages(context.getString(R.string.recorder_started))
    }

    private fun stopCountInMetronomeIfNeeded() {
        if (!countInMetronomeGuard.takeStopRequest()) return
        metronome.setEnabled(false)
    }

    fun stopRecording() {
        val current = _recorder.value
        if (current.countIn) {
            countInJob?.cancel()
            countInJob = null
            _recorder.update { it.copy(countIn = false, countInRemainingMs = 0L) }
            stopCountInMetronomeIfNeeded()
            return
        }
        if (!current.active) return
        stopCountInMetronomeIfNeeded()
        countInJob?.cancel()
        countInJob = null
        timerJob?.cancel()
        timerJob = null
        val elapsedMs = SystemClock.elapsedRealtime() - current.startedAtMs
        var seconds = elapsedMs / 1000.0
        var audioItem: RecordingFile? = null
        var midiItem: RecordingFile? = null

        if (current.audioRecording) {
            val result = engine.stopRecording()
            if (result.ok) {
                seconds = result.seconds
                val temp = pendingAudioTemp
                if (temp != null) {
                    audioItem = recordingStore.saveFromTemp(
                        temp,
                        pendingBaseName,
                        pendingAudioExtension,
                        recordingTree()
                    )
                }
            }
        }
        if (current.midiRecording) {
            val temp = pendingMidiTemp
            if (temp != null &&
                midiRecorder.stop(temp, MidiRecorder.readableName("$pendingBaseName.mid"))
            ) {
                midiItem = recordingStore.saveFromTemp(
                    temp,
                    pendingBaseName,
                    "mid",
                    recordingTree()
                )
            }
        }
        pendingAudioTemp?.delete()
        pendingMidiTemp?.delete()
        pendingAudioTemp = null
        pendingAudioExtension = "wav"
        pendingMidiTemp = null
        pendingBaseName = ""

        val audioSaved = audioItem != null
        val midiSaved = midiItem != null
        _recorder.update {
            it.copy(
                active = false,
                audioRecording = false,
                midiRecording = false,
                elapsedMs = elapsedMs,
                audioFile = audioItem?.name ?: it.audioFile,
                midiFile = midiItem?.name ?: it.midiFile
            )
        }
        refreshRecordings()
        val message = when {
            audioSaved || midiSaved -> context.getString(R.string.recorder_saved, seconds)
            current.audioRecording || current.midiRecording ->
                context.getString(R.string.recorder_save_failed)
            else -> context.getString(R.string.recorder_save_failed)
        }
        messages(message)
    }

    fun cancelCountIn() {
        countInJob?.cancel()
        countInJob = null
        if (!_recorder.value.active) stopCountInMetronomeIfNeeded()
        _recorder.update { it.copy(countIn = false, countInRemainingMs = 0L) }
    }

    fun reset(defaults: AppSettings) {
        cancelCountIn()
        _recorder.update {
            it.copy(
                audioEnabled = defaults.recordAudio,
                midiEnabled = defaults.recordMidi,
                countIn = false,
                countInRemainingMs = 0L
            )
        }
    }

    fun onAppPaused() {
        cancelCountIn()
    }

    fun release() {
        if (_recorder.value.active) stopRecording()
        countInJob?.cancel()
        countInJob = null
        stopCountInMetronomeIfNeeded()
        timerJob?.cancel()
        timerJob = null
    }

    private fun recordingTree(): Uri? =
        settings.value.recordingTreeUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
}

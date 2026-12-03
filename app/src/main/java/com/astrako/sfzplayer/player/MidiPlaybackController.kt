package com.astrako.sfzplayer.player

import androidx.compose.runtime.Immutable

import android.content.Context
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.audio.NativeEngine
import com.astrako.sfzplayer.recording.MidiFileParser
import com.astrako.sfzplayer.recording.MidiPlaybackEvent
import com.astrako.sfzplayer.recording.RecordingFile
import com.astrako.sfzplayer.recording.RecordingStore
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
import kotlinx.coroutines.withContext
import java.util.concurrent.locks.LockSupport

@Immutable
data class MidiPlaybackState(
    val active: Boolean = false,
    val recordingKey: String? = null,
    val name: String = "",
    val elapsedMs: Long = 0L,
    val durationMs: Long = 0L
)

/**
 * Owns in-app Standard MIDI File playback, its ticker and the notes that are
 * currently sounding. The ViewModel only forwards UI actions and the active
 * note/sustain callbacks.
 */
internal class MidiPlaybackController(
    private val scope: CoroutineScope,
    private val context: Context,
    private val engine: NativeEngine,
    private val recordingStore: RecordingStore,
    private val messages: (String) -> Unit,
    private val canPlay: () -> Boolean,
    private val engineRunning: () -> Boolean,
    private val setActiveNote: (Int, Boolean) -> Unit,
    private val clearActiveNotes: () -> Unit,
    private val setSustain: (Boolean) -> Unit
) {
    private val _state = MutableStateFlow(MidiPlaybackState())
    val state: StateFlow<MidiPlaybackState> = _state.asStateFlow()

    private var job: Job? = null
    private var ticker: Job? = null
    private var generation = 0
    private val notes = mutableSetOf<Int>()
    private val sustainChannels = mutableSetOf<Int>()

    fun play(recording: RecordingFile) {
        if (recording.audio) return
        android.util.Log.i("SfzPlayer", "MIDI playback requested: ${recording.name}")
        if (!canPlay()) {
            messages(context.getString(R.string.midi_playback_no_instrument))
            return
        }
        if (!engineRunning()) {
            messages(context.getString(R.string.perform_no_audio))
            return
        }
        stop()
        val currentGeneration = ++generation
        job = scope.launch(Dispatchers.Default) {
            val bytes = withContext(Dispatchers.IO) { recordingStore.readBytes(recording) }
            if (bytes == null) {
                android.util.Log.e(
                    "SfzPlayer",
                    "MIDI playback: could not read ${recording.name}"
                )
                messages(context.getString(R.string.midi_playback_failed))
                return@launch
            }
            val sequence = try {
                withContext(Dispatchers.Default) { MidiFileParser.parse(bytes) }
            } catch (t: Throwable) {
                android.util.Log.e("SfzPlayer", "MIDI parse failed", t)
                null
            }
            if (sequence == null) {
                android.util.Log.e(
                    "SfzPlayer",
                    "MIDI playback: parse returned null (${bytes.size} bytes)"
                )
                messages(context.getString(R.string.midi_playback_failed))
                return@launch
            }
            android.util.Log.i(
                "SfzPlayer",
                "MIDI playback: ${sequence.events.size} events, ${sequence.durationMs} ms"
            )
            val startedAtNs = System.nanoTime()
            _state.value = MidiPlaybackState(
                active = true,
                recordingKey = recording.key,
                name = recording.displayName,
                elapsedMs = 0L,
                durationMs = sequence.durationMs
            )
            ticker = launch {
                while (isActive) {
                    delay(100)
                    val elapsed = ((System.nanoTime() - startedAtNs) / 1_000_000L)
                        .coerceIn(0L, sequence.durationMs)
                    _state.update { it.copy(elapsedMs = elapsed) }
                }
            }
            try {
                for (event in sequence.events) {
                    val targetNs = startedAtNs + event.timeMs * 1_000_000L
                    var remainingNs = targetNs - System.nanoTime()
                    while (remainingNs > 2_000_000L) {
                        delay(remainingNs / 1_000_000L - 1L)
                        if (currentGeneration != generation) break
                        remainingNs = targetNs - System.nanoTime()
                    }
                    if (currentGeneration != generation) break
                    if (remainingNs > 0L) LockSupport.parkNanos(remainingNs)
                    if (currentGeneration != generation) break
                    dispatch(event)
                }
                delay(120)
            } finally {
                ticker?.cancel()
                ticker = null
                if (currentGeneration == generation) {
                    releaseNotes()
                    _state.value = MidiPlaybackState()
                    job = null
                }
            }
        }
    }

    fun stop() {
        generation++
        job?.cancel()
        job = null
        ticker?.cancel()
        ticker = null
        releaseNotes()
        _state.value = MidiPlaybackState()
    }

    fun stopIfPlaying(recordingKey: String) {
        if (_state.value.recordingKey == recordingKey) stop()
    }

    fun release() = stop()

    private fun dispatch(event: MidiPlaybackEvent) {
        val channel = event.status and 0x0f
        when (event.status and 0xf0) {
            0x90 -> {
                if (event.data2 == 0) {
                    engine.noteOff(event.data1, channel)
                    notes.remove(channel * 128 + event.data1)
                    setActiveNote(event.data1, false)
                } else {
                    engine.noteOn(event.data1, event.data2, channel)
                    notes.add(channel * 128 + event.data1)
                    setActiveNote(event.data1, true)
                }
            }
            0x80 -> {
                engine.noteOff(event.data1, channel)
                notes.remove(channel * 128 + event.data1)
                setActiveNote(event.data1, false)
            }
            0xB0 -> {
                engine.controlChange(channel, event.data1, event.data2)
                if (event.data1 == 120 || event.data1 == 123) {
                    notes.removeAll { (it / 128) == channel }
                    clearActiveNotes()
                }
                if (event.data1 == 64) {
                    if (event.data2 >= 64) {
                        sustainChannels.add(channel)
                    } else {
                        sustainChannels.remove(channel)
                    }
                    setSustain(event.data2 >= 64)
                }
            }
            0xE0 -> {
                engine.pitchBend(channel, event.data1 or (event.data2 shl 7))
            }
        }
    }

    private fun releaseNotes() {
        for (key in notes) {
            val channel = key / 128
            val note = key % 128
            engine.noteOff(note, channel)
            setActiveNote(note, false)
        }
        notes.clear()
        for (channel in sustainChannels) {
            engine.controlChange(channel, 64, 0)
        }
        if (sustainChannels.isNotEmpty()) {
            sustainChannels.clear()
            setSustain(false)
        }
    }
}

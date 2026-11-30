package com.astrako.sfzplayer.player

import androidx.compose.runtime.Immutable

import android.os.SystemClock
import com.astrako.sfzplayer.audio.NativeEngine
import com.astrako.sfzplayer.settings.AppSettings
import com.astrako.sfzplayer.settings.MetronomeSound
import com.astrako.sfzplayer.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@Immutable
data class MetronomeUiState(
    val enabled: Boolean = false,
    val bpm: Int = 120,
    val beatsPerBar: Int = 4,
    val subdivision: Int = 1,
    val volume: Float = 0.8f,
    val sound: MetronomeSound = MetronomeSound.Click,
    val accent: Boolean = true,
    val startedAtMs: Long = 0L
)

/**
 * Owns metronome state, native parameter updates and the debounced settings
 * write. Keeping this out of PlayerViewModel makes the count-in flow easier to
 * reason about and test.
 */
internal class MetronomeController(
    private val scope: CoroutineScope,
    private val settings: SettingsRepository,
    private val engine: NativeEngine
) {
    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<MetronomeUiState> = _state.asStateFlow()
    private var saveJob: Job? = null

    fun apply(state: MetronomeUiState = _state.value) {
        engine.setMetronomeParam("metronomeEnabled", if (state.enabled) 1f else 0f)
        engine.setMetronomeParam("metronomeBpm", state.bpm.toFloat())
        engine.setMetronomeParam("metronomeBeatsPerBar", state.beatsPerBar.toFloat())
        engine.setMetronomeParam("metronomeSubdivision", state.subdivision.toFloat())
        engine.setMetronomeParam("metronomeVolume", state.volume)
        engine.setMetronomeParam("metronomeSound", state.sound.nativeIndex.toFloat())
        engine.setMetronomeParam("metronomeAccent", if (state.accent) 1f else 0f)
    }

    fun setEnabled(enabled: Boolean) {
        update {
            it.copy(
                enabled = enabled,
                startedAtMs = if (enabled) SystemClock.elapsedRealtime() else 0L
            )
        }
    }

    fun setBpm(bpm: Int) = update { it.copy(bpm = bpm.coerceIn(30, 300)) }

    fun setBeatsPerBar(beats: Int) = update { it.copy(beatsPerBar = beats.coerceIn(1, 16)) }

    fun setSubdivision(subdivision: Int) {
        update { it.copy(subdivision = subdivision.coerceIn(1, 4)) }
    }

    fun setVolume(volume: Float) = update { it.copy(volume = volume.coerceIn(0f, 1f)) }

    fun setSound(sound: MetronomeSound) = update { it.copy(sound = sound) }

    fun setAccent(enabled: Boolean) = update { it.copy(accent = enabled) }

    fun reset(defaults: AppSettings) {
        saveJob?.cancel()
        _state.value = MetronomeUiState(
            bpm = defaults.metronomeBpm,
            beatsPerBar = defaults.metronomeBeatsPerBar,
            subdivision = defaults.metronomeSubdivision,
            volume = defaults.metronomeVolume,
            sound = defaults.metronomeSound,
            accent = defaults.metronomeAccent
        )
        apply()
    }

    private fun initialState(): MetronomeUiState {
        val current = settings.settings.value
        return MetronomeUiState(
            bpm = current.metronomeBpm,
            beatsPerBar = current.metronomeBeatsPerBar,
            subdivision = current.metronomeSubdivision,
            volume = current.metronomeVolume,
            sound = current.metronomeSound,
            accent = current.metronomeAccent
        )
    }

    private fun update(transform: (MetronomeUiState) -> MetronomeUiState) {
        val previous = _state.value
        val updated = transform(previous)
        if (updated == previous) return
        _state.value = updated
        apply(updated)
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(300)
            settings.update {
                it.copy(
                    metronomeBpm = updated.bpm,
                    metronomeBeatsPerBar = updated.beatsPerBar,
                    metronomeSubdivision = updated.subdivision,
                    metronomeVolume = updated.volume,
                    metronomeSound = updated.sound,
                    metronomeAccent = updated.accent
                )
            }
        }
    }
}

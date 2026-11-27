package com.astrako.sfzplayer.player

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.audio.NativeEngine
import com.astrako.sfzplayer.model.EffectsState
import com.astrako.sfzplayer.model.Fx
import com.astrako.sfzplayer.preset.Preset
import com.astrako.sfzplayer.preset.PresetRepository
import com.astrako.sfzplayer.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class EffectsController(
    private val scope: CoroutineScope,
    private val context: Context,
    private val settings: SettingsRepository,
    private val presets: PresetRepository,
    private val engine: NativeEngine,
    private val messages: (String) -> Unit,
    private val onPersistProfile: () -> Unit
) {
    private val _effects = MutableStateFlow(settings.loadEffects())
    val effects: StateFlow<EffectsState> = _effects.asStateFlow()

    private val _baseEffects = MutableStateFlow(_effects.value)
    val baseEffects: StateFlow<EffectsState> = _baseEffects.asStateFlow()

    private val _activePresetId = MutableStateFlow<String?>(null)
    val activePresetId: StateFlow<String?> = _activePresetId.asStateFlow()

    private val history = EffectsHistory()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private var saveJob: Job? = null

    fun setParam(key: String, value: Float) {
        rememberForUndo(key)
        val updated = _effects.value.update(key, value)
        _effects.value = updated
        if (key == Fx.MasterGain) {
            engine.setMasterGain(updated.masterGainDb)
        } else {
            engine.setEffect(key, updated.float(key))
        }
        scheduleSave(updated)
    }

    fun toggle(key: String) {
        val current = _effects.value
        setParam(key, if (current.boolean(key)) 0f else 1f)
    }

    fun undo() {
        val previous = history.undo() ?: return
        _effects.value = previous
        engine.applyEffects(previous)
        settings.saveEffects(previous)
        onPersistProfile()
        _canUndo.value = history.canUndo
        messages(context.getString(R.string.effects_undone))
    }

    fun reset(group: String) {
        rememberForUndo("reset:$group")
        val defaults = EffectsState()
        val current = _effects.value
        val updated = when (group) {
            "reverb" -> current.copy(
                reverbEnabled = defaults.reverbEnabled,
                reverbMix = defaults.reverbMix,
                reverbSize = defaults.reverbSize,
                reverbDamp = defaults.reverbDamp,
                reverbWidth = defaults.reverbWidth,
                reverbPreDelay = defaults.reverbPreDelay
            )
            "chorus" -> current.copy(
                chorusEnabled = defaults.chorusEnabled,
                chorusMix = defaults.chorusMix,
                chorusRate = defaults.chorusRate,
                chorusDepth = defaults.chorusDepth
            )
            "delay" -> current.copy(
                delayEnabled = defaults.delayEnabled,
                delayMix = defaults.delayMix,
                delayTime = defaults.delayTime,
                delayFeedback = defaults.delayFeedback,
                delayDamp = defaults.delayDamp,
                delayPingPong = defaults.delayPingPong
            )
            "drive" -> current.copy(
                driveEnabled = defaults.driveEnabled,
                driveMix = defaults.driveMix,
                driveAmount = defaults.driveAmount,
                driveTone = defaults.driveTone
            )
            "lofi" -> current.copy(
                lofiEnabled = defaults.lofiEnabled,
                lofiMix = defaults.lofiMix,
                lofiBits = defaults.lofiBits,
                lofiRate = defaults.lofiRate
            )
            "filter" -> current.copy(
                filterEnabled = defaults.filterEnabled,
                filterType = defaults.filterType,
                filterCutoff = defaults.filterCutoff,
                filterResonance = defaults.filterResonance,
                filterMix = defaults.filterMix
            )
            "phaser" -> current.copy(
                phaserEnabled = defaults.phaserEnabled,
                phaserMix = defaults.phaserMix,
                phaserRate = defaults.phaserRate,
                phaserDepth = defaults.phaserDepth,
                phaserFeedback = defaults.phaserFeedback
            )
            "tremolo" -> current.copy(
                tremoloEnabled = defaults.tremoloEnabled,
                tremoloRate = defaults.tremoloRate,
                tremoloDepth = defaults.tremoloDepth,
                tremoloStereo = defaults.tremoloStereo
            )
            "eq" -> current.copy(
                eqEnabled = defaults.eqEnabled,
                eqBands = defaults.eqBands
            )
            "compressor" -> current.copy(
                compressorEnabled = defaults.compressorEnabled,
                compressorThresholdDb = defaults.compressorThresholdDb,
                compressorRatio = defaults.compressorRatio,
                compressorAttackMs = defaults.compressorAttackMs,
                compressorReleaseMs = defaults.compressorReleaseMs,
                compressorMakeupDb = defaults.compressorMakeupDb
            )
            "limiter" -> current.copy(
                limiterEnabled = defaults.limiterEnabled,
                limiterCeilingDb = defaults.limiterCeilingDb,
                limiterReleaseMs = defaults.limiterReleaseMs,
                limiterLookaheadMs = defaults.limiterLookaheadMs
            )
            else -> current
        }
        _effects.value = updated
        engine.applyEffects(updated)
        scheduleSave(updated)
    }

    fun loadPreset(preset: Preset) {
        rememberForUndo("preset:${preset.id}")
        _effects.value = preset.effects
        _baseEffects.value = preset.effects
        _activePresetId.value = preset.id
        engine.applyEffects(preset.effects)
        settings.saveEffects(preset.effects)
        messages(context.getString(R.string.presets_loaded, preset.name))
    }

    fun savePreset(name: String) {
        if (name.isBlank()) {
            messages(context.getString(R.string.presets_name_required))
            return
        }
        val preset = presets.save(name, _effects.value)
        _activePresetId.value = preset.id
        _baseEffects.value = preset.effects
        messages(context.getString(R.string.presets_saved))
    }

    fun deletePreset(preset: Preset) {
        if (preset.factory) {
            messages(context.getString(R.string.presets_factory_readonly))
            return
        }
        presets.delete(preset)
        if (_activePresetId.value == preset.id) {
            _activePresetId.value = null
            _baseEffects.value = _effects.value
        }
        messages(context.getString(R.string.presets_deleted))
    }

    fun exportPresets(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            val exported = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(presets.exportJson().toByteArray(Charsets.UTF_8))
                } != null
            }.getOrDefault(false)
            messages(
                context.getString(
                    if (exported) R.string.presets_exported
                    else R.string.presets_export_failed
                )
            )
        }
    }

    fun importPresets(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                    it.readText()
                }
            }.getOrNull()
            val imported = raw?.let { presets.importJson(it) } ?: 0
            messages(
                context.getString(
                    if (imported > 0) R.string.presets_imported
                    else R.string.presets_import_failed
                )
            )
        }
    }

    fun applyProfile(effects: EffectsState) {
        _effects.value = effects
        history.clear()
        _canUndo.value = false
        _baseEffects.value = effects
        _activePresetId.value = null
        engine.applyEffects(effects)
        settings.saveEffects(effects)
    }

    fun replaceForRestore(effects: EffectsState) {
        _effects.value = effects
        _baseEffects.value = effects
        _activePresetId.value = null
        engine.applyEffects(effects)
    }

    fun cancelPendingSave() {
        saveJob?.cancel()
        saveJob = null
    }

    private fun rememberForUndo(key: String) {
        history.record(_effects.value, key, SystemClock.elapsedRealtime())
        _canUndo.value = history.canUndo
    }

    private fun scheduleSave(state: EffectsState) {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(350)
            settings.saveEffects(state)
            onPersistProfile()
        }
    }
}

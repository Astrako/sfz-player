package com.astrako.sfzplayer.preset

import android.content.Context
import com.astrako.sfzplayer.model.EffectsState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Preset(
    val id: String,
    val name: String,
    val effects: EffectsState,
    val factory: Boolean,
    val createdAt: Long = 0L
) {
    val summary: String
        get() {
            val names = buildList {
                if (effects.filterEnabled) add("Filter")
                if (effects.driveEnabled) add("Drive")
                if (effects.lofiEnabled) add("Lo-Fi")
                if (effects.phaserEnabled) add("Phaser")
                if (effects.tremoloEnabled) add("Tremolo")
                if (effects.chorusEnabled) add("Chorus")
                if (effects.delayEnabled) add("Delay")
                if (effects.reverbEnabled) add("Reverb")
                if (effects.eqEnabled) add("EQ")
                if (effects.compressorEnabled) add("Compressor")
                if (effects.limiterEnabled) add("Limiter")
            }
            return if (names.isEmpty()) "Dry signal" else names.joinToString(" · ")
        }
}

/**
 * Keeps the factory bank in code and stores user sounds as a small JSON file.
 * A preset owns the whole effect chain plus the master gain; the instrument is
 * deliberately left out so a sound can be reused with any library entry.
 */
class PresetRepository(context: Context) {
    private val file = File(context.filesDir, "presets.json")
    private val _presets = MutableStateFlow<List<Preset>>(emptyList())
    val presets: StateFlow<List<Preset>> = _presets.asStateFlow()

    init {
        _presets.value = FACTORY_PRESETS + readUserPresets()
    }

    val factoryPresets: List<Preset>
        get() = FACTORY_PRESETS

    fun userPresets(): List<Preset> = _presets.value.filterNot { it.factory }

    fun find(id: String?): Preset? = _presets.value.firstOrNull { it.id == id }

    fun save(name: String, effects: EffectsState): Preset {
        val clean = name.trim().ifBlank { "Untitled" }
        synchronized(this) {
            val existing = _presets.value.firstOrNull {
                !it.factory && it.name.equals(clean, ignoreCase = true)
            }
            val preset = existing?.copy(effects = effects)
                ?: Preset(
                    id = UUID.randomUUID().toString(),
                    name = clean,
                    effects = effects,
                    factory = false,
                    createdAt = System.currentTimeMillis()
                )
            _presets.value = if (existing != null) {
                _presets.value.map { if (it.id == existing.id) preset else it }
            } else {
                _presets.value + preset
            }
            persist()
            return preset
        }
    }

    fun delete(preset: Preset) {
        if (preset.factory) return
        synchronized(this) {
            _presets.value = _presets.value.filterNot { it.id == preset.id }
            persist()
        }
    }

    fun exportJson(): String {
        val array = JSONArray()
        for (preset in _presets.value.filterNot { it.factory }) {
            array.put(
                JSONObject().apply {
                    put("name", preset.name)
                    put("createdAt", preset.createdAt)
                    put("effects", preset.effects.toJson())
                }
            )
        }
        return JSONObject().apply {
            put("version", 1)
            put("presets", array)
        }.toString(2)
    }

    fun importJson(raw: String): Int {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return 0
        val array = root.optJSONArray("presets") ?: return 0
        var imported = 0
        synchronized(this) {
            val next = _presets.value.filterNot { it.factory }.toMutableList()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                val effects = obj.optJSONObject("effects")?.let(EffectsState::fromJson) ?: continue
                val existing = next.indexOfFirst { it.name.equals(name, ignoreCase = true) }
                val preset = if (existing >= 0) {
                    next[existing].copy(effects = effects)
                } else {
                    Preset(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        effects = effects,
                        factory = false,
                        createdAt = System.currentTimeMillis()
                    )
                }
                if (existing >= 0) next[existing] = preset else next.add(preset)
                imported++
            }
            _presets.value = FACTORY_PRESETS + next
            persist()
        }
        return imported
    }

    private fun readUserPresets(): List<Preset> {
        if (!file.exists()) return emptyList()
        return try {
            val root = JSONObject(file.readText())
            val array = root.optJSONArray("presets") ?: return emptyList()
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val name = obj.optString("name")
                    if (id.isBlank() || name.isBlank()) continue
                    val effects = obj.optJSONObject("effects")?.let(EffectsState::fromJson)
                        ?: continue
                    add(
                        Preset(
                            id = id,
                            name = name,
                            effects = effects,
                            factory = false,
                            createdAt = obj.optLong("createdAt")
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun persist() {
        val root = JSONObject()
        root.put("version", 1)
        val array = JSONArray()
        for (preset in _presets.value.filterNot { it.factory }) {
            array.put(
                JSONObject().apply {
                    put("id", preset.id)
                    put("name", preset.name)
                    put("createdAt", preset.createdAt)
                    put("effects", preset.effects.toJson())
                }
            )
        }
        root.put("presets", array)
        val temp = File(file.parentFile, "presets.json.tmp")
        temp.writeText(root.toString())
        if (!temp.renameTo(file)) {
            file.writeText(root.toString())
            temp.delete()
        }
    }

    companion object {
        private val FACTORY_PRESETS: List<Preset> = listOf(
            Preset(
                id = "factory-init",
                name = "Init",
                effects = EffectsState.Init,
                factory = true
            ),
            Preset(
                id = "factory-studio",
                name = "Studio Clean",
                effects = EffectsState(
                    reverbEnabled = true,
                    reverbMix = 0.12f,
                    reverbSize = 0.34f,
                    reverbDamp = 0.55f,
                    reverbWidth = 0.85f,
                    reverbPreDelay = 0.012f,
                    masterGainDb = 0f
                ),
                factory = true
            ),
            Preset(
                id = "factory-hall",
                name = "Concert Hall",
                effects = EffectsState(
                    reverbEnabled = true,
                    reverbMix = 0.30f,
                    reverbSize = 0.82f,
                    reverbDamp = 0.34f,
                    reverbWidth = 1f,
                    reverbPreDelay = 0.035f,
                    chorusEnabled = true,
                    chorusMix = 0.16f,
                    chorusRate = 0.45f,
                    chorusDepth = 0.25f,
                    masterGainDb = -0.5f
                ),
                factory = true
            ),
            Preset(
                id = "factory-wide-chorus",
                name = "Wide Chorus",
                effects = EffectsState(
                    reverbEnabled = true,
                    reverbMix = 0.16f,
                    reverbSize = 0.42f,
                    reverbDamp = 0.5f,
                    reverbWidth = 1f,
                    chorusEnabled = true,
                    chorusMix = 0.48f,
                    chorusRate = 0.62f,
                    chorusDepth = 0.52f,
                    masterGainDb = -1f
                ),
                factory = true
            ),
            Preset(
                id = "factory-tape-echo",
                name = "Tape Echo",
                effects = EffectsState(
                    reverbEnabled = true,
                    reverbMix = 0.12f,
                    reverbSize = 0.3f,
                    reverbDamp = 0.58f,
                    delayEnabled = true,
                    delayMix = 0.34f,
                    delayTime = 0.34f,
                    delayFeedback = 0.38f,
                    delayDamp = 0.48f,
                    delayPingPong = true,
                    driveEnabled = true,
                    driveMix = 0.18f,
                    driveAmount = 0.12f,
                    driveTone = 0.42f,
                    masterGainDb = -1f
                ),
                factory = true
            ),
            Preset(
                id = "factory-warm-drive",
                name = "Warm Drive",
                effects = EffectsState(
                    reverbEnabled = true,
                    reverbMix = 0.14f,
                    reverbSize = 0.38f,
                    reverbDamp = 0.52f,
                    driveEnabled = true,
                    driveMix = 0.5f,
                    driveAmount = 0.3f,
                    driveTone = 0.55f,
                    chorusEnabled = true,
                    chorusMix = 0.12f,
                    chorusRate = 0.35f,
                    chorusDepth = 0.2f,
                    masterGainDb = -2f
                ),
                factory = true
            ),
            Preset(
                id = "factory-ambient",
                name = "Ambient Cloud",
                effects = EffectsState(
                    reverbEnabled = true,
                    reverbMix = 0.52f,
                    reverbSize = 0.95f,
                    reverbDamp = 0.28f,
                    reverbWidth = 1f,
                    reverbPreDelay = 0.06f,
                    chorusEnabled = true,
                    chorusMix = 0.3f,
                    chorusRate = 0.22f,
                    chorusDepth = 0.4f,
                    delayEnabled = true,
                    delayMix = 0.2f,
                    delayTime = 0.62f,
                    delayFeedback = 0.44f,
                    delayDamp = 0.5f,
                    masterGainDb = -2.5f
                ),
                factory = true
            ),
            Preset(
                id = "factory-slapback",
                name = "Slapback Lead",
                effects = EffectsState(
                    reverbEnabled = true,
                    reverbMix = 0.1f,
                    reverbSize = 0.26f,
                    reverbDamp = 0.62f,
                    delayEnabled = true,
                    delayMix = 0.3f,
                    delayTime = 0.115f,
                    delayFeedback = 0.12f,
                    delayDamp = 0.4f,
                    delayPingPong = false,
                    driveEnabled = true,
                    driveMix = 0.3f,
                    driveAmount = 0.22f,
                    driveTone = 0.6f,
                    masterGainDb = -1.5f
                ),
                factory = true
            ),
            Preset(
                id = "factory-resonant-sweep",
                name = "Resonant Sweep",
                effects = EffectsState(
                    filterEnabled = true,
                    filterType = 0,
                    filterCutoff = 850f,
                    filterResonance = 0.68f,
                    filterMix = 1f,
                    reverbEnabled = true,
                    reverbMix = 0.22f,
                    reverbSize = 0.6f,
                    reverbDamp = 0.4f,
                    reverbWidth = 1f,
                    masterGainDb = -2f
                ),
                factory = true
            ),
            Preset(
                id = "factory-lofi-radio",
                name = "Lo-Fi Radio",
                effects = EffectsState(
                    filterEnabled = true,
                    filterType = 2,
                    filterCutoff = 1800f,
                    filterResonance = 0.42f,
                    filterMix = 0.9f,
                    driveEnabled = true,
                    driveMix = 0.55f,
                    driveAmount = 0.4f,
                    driveTone = 0.3f,
                    eqEnabled = true,
                    eqBands = listOf(-10f, -6f, 1f, 4f, 2f, 0f, -2f, -6f, -10f, -12f),
                    masterGainDb = -2f
                ),
                factory = true
            ),
            Preset(
                id = "factory-wide-tremolo",
                name = "Wide Tremolo",
                effects = EffectsState(
                    tremoloEnabled = true,
                    tremoloRate = 4.2f,
                    tremoloDepth = 0.42f,
                    tremoloStereo = 0.85f,
                    chorusEnabled = true,
                    chorusMix = 0.26f,
                    chorusRate = 0.5f,
                    chorusDepth = 0.3f,
                    reverbEnabled = true,
                    reverbMix = 0.2f,
                    reverbSize = 0.48f,
                    reverbDamp = 0.5f,
                    masterGainDb = -1.5f
                ),
                factory = true
            ),
            Preset(
                id = "factory-studio-eq",
                name = "Studio EQ",
                effects = EffectsState(
                    eqEnabled = true,
                    eqBands = listOf(2f, 1f, 0f, -1f, -2f, -1f, 0f, 1.5f, 2.5f, 3f),
                    reverbEnabled = true,
                    reverbMix = 0.1f,
                    reverbSize = 0.3f,
                    reverbDamp = 0.6f,
                    masterGainDb = -0.5f
                ),
                factory = true
            )
        )
    }
}

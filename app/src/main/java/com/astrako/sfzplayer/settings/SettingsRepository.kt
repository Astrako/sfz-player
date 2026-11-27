package com.astrako.sfzplayer.settings

import android.content.Context
import android.content.SharedPreferences
import com.astrako.sfzplayer.model.EffectsState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class VelocityCurve {
    VerySoft,
    Soft,
    Linear,
    Hard,
    VeryHard,
    SCurve,
    Fixed;

    fun apply(velocity: Int): Int {
        if (velocity <= 0) return 0
        val normalized = velocity.coerceIn(1, 127) / 127f
        val shaped = when (this) {
            VerySoft -> normalized.pow(0.25f)
            Soft -> sqrt(normalized)
            Linear -> normalized
            Hard -> normalized * normalized
            VeryHard -> normalized * normalized * normalized
            SCurve -> normalized * normalized * (3f - 2f * normalized)
            Fixed -> 100f / 127f
        }
        return (shaped * 127f).roundToInt().coerceIn(1, 127)
    }
}

enum class ThemeMode {
    System,
    MaterialYou,
    Dark,
    Light,
    Midnight,
    Nord,
    Sunset,
    Ocean,
    Forest,
    Neon,
    Sepia,
    Ember,
    Twilight,
    Blossom,
    Sage,
    VintageAmp,
    StudioConsole,
    Synthwave,
    PaperScore,
    OledBlack,
    HighContrast,
    Custom
}

enum class ThemeVariant {
    Auto,
    Light,
    Dark
}

enum class UiMode {
    Studio,
    Live
}

enum class UiDensity {
    Compact,
    Comfortable,
    Spacious
}

enum class KeyboardSkin {
    Classic,
    Ivory,
    Wood,
    Neon,
    Minimal
}

enum class UiFontFamily {
    Sans,
    Serif,
    Mono
}

val DefaultDashboardCards = listOf("instrument", "signal", "quick_effects", "master")

enum class MetronomeSound(val nativeIndex: Int) {
    Click(0),
    Beep(1),
    Wood(2),
    Rim(3),
    Cowbell(4),
    Synth(5),
    Mechanical(6)
}

data class CustomThemeColors(
    val dark: Boolean = true,
    val primary: Int = 0xFF78E0CB.toInt(),
    val secondary: Int = 0xFFF0BE8A.toInt(),
    val background: Int = 0xFF090B10.toInt(),
    val surface: Int = 0xFF0F131B.toInt()
)

data class MidiMapping(
    val controller: Int,
    val target: String
)

data class InstrumentProfile(
    val effectsJson: String = "",
    val polyphony: Int = 64,
    val maxLayersPerNote: Int = 32,
    val velocityCurve: VelocityCurve = VelocityCurve.Linear,
    val touchVelocity: Boolean = true,
    val transpose: Int = 0
)

data class AppSettings(
    val sampleRate: Int = 0,
    val bufferFrames: Int = 0,
    val midiChannel: Int = 0,
    val pitchBendRange: Int = 2,
    val mpeEnabled: Boolean = false,
    val mpePitchBendRange: Int = 48,
    val midiClockSync: Boolean = false,
    val midiClockOut: Boolean = false,
    val velocityCurve: VelocityCurve = VelocityCurve.Linear,
    val touchVelocity: Boolean = true,
    val polyphony: Int = 64,
    val maxLayersPerNote: Int = 32,
    val lastMidiDeviceId: String? = null,
    val lastMidiDeviceName: String? = null,
    val keepScreenOn: Boolean = true,
    val backgroundAudio: Boolean = true,
    val theme: ThemeMode = ThemeMode.System,
    val themeVariant: ThemeVariant = ThemeVariant.Auto,
    val dynamicColor: Boolean = false,
    val uiMode: UiMode = UiMode.Studio,
    val uiFontScale: Float = 1.0f,
    val uiFontFamily: UiFontFamily = UiFontFamily.Sans,
    val uiDensity: UiDensity = UiDensity.Comfortable,
    val keyboardSkin: KeyboardSkin = KeyboardSkin.Classic,
    val keyboardFull88: Boolean = false,
    val keyboardNoteLabels: Boolean = true,
    val keyboardLatch: Boolean = false,
    val arpEnabled: Boolean = false,
    val arpRate: Int = 2,
    val arpPattern: Int = 0,
    val arpGate: Float = 0.6f,
    val arpSwing: Float = 0f,
    val arpProbability: Float = 1f,
    val arpSteps: Int = 0,
    val dashboardCards: List<String> = DefaultDashboardCards,
    val lastInstrumentId: String? = null,
    val metronomeBpm: Int = 120,
    val metronomeBeatsPerBar: Int = 4,
    val metronomeSubdivision: Int = 1,
    val metronomeVolume: Float = 0.8f,
    val metronomeSound: MetronomeSound = MetronomeSound.Click,
    val metronomeAccent: Boolean = true,
    val recordAudio: Boolean = true,
    val recordMidi: Boolean = true,
    val recordMetronome: Boolean = false,
    val recordingFormat: Int = 0,
    val recordCountInBars: Int = 0,
    val recordMaxMinutes: Int = 0,
    val recordingTreeUri: String? = null,
    val keyboardHeightDp: Int = 0,
    val keyboardZoom: Float = 1.0f,
    val customTheme: CustomThemeColors = CustomThemeColors(),
    val performanceMode: Int = 0,
    val primaryTranspose: Int = 0,
    val secondaryInstrumentId: String? = null,
    val splitNote: Int = 60,
    val secondaryVolumeDb: Float = 0f,
    val secondaryTranspose: Int = 0,
    val audioFocus: Boolean = true,
    val perInstrumentSettings: Boolean = true,
    val favoriteIds: List<String> = emptyList(),
    val setlistIds: List<String> = emptyList(),
    val midiMappings: List<MidiMapping> = emptyList()
)

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("sfz_player_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings = AppSettings(
        sampleRate = prefs.getInt(KEY_SAMPLE_RATE, 0),
        bufferFrames = prefs.getInt(KEY_BUFFER_FRAMES, 0),
        midiChannel = prefs.getInt(KEY_MIDI_CHANNEL, 0),
        pitchBendRange = prefs.getInt(KEY_PITCH_BEND, 2).coerceIn(1, 24),
        mpeEnabled = prefs.getBoolean(KEY_MPE_ENABLED, false),
        mpePitchBendRange = prefs.getInt(KEY_MPE_PITCH_BEND, 48).coerceIn(1, 96),
        midiClockSync = prefs.getBoolean(KEY_MIDI_CLOCK_SYNC, false),
        midiClockOut = prefs.getBoolean(KEY_MIDI_CLOCK_OUT, false),
        velocityCurve = runCatching {
            VelocityCurve.valueOf(prefs.getString(KEY_VELOCITY_CURVE, VelocityCurve.Linear.name)!!)
        }.getOrDefault(VelocityCurve.Linear),
        touchVelocity = prefs.getBoolean(KEY_TOUCH_VELOCITY, true),
        polyphony = prefs.getInt(KEY_POLYPHONY, 64).coerceIn(8, 128),
        maxLayersPerNote = prefs.getInt(KEY_MAX_LAYERS_PER_NOTE, 32).coerceIn(1, 128),
        lastMidiDeviceId = prefs.getString(KEY_LAST_MIDI_DEVICE, null),
        lastMidiDeviceName = prefs.getString(KEY_LAST_MIDI_DEVICE_NAME, null),
        keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true),
        backgroundAudio = prefs.getBoolean(KEY_BACKGROUND_AUDIO, true),
        theme = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.System.name)!!)
        }.getOrDefault(ThemeMode.System),
        themeVariant = runCatching {
            ThemeVariant.valueOf(
                prefs.getString(KEY_THEME_VARIANT, ThemeVariant.Auto.name)!!
            )
        }.getOrDefault(ThemeVariant.Auto),
        dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, false),
        uiMode = runCatching {
            UiMode.valueOf(prefs.getString(KEY_UI_MODE, UiMode.Studio.name)!!)
        }.getOrDefault(UiMode.Studio),
        uiFontScale = prefs.getFloat(KEY_UI_FONT_SCALE, 1f).coerceIn(0.8f, 1.4f),
        uiFontFamily = runCatching {
            UiFontFamily.valueOf(
                prefs.getString(KEY_UI_FONT_FAMILY, UiFontFamily.Sans.name)!!
            )
        }.getOrDefault(UiFontFamily.Sans),
        uiDensity = runCatching {
            UiDensity.valueOf(
                prefs.getString(KEY_UI_DENSITY, UiDensity.Comfortable.name)!!
            )
        }.getOrDefault(UiDensity.Comfortable),
        keyboardSkin = runCatching {
            KeyboardSkin.valueOf(
                prefs.getString(KEY_KEYBOARD_SKIN, KeyboardSkin.Classic.name)!!
            )
        }.getOrDefault(KeyboardSkin.Classic),
        keyboardFull88 = prefs.getBoolean(KEY_KEYBOARD_FULL_88, false),
        keyboardNoteLabels = prefs.getBoolean(KEY_KEYBOARD_NOTE_LABELS, true),
        keyboardLatch = prefs.getBoolean(KEY_KEYBOARD_LATCH, false),
        arpEnabled = prefs.getBoolean(KEY_ARP_ENABLED, false),
        arpRate = prefs.getInt(KEY_ARP_RATE, 2).coerceIn(0, 3),
        arpPattern = prefs.getInt(KEY_ARP_PATTERN, 0).coerceIn(0, 3),
        arpGate = prefs.getFloat(KEY_ARP_GATE, 0.6f).coerceIn(0.05f, 0.95f),
        arpSwing = prefs.getFloat(KEY_ARP_SWING, 0f).coerceIn(0f, 0.75f),
        arpProbability = prefs.getFloat(KEY_ARP_PROBABILITY, 1f).coerceIn(0.1f, 1f),
        arpSteps = prefs.getInt(KEY_ARP_STEPS, 0).coerceIn(0, 16),
        dashboardCards = parseStringList(prefs.getString(KEY_DASHBOARD_CARDS, null))
            .ifEmpty { DefaultDashboardCards },
        lastInstrumentId = prefs.getString(KEY_LAST_INSTRUMENT, null),
        metronomeBpm = prefs.getInt(KEY_METRONOME_BPM, 120).coerceIn(30, 300),
        metronomeBeatsPerBar = prefs.getInt(KEY_METRONOME_BEATS, 4).coerceIn(1, 16),
        metronomeSubdivision = prefs.getInt(KEY_METRONOME_SUBDIVISION, 1).coerceIn(1, 4),
        metronomeVolume = prefs.getFloat(KEY_METRONOME_VOLUME, 0.8f).coerceIn(0f, 1f),
        metronomeSound = runCatching {
            MetronomeSound.valueOf(
                prefs.getString(KEY_METRONOME_SOUND, MetronomeSound.Click.name)!!
            )
        }.getOrDefault(MetronomeSound.Click),
        metronomeAccent = prefs.getBoolean(KEY_METRONOME_ACCENT, true),
        recordAudio = prefs.getBoolean(KEY_RECORD_AUDIO, true),
        recordMidi = prefs.getBoolean(KEY_RECORD_MIDI, true),
        recordMetronome = prefs.getBoolean(KEY_RECORD_METRONOME, false),
        recordingFormat = prefs.getInt(KEY_RECORDING_FORMAT, 0).coerceIn(0, 4),
        recordCountInBars = prefs.getInt(KEY_RECORD_COUNT_IN, 0).coerceIn(0, 4),
        recordMaxMinutes = prefs.getInt(KEY_RECORD_MAX_MINUTES, 0).coerceIn(0, 240),
        recordingTreeUri = prefs.getString(KEY_RECORDING_TREE_URI, null),
        keyboardHeightDp = prefs.getInt(KEY_KEYBOARD_HEIGHT, 0).coerceIn(0, 320),
        keyboardZoom = prefs.getFloat(KEY_KEYBOARD_ZOOM, 1f).coerceIn(0.75f, 2f),
        customTheme = CustomThemeColors(
            dark = prefs.getBoolean(KEY_CUSTOM_DARK, true),
            primary = prefs.getInt(KEY_CUSTOM_PRIMARY, 0xFF78E0CB.toInt()),
            secondary = prefs.getInt(KEY_CUSTOM_SECONDARY, 0xFFF0BE8A.toInt()),
            background = prefs.getInt(KEY_CUSTOM_BACKGROUND, 0xFF090B10.toInt()),
            surface = prefs.getInt(KEY_CUSTOM_SURFACE, 0xFF0F131B.toInt())
        ),
        performanceMode = prefs.getInt(KEY_PERFORMANCE_MODE, 0).coerceIn(0, 2),
        primaryTranspose = prefs.getInt(KEY_PRIMARY_TRANSPOSE, 0).coerceIn(-48, 48),
        secondaryInstrumentId = prefs.getString(KEY_SECONDARY_INSTRUMENT, null),
        splitNote = prefs.getInt(KEY_SPLIT_NOTE, 60).coerceIn(0, 127),
        secondaryVolumeDb = prefs.getFloat(KEY_SECONDARY_VOLUME, 0f).coerceIn(-60f, 12f),
        secondaryTranspose = prefs.getInt(KEY_SECONDARY_TRANSPOSE, 0).coerceIn(-48, 48),
        audioFocus = prefs.getBoolean(KEY_AUDIO_FOCUS, true),
        perInstrumentSettings = prefs.getBoolean(KEY_PER_INSTRUMENT, true),
        favoriteIds = parseStringList(prefs.getString(KEY_FAVORITES, null)),
        setlistIds = parseStringList(prefs.getString(KEY_SETLIST, null)),
        midiMappings = parseMappings(prefs.getString(KEY_MIDI_MAPPINGS, null))
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        prefs.edit()
            .putInt(KEY_SAMPLE_RATE, updated.sampleRate)
            .putInt(KEY_BUFFER_FRAMES, updated.bufferFrames)
            .putInt(KEY_MIDI_CHANNEL, updated.midiChannel)
            .putInt(KEY_PITCH_BEND, updated.pitchBendRange)
            .putBoolean(KEY_MPE_ENABLED, updated.mpeEnabled)
            .putInt(KEY_MPE_PITCH_BEND, updated.mpePitchBendRange)
            .putBoolean(KEY_MIDI_CLOCK_SYNC, updated.midiClockSync)
            .putBoolean(KEY_MIDI_CLOCK_OUT, updated.midiClockOut)
            .putString(KEY_VELOCITY_CURVE, updated.velocityCurve.name)
            .putBoolean(KEY_TOUCH_VELOCITY, updated.touchVelocity)
            .putInt(KEY_POLYPHONY, updated.polyphony)
            .putInt(KEY_MAX_LAYERS_PER_NOTE, updated.maxLayersPerNote)
            .putString(KEY_LAST_MIDI_DEVICE, updated.lastMidiDeviceId)
            .putString(KEY_LAST_MIDI_DEVICE_NAME, updated.lastMidiDeviceName)
            .putBoolean(KEY_KEEP_SCREEN_ON, updated.keepScreenOn)
            .putBoolean(KEY_BACKGROUND_AUDIO, updated.backgroundAudio)
            .putString(KEY_THEME, updated.theme.name)
            .putString(KEY_THEME_VARIANT, updated.themeVariant.name)
            .putBoolean(KEY_DYNAMIC_COLOR, updated.dynamicColor)
            .putString(KEY_UI_MODE, updated.uiMode.name)
            .putFloat(KEY_UI_FONT_SCALE, updated.uiFontScale)
            .putString(KEY_UI_FONT_FAMILY, updated.uiFontFamily.name)
            .putString(KEY_UI_DENSITY, updated.uiDensity.name)
            .putString(KEY_KEYBOARD_SKIN, updated.keyboardSkin.name)
            .putBoolean(KEY_KEYBOARD_FULL_88, updated.keyboardFull88)
            .putBoolean(KEY_KEYBOARD_NOTE_LABELS, updated.keyboardNoteLabels)
            .putBoolean(KEY_KEYBOARD_LATCH, updated.keyboardLatch)
            .putBoolean(KEY_ARP_ENABLED, updated.arpEnabled)
            .putInt(KEY_ARP_RATE, updated.arpRate)
            .putInt(KEY_ARP_PATTERN, updated.arpPattern)
            .putFloat(KEY_ARP_GATE, updated.arpGate)
            .putFloat(KEY_ARP_SWING, updated.arpSwing)
            .putFloat(KEY_ARP_PROBABILITY, updated.arpProbability)
            .putInt(KEY_ARP_STEPS, updated.arpSteps)
            .putString(KEY_DASHBOARD_CARDS, stringListJson(updated.dashboardCards))
            .putString(KEY_LAST_INSTRUMENT, updated.lastInstrumentId)
            .putInt(KEY_METRONOME_BPM, updated.metronomeBpm)
            .putInt(KEY_METRONOME_BEATS, updated.metronomeBeatsPerBar)
            .putInt(KEY_METRONOME_SUBDIVISION, updated.metronomeSubdivision)
            .putFloat(KEY_METRONOME_VOLUME, updated.metronomeVolume)
            .putString(KEY_METRONOME_SOUND, updated.metronomeSound.name)
            .putBoolean(KEY_METRONOME_ACCENT, updated.metronomeAccent)
            .putBoolean(KEY_RECORD_AUDIO, updated.recordAudio)
            .putBoolean(KEY_RECORD_MIDI, updated.recordMidi)
            .putBoolean(KEY_RECORD_METRONOME, updated.recordMetronome)
            .putInt(KEY_RECORDING_FORMAT, updated.recordingFormat)
            .putInt(KEY_RECORD_COUNT_IN, updated.recordCountInBars)
            .putInt(KEY_RECORD_MAX_MINUTES, updated.recordMaxMinutes)
            .putString(KEY_RECORDING_TREE_URI, updated.recordingTreeUri)
            .putInt(KEY_KEYBOARD_HEIGHT, updated.keyboardHeightDp)
            .putFloat(KEY_KEYBOARD_ZOOM, updated.keyboardZoom)
            .putBoolean(KEY_CUSTOM_DARK, updated.customTheme.dark)
            .putInt(KEY_CUSTOM_PRIMARY, updated.customTheme.primary)
            .putInt(KEY_CUSTOM_SECONDARY, updated.customTheme.secondary)
            .putInt(KEY_CUSTOM_BACKGROUND, updated.customTheme.background)
            .putInt(KEY_CUSTOM_SURFACE, updated.customTheme.surface)
            .putInt(KEY_PERFORMANCE_MODE, updated.performanceMode)
            .putInt(KEY_PRIMARY_TRANSPOSE, updated.primaryTranspose)
            .putString(KEY_SECONDARY_INSTRUMENT, updated.secondaryInstrumentId)
            .putInt(KEY_SPLIT_NOTE, updated.splitNote)
            .putFloat(KEY_SECONDARY_VOLUME, updated.secondaryVolumeDb)
            .putInt(KEY_SECONDARY_TRANSPOSE, updated.secondaryTranspose)
            .putBoolean(KEY_AUDIO_FOCUS, updated.audioFocus)
            .putBoolean(KEY_PER_INSTRUMENT, updated.perInstrumentSettings)
            .putString(KEY_FAVORITES, stringListJson(updated.favoriteIds))
            .putString(KEY_SETLIST, stringListJson(updated.setlistIds))
            .putString(KEY_MIDI_MAPPINGS, mappingsJson(updated.midiMappings))
            .apply()
    }

    fun setLastInstrument(id: String?) = update { it.copy(lastInstrumentId = id) }

    fun setLastMidiDevice(id: String?, name: String? = null) = update {
        it.copy(lastMidiDeviceId = id, lastMidiDeviceName = name)
    }

    fun exportJson(): JSONObject {
        val root = JSONObject()
        for ((key, value) in prefs.all) {
            val entry = JSONObject()
            when (value) {
                is Boolean -> entry.put("t", "b").put("v", value)
                is Int -> entry.put("t", "i").put("v", value)
                is Long -> entry.put("t", "l").put("v", value)
                is Float -> entry.put("t", "f").put("v", value.toDouble())
                is String -> entry.put("t", "s").put("v", value)
                else -> continue
            }
            root.put(key, entry)
        }
        return root
    }

    fun importJson(root: JSONObject) {
        val editor = prefs.edit().clear()
        for (key in root.keys()) {
            val entry = root.optJSONObject(key) ?: continue
            when (entry.optString("t")) {
                "b" -> editor.putBoolean(key, entry.optBoolean("v"))
                "i" -> editor.putInt(key, entry.optInt("v"))
                "l" -> editor.putLong(key, entry.optLong("v"))
                "f" -> editor.putFloat(key, entry.optDouble("v").toFloat())
                "s" -> editor.putString(key, entry.optString("v"))
            }
        }
        editor.apply()
        _settings.value = load()
    }

    fun loadEffects(): EffectsState {
        val json = prefs.getString(KEY_EFFECTS, null) ?: return EffectsState()
        return runCatching { EffectsState.fromJson(JSONObject(json)) }.getOrDefault(EffectsState())
    }

    fun saveEffects(state: EffectsState) {
        prefs.edit().putString(KEY_EFFECTS, state.toJson().toString()).apply()
    }

    fun reset() {
        update { AppSettings() }
    }

    fun loadInstrumentProfile(id: String): InstrumentProfile? {
        val json = prefs.getString(KEY_PROFILE_PREFIX + id, null) ?: return null
        return runCatching {
            val obj = JSONObject(json)
            InstrumentProfile(
                effectsJson = obj.optString("effects", ""),
                polyphony = obj.optInt("polyphony", 64).coerceIn(8, 128),
                maxLayersPerNote = obj.optInt("maxLayers", 32).coerceIn(1, 128),
                velocityCurve = runCatching {
                    VelocityCurve.valueOf(obj.optString("velocityCurve", VelocityCurve.Linear.name))
                }.getOrDefault(VelocityCurve.Linear),
                touchVelocity = obj.optBoolean("touchVelocity", true),
                transpose = obj.optInt("transpose", 0).coerceIn(-48, 48)
            )
        }.getOrNull()
    }

    fun saveInstrumentProfile(id: String, profile: InstrumentProfile) {
        val json = JSONObject().apply {
            put("effects", profile.effectsJson)
            put("polyphony", profile.polyphony)
            put("maxLayers", profile.maxLayersPerNote)
            put("velocityCurve", profile.velocityCurve.name)
            put("touchVelocity", profile.touchVelocity)
            put("transpose", profile.transpose)
        }
        prefs.edit().putString(KEY_PROFILE_PREFIX + id, json.toString()).apply()
    }

    fun deleteInstrumentProfile(id: String) {
        prefs.edit().remove(KEY_PROFILE_PREFIX + id).apply()
    }

    private fun parseStringList(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    val value = array.optString(i, "")
                    if (value.isNotBlank()) add(value)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun stringListJson(values: List<String>): String {
        val array = JSONArray()
        values.forEach(array::put)
        return array.toString()
    }

    private fun parseMappings(json: String?): List<MidiMapping> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val controller = item.optInt("cc", -1)
                    val target = item.optString("target", "")
                    if (controller in 0..127 && target.isNotBlank()) {
                        add(MidiMapping(controller, target))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun mappingsJson(values: List<MidiMapping>): String {
        val array = JSONArray()
        values.forEach { mapping ->
            array.put(JSONObject().apply {
                put("cc", mapping.controller)
                put("target", mapping.target)
            })
        }
        return array.toString()
    }

    companion object {
        private const val KEY_SAMPLE_RATE = "sample_rate"
        private const val KEY_BUFFER_FRAMES = "buffer_frames"
        private const val KEY_MIDI_CHANNEL = "midi_channel"
        private const val KEY_PITCH_BEND = "pitch_bend"
        private const val KEY_MPE_ENABLED = "mpe_enabled"
        private const val KEY_MPE_PITCH_BEND = "mpe_pitch_bend"
        private const val KEY_MIDI_CLOCK_SYNC = "midi_clock_sync"
        private const val KEY_MIDI_CLOCK_OUT = "midi_clock_out"
        private const val KEY_VELOCITY_CURVE = "velocity_curve"
        private const val KEY_TOUCH_VELOCITY = "touch_velocity"
        private const val KEY_POLYPHONY = "polyphony"
        private const val KEY_MAX_LAYERS_PER_NOTE = "max_layers_per_note"
        private const val KEY_LAST_MIDI_DEVICE = "last_midi_device"
        private const val KEY_LAST_MIDI_DEVICE_NAME = "last_midi_device_name"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_BACKGROUND_AUDIO = "background_audio"
        private const val KEY_THEME = "theme"
        private const val KEY_THEME_VARIANT = "theme_variant"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_UI_MODE = "ui_mode"
        private const val KEY_UI_FONT_SCALE = "ui_font_scale"
        private const val KEY_UI_FONT_FAMILY = "ui_font_family"
        private const val KEY_UI_DENSITY = "ui_density"
        private const val KEY_KEYBOARD_SKIN = "keyboard_skin"
        private const val KEY_KEYBOARD_FULL_88 = "keyboard_full_88"
        private const val KEY_KEYBOARD_NOTE_LABELS = "keyboard_note_labels"
        private const val KEY_KEYBOARD_LATCH = "keyboard_latch"
        private const val KEY_ARP_ENABLED = "arp_enabled"
        private const val KEY_ARP_RATE = "arp_rate"
        private const val KEY_ARP_PATTERN = "arp_pattern"
        private const val KEY_ARP_GATE = "arp_gate"
        private const val KEY_ARP_SWING = "arp_swing"
        private const val KEY_ARP_PROBABILITY = "arp_probability"
        private const val KEY_ARP_STEPS = "arp_steps"
        private const val KEY_DASHBOARD_CARDS = "dashboard_cards"
        private const val KEY_LAST_INSTRUMENT = "last_instrument"
        private const val KEY_EFFECTS = "current_effects"
        private const val KEY_METRONOME_BPM = "metronome_bpm"
        private const val KEY_METRONOME_BEATS = "metronome_beats"
        private const val KEY_METRONOME_SUBDIVISION = "metronome_subdivision"
        private const val KEY_METRONOME_VOLUME = "metronome_volume"
        private const val KEY_METRONOME_SOUND = "metronome_sound"
        private const val KEY_METRONOME_ACCENT = "metronome_accent"
        private const val KEY_RECORD_AUDIO = "record_audio"
        private const val KEY_RECORD_MIDI = "record_midi"
        private const val KEY_RECORD_METRONOME = "record_metronome"
        private const val KEY_RECORDING_FORMAT = "recording_format"
        private const val KEY_RECORD_COUNT_IN = "record_count_in"
        private const val KEY_RECORD_MAX_MINUTES = "record_max_minutes"
        private const val KEY_RECORDING_TREE_URI = "recording_tree_uri"
        private const val KEY_PERFORMANCE_MODE = "performance_mode"
        private const val KEY_PRIMARY_TRANSPOSE = "primary_transpose"
        private const val KEY_SECONDARY_INSTRUMENT = "secondary_instrument"
        private const val KEY_SPLIT_NOTE = "split_note"
        private const val KEY_SECONDARY_VOLUME = "secondary_volume_db"
        private const val KEY_SECONDARY_TRANSPOSE = "secondary_transpose"
        private const val KEY_AUDIO_FOCUS = "audio_focus"
        private const val KEY_PER_INSTRUMENT = "per_instrument_settings"
        private const val KEY_FAVORITES = "favorite_ids"
        private const val KEY_SETLIST = "setlist_ids"
        private const val KEY_MIDI_MAPPINGS = "midi_mappings"
        private const val KEY_PROFILE_PREFIX = "instrument_profile_"
        private const val KEY_KEYBOARD_HEIGHT = "keyboard_height_dp"
        private const val KEY_KEYBOARD_ZOOM = "keyboard_zoom"
        private const val KEY_CUSTOM_DARK = "custom_theme_dark"
        private const val KEY_CUSTOM_PRIMARY = "custom_theme_primary"
        private const val KEY_CUSTOM_SECONDARY = "custom_theme_secondary"
        private const val KEY_CUSTOM_BACKGROUND = "custom_theme_background"
        private const val KEY_CUSTOM_SURFACE = "custom_theme_surface"
    }
}

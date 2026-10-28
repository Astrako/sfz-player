package com.astrako.sfzplayer.model

import com.astrako.sfzplayer.R

enum class MidiTarget(val key: String, val labelRes: Int) {
    FilterCutoff(Fx.FilterCutoff, R.string.midi_target_filter_cutoff),
    FilterResonance(Fx.FilterResonance, R.string.midi_target_filter_resonance),
    FilterMix(Fx.FilterMix, R.string.midi_target_filter_mix),
    FilterEnabled(Fx.FilterEnabled, R.string.midi_target_filter_enabled),
    ReverbMix(Fx.ReverbMix, R.string.midi_target_reverb_mix),
    ReverbEnabled(Fx.ReverbEnabled, R.string.midi_target_reverb_enabled),
    DelayMix(Fx.DelayMix, R.string.midi_target_delay_mix),
    DelayEnabled(Fx.DelayEnabled, R.string.midi_target_delay_enabled),
    DriveAmount(Fx.DriveAmount, R.string.midi_target_drive_amount),
    DriveEnabled(Fx.DriveEnabled, R.string.midi_target_drive_enabled),
    ChorusMix(Fx.ChorusMix, R.string.midi_target_chorus_mix),
    PhaserMix(Fx.PhaserMix, R.string.midi_target_phaser_mix),
    TremoloDepth(Fx.TremoloDepth, R.string.midi_target_tremolo_depth),
    CompressorThreshold(Fx.CompressorThreshold, R.string.midi_target_compressor_threshold),
    CompressorMakeup(Fx.CompressorMakeup, R.string.midi_target_compressor_makeup),
    CompressorEnabled(Fx.CompressorEnabled, R.string.midi_target_compressor_enabled),
    LimiterCeiling(Fx.LimiterCeiling, R.string.midi_target_limiter_ceiling),
    LimiterEnabled(Fx.LimiterEnabled, R.string.midi_target_limiter_enabled),
    MasterGain(Fx.MasterGain, R.string.midi_target_master_gain),
    EqLow(Fx.eqBand(0), R.string.midi_target_eq_low),
    EqMid(Fx.eqBand(3), R.string.midi_target_eq_mid),
    EqHigh(Fx.eqBand(8), R.string.midi_target_eq_high);

    val isToggle: Boolean
        get() = this == FilterEnabled || this == ReverbEnabled || this == DelayEnabled ||
            this == DriveEnabled || this == CompressorEnabled || this == LimiterEnabled

    companion object {
        fun fromKey(key: String): MidiTarget? = entries.firstOrNull { it.key == key }
    }
}

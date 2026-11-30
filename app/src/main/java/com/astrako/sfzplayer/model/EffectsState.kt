package com.astrako.sfzplayer.model

import androidx.compose.runtime.Immutable

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

object Fx {
    const val ReverbEnabled = "reverbEnabled"
    const val ReverbMix = "reverbMix"
    const val ReverbSize = "reverbSize"
    const val ReverbDamp = "reverbDamp"
    const val ReverbWidth = "reverbWidth"
    const val ReverbPreDelay = "reverbPreDelay"

    const val ChorusEnabled = "chorusEnabled"
    const val ChorusMix = "chorusMix"
    const val ChorusRate = "chorusRate"
    const val ChorusDepth = "chorusDepth"

    const val DelayEnabled = "delayEnabled"
    const val DelayMix = "delayMix"
    const val DelayTime = "delayTime"
    const val DelayFeedback = "delayFeedback"
    const val DelayDamp = "delayDamp"
    const val DelayPingPong = "delayPingPong"

    const val DriveEnabled = "driveEnabled"
    const val DriveMix = "driveMix"
    const val DriveAmount = "driveAmount"
    const val DriveTone = "driveTone"

    const val LoFiEnabled = "lofiEnabled"
    const val LoFiMix = "lofiMix"
    const val LoFiBits = "lofiBits"
    const val LoFiRate = "lofiRate"

    const val FilterEnabled = "filterEnabled"
    const val FilterType = "filterType"
    const val FilterCutoff = "filterCutoff"
    const val FilterResonance = "filterResonance"
    const val FilterMix = "filterMix"

    const val PhaserEnabled = "phaserEnabled"
    const val PhaserMix = "phaserMix"
    const val PhaserRate = "phaserRate"
    const val PhaserDepth = "phaserDepth"
    const val PhaserFeedback = "phaserFeedback"

    const val TremoloEnabled = "tremoloEnabled"
    const val TremoloRate = "tremoloRate"
    const val TremoloDepth = "tremoloDepth"
    const val TremoloStereo = "tremoloStereo"

    const val EqEnabled = "eqEnabled"

    const val CompressorEnabled = "compressorEnabled"
    const val CompressorThreshold = "compressorThresholdDb"
    const val CompressorRatio = "compressorRatio"
    const val CompressorAttack = "compressorAttackMs"
    const val CompressorRelease = "compressorReleaseMs"
    const val CompressorMakeup = "compressorMakeupDb"

    const val LimiterEnabled = "limiterEnabled"
    const val LimiterCeiling = "limiterCeilingDb"
    const val LimiterRelease = "limiterReleaseMs"
    const val LimiterLookahead = "limiterLookaheadMs"

    const val MasterGain = "masterGainDb"

    fun eqBand(index: Int): String = "eqBand$index"
}

@Immutable
data class EffectsState(
    val reverbEnabled: Boolean = true,
    val reverbMix: Float = 0.18f,
    val reverbSize: Float = 0.55f,
    val reverbDamp: Float = 0.45f,
    val reverbWidth: Float = 0.9f,
    val reverbPreDelay: Float = 0.018f,
    val chorusEnabled: Boolean = false,
    val chorusMix: Float = 0.3f,
    val chorusRate: Float = 0.8f,
    val chorusDepth: Float = 0.35f,
    val delayEnabled: Boolean = false,
    val delayMix: Float = 0.25f,
    val delayTime: Float = 0.38f,
    val delayFeedback: Float = 0.3f,
    val delayDamp: Float = 0.35f,
    val delayPingPong: Boolean = true,
    val driveEnabled: Boolean = false,
    val driveMix: Float = 0.45f,
    val driveAmount: Float = 0.2f,
    val driveTone: Float = 0.5f,
    val lofiEnabled: Boolean = false,
    val lofiMix: Float = 0.5f,
    val lofiBits: Float = 8f,
    val lofiRate: Float = 0.25f,
    val filterEnabled: Boolean = false,
    val filterType: Int = 0,
    val filterCutoff: Float = 1200f,
    val filterResonance: Float = 0.35f,
    val filterMix: Float = 1f,
    val phaserEnabled: Boolean = false,
    val phaserMix: Float = 0.35f,
    val phaserRate: Float = 0.4f,
    val phaserDepth: Float = 0.6f,
    val phaserFeedback: Float = 0.35f,
    val tremoloEnabled: Boolean = false,
    val tremoloRate: Float = 4.5f,
    val tremoloDepth: Float = 0.5f,
    val tremoloStereo: Float = 0.6f,
    val eqEnabled: Boolean = false,
    val eqBands: List<Float> = List(EQ_BANDS) { 0f },
    val compressorEnabled: Boolean = false,
    val compressorThresholdDb: Float = -18f,
    val compressorRatio: Float = 4f,
    val compressorAttackMs: Float = 10f,
    val compressorReleaseMs: Float = 120f,
    val compressorMakeupDb: Float = 0f,
    val limiterEnabled: Boolean = true,
    val limiterCeilingDb: Float = -0.3f,
    val limiterReleaseMs: Float = 120f,
    val limiterLookaheadMs: Float = 0f,
    val masterGainDb: Float = 0f
) {
    val activeEffectCount: Int
        get() = listOf(
            reverbEnabled,
            chorusEnabled,
            delayEnabled,
            driveEnabled,
            lofiEnabled,
            filterEnabled,
            phaserEnabled,
            tremoloEnabled,
            eqEnabled,
            compressorEnabled,
            limiterEnabled
        ).count { it }

    fun eqBand(index: Int): Float = eqBands.getOrElse(index) { 0f }

    fun boolean(key: String): Boolean = when (key) {
        Fx.ReverbEnabled -> reverbEnabled
        Fx.ChorusEnabled -> chorusEnabled
        Fx.DelayEnabled -> delayEnabled
        Fx.DriveEnabled -> driveEnabled
        Fx.LoFiEnabled -> lofiEnabled
        Fx.FilterEnabled -> filterEnabled
        Fx.PhaserEnabled -> phaserEnabled
        Fx.TremoloEnabled -> tremoloEnabled
        Fx.EqEnabled -> eqEnabled
        Fx.CompressorEnabled -> compressorEnabled
        Fx.LimiterEnabled -> limiterEnabled
        Fx.DelayPingPong -> delayPingPong
        else -> false
    }

    fun float(key: String): Float = when (key) {
        Fx.ReverbMix -> reverbMix
        Fx.ReverbSize -> reverbSize
        Fx.ReverbDamp -> reverbDamp
        Fx.ReverbWidth -> reverbWidth
        Fx.ReverbPreDelay -> reverbPreDelay
        Fx.ChorusMix -> chorusMix
        Fx.ChorusRate -> chorusRate
        Fx.ChorusDepth -> chorusDepth
        Fx.DelayMix -> delayMix
        Fx.DelayTime -> delayTime
        Fx.DelayFeedback -> delayFeedback
        Fx.DelayDamp -> delayDamp
        Fx.DriveMix -> driveMix
        Fx.DriveAmount -> driveAmount
        Fx.DriveTone -> driveTone
        Fx.LoFiMix -> lofiMix
        Fx.LoFiBits -> lofiBits
        Fx.LoFiRate -> lofiRate
        Fx.FilterType -> filterType.toFloat()
        Fx.FilterCutoff -> filterCutoff
        Fx.FilterResonance -> filterResonance
        Fx.FilterMix -> filterMix
        Fx.PhaserMix -> phaserMix
        Fx.PhaserRate -> phaserRate
        Fx.PhaserDepth -> phaserDepth
        Fx.PhaserFeedback -> phaserFeedback
        Fx.TremoloRate -> tremoloRate
        Fx.TremoloDepth -> tremoloDepth
        Fx.TremoloStereo -> tremoloStereo
        Fx.CompressorThreshold -> compressorThresholdDb
        Fx.CompressorRatio -> compressorRatio
        Fx.CompressorAttack -> compressorAttackMs
        Fx.CompressorRelease -> compressorReleaseMs
        Fx.CompressorMakeup -> compressorMakeupDb
        Fx.LimiterCeiling -> limiterCeilingDb
        Fx.LimiterRelease -> limiterReleaseMs
        Fx.LimiterLookahead -> limiterLookaheadMs
        Fx.MasterGain -> masterGainDb
        Fx.ReverbEnabled -> if (reverbEnabled) 1f else 0f
        Fx.ChorusEnabled -> if (chorusEnabled) 1f else 0f
        Fx.DelayEnabled -> if (delayEnabled) 1f else 0f
        Fx.DriveEnabled -> if (driveEnabled) 1f else 0f
        Fx.LoFiEnabled -> if (lofiEnabled) 1f else 0f
        Fx.FilterEnabled -> if (filterEnabled) 1f else 0f
        Fx.PhaserEnabled -> if (phaserEnabled) 1f else 0f
        Fx.TremoloEnabled -> if (tremoloEnabled) 1f else 0f
        Fx.EqEnabled -> if (eqEnabled) 1f else 0f
        Fx.CompressorEnabled -> if (compressorEnabled) 1f else 0f
        Fx.LimiterEnabled -> if (limiterEnabled) 1f else 0f
        Fx.DelayPingPong -> if (delayPingPong) 1f else 0f
        else -> {
            val index = eqBandIndex(key)
            if (index >= 0) eqBands.getOrElse(index) { 0f } else 0f
        }
    }

    fun update(key: String, value: Float): EffectsState = when (key) {
        Fx.ReverbEnabled -> copy(reverbEnabled = value >= 0.5f)
        Fx.ReverbMix -> copy(reverbMix = value.coerceIn(0f, 1f))
        Fx.ReverbSize -> copy(reverbSize = value.coerceIn(0f, 1f))
        Fx.ReverbDamp -> copy(reverbDamp = value.coerceIn(0f, 1f))
        Fx.ReverbWidth -> copy(reverbWidth = value.coerceIn(0f, 1f))
        Fx.ReverbPreDelay -> copy(reverbPreDelay = value.coerceIn(0f, 0.2f))
        Fx.ChorusEnabled -> copy(chorusEnabled = value >= 0.5f)
        Fx.ChorusMix -> copy(chorusMix = value.coerceIn(0f, 1f))
        Fx.ChorusRate -> copy(chorusRate = value.coerceIn(0.05f, 5f))
        Fx.ChorusDepth -> copy(chorusDepth = value.coerceIn(0f, 1f))
        Fx.DelayEnabled -> copy(delayEnabled = value >= 0.5f)
        Fx.DelayMix -> copy(delayMix = value.coerceIn(0f, 1f))
        Fx.DelayTime -> copy(delayTime = value.coerceIn(0.02f, 1.9f))
        Fx.DelayFeedback -> copy(delayFeedback = value.coerceIn(0f, 0.95f))
        Fx.DelayDamp -> copy(delayDamp = value.coerceIn(0f, 1f))
        Fx.DelayPingPong -> copy(delayPingPong = value >= 0.5f)
        Fx.DriveEnabled -> copy(driveEnabled = value >= 0.5f)
        Fx.DriveMix -> copy(driveMix = value.coerceIn(0f, 1f))
        Fx.DriveAmount -> copy(driveAmount = value.coerceIn(0f, 1f))
        Fx.DriveTone -> copy(driveTone = value.coerceIn(0f, 1f))
        Fx.LoFiEnabled -> copy(lofiEnabled = value >= 0.5f)
        Fx.LoFiMix -> copy(lofiMix = value.coerceIn(0f, 1f))
        Fx.LoFiBits -> copy(lofiBits = value.coerceIn(4f, 16f))
        Fx.LoFiRate -> copy(lofiRate = value.coerceIn(0.05f, 1f))
        Fx.FilterEnabled -> copy(filterEnabled = value >= 0.5f)
        Fx.FilterType -> copy(filterType = value.roundToInt().coerceIn(0, 2))
        Fx.FilterCutoff -> copy(filterCutoff = value.coerceIn(20f, 18000f))
        Fx.FilterResonance -> copy(filterResonance = value.coerceIn(0f, 1f))
        Fx.FilterMix -> copy(filterMix = value.coerceIn(0f, 1f))
        Fx.PhaserEnabled -> copy(phaserEnabled = value >= 0.5f)
        Fx.PhaserMix -> copy(phaserMix = value.coerceIn(0f, 1f))
        Fx.PhaserRate -> copy(phaserRate = value.coerceIn(0.05f, 5f))
        Fx.PhaserDepth -> copy(phaserDepth = value.coerceIn(0f, 1f))
        Fx.PhaserFeedback -> copy(phaserFeedback = value.coerceIn(0f, 0.9f))
        Fx.TremoloEnabled -> copy(tremoloEnabled = value >= 0.5f)
        Fx.TremoloRate -> copy(tremoloRate = value.coerceIn(0.05f, 14f))
        Fx.TremoloDepth -> copy(tremoloDepth = value.coerceIn(0f, 1f))
        Fx.TremoloStereo -> copy(tremoloStereo = value.coerceIn(0f, 1f))
        Fx.EqEnabled -> copy(eqEnabled = value >= 0.5f)
        Fx.CompressorEnabled -> copy(compressorEnabled = value >= 0.5f)
        Fx.CompressorThreshold -> copy(compressorThresholdDb = value.coerceIn(-60f, 0f))
        Fx.CompressorRatio -> copy(compressorRatio = value.coerceIn(1f, 20f))
        Fx.CompressorAttack -> copy(compressorAttackMs = value.coerceIn(0.1f, 100f))
        Fx.CompressorRelease -> copy(compressorReleaseMs = value.coerceIn(10f, 1000f))
        Fx.CompressorMakeup -> copy(compressorMakeupDb = value.coerceIn(0f, 24f))
        Fx.LimiterEnabled -> copy(limiterEnabled = value >= 0.5f)
        Fx.LimiterCeiling -> copy(limiterCeilingDb = value.coerceIn(-12f, 0f))
        Fx.LimiterRelease -> copy(limiterReleaseMs = value.coerceIn(10f, 1000f))
        Fx.LimiterLookahead -> copy(limiterLookaheadMs = value.coerceIn(0f, 5f))
        Fx.MasterGain -> copy(masterGainDb = value.coerceIn(-24f, 12f))
        else -> {
            val index = eqBandIndex(key)
            if (index >= 0) {
                val bands = eqBands.toMutableList()
                while (bands.size < EQ_BANDS) bands.add(0f)
                bands[index] = value.coerceIn(-12f, 12f)
                copy(eqBands = bands.toList())
            } else {
                this
            }
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("reverbEnabled", reverbEnabled)
        put("reverbMix", reverbMix.toDouble())
        put("reverbSize", reverbSize.toDouble())
        put("reverbDamp", reverbDamp.toDouble())
        put("reverbWidth", reverbWidth.toDouble())
        put("reverbPreDelay", reverbPreDelay.toDouble())
        put("chorusEnabled", chorusEnabled)
        put("chorusMix", chorusMix.toDouble())
        put("chorusRate", chorusRate.toDouble())
        put("chorusDepth", chorusDepth.toDouble())
        put("delayEnabled", delayEnabled)
        put("delayMix", delayMix.toDouble())
        put("delayTime", delayTime.toDouble())
        put("delayFeedback", delayFeedback.toDouble())
        put("delayDamp", delayDamp.toDouble())
        put("delayPingPong", delayPingPong)
        put("driveEnabled", driveEnabled)
        put("driveMix", driveMix.toDouble())
        put("driveAmount", driveAmount.toDouble())
        put("driveTone", driveTone.toDouble())
        put("lofiEnabled", lofiEnabled)
        put("lofiMix", lofiMix.toDouble())
        put("lofiBits", lofiBits.toDouble())
        put("lofiRate", lofiRate.toDouble())
        put("filterEnabled", filterEnabled)
        put("filterType", filterType)
        put("filterCutoff", filterCutoff.toDouble())
        put("filterResonance", filterResonance.toDouble())
        put("filterMix", filterMix.toDouble())
        put("phaserEnabled", phaserEnabled)
        put("phaserMix", phaserMix.toDouble())
        put("phaserRate", phaserRate.toDouble())
        put("phaserDepth", phaserDepth.toDouble())
        put("phaserFeedback", phaserFeedback.toDouble())
        put("tremoloEnabled", tremoloEnabled)
        put("tremoloRate", tremoloRate.toDouble())
        put("tremoloDepth", tremoloDepth.toDouble())
        put("tremoloStereo", tremoloStereo.toDouble())
        put("eqEnabled", eqEnabled)
        put(
            "eqBands",
            JSONArray().apply {
                for (i in 0 until EQ_BANDS) put(eqBands.getOrElse(i) { 0f }.toDouble())
            }
        )
        put("compressorEnabled", compressorEnabled)
        put("compressorThresholdDb", compressorThresholdDb.toDouble())
        put("compressorRatio", compressorRatio.toDouble())
        put("compressorAttackMs", compressorAttackMs.toDouble())
        put("compressorReleaseMs", compressorReleaseMs.toDouble())
        put("compressorMakeupDb", compressorMakeupDb.toDouble())
        put("limiterEnabled", limiterEnabled)
        put("limiterCeilingDb", limiterCeilingDb.toDouble())
        put("limiterReleaseMs", limiterReleaseMs.toDouble())
        put("limiterLookaheadMs", limiterLookaheadMs.toDouble())
        put("masterGainDb", masterGainDb.toDouble())
    }

    companion object {
        const val EQ_BANDS = 10
        val EQ_FREQUENCIES = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

        fun eqBandIndex(key: String): Int {
            if (!key.startsWith("eqBand")) return -1
            return key.removePrefix("eqBand").toIntOrNull()?.takeIf { it in 0 until EQ_BANDS } ?: -1
        }

        fun fromJson(json: JSONObject): EffectsState {
            val bands = MutableList(EQ_BANDS) { index ->
                json.optDouble(Fx.eqBand(index), 0.0).toFloat()
            }
            json.optJSONArray("eqBands")?.let { array ->
                for (i in 0 until minOf(array.length(), EQ_BANDS)) {
                    bands[i] = array.optDouble(i, 0.0).toFloat().coerceIn(-12f, 12f)
                }
            }
            return EffectsState(
                reverbEnabled = json.optBoolean("reverbEnabled", true),
                reverbMix = json.optDouble("reverbMix", 0.18).toFloat(),
                reverbSize = json.optDouble("reverbSize", 0.55).toFloat(),
                reverbDamp = json.optDouble("reverbDamp", 0.45).toFloat(),
                reverbWidth = json.optDouble("reverbWidth", 0.9).toFloat(),
                reverbPreDelay = json.optDouble("reverbPreDelay", 0.018).toFloat(),
                chorusEnabled = json.optBoolean("chorusEnabled", false),
                chorusMix = json.optDouble("chorusMix", 0.3).toFloat(),
                chorusRate = json.optDouble("chorusRate", 0.8).toFloat(),
                chorusDepth = json.optDouble("chorusDepth", 0.35).toFloat(),
                delayEnabled = json.optBoolean("delayEnabled", false),
                delayMix = json.optDouble("delayMix", 0.25).toFloat(),
                delayTime = json.optDouble("delayTime", 0.38).toFloat(),
                delayFeedback = json.optDouble("delayFeedback", 0.3).toFloat(),
                delayDamp = json.optDouble("delayDamp", 0.35).toFloat(),
                delayPingPong = json.optBoolean("delayPingPong", true),
                driveEnabled = json.optBoolean("driveEnabled", false),
                driveMix = json.optDouble("driveMix", 0.45).toFloat(),
                driveAmount = json.optDouble("driveAmount", 0.2).toFloat(),
                driveTone = json.optDouble("driveTone", 0.5).toFloat(),
                lofiEnabled = json.optBoolean("lofiEnabled", false),
                lofiMix = json.optDouble("lofiMix", 0.5).toFloat(),
                lofiBits = json.optDouble("lofiBits", 8.0).toFloat().coerceIn(4f, 16f),
                lofiRate = json.optDouble("lofiRate", 0.25).toFloat().coerceIn(0.05f, 1f),
                filterEnabled = json.optBoolean("filterEnabled", false),
                filterType = json.optInt("filterType", 0).coerceIn(0, 2),
                filterCutoff = json.optDouble("filterCutoff", 1200.0).toFloat(),
                filterResonance = json.optDouble("filterResonance", 0.35).toFloat(),
                filterMix = json.optDouble("filterMix", 1.0).toFloat(),
                phaserEnabled = json.optBoolean("phaserEnabled", false),
                phaserMix = json.optDouble("phaserMix", 0.35).toFloat(),
                phaserRate = json.optDouble("phaserRate", 0.4).toFloat(),
                phaserDepth = json.optDouble("phaserDepth", 0.6).toFloat(),
                phaserFeedback = json.optDouble("phaserFeedback", 0.35).toFloat(),
                tremoloEnabled = json.optBoolean("tremoloEnabled", false),
                tremoloRate = json.optDouble("tremoloRate", 4.5).toFloat(),
                tremoloDepth = json.optDouble("tremoloDepth", 0.5).toFloat(),
                tremoloStereo = json.optDouble("tremoloStereo", 0.6).toFloat(),
                eqEnabled = json.optBoolean("eqEnabled", false),
                eqBands = bands,
                compressorEnabled = json.optBoolean("compressorEnabled", false),
                compressorThresholdDb = json.optDouble("compressorThresholdDb", -18.0)
                    .toFloat().coerceIn(-60f, 0f),
                compressorRatio = json.optDouble("compressorRatio", 4.0)
                    .toFloat().coerceIn(1f, 20f),
                compressorAttackMs = json.optDouble("compressorAttackMs", 10.0)
                    .toFloat().coerceIn(0.1f, 100f),
                compressorReleaseMs = json.optDouble("compressorReleaseMs", 120.0)
                    .toFloat().coerceIn(10f, 1000f),
                compressorMakeupDb = json.optDouble("compressorMakeupDb", 0.0)
                    .toFloat().coerceIn(0f, 24f),
                limiterEnabled = json.optBoolean("limiterEnabled", true),
                limiterCeilingDb = json.optDouble("limiterCeilingDb", -0.3)
                    .toFloat().coerceIn(-12f, 0f),
                limiterReleaseMs = json.optDouble("limiterReleaseMs", 120.0)
                    .toFloat().coerceIn(10f, 1000f),
                limiterLookaheadMs = json.optDouble("limiterLookaheadMs", 0.0)
                    .toFloat().coerceIn(0f, 5f),
                masterGainDb = json.optDouble("masterGainDb", 0.0).toFloat()
            )
        }

        val Init = EffectsState(
            reverbEnabled = false,
            chorusEnabled = false,
            delayEnabled = false,
            driveEnabled = false,
            lofiEnabled = false,
            filterEnabled = false,
            phaserEnabled = false,
            tremoloEnabled = false,
            eqEnabled = false,
            compressorEnabled = false,
            limiterEnabled = false,
            masterGainDb = 0f
        )
    }
}

fun formatDb(value: Float): String {
    val rounded = (value * 10f).roundToInt() / 10f
    return if (rounded > 0f) "+${"%.1f".format(rounded)} dB" else "${"%.1f".format(rounded)} dB"
}

fun formatPercent(value: Float): String = "${(value.coerceIn(0f, 1f) * 100f).roundToInt()}%"

fun formatMilliseconds(seconds: Float): String = "${(seconds * 1000f).roundToInt()} ms"

fun formatMillisecondsValue(milliseconds: Float): String {
    val rounded = if (milliseconds < 10f) {
        (milliseconds * 10f).roundToInt() / 10f
    } else {
        milliseconds.roundToInt().toFloat()
    }
    return if (rounded < 10f) "${"%.1f".format(rounded)} ms" else "${rounded.roundToInt()} ms"
}

fun formatRatio(value: Float): String {
    val rounded = (value * 10f).roundToInt() / 10f
    return if (rounded % 1f == 0f) {
        "${rounded.roundToInt()}:1"
    } else {
        "${"%.1f".format(rounded)}:1"
    }
}

fun formatHertz(value: Float): String {
    return if (value < 10f) "${"%.1f".format(value)} Hz" else "${value.roundToInt()} Hz"
}

fun formatHzShort(value: Float): String {
    return if (value >= 1000f) {
        val k = value / 1000f
        if (k >= 10f) "${k.roundToInt()}k" else "${"%.1f".format(k)}k"
    } else {
        value.roundToInt().toString()
    }
}

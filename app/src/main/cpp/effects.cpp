#include "effects.h"

#include "common.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <limits>
#include <string>

namespace sfz {

namespace {
inline float readDelayInterpolated(const std::vector<float>& buffer, int writeIndex,
                                   double delaySamples) {
    if (buffer.empty()) return 0.0f;
    const double size = static_cast<double>(buffer.size());
    double readPos = static_cast<double>(writeIndex) - std::max(0.0, delaySamples);
    while (readPos < 0.0) readPos += size;
    while (readPos >= size) readPos -= size;
    const auto i0 = static_cast<int>(readPos);
    const float frac = static_cast<float>(readPos - static_cast<double>(i0));
    const int i1 = (i0 + 1) % static_cast<int>(buffer.size());
    return buffer[i0] + (buffer[i1] - buffer[i0]) * frac;
}

inline float softLimit(float x) {
    const float threshold = 0.98f;
    const float a = std::fabs(x);
    if (a <= threshold) return x;
    const float limited = threshold + (1.0f - threshold) * std::tanh((a - threshold) / (1.0f - threshold));
    return x < 0.0f ? -limited : limited;
}

constexpr int kSineTableSize = 2048;
constexpr float kTwoPi = 2.0f * kPi;

const std::array<float, kSineTableSize + 1>& sineTable() {
    static const auto table = [] {
        std::array<float, kSineTableSize + 1> values{};
        for (int i = 0; i <= kSineTableSize; ++i) {
            values[static_cast<size_t>(i)] =
                std::sin(kTwoPi * static_cast<float>(i) / static_cast<float>(kSineTableSize));
        }
        return values;
    }();
    return table;
}

inline float fastSin(float phase) {
    while (phase < 0.0f) phase += kTwoPi;
    while (phase >= kTwoPi) phase -= kTwoPi;
    const float position = phase * (static_cast<float>(kSineTableSize) / kTwoPi);
    const int index = static_cast<int>(position);
    const float fraction = position - static_cast<float>(index);
    const auto& table = sineTable();
    const float a = table[static_cast<size_t>(index)];
    const float b = table[static_cast<size_t>(index + 1)];
    return a + (b - a) * fraction;
}

// Cheap tan() approximation for the limited 20 Hz .. 18 kHz range used by the
// filter and phaser. The argument never exceeds ~1.4 rad at 8 kHz sample rate.
inline double fastTan(double x) {
    const double x2 = x * x;
    return x * (1.0 + x2 * (0.3333333333 + x2 * (0.1333333333 + x2 * 0.0539682540)));
}

constexpr float kEqFrequencies[EffectsProcessor::kEqBands] = {
    31.0f, 62.0f, 125.0f, 250.0f, 500.0f, 1000.0f, 2000.0f, 4000.0f, 8000.0f, 16000.0f
};

} // namespace

EffectsProcessor::EffectsProcessor() {
    for (auto& gain : eqGain_) gain.store(0.0f, std::memory_order_relaxed);
    for (auto& gain : eqGainSmoothed_) gain = 0.0f;
    for (auto& gain : eqCoefficientGain_) gain = -1000.0f;
    prepare(48000.0);
}

void EffectsProcessor::Comb::prepare(int size) {
    buffer.assign(static_cast<size_t>(std::max(8, size)), 0.0f);
    index = 0;
    store = 0.0f;
}

void EffectsProcessor::Comb::clear() {
    std::fill(buffer.begin(), buffer.end(), 0.0f);
    index = 0;
    store = 0.0f;
}

void EffectsProcessor::Allpass::prepare(int size) {
    buffer.assign(static_cast<size_t>(std::max(8, size)), 0.0f);
    index = 0;
}

void EffectsProcessor::Allpass::clear() {
    std::fill(buffer.begin(), buffer.end(), 0.0f);
    index = 0;
}

void EffectsProcessor::Biquad::setPeaking(double sampleRate, double frequency, double gainDb,
                                          double q) {
    const double nyquist = sampleRate * 0.5;
    const double safeFrequency = std::clamp(frequency, 10.0, nyquist * 0.92);
    const double safeQ = std::clamp(q, 0.1, 18.0);
    const double a = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * kPi * safeFrequency / sampleRate;
    const double cosW = std::cos(w0);
    const double alpha = std::sin(w0) / (2.0 * safeQ);
    const double a0 = 1.0 + alpha / a;
    b0 = static_cast<float>((1.0 + alpha * a) / a0);
    b1 = static_cast<float>((-2.0 * cosW) / a0);
    b2 = static_cast<float>((1.0 - alpha * a) / a0);
    a1 = static_cast<float>((-2.0 * cosW) / a0);
    a2 = static_cast<float>((1.0 - alpha / a) / a0);
}

void EffectsProcessor::Biquad::reset() {
    x1L = x2L = y1L = y2L = 0.0f;
    x1R = x2R = y1R = y2R = 0.0f;
}

void EffectsProcessor::prepare(double sampleRate) {
    // Initialise the chorus LFO table before the audio stream starts; lazy
    // static initialisation would otherwise happen on the audio thread.
    (void)sineTable();
    sampleRate_ = std::max(8000.0, sampleRate);
    const double scale = sampleRate_ / 44100.0;
    static const int combTunings[kCombs] = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
    static const int allpassTunings[kAllpasses] = {556, 441, 341, 225};
    for (int i = 0; i < kCombs; ++i) {
        combL_[i].prepare(static_cast<int>(combTunings[i] * scale));
        combR_[i].prepare(static_cast<int>((combTunings[i] + 23) * scale));
    }
    for (int i = 0; i < kAllpasses; ++i) {
        allpassL_[i].prepare(static_cast<int>(allpassTunings[i] * scale));
        allpassR_[i].prepare(static_cast<int>((allpassTunings[i] + 23) * scale));
    }
    preDelayBuffer_.assign(static_cast<size_t>(sampleRate_ * 0.25) + 4, 0.0f);
    chorusBufferL_.assign(static_cast<size_t>(sampleRate_ * 0.08) + 8, 0.0f);
    chorusBufferR_.assign(static_cast<size_t>(sampleRate_ * 0.08) + 8, 0.0f);
    delayBufferL_.assign(static_cast<size_t>(sampleRate_ * 2.05) + 8, 0.0f);
    delayBufferR_.assign(static_cast<size_t>(sampleRate_ * 2.05) + 8, 0.0f);
    limiterDelayL_.assign(static_cast<size_t>(sampleRate_ * 0.006) + 8, 0.0f);
    limiterDelayR_.assign(static_cast<size_t>(sampleRate_ * 0.006) + 8, 0.0f);
    limiterPeakQueue_.assign(static_cast<size_t>(sampleRate_ * 0.006) + 9, 0);
    reset();
}

void EffectsProcessor::reset() {
    for (int i = 0; i < kCombs; ++i) {
        combL_[i].clear();
        combR_[i].clear();
    }
    for (int i = 0; i < kAllpasses; ++i) {
        allpassL_[i].clear();
        allpassR_[i].clear();
    }
    std::fill(preDelayBuffer_.begin(), preDelayBuffer_.end(), 0.0f);
    std::fill(chorusBufferL_.begin(), chorusBufferL_.end(), 0.0f);
    std::fill(chorusBufferR_.begin(), chorusBufferR_.end(), 0.0f);
    std::fill(delayBufferL_.begin(), delayBufferL_.end(), 0.0f);
    std::fill(delayBufferR_.begin(), delayBufferR_.end(), 0.0f);
    preDelayWrite_ = 0;
    chorusWrite_ = 0;
    delayWrite_ = 0;
    delayDampL_ = delayDampR_ = 0.0f;
    driveToneStateL_ = driveToneStateR_ = 0.0f;
    chorusPhase_ = 0.0f;
    driveMixSmoothed_ = driveEnabled_.load() > 0.5f ? driveMix_.load() : 0.0f;
    lofiHoldL_ = lofiHoldR_ = 0.0f;
    lofiPhase_ = 0.0f;
    lofiMixSmoothed_ = lofiEnabled_.load() > 0.5f ? lofiMix_.load() : 0.0f;
    lofiBitsSmoothed_ = lofiBits_.load();
    chorusMixSmoothed_ = chorusEnabled_.load() > 0.5f ? chorusMix_.load() : 0.0f;
    delayMixSmoothed_ = delayEnabled_.load() > 0.5f ? delayMix_.load() : 0.0f;
    reverbMixSmoothed_ = reverbEnabled_.load() > 0.5f ? reverbMix_.load() : 0.0f;
    delayTimeSmoothed_ = clampf(delayTime_.load(), 0.02f, 1.9f);
    preDelaySmoothed_ = clampf(reverbPredelay_.load(), 0.0f, 0.2f);
    compressorGain_ = 1.0f;
    compressorMakeupSmoothed_ =
        compressorEnabled_.load() > 0.5f ? dbToGain(compressorMakeupDb_.load()) : 1.0f;
    masterGainSmoothed_ = 1.0f;
    limiterGain_ = 1.0f;
    std::fill(limiterDelayL_.begin(), limiterDelayL_.end(), 0.0f);
    std::fill(limiterDelayR_.begin(), limiterDelayR_.end(), 0.0f);
    limiterDelayWrite_ = 0;
    limiterPeakHead_ = 0;
    limiterPeakCount_ = 0;

    filterMixSmoothed_ = filterEnabled_.load() > 0.5f ? filterMix_.load() : 0.0f;
    filterCutoffSmoothed_ = filterCutoff_.load();
    filterResonanceSmoothed_ = filterResonance_.load();
    filterIc1L_ = filterIc2L_ = filterIc1R_ = filterIc2R_ = 0.0f;
    filterLastType_ = -1;
    filterBypassed_ = true;

    phaserMixSmoothed_ = phaserEnabled_.load() > 0.5f ? phaserMix_.load() : 0.0f;
    phaserPhase_ = 0.0f;
    phaserFeedbackL_ = phaserFeedbackR_ = 0.0f;
    for (int i = 0; i < 4; ++i) {
        phaserAllpassL_[i] = 0.0f;
        phaserAllpassR_[i] = 0.0f;
    }
    phaserBypassed_ = true;

    tremoloDepthSmoothed_ = 0.0f;
    tremoloPhase_ = 0.0f;

    eqMixSmoothed_ = eqEnabled_.load() > 0.5f ? 1.0f : 0.0f;
    eqCoefficientsReady_ = false;
    eqBypassed_ = true;
    for (int i = 0; i < kEqBands; ++i) {
        eqGainSmoothed_[i] = eqEnabled_.load() > 0.5f ? eqGain_[static_cast<size_t>(i)].load() : 0.0f;
        eqCoefficientGain_[i] = -1000.0f;
        eqL_[i].reset();
        eqR_[i].reset();
    }
}

void EffectsProcessor::setParam(const std::string& name, float value) {
    if (name == "reverbEnabled") reverbEnabled_.store(value);
    else if (name == "reverbMix") reverbMix_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "reverbSize") reverbSize_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "reverbDamp") reverbDamp_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "reverbWidth") reverbWidth_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "reverbPreDelay") reverbPredelay_.store(clampf(value, 0.0f, 0.2f));
    else if (name == "chorusEnabled") chorusEnabled_.store(value);
    else if (name == "chorusMix") chorusMix_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "chorusRate") chorusRate_.store(clampf(value, 0.05f, 5.0f));
    else if (name == "chorusDepth") chorusDepth_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "delayEnabled") delayEnabled_.store(value);
    else if (name == "delayMix") delayMix_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "delayTime") delayTime_.store(clampf(value, 0.02f, 1.9f));
    else if (name == "delayFeedback") delayFeedback_.store(clampf(value, 0.0f, 0.95f));
    else if (name == "delayDamp") delayDamp_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "delayPingPong") delayPingPong_.store(value);
    else if (name == "driveEnabled") driveEnabled_.store(value);
    else if (name == "driveMix") driveMix_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "driveAmount") driveAmount_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "driveTone") driveTone_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "lofiEnabled") lofiEnabled_.store(value);
    else if (name == "lofiMix") lofiMix_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "lofiBits") lofiBits_.store(clampf(value, 4.0f, 16.0f));
    else if (name == "lofiRate") lofiRate_.store(clampf(value, 0.05f, 1.0f));
    else if (name == "filterEnabled") filterEnabled_.store(value);
    else if (name == "filterType") filterType_.store(clampf(value, 0.0f, 2.0f));
    else if (name == "filterCutoff") filterCutoff_.store(clampf(value, 20.0f, 18000.0f));
    else if (name == "filterResonance") filterResonance_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "filterMix") filterMix_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "phaserEnabled") phaserEnabled_.store(value);
    else if (name == "phaserMix") phaserMix_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "phaserRate") phaserRate_.store(clampf(value, 0.05f, 5.0f));
    else if (name == "phaserDepth") phaserDepth_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "phaserFeedback") phaserFeedback_.store(clampf(value, 0.0f, 0.9f));
    else if (name == "tremoloEnabled") tremoloEnabled_.store(value);
    else if (name == "tremoloRate") tremoloRate_.store(clampf(value, 0.05f, 14.0f));
    else if (name == "tremoloDepth") tremoloDepth_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "tremoloStereo") tremoloStereo_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "eqEnabled") eqEnabled_.store(value);
    else if (name == "compressorEnabled") compressorEnabled_.store(value);
    else if (name == "compressorThresholdDb") {
        compressorThresholdDb_.store(clampf(value, -60.0f, 0.0f));
    } else if (name == "compressorRatio") {
        compressorRatio_.store(clampf(value, 1.0f, 20.0f));
    } else if (name == "compressorAttackMs") {
        compressorAttackMs_.store(clampf(value, 0.1f, 100.0f));
    } else if (name == "compressorReleaseMs") {
        compressorReleaseMs_.store(clampf(value, 10.0f, 1000.0f));
    } else if (name == "compressorMakeupDb") {
        compressorMakeupDb_.store(clampf(value, 0.0f, 24.0f));
    } else if (name == "limiterEnabled") {
        limiterEnabled_.store(value);
    } else if (name == "limiterCeilingDb") {
        limiterCeilingDb_.store(clampf(value, -12.0f, 0.0f));
    } else if (name == "limiterReleaseMs") {
        limiterReleaseMs_.store(clampf(value, 10.0f, 1000.0f));
    } else if (name == "limiterLookaheadMs") {
        limiterLookaheadMs_.store(clampf(value, 0.0f, 5.0f));
    }
    else if (name.size() == 7 && name.compare(0, 6, "eqBand") == 0 &&
             name[6] >= '0' && name[6] <= '9') {
        const int index = name[6] - '0';
        if (index >= 0 && index < kEqBands) {
            eqGain_[static_cast<size_t>(index)].store(clampf(value, -12.0f, 12.0f));
        }
    }
}

float EffectsProcessor::getParam(const std::string& name) const {
    if (name == "reverbEnabled") return reverbEnabled_.load();
    if (name == "reverbMix") return reverbMix_.load();
    if (name == "reverbSize") return reverbSize_.load();
    if (name == "reverbDamp") return reverbDamp_.load();
    if (name == "reverbWidth") return reverbWidth_.load();
    if (name == "reverbPreDelay") return reverbPredelay_.load();
    if (name == "chorusEnabled") return chorusEnabled_.load();
    if (name == "chorusMix") return chorusMix_.load();
    if (name == "chorusRate") return chorusRate_.load();
    if (name == "chorusDepth") return chorusDepth_.load();
    if (name == "delayEnabled") return delayEnabled_.load();
    if (name == "delayMix") return delayMix_.load();
    if (name == "delayTime") return delayTime_.load();
    if (name == "delayFeedback") return delayFeedback_.load();
    if (name == "delayDamp") return delayDamp_.load();
    if (name == "delayPingPong") return delayPingPong_.load();
    if (name == "driveEnabled") return driveEnabled_.load();
    if (name == "driveMix") return driveMix_.load();
    if (name == "driveAmount") return driveAmount_.load();
    if (name == "driveTone") return driveTone_.load();
    if (name == "lofiEnabled") return lofiEnabled_.load();
    if (name == "lofiMix") return lofiMix_.load();
    if (name == "lofiBits") return lofiBits_.load();
    if (name == "lofiRate") return lofiRate_.load();
    if (name == "filterEnabled") return filterEnabled_.load();
    if (name == "filterType") return filterType_.load();
    if (name == "filterCutoff") return filterCutoff_.load();
    if (name == "filterResonance") return filterResonance_.load();
    if (name == "filterMix") return filterMix_.load();
    if (name == "phaserEnabled") return phaserEnabled_.load();
    if (name == "phaserMix") return phaserMix_.load();
    if (name == "phaserRate") return phaserRate_.load();
    if (name == "phaserDepth") return phaserDepth_.load();
    if (name == "phaserFeedback") return phaserFeedback_.load();
    if (name == "tremoloEnabled") return tremoloEnabled_.load();
    if (name == "tremoloRate") return tremoloRate_.load();
    if (name == "tremoloDepth") return tremoloDepth_.load();
    if (name == "tremoloStereo") return tremoloStereo_.load();
    if (name == "eqEnabled") return eqEnabled_.load();
    if (name == "compressorEnabled") return compressorEnabled_.load();
    if (name == "compressorThresholdDb") return compressorThresholdDb_.load();
    if (name == "compressorRatio") return compressorRatio_.load();
    if (name == "compressorAttackMs") return compressorAttackMs_.load();
    if (name == "compressorReleaseMs") return compressorReleaseMs_.load();
    if (name == "compressorMakeupDb") return compressorMakeupDb_.load();
    if (name == "limiterEnabled") return limiterEnabled_.load();
    if (name == "limiterCeilingDb") return limiterCeilingDb_.load();
    if (name == "limiterReleaseMs") return limiterReleaseMs_.load();
    if (name == "limiterLookaheadMs") return limiterLookaheadMs_.load();
    if (name.size() == 7 && name.compare(0, 6, "eqBand") == 0 &&
        name[6] >= '0' && name[6] <= '9') {
        return eqGain_[static_cast<size_t>(name[6] - '0')].load();
    }
    return 0.0f;
}

void EffectsProcessor::process(float* interleavedStereo, int frames, float masterGain) {
    if (interleavedStereo == nullptr || frames <= 0) return;
    processDrive(interleavedStereo, frames);
    processLoFi(interleavedStereo, frames);
    processFilter(interleavedStereo, frames);
    processPhaser(interleavedStereo, frames);
    processTremolo(interleavedStereo, frames);
    processChorus(interleavedStereo, frames);
    processDelay(interleavedStereo, frames);
    processReverb(interleavedStereo, frames);
    processEqualizer(interleavedStereo, frames);
    processCompressor(interleavedStereo, frames);
    processLimiter(interleavedStereo, frames, masterGain);
}

void EffectsProcessor::processDrive(float* stereo, int frames) {
    const float enabled = driveEnabled_.load() > 0.5f ? 1.0f : 0.0f;
    const float targetMix = driveMix_.load() * enabled;
    driveMixSmoothed_ += (targetMix - driveMixSmoothed_) * 0.25f;
    if (driveMixSmoothed_ < 0.0001f && targetMix < 0.0001f) return;

    const float amount = driveAmount_.load();
    const float preGain = 1.0f + amount * 24.0f;
    const float postGain = 1.0f / std::sqrt(preGain);
    const float tone = driveTone_.load();
    const float cutoff = 600.0f * std::pow(2.0f, tone * 5.0f);
    const float coefficient = 1.0f - std::exp(-2.0f * kPi * cutoff / static_cast<float>(sampleRate_));
    for (int i = 0; i < frames; ++i) {
        const float dryL = stereo[i * 2];
        const float dryR = stereo[i * 2 + 1];
        const float wetL = std::tanh(dryL * preGain) * postGain;
        const float wetR = std::tanh(dryR * preGain) * postGain;
        driveToneStateL_ += coefficient * (wetL - driveToneStateL_);
        driveToneStateR_ += coefficient * (wetR - driveToneStateR_);
        const float mix = driveMixSmoothed_;
        stereo[i * 2] = dryL * (1.0f - mix) + driveToneStateL_ * mix;
        stereo[i * 2 + 1] = dryR * (1.0f - mix) + driveToneStateR_ * mix;
    }
}

void EffectsProcessor::processLoFi(float* stereo, int frames) {
    const float enabled = lofiEnabled_.load() > 0.5f ? 1.0f : 0.0f;
    const float targetMix = lofiMix_.load() * enabled;
    lofiMixSmoothed_ += (targetMix - lofiMixSmoothed_) * 0.25f;
    const float targetBits = enabled ? lofiBits_.load() : 8.0f;
    lofiBitsSmoothed_ += (targetBits - lofiBitsSmoothed_) * 0.1f;
    if (lofiMixSmoothed_ < 0.0001f && targetMix < 0.0001f) return;

    const float rate = clampf(lofiRate_.load(), 0.05f, 1.0f);
    const float levels = std::pow(2.0f, clampf(lofiBitsSmoothed_, 4.0f, 16.0f) - 1.0f);
    for (int i = 0; i < frames; ++i) {
        lofiPhase_ += rate;
        if (lofiPhase_ >= 1.0f) {
            lofiPhase_ -= 1.0f;
            lofiHoldL_ = clampf(stereo[i * 2], -1.0f, 1.0f);
            lofiHoldR_ = clampf(stereo[i * 2 + 1], -1.0f, 1.0f);
        }
        const float wetL = std::round(lofiHoldL_ * levels) / levels;
        const float wetR = std::round(lofiHoldR_ * levels) / levels;
        const float mix = lofiMixSmoothed_;
        stereo[i * 2] = stereo[i * 2] * (1.0f - mix) + wetL * mix;
        stereo[i * 2 + 1] = stereo[i * 2 + 1] * (1.0f - mix) + wetR * mix;
    }
}

void EffectsProcessor::processFilter(float* stereo, int frames) {
    const float enabled = filterEnabled_.load() > 0.5f ? 1.0f : 0.0f;
    const float targetMix = filterMix_.load() * enabled;
    filterMixSmoothed_ += (targetMix - filterMixSmoothed_) * 0.18f;
    if (filterMixSmoothed_ < 0.0005f && targetMix < 0.0005f) {
        filterMixSmoothed_ = 0.0f;
        if (!filterBypassed_) {
            filterIc1L_ = filterIc2L_ = filterIc1R_ = filterIc2R_ = 0.0f;
            filterBypassed_ = true;
        }
        return;
    }
    filterBypassed_ = false;

    const int type = clampi(static_cast<int>(filterType_.load() + 0.5f), 0, 2);
    if (type != filterLastType_) {
        filterIc1L_ = filterIc2L_ = filterIc1R_ = filterIc2R_ = 0.0f;
        filterLastType_ = type;
    }
    filterCutoffSmoothed_ += (filterCutoff_.load() - filterCutoffSmoothed_) * 0.12f;
    filterResonanceSmoothed_ += (filterResonance_.load() - filterResonanceSmoothed_) * 0.12f;
    const float maxCutoff = static_cast<float>(sampleRate_ * 0.45);
    const float cutoff = clampf(filterCutoffSmoothed_, 20.0f, std::min(18000.0f, maxCutoff));
    const float q = 0.5f + clampf(filterResonanceSmoothed_, 0.0f, 1.0f) * 19.5f;
    const double g = fastTan(static_cast<double>(kPi * cutoff) / sampleRate_);
    const double k = 1.0 / static_cast<double>(q);
    const double a1 = 1.0 / (1.0 + g * (g + k));
    const double a2 = g * a1;
    const double a3 = g * a2;
    const float mix = filterMixSmoothed_;

    for (int i = 0; i < frames; ++i) {
        const float dryL = stereo[i * 2];
        const float dryR = stereo[i * 2 + 1];
        float lowL;
        float bandL;
        float highL;
        {
            const double v3 = static_cast<double>(dryL) - filterIc2L_;
            const double v1 = a1 * filterIc1L_ + a2 * v3;
            const double v2 = filterIc2L_ + a2 * filterIc1L_ + a3 * v3;
            filterIc1L_ = static_cast<float>(2.0 * v1 - filterIc1L_);
            filterIc2L_ = static_cast<float>(2.0 * v2 - filterIc2L_);
            lowL = static_cast<float>(v2);
            bandL = static_cast<float>(v1);
            highL = dryL - static_cast<float>(k * v1) - lowL;
        }
        float lowR;
        float bandR;
        float highR;
        {
            const double v3 = static_cast<double>(dryR) - filterIc2R_;
            const double v1 = a1 * filterIc1R_ + a2 * v3;
            const double v2 = filterIc2R_ + a2 * filterIc1R_ + a3 * v3;
            filterIc1R_ = static_cast<float>(2.0 * v1 - filterIc1R_);
            filterIc2R_ = static_cast<float>(2.0 * v2 - filterIc2R_);
            lowR = static_cast<float>(v2);
            bandR = static_cast<float>(v1);
            highR = dryR - static_cast<float>(k * v1) - lowR;
        }
        const float wetL = type == 0 ? lowL : (type == 1 ? highL : bandL);
        const float wetR = type == 0 ? lowR : (type == 1 ? highR : bandR);
        stereo[i * 2] = softLimit(dryL + (wetL - dryL) * mix);
        stereo[i * 2 + 1] = softLimit(dryR + (wetR - dryR) * mix);
    }
}

void EffectsProcessor::processPhaser(float* stereo, int frames) {
    const float enabled = phaserEnabled_.load() > 0.5f ? 1.0f : 0.0f;
    const float targetMix = phaserMix_.load() * enabled;
    phaserMixSmoothed_ += (targetMix - phaserMixSmoothed_) * 0.15f;
    if (phaserMixSmoothed_ < 0.0005f && targetMix < 0.0005f) {
        phaserMixSmoothed_ = 0.0f;
        if (!phaserBypassed_) {
            phaserFeedbackL_ = phaserFeedbackR_ = 0.0f;
            for (int i = 0; i < 4; ++i) {
                phaserAllpassL_[i] = 0.0f;
                phaserAllpassR_[i] = 0.0f;
            }
            phaserBypassed_ = true;
        }
        return;
    }
    phaserBypassed_ = false;

    const float rate = phaserRate_.load();
    const float depth = phaserDepth_.load();
    const float feedback = phaserFeedback_.load();
    const float phaseIncrement = static_cast<float>(2.0 * kPi * rate / sampleRate_);
    const double sampleRate = sampleRate_;
    const float mix = phaserMixSmoothed_;
    // Spread the four allpass stages across the sweep so the notch pattern
    // sounds like a classic analog phaser instead of a single moving notch.
    static constexpr float kStageSpread[4] = {0.55f, 0.8f, 1.15f, 1.6f};
    constexpr int kCoefficientBlock = 16;
    float coefficientL[4] = {0.0f, 0.0f, 0.0f, 0.0f};
    float coefficientR[4] = {0.0f, 0.0f, 0.0f, 0.0f};

    for (int i = 0; i < frames; ++i) {
        if ((i & (kCoefficientBlock - 1)) == 0) {
            const float lfoL = 0.5f + 0.5f * fastSin(phaserPhase_);
            const float lfoR = 0.5f + 0.5f * fastSin(phaserPhase_ + kPi * 0.5f);
            const float baseL = 180.0f + depth * (140.0f + lfoL * 1800.0f);
            const float baseR = 180.0f + depth * (140.0f + lfoR * 1800.0f);
            for (int stage = 0; stage < 4; ++stage) {
                const float frequencyL =
                    clampf(baseL * kStageSpread[stage], 40.0f, 16000.0f);
                const float frequencyR =
                    clampf(baseR * kStageSpread[stage], 40.0f, 16000.0f);
                const double tL =
                    fastTan(static_cast<double>(kPi * frequencyL) / sampleRate);
                const double tR =
                    fastTan(static_cast<double>(kPi * frequencyR) / sampleRate);
                coefficientL[stage] = static_cast<float>((1.0 - tL) / (1.0 + tL));
                coefficientR[stage] = static_cast<float>((1.0 - tR) / (1.0 + tR));
            }
        }
        phaserPhase_ += phaseIncrement;
        if (phaserPhase_ >= kTwoPi) phaserPhase_ -= kTwoPi;

        const float dryL = stereo[i * 2];
        const float dryR = stereo[i * 2 + 1];
        float xL = dryL + phaserFeedbackL_ * feedback;
        float xR = dryR + phaserFeedbackR_ * feedback;
        for (int stage = 0; stage < 4; ++stage) {
            const float aL = coefficientL[stage];
            const float aR = coefficientR[stage];
            const float yL = -aL * xL + phaserAllpassL_[stage];
            const float yR = -aR * xR + phaserAllpassR_[stage];
            phaserAllpassL_[stage] = xL + aL * yL;
            phaserAllpassR_[stage] = xR + aR * yR;
            xL = yL;
            xR = yR;
        }
        phaserFeedbackL_ = clampf(xL, -1.0f, 1.0f);
        phaserFeedbackR_ = clampf(xR, -1.0f, 1.0f);
        stereo[i * 2] = dryL * (1.0f - mix * 0.5f) + xL * mix;
        stereo[i * 2 + 1] = dryR * (1.0f - mix * 0.5f) + xR * mix;
    }
}

void EffectsProcessor::processTremolo(float* stereo, int frames) {
    const float enabled = tremoloEnabled_.load() > 0.5f ? 1.0f : 0.0f;
    const float targetDepth = tremoloDepth_.load() * enabled;
    tremoloDepthSmoothed_ += (targetDepth - tremoloDepthSmoothed_) * 0.05f;
    if (tremoloDepthSmoothed_ < 0.0005f && targetDepth < 0.0005f) {
        tremoloDepthSmoothed_ = 0.0f;
        return;
    }

    const float rate = tremoloRate_.load();
    const float stereoSpread = tremoloStereo_.load();
    const float phaseIncrement = static_cast<float>(2.0 * kPi * rate / sampleRate_);
    const float depth = tremoloDepthSmoothed_;
    for (int i = 0; i < frames; ++i) {
        const float lfoL = 0.5f + 0.5f * fastSin(tremoloPhase_);
        const float lfoR = 0.5f + 0.5f * fastSin(tremoloPhase_ + kPi * stereoSpread);
        tremoloPhase_ += phaseIncrement;
        if (tremoloPhase_ >= kTwoPi) tremoloPhase_ -= kTwoPi;
        const float gainL = 1.0f - depth * lfoL;
        const float gainR = 1.0f - depth * lfoR;
        stereo[i * 2] *= gainL;
        stereo[i * 2 + 1] *= gainR;
    }
}

void EffectsProcessor::processChorus(float* stereo, int frames) {
    const float enabled = chorusEnabled_.load() > 0.5f ? 1.0f : 0.0f;
    const float targetMix = chorusMix_.load() * enabled;
    chorusMixSmoothed_ += (targetMix - chorusMixSmoothed_) * 0.2f;
    if (targetMix < 0.0001f && chorusMixSmoothed_ < 0.0005f) {
        chorusMixSmoothed_ = 0.0f;
        return;
    }

    const float rate = chorusRate_.load();
    const float depth = chorusDepth_.load();
    const double baseDelay = sampleRate_ * 0.012;
    const double depthSamples = sampleRate_ * (0.001 + depth * 0.008);
    const float phaseIncrement = static_cast<float>(2.0 * kPi * rate / sampleRate_);
    const int bufferSize = static_cast<int>(chorusBufferL_.size());
    const float mix = chorusMixSmoothed_;

    for (int i = 0; i < frames; ++i) {
        const float dryL = stereo[i * 2];
        const float dryR = stereo[i * 2 + 1];
        const float lfoL = 0.5f + 0.5f * fastSin(chorusPhase_);
        const float lfoR = 0.5f + 0.5f * fastSin(chorusPhase_ + kPi * 0.5f);
        const float wetL = readDelayInterpolated(chorusBufferL_, chorusWrite_,
                                                  baseDelay + depthSamples * lfoL);
        const float wetR = readDelayInterpolated(chorusBufferR_, chorusWrite_,
                                                  baseDelay + depthSamples * lfoR);
        chorusBufferL_[chorusWrite_] = dryL;
        chorusBufferR_[chorusWrite_] = dryR;
        if (++chorusWrite_ >= bufferSize) chorusWrite_ = 0;
        chorusPhase_ += phaseIncrement;
        if (chorusPhase_ >= 2.0f * kPi) chorusPhase_ -= 2.0f * kPi;

        stereo[i * 2] = dryL + wetL * mix;
        stereo[i * 2 + 1] = dryR + wetR * mix;
    }
}

void EffectsProcessor::processDelay(float* stereo, int frames) {
    const float enabled = delayEnabled_.load() > 0.5f ? 1.0f : 0.0f;
    const float targetMix = delayMix_.load() * enabled;
    delayMixSmoothed_ += (targetMix - delayMixSmoothed_) * 0.2f;
    if (targetMix < 0.0001f && delayMixSmoothed_ < 0.0005f) {
        delayMixSmoothed_ = 0.0f;
        return;
    }
    const float targetTime = delayTime_.load();
    delayTimeSmoothed_ += (targetTime - delayTimeSmoothed_) * 0.15f;
    const float feedback = delayFeedback_.load();
    const bool pingPong = delayPingPong_.load() > 0.5f;
    const float damp = delayDamp_.load();
    const float dampCutoff = 18000.0f * std::pow(0.05f, damp);
    const float dampCoef = 1.0f - std::exp(-2.0f * kPi * dampCutoff / static_cast<float>(sampleRate_));
    const int bufferSize = static_cast<int>(delayBufferL_.size());
    const double delaySamples = clampd(static_cast<double>(delayTimeSmoothed_) * sampleRate_, 2.0,
                                       sampleRate_ * 1.9);
    const float mix = delayMixSmoothed_;

    for (int i = 0; i < frames; ++i) {
        const float dryL = stereo[i * 2];
        const float dryR = stereo[i * 2 + 1];
        const float readL = readDelayInterpolated(delayBufferL_, delayWrite_, delaySamples);
        const float readR = readDelayInterpolated(delayBufferR_, delayWrite_, delaySamples);
        delayDampL_ += dampCoef * (readL - delayDampL_);
        delayDampR_ += dampCoef * (readR - delayDampR_);
        const float fbL = pingPong ? delayDampR_ : delayDampL_;
        const float fbR = pingPong ? delayDampL_ : delayDampR_;
        delayBufferL_[delayWrite_] = softLimit(dryL + fbL * feedback);
        delayBufferR_[delayWrite_] = softLimit(dryR + fbR * feedback);
        if (++delayWrite_ >= bufferSize) delayWrite_ = 0;

        stereo[i * 2] = dryL + readL * mix;
        stereo[i * 2 + 1] = dryR + readR * mix;
    }
}

void EffectsProcessor::processReverb(float* stereo, int frames) {
    const float enabled = reverbEnabled_.load() > 0.5f ? 1.0f : 0.0f;
    const float targetMix = reverbMix_.load() * enabled;
    reverbMixSmoothed_ += (targetMix - reverbMixSmoothed_) * 0.12f;
    if (targetMix < 0.0001f && reverbMixSmoothed_ < 0.0005f) {
        reverbMixSmoothed_ = 0.0f;
        return;
    }
    const float targetPredelay = reverbPredelay_.load();
    preDelaySmoothed_ += (targetPredelay - preDelaySmoothed_) * 0.1f;

    const float feedback = 0.70f + reverbSize_.load() * 0.28f;
    const float damp = reverbDamp_.load() * 0.4f;
    const float width = reverbWidth_.load();
    const float wet1 = width * 0.5f + 0.5f;
    const float wet2 = (1.0f - width) * 0.5f;
    const int preDelaySize = static_cast<int>(preDelayBuffer_.size());
    const int preDelaySamples = clampi(static_cast<int>(preDelaySmoothed_ * sampleRate_), 0,
                                       preDelaySize - 2);
    const float mix = reverbMixSmoothed_;

    for (int i = 0; i < frames; ++i) {
        const float dryL = stereo[i * 2];
        const float dryR = stereo[i * 2 + 1];
        const float input = (dryL + dryR) * 0.5f;
        const int write = preDelayWrite_;
        preDelayBuffer_[write] = input;
        int read = write - preDelaySamples;
        if (read < 0) read += preDelaySize;
        const float delayed = preDelayBuffer_[read];
        preDelayWrite_ = write + 1;
        if (preDelayWrite_ >= preDelaySize) preDelayWrite_ = 0;

        const float feed = delayed * 0.015f;
        float sumL = 0.0f;
        float sumR = 0.0f;
        for (int c = 0; c < kCombs; ++c) {
            sumL += combL_[c].process(feed, feedback, damp);
            sumR += combR_[c].process(feed, feedback, damp);
        }
        sumL *= 0.125f;
        sumR *= 0.125f;
        for (int a = 0; a < kAllpasses; ++a) {
            sumL = allpassL_[a].process(sumL, 0.5f);
            sumR = allpassR_[a].process(sumR, 0.5f);
        }

        const float wetL = (sumL * wet1 + sumR * wet2) * 3.0f;
        const float wetR = (sumR * wet1 + sumL * wet2) * 3.0f;
        const float dryGain = 1.0f - 0.18f * mix;
        stereo[i * 2] = dryL * dryGain + wetL * mix;
        stereo[i * 2 + 1] = dryR * dryGain + wetR * mix;
    }
}

void EffectsProcessor::processEqualizer(float* stereo, int frames) {
    const float enabled = eqEnabled_.load() > 0.5f ? 1.0f : 0.0f;
    const float targetMix = enabled;
    eqMixSmoothed_ += (targetMix - eqMixSmoothed_) * 0.2f;
    if (targetMix < 0.0005f && eqMixSmoothed_ < 0.0005f) {
        eqMixSmoothed_ = 0.0f;
        if (!eqBypassed_) {
            for (int i = 0; i < kEqBands; ++i) {
                eqL_[i].reset();
                eqR_[i].reset();
            }
            eqBypassed_ = true;
        }
        return;
    }
    eqBypassed_ = false;

    bool coefficientsChanged = false;
    for (int i = 0; i < kEqBands; ++i) {
        const float target = enabled > 0.5f ? eqGain_[static_cast<size_t>(i)].load() : 0.0f;
        float& smoothed = eqGainSmoothed_[static_cast<size_t>(i)];
        const float delta = target - smoothed;
        if (std::fabs(delta) < 0.001f) {
            smoothed = target;
        } else {
            smoothed += delta * 0.08f;
        }
        const float previous = eqCoefficientGain_[static_cast<size_t>(i)];
        if (std::fabs(previous - smoothed) > 0.002f) {
            eqL_[i].setPeaking(sampleRate_, kEqFrequencies[i], smoothed, 1.05);
            eqR_[i].setPeaking(sampleRate_, kEqFrequencies[i], smoothed, 1.05);
            eqCoefficientGain_[static_cast<size_t>(i)] = smoothed;
            coefficientsChanged = true;
        }
    }
    eqCoefficientsReady_ = eqCoefficientsReady_ || coefficientsChanged;

    int activeBands[kEqBands];
    int activeCount = 0;
    for (int i = 0; i < kEqBands; ++i) {
        if (std::fabs(eqGainSmoothed_[static_cast<size_t>(i)]) > 0.0005f) {
            activeBands[activeCount++] = i;
        }
    }
    if (activeCount == 0) {
        if (!eqBypassed_) {
            for (int i = 0; i < kEqBands; ++i) {
                eqL_[i].reset();
                eqR_[i].reset();
            }
            eqBypassed_ = true;
        }
        return;
    }

    const float mix = eqMixSmoothed_;
    for (int frame = 0; frame < frames; ++frame) {
        const float dryL = stereo[frame * 2];
        const float dryR = stereo[frame * 2 + 1];
        float wetL = dryL;
        float wetR = dryR;
        for (int b = 0; b < activeCount; ++b) {
            const int i = activeBands[b];
            wetL = eqL_[i].processL(wetL);
            wetR = eqR_[i].processR(wetR);
        }
        stereo[frame * 2] = dryL + (wetL - dryL) * mix;
        stereo[frame * 2 + 1] = dryR + (wetR - dryR) * mix;
    }
}

void EffectsProcessor::processCompressor(float* stereo, int frames) {
    const bool enabled = compressorEnabled_.load() > 0.5f;
    const float threshold = dbToGain(compressorThresholdDb_.load());
    const float ratio = std::max(1.0f, compressorRatio_.load());
    const float attackMs = std::max(0.1f, compressorAttackMs_.load());
    const float releaseMs = std::max(10.0f, compressorReleaseMs_.load());
    const float makeupTarget = enabled ? dbToGain(compressorMakeupDb_.load()) : 1.0f;
    const float attackCoefficient = 1.0f - std::exp(
        -1.0f / (attackMs * 0.001f * static_cast<float>(sampleRate_)));
    const float releaseCoefficient = 1.0f - std::exp(
        -1.0f / (releaseMs * 0.001f * static_cast<float>(sampleRate_)));
    const float makeupCoefficient = 1.0f - std::exp(
        -1.0f / (0.02f * static_cast<float>(sampleRate_)));
    if (!enabled && compressorGain_ > 0.9999f &&
        std::fabs(compressorMakeupSmoothed_ - 1.0f) < 0.0001f) {
        return;
    }

    // A block detector keeps the transcendental math out of the per-sample
    // path. The gain envelope is still smoothed per sample, so attack and
    // release remain responsive without a log/pow call on every frame.
    constexpr int kDetectorBlock = 64;
    const float exponent = 1.0f / ratio - 1.0f;
    for (int offset = 0; offset < frames; offset += kDetectorBlock) {
        const int count = std::min(kDetectorBlock, frames - offset);
        float targetGain = 1.0f;
        if (enabled) {
            float peak = 0.0f;
            for (int i = 0; i < count; ++i) {
                const int index = offset + i;
                peak = std::max(peak, std::fabs(stereo[index * 2]));
                peak = std::max(peak, std::fabs(stereo[index * 2 + 1]));
            }
            if (peak > threshold) {
                targetGain = std::pow(peak / threshold, exponent);
            }
        }
        for (int i = 0; i < count; ++i) {
            const int index = offset + i;
            if (targetGain < compressorGain_) {
                compressorGain_ += (targetGain - compressorGain_) * attackCoefficient;
            } else {
                compressorGain_ += (targetGain - compressorGain_) * releaseCoefficient;
            }
            compressorMakeupSmoothed_ +=
                (makeupTarget - compressorMakeupSmoothed_) * makeupCoefficient;
            const float gain = compressorGain_ * compressorMakeupSmoothed_;
            stereo[index * 2] *= gain;
            stereo[index * 2 + 1] *= gain;
        }
    }
}

void EffectsProcessor::processLimiter(float* stereo, int frames, float masterGain) {
    masterGainSmoothed_ += (masterGain - masterGainSmoothed_) * 0.25f;
    const bool enabled = limiterEnabled_.load() > 0.5f;
    const float ceiling = clampf(dbToGain(limiterCeilingDb_.load()), 0.001f, 1.0f);
    const float releaseMs = std::max(10.0f, limiterReleaseMs_.load());
    const float releaseCoefficient = 1.0f - std::exp(
        -1.0f / (releaseMs * 0.001f * static_cast<float>(sampleRate_)));
    const int maxDelay = static_cast<int>(limiterDelayL_.size());
    const int queueCapacity = static_cast<int>(limiterPeakQueue_.size());
    int delaySamples = static_cast<int>(
        std::round(limiterLookaheadMs_.load() * 0.001f * static_cast<float>(sampleRate_)));
    delaySamples = clampi(delaySamples, 0, std::max(0, maxDelay - 1));
    const bool delayed = enabled && delaySamples > 0;
    const float attackCoefficient = delayed
        ? 1.0f - std::exp(-4.0f / static_cast<float>(delaySamples))
        : 1.0f;
    auto peakAt = [&](int index) {
        return std::max(std::fabs(limiterDelayL_[static_cast<size_t>(index)]),
                        std::fabs(limiterDelayR_[static_cast<size_t>(index)]));
    };
    for (int i = 0; i < frames; ++i) {
        const float gain = masterGainSmoothed_;
        const float inputLeft = stereo[i * 2] * gain;
        const float inputRight = stereo[i * 2 + 1] * gain;
        const float inputPeak = std::max(std::fabs(inputLeft), std::fabs(inputRight));
        const int writeIndex = limiterDelayWrite_;
        limiterDelayL_[static_cast<size_t>(writeIndex)] = inputLeft;
        limiterDelayR_[static_cast<size_t>(writeIndex)] = inputRight;

        if (queueCapacity > 0) {
            while (limiterPeakCount_ > 0) {
                const int front = limiterPeakQueue_[static_cast<size_t>(limiterPeakHead_)];
                const int age = (writeIndex - front + maxDelay) % maxDelay;
                if (age <= delaySamples) break;
                limiterPeakHead_ = (limiterPeakHead_ + 1) % queueCapacity;
                --limiterPeakCount_;
            }
            while (limiterPeakCount_ > 0) {
                const int backPosition =
                    (limiterPeakHead_ + limiterPeakCount_ - 1) % queueCapacity;
                const int back = limiterPeakQueue_[static_cast<size_t>(backPosition)];
                if (peakAt(back) > inputPeak) break;
                --limiterPeakCount_;
            }
            const int tail = (limiterPeakHead_ + limiterPeakCount_) % queueCapacity;
            limiterPeakQueue_[static_cast<size_t>(tail)] = writeIndex;
            ++limiterPeakCount_;
        }

        float left = inputLeft;
        float right = inputRight;
        float detectorPeak = inputPeak;
        if (delayed) {
            const int readIndex = (writeIndex - delaySamples + maxDelay) % maxDelay;
            left = limiterDelayL_[static_cast<size_t>(readIndex)];
            right = limiterDelayR_[static_cast<size_t>(readIndex)];
            if (limiterPeakCount_ > 0) {
                detectorPeak =
                    peakAt(limiterPeakQueue_[static_cast<size_t>(limiterPeakHead_)]);
            }
        }

        if (enabled) {
            const float target = detectorPeak > ceiling ? ceiling / detectorPeak : 1.0f;
            if (target < limiterGain_) {
                if (delayed) {
                    // The peak is still inside the lookahead window, so the
                    // gain can ramp down before it reaches the output.
                    limiterGain_ += (target - limiterGain_) * attackCoefficient;
                } else {
                    // Instant attack catches the peak already in the buffer.
                    limiterGain_ = target;
                }
            } else {
                limiterGain_ += (1.0f - limiterGain_) * releaseCoefficient;
            }
            left *= limiterGain_;
            right *= limiterGain_;
        } else {
            limiterGain_ += (1.0f - limiterGain_) * releaseCoefficient;
        }
        stereo[i * 2] = softLimit(left) * 0.985f;
        stereo[i * 2 + 1] = softLimit(right) * 0.985f;
        if (++limiterDelayWrite_ >= maxDelay) limiterDelayWrite_ = 0;
    }
}

} // namespace sfz

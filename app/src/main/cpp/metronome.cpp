#include "metronome.h"

#include "common.h"

#include <algorithm>
#include <cmath>

namespace sfz {

namespace {
constexpr double kTwoPi = 2.0 * kPi;
}

Metronome::Metronome() {
    prepare(48000.0);
}

void Metronome::prepare(double sampleRate) {
    sampleRate_ = std::max(8000.0, sampleRate);
    reset();
}

void Metronome::reset() {
    wasEnabled_ = false;
    samplesToNext_ = 0.0;
    beatInBar_ = 0;
    subdivisionCounter_ = 0;
    voiceEnv_ = 0.0f;
    voicePhase1_ = 0.0;
    voicePhase2_ = 0.0;
    voiceNoiseLp_ = 0.0f;
    rngState_ = 0x1234567u;
}

void Metronome::setParam(const std::string& name, float value) {
    if (name == "metronomeEnabled") enabled_.store(value);
    else if (name == "metronomeBpm") bpm_.store(clampf(value, 30.0f, 300.0f));
    else if (name == "metronomeBeatsPerBar") beatsPerBar_.store(clampf(value, 1.0f, 16.0f));
    else if (name == "metronomeSubdivision") subdivision_.store(clampf(value, 1.0f, 4.0f));
    else if (name == "metronomeVolume") volume_.store(clampf(value, 0.0f, 1.0f));
    else if (name == "metronomeSound") sound_.store(clampf(value, 0.0f, 6.0f));
    else if (name == "metronomeAccent") accent_.store(value);
}

void Metronome::trigger(int beat, int subdivision, bool accent) {
    const int sound = clampi(static_cast<int>(sound_.load() + 0.5f), 0, 6);
    const float volume = volume_.load();
    voiceKind_ = sound;
    voiceAccent_ = accent;
    const bool mainBeat = subdivision == 0;
    const float level = accent ? 1.0f : (mainBeat ? 0.66f : 0.42f);
    voiceAmp_ = volume * level;
    voiceEnv_ = 1.0f;
    voicePhase1_ = 0.0;
    voicePhase2_ = 0.0;
    voiceNoiseLp_ = 0.0f;

    double decaySeconds = 0.045;
    double frequency1 = 1600.0;
    double frequency2 = 2400.0;
    switch (sound) {
        case 0: // Click
            frequency1 = accent ? 2300.0 : (mainBeat ? 1800.0 : 1500.0);
            frequency2 = frequency1 * 2.0;
            decaySeconds = 0.028;
            break;
        case 1: // Beep
            frequency1 = accent ? 1760.0 : (mainBeat ? 1320.0 : 1100.0);
            frequency2 = frequency1;
            decaySeconds = 0.075;
            break;
        case 2: // Woodblock
            frequency1 = accent ? 620.0 : (mainBeat ? 480.0 : 420.0);
            frequency2 = frequency1 * 1.9;
            decaySeconds = 0.06;
            break;
        case 3: // Rim
            frequency1 = accent ? 1200.0 : 950.0;
            frequency2 = frequency1 * 1.4;
            decaySeconds = 0.022;
            break;
        case 4: // Cowbell
            frequency1 = accent ? 680.0 : 540.0;
            frequency2 = frequency1 * 1.52;
            decaySeconds = 0.17;
            break;
        case 5: // Synth
            frequency1 = accent ? 1980.0 : (mainBeat ? 1480.0 : 1240.0);
            frequency2 = frequency1 * 0.5;
            decaySeconds = 0.09;
            break;
        default: // Mechanical metronome: alternating tick/tock with a wooden body
            frequency1 = accent ? 2850.0 : (beat % 2 == 0 ? 2450.0 : 1950.0);
            frequency2 = accent ? 820.0 : (beat % 2 == 0 ? 690.0 : 560.0);
            decaySeconds = 0.045;
            break;
    }
    voiceInc1_ = kTwoPi * frequency1 / sampleRate_;
    voiceInc2_ = kTwoPi * frequency2 / sampleRate_;
    voiceDecay_ = static_cast<float>(std::exp(-1.0 / (decaySeconds * sampleRate_)));
}

void Metronome::process(float* stereo, int frames) {
    if (stereo == nullptr || frames <= 0) return;
    const bool enabled = enabled_.load() > 0.5f;
    if (!enabled) {
        wasEnabled_ = false;
        samplesToNext_ = 0.0;
        voiceEnv_ = 0.0f;
        return;
    }
    if (!wasEnabled_) {
        wasEnabled_ = true;
        samplesToNext_ = 0.0;
        beatInBar_ = 0;
        subdivisionCounter_ = 0;
    }

    const int beatsPerBar = clampi(static_cast<int>(beatsPerBar_.load() + 0.5f), 1, 16);
    const int divisions = clampi(static_cast<int>(subdivision_.load() + 0.5f), 1, 4);
    if (beatInBar_ >= beatsPerBar) beatInBar_ = 0;
    const double interval = (60.0 / static_cast<double>(bpm_.load())) *
                            static_cast<double>(sampleRate_) / static_cast<double>(divisions);

    for (int i = 0; i < frames; ++i) {
        if (samplesToNext_ <= 0.0) {
            const bool accent = accent_.load() > 0.5f && beatInBar_ == 0 &&
                                subdivisionCounter_ == 0;
            trigger(beatInBar_, subdivisionCounter_, accent);
            if (++subdivisionCounter_ >= divisions) {
                subdivisionCounter_ = 0;
                if (++beatInBar_ >= beatsPerBar) beatInBar_ = 0;
            }
            samplesToNext_ += interval;
        }
        samplesToNext_ -= 1.0;

        if (voiceEnv_ <= 0.0001f) continue;
        const double sin1 = std::sin(voicePhase1_);
        const double sin2 = std::sin(voicePhase2_);
        voicePhase1_ += voiceInc1_;
        voicePhase2_ += voiceInc2_;
        if (voicePhase1_ >= kTwoPi) voicePhase1_ -= kTwoPi;
        if (voicePhase2_ >= kTwoPi) voicePhase2_ -= kTwoPi;

        rngState_ ^= rngState_ << 13;
        rngState_ ^= rngState_ >> 17;
        rngState_ ^= rngState_ << 5;
        const float noise = static_cast<float>(static_cast<int32_t>(rngState_)) /
                            static_cast<float>(0x7fffffff);
        voiceNoiseLp_ += 0.16f * (noise - voiceNoiseLp_);

        float tone;
        switch (voiceKind_) {
            case 0:
                tone = static_cast<float>(sin1) + 0.28f * static_cast<float>(sin2);
                break;
            case 1:
                tone = static_cast<float>(sin1);
                break;
            case 2:
                tone = 0.52f * static_cast<float>(sin1) + 0.48f * voiceNoiseLp_;
                break;
            case 3:
                tone = 0.5f * static_cast<float>(sin1) + 0.6f * (noise - voiceNoiseLp_);
                break;
            case 4:
                tone = 0.58f * static_cast<float>(sin1) + 0.42f * static_cast<float>(sin2);
                break;
            case 5:
                tone = 0.62f * (sin1 >= 0.0 ? 1.0f : -1.0f) +
                       0.38f * static_cast<float>(sin2);
                break;
            default:
                // Mechanical metronome: a sharp escapement tick on top of a
                // short wooden body. Alternating beat pitches produce tick-tock.
                tone = 0.58f * (noise - voiceNoiseLp_) +
                       0.46f * static_cast<float>(sin1) +
                       0.34f * static_cast<float>(sin2);
                break;
        }
        const float sample = tone * voiceEnv_ * voiceAmp_;
        voiceEnv_ *= voiceDecay_;
        stereo[i * 2] = clampf(stereo[i * 2] + sample, -1.5f, 1.5f);
        stereo[i * 2 + 1] = clampf(stereo[i * 2 + 1] + sample, -1.5f, 1.5f);
    }
}

} // namespace sfz

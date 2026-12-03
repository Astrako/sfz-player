#pragma once

#include "common.h"
#include "sfz.h"

#include <algorithm>

namespace sfz {

class AdsrEnvelope {
public:
    enum class Stage {
        Idle,
        Delay,
        Attack,
        Hold,
        Decay,
        Sustain,
        Release,
        Finished
    };

    void configure(const EnvelopeSpec& spec, double sampleRate) {
        spec_ = spec;
        sampleRate_ = std::max(1.0, sampleRate);
        delaySamples_ = std::max(0, static_cast<int>(spec.delay * sampleRate_));
        attackSamples_ = std::max(0, static_cast<int>(spec.attack * sampleRate_));
        holdSamples_ = std::max(0, static_cast<int>(spec.hold * sampleRate_));
        decaySamples_ = std::max(0, static_cast<int>(spec.decay * sampleRate_));
        sustain_ = clampf(spec.sustain, 0.0f, 1.0f);
        releaseSamples_ = std::max(1, static_cast<int>(spec.release * sampleRate_));
        attackInc_ = attackSamples_ > 0 ? 1.0f / static_cast<float>(attackSamples_) : 1.0f;
        decayCoef_ = decaySamples_ > 0 ? std::exp(-6.0f / static_cast<float>(decaySamples_)) : 0.0f;
        releaseCoef_ = std::exp(-6.0f / static_cast<float>(releaseSamples_));
        level_ = 0.0f;
        stage_ = Stage::Idle;
        remaining_ = 0;
    }

    void noteOn() {
        level_ = 0.0f;
        stage_ = Stage::Delay;
        remaining_ = delaySamples_;
        if (remaining_ <= 0) enterAttack();
    }

    void noteOff() {
        if (stage_ == Stage::Idle || stage_ == Stage::Finished || stage_ == Stage::Release) return;
        startRelease(releaseCoef_);
    }

    void forceRelease(float seconds) {
        if (stage_ == Stage::Idle || stage_ == Stage::Finished) return;
        const int samples = std::max(1, static_cast<int>(std::max(0.001f, seconds) * sampleRate_));
        startRelease(std::exp(-6.0f / static_cast<float>(samples)));
    }

    [[nodiscard]] bool active() const {
        return stage_ != Stage::Idle && stage_ != Stage::Finished;
    }

    [[nodiscard]] bool released() const { return stage_ == Stage::Release; }
    [[nodiscard]] bool sustaining() const { return stage_ == Stage::Sustain; }
    [[nodiscard]] float level() const { return level_; }

    // Fills up to `frames` gain values and returns how many were produced.
    // A return value below `frames` means the envelope finished inside the
    // block. The generated sequence is identical to calling next() per sample.
    int fill(float* out, int frames) {
        if (out == nullptr || frames <= 0) return 0;
        int produced = 0;
        while (produced < frames) {
            switch (stage_) {
                case Stage::Idle:
                case Stage::Finished:
                    return produced;
                case Stage::Delay: {
                    if (remaining_ <= 0) {
                        enterAttack();
                        break;
                    }
                    const int count = std::min(frames - produced, remaining_);
                    for (int i = 0; i < count; ++i) out[produced++] = 0.0f;
                    remaining_ -= count;
                    if (remaining_ <= 0) enterAttack();
                    break;
                }
                case Stage::Attack:
                    while (produced < frames && stage_ == Stage::Attack) {
                        level_ += attackInc_;
                        if (level_ >= 1.0f) {
                            level_ = 1.0f;
                            stage_ = Stage::Hold;
                            remaining_ = holdSamples_;
                            if (remaining_ <= 0) enterDecay();
                        }
                        out[produced++] = level_;
                    }
                    break;
                case Stage::Hold: {
                    if (remaining_ <= 0) {
                        enterDecay();
                        break;
                    }
                    const int count = std::min(frames - produced, remaining_);
                    for (int i = 0; i < count; ++i) out[produced++] = 1.0f;
                    level_ = 1.0f;
                    remaining_ -= count;
                    if (remaining_ <= 0) enterDecay();
                    break;
                }
                case Stage::Decay:
                    if (decaySamples_ <= 0) {
                        level_ = sustain_;
                        stage_ = Stage::Sustain;
                        break;
                    }
                    while (produced < frames && stage_ == Stage::Decay) {
                        level_ = sustain_ + (level_ - sustain_) * decayCoef_;
                        if (--remaining_ <= 0) {
                            level_ = sustain_;
                            stage_ = Stage::Sustain;
                        }
                        out[produced++] = level_;
                    }
                    break;
                case Stage::Sustain:
                    for (; produced < frames; ++produced) out[produced] = sustain_;
                    level_ = sustain_;
                    return produced;
                case Stage::Release:
                    while (produced < frames) {
                        level_ *= releaseCoef_;
                        if (level_ < 0.0002f || --remaining_ <= 0) {
                            level_ = 0.0f;
                            stage_ = Stage::Finished;
                            out[produced++] = 0.0f;
                            return produced;
                        }
                        out[produced++] = level_;
                    }
                    break;
            }
        }
        return produced;
    }

    inline float next() {
        switch (stage_) {
            case Stage::Idle:
            case Stage::Finished:
                return 0.0f;
            case Stage::Delay:
                if (--remaining_ <= 0) enterAttack();
                return 0.0f;
            case Stage::Attack:
                level_ += attackInc_;
                if (level_ >= 1.0f) {
                    level_ = 1.0f;
                    stage_ = Stage::Hold;
                    remaining_ = holdSamples_;
                    if (remaining_ <= 0) enterDecay();
                }
                return level_;
            case Stage::Hold:
                level_ = 1.0f;
                if (--remaining_ <= 0) enterDecay();
                return level_;
            case Stage::Decay:
                if (decaySamples_ <= 0) {
                    level_ = sustain_;
                    stage_ = Stage::Sustain;
                    return level_;
                }
                level_ = sustain_ + (level_ - sustain_) * decayCoef_;
                if (--remaining_ <= 0) {
                    level_ = sustain_;
                    stage_ = Stage::Sustain;
                }
                return level_;
            case Stage::Sustain:
                level_ = sustain_;
                return level_;
            case Stage::Release:
                level_ *= releaseCoef_;
                if (level_ < 0.0002f || --remaining_ <= 0) {
                    level_ = 0.0f;
                    stage_ = Stage::Finished;
                }
                return level_;
        }
        return 0.0f;
    }

private:
    void enterAttack() {
        stage_ = Stage::Attack;
        if (attackSamples_ <= 0) {
            level_ = 1.0f;
            stage_ = Stage::Hold;
            remaining_ = holdSamples_;
            if (remaining_ <= 0) enterDecay();
        } else {
            remaining_ = attackSamples_;
        }
    }

    void enterDecay() {
        if (decaySamples_ <= 0 || sustain_ >= 0.999f) {
            level_ = sustain_;
            stage_ = Stage::Sustain;
            return;
        }
        stage_ = Stage::Decay;
        remaining_ = decaySamples_;
    }

    void startRelease(float coefficient) {
        stage_ = Stage::Release;
        releaseCoef_ = coefficient;
        remaining_ = releaseSamples_ * 2;
        if (level_ <= 0.0f) {
            stage_ = Stage::Finished;
        }
    }

    EnvelopeSpec spec_{};
    double sampleRate_ = 48000.0;
    int delaySamples_ = 0;
    int attackSamples_ = 0;
    int holdSamples_ = 0;
    int decaySamples_ = 0;
    int releaseSamples_ = 1;
    int remaining_ = 0;
    float attackInc_ = 1.0f;
    float decayCoef_ = 0.0f;
    float releaseCoef_ = 0.9f;
    float sustain_ = 1.0f;
    float level_ = 0.0f;
    Stage stage_ = Stage::Idle;
};

} // namespace sfz

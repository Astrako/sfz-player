#pragma once

#include "common.h"

namespace sfz {

class StateVariableFilter {
public:
    void reset() {
        ic1_ = 0.0f;
        ic2_ = 0.0f;
        bypass_ = true;
    }

    // type: 0 = low-pass, 1 = high-pass, 2 = band-pass (SFZ fil_type).
    void setFilter(int type, float cutoffHz, float q, double sampleRate) {
        type_ = clampi(type, 0, 2);
        if (cutoffHz <= 0.0f) {
            bypass_ = true;
            return;
        }
        q = clampf(q, 0.35f, 20.0f);
        const float safeRate = static_cast<float>(sampleRate);
        const float clamped = clampf(cutoffHz, 20.0f, safeRate * 0.47f);
        const float g = std::tan(kPi * clamped / safeRate);
        const float k = 1.0f / q;
        a1_ = 1.0f / (1.0f + g * (g + k));
        a2_ = g * a1_;
        a3_ = g * a2_;
        k_ = k;
        bypass_ = false;
    }

    inline float process(float input) {
        if (bypass_) return input;
        const float v3 = input - ic2_;
        const float v1 = a1_ * ic1_ + a2_ * v3;
        const float v2 = ic2_ + a2_ * ic1_ + a3_ * v3;
        ic1_ = 2.0f * v1 - ic1_;
        ic2_ = 2.0f * v2 - ic2_;
        if (!std::isfinite(ic1_) || !std::isfinite(ic2_)) {
            ic1_ = ic2_ = 0.0f;
            return 0.0f;
        }
        if (type_ == 1) return input - k_ * v1 - v2; // high-pass
        if (type_ == 2) return v1;                   // band-pass
        return v2;                                   // low-pass
    }

    [[nodiscard]] bool bypassed() const { return bypass_; }

private:
    float ic1_ = 0.0f;
    float ic2_ = 0.0f;
    float a1_ = 0.0f;
    float a2_ = 0.0f;
    float a3_ = 0.0f;
    float k_ = 1.0f;
    int type_ = 0;
    bool bypass_ = true;
};

} // namespace sfz

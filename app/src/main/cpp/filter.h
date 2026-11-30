#pragma once

#include "common.h"

#if defined(__aarch64__)
#include <arm_neon.h>
#endif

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

    // Processes the left filter and a matching right-channel filter together.
    // On arm64 the two state-variable filters run in a single 2-lane NEON
    // vector; other architectures use the scalar path.
    inline void processPair(StateVariableFilter& right, float& left, float& rightSample) {
        if (bypass_ || right.bypass_ || type_ != right.type_) {
            left = process(left);
            rightSample = right.process(rightSample);
            return;
        }
#if defined(__aarch64__)
        const float inputArray[2] = {left, rightSample};
        const float ic1Array[2] = {ic1_, right.ic1_};
        const float ic2Array[2] = {ic2_, right.ic2_};
        const float32x2_t input = vld1_f32(inputArray);
        const float32x2_t ic1 = vld1_f32(ic1Array);
        const float32x2_t ic2 = vld1_f32(ic2Array);
        const float32x2_t v3 = vsub_f32(input, ic2);
        const float32x2_t v1 = vmla_n_f32(vmul_n_f32(ic1, a1_), v3, a2_);
        const float32x2_t v2 =
            vmla_n_f32(vmla_n_f32(ic2, ic1, a2_), v3, a3_);
        const float32x2_t nextIc1 = vsub_f32(vadd_f32(v1, v1), ic1);
        const float32x2_t nextIc2 = vsub_f32(vadd_f32(v2, v2), ic2);
        float32x2_t output;
        if (type_ == 1) {
            output = vsub_f32(vsub_f32(input, vmul_n_f32(v1, k_)), v2);
        } else if (type_ == 2) {
            output = v1;
        } else {
            output = v2;
        }
        float outputArray[2];
        float nextIc1Array[2];
        float nextIc2Array[2];
        vst1_f32(outputArray, output);
        vst1_f32(nextIc1Array, nextIc1);
        vst1_f32(nextIc2Array, nextIc2);
        if (!std::isfinite(outputArray[0]) || !std::isfinite(outputArray[1]) ||
            !std::isfinite(nextIc1Array[0]) || !std::isfinite(nextIc1Array[1]) ||
            !std::isfinite(nextIc2Array[0]) || !std::isfinite(nextIc2Array[1])) {
            reset();
            right.reset();
            left = 0.0f;
            rightSample = 0.0f;
            return;
        }
        ic1_ = nextIc1Array[0];
        ic2_ = nextIc2Array[0];
        right.ic1_ = nextIc1Array[1];
        right.ic2_ = nextIc2Array[1];
        left = outputArray[0];
        rightSample = outputArray[1];
#else
        left = process(left);
        rightSample = right.process(rightSample);
#endif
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

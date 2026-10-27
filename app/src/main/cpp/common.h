#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <string>

namespace sfz {

constexpr float kPi = 3.14159265358979323846f;
// The physical pool is deliberately larger than the user-facing polyphony
// limit so a voice that is being stolen can fade out while the replacement
// starts. This avoids the discontinuity (click) caused by reusing a slot
// immediately.
constexpr int kMaxPolyphony = 128;
constexpr int kMaxLayersPerNote = 128;
constexpr int kMaxVoices = 192;

inline float clampf(float v, float lo, float hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

inline double clampd(double v, double lo, double hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

inline int clampi(int v, int lo, int hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

inline float dbToGain(float db) {
    return std::pow(10.0f, db * 0.05f);
}

inline float gainToDb(float gain) {
    return gain > 1.0e-6f ? 20.0f * std::log10(gain) : -120.0f;
}

inline float noteToFreq(float midiNote) {
    return 440.0f * std::pow(2.0f, (midiNote - 69.0f) / 12.0f);
}

struct StereoFrame {
    float l = 0.0f;
    float r = 0.0f;
};

} // namespace sfz

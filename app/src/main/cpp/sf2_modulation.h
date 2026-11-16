#pragma once

#include "common.h"
#include "sfz.h"

#include <cmath>
#include <cstdint>

namespace sfz {

struct Sf2ModSourceState {
    int note = 60;
    int velocity = 100;
    const float* cc = nullptr;
    float channelPressure = 0.0f;
    float polyPressure = 0.0f;
    float pitchWheel = 0.0f; // -1..1
    float pitchWheelRange = 2.0f;
    // Bumped by the audio thread whenever a controller or pitch value that
    // can feed a modulator changes. Voices compare it against the revision
    // they last evaluated to avoid re-running modulator expressions on every
    // audio block.
    uint64_t revision = 0;
};

inline float sf2SourceValue(uint16_t source, const Sf2ModSourceState& state) {
    const int index = source & 0x7F;
    const int direction = (source >> 8) & 0x03;
    const int curve = (source >> 10) & 0x3F;
    const bool isCc = (source & 0x80) != 0;
    float value = 0.0f;
    if (isCc) {
        if (state.cc != nullptr && index >= 0 && index < 128) {
            value = state.cc[index];
        }
    } else {
        switch (index) {
            case 2: value = static_cast<float>(state.velocity) / 127.0f; break;
            case 3: value = static_cast<float>(state.note) / 127.0f; break;
            case 10: value = state.polyPressure; break;
            case 13: value = state.channelPressure; break;
            case 14: value = (state.pitchWheel + 1.0f) * 0.5f; break;
            case 16: value = clampf(state.pitchWheelRange / 24.0f, 0.0f, 1.0f); break;
            default: value = 0.0f; break;
        }
    }
    value = clampf(value, 0.0f, 1.0f);
    if (curve == 1) {
        value = std::sqrt(value);
    } else if (curve == 2) {
        value = value * value;
    } else if (curve == 3) {
        value = value >= 0.5f ? 1.0f : 0.0f;
    }
    switch (direction) {
        case 1: return 1.0f - value;
        case 2: return value * 2.0f - 1.0f;
        case 3: return 1.0f - value * 2.0f;
        default: return value;
    }
}

inline float sf2ModulatorValue(const RegionModulator& modulator,
                               const Sf2ModSourceState& state) {
    float value = sf2SourceValue(modulator.source, state);
    if (modulator.transform == 2) value = std::fabs(value);
    float amountScale = 1.0f;
    if (modulator.amountSource != 0 &&
        (modulator.amountSource & 0x7F) != 0) {
        amountScale = clampf(
            sf2SourceValue(modulator.amountSource, state), 0.0f, 1.0f);
    }
    return static_cast<float>(modulator.amount) * value * amountScale;
}

} // namespace sfz

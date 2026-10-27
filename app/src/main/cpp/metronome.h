#pragma once

#include <atomic>
#include <cstdint>
#include <string>

namespace sfz {

// Sample-accurate metronome mixed after the instrument effects. The click
// track is deliberately excluded from the audio recorder so the exported WAV
// contains only the performance.
class Metronome {
public:
    Metronome();

    void prepare(double sampleRate);
    void reset();
    void setParam(const std::string& name, float value);
    void process(float* interleavedStereo, int frames);

private:
    void trigger(int beat, int subdivision, bool accent);

    double sampleRate_ = 48000.0;
    std::atomic<float> enabled_{0.0f};
    std::atomic<float> bpm_{120.0f};
    std::atomic<float> beatsPerBar_{4.0f};
    std::atomic<float> subdivision_{1.0f};
    std::atomic<float> volume_{0.8f};
    std::atomic<float> sound_{0.0f};
    std::atomic<float> accent_{1.0f};

    bool wasEnabled_ = false;
    double samplesToNext_ = 0.0;
    int beatInBar_ = 0;
    int subdivisionCounter_ = 0;

    // Single click voice. Clicks are short, so one voice is enough; a new
    // trigger simply replaces the previous tail.
    int voiceKind_ = 0;
    bool voiceAccent_ = false;
    float voiceAmp_ = 0.0f;
    float voiceEnv_ = 0.0f;
    float voiceDecay_ = 0.0f;
    double voicePhase1_ = 0.0;
    double voicePhase2_ = 0.0;
    double voiceInc1_ = 0.0;
    double voiceInc2_ = 0.0;
    float voiceNoiseLp_ = 0.0f;
    uint32_t rngState_ = 0x1234567u;
};

} // namespace sfz

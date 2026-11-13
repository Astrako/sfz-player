#pragma once

#include <array>
#include <atomic>
#include <cstdint>
#include <string>
#include <vector>

namespace sfz {

class EffectsProcessor {
public:
    EffectsProcessor();

    void prepare(double sampleRate);
    void reset();

    void setParam(const std::string& name, float value);
    [[nodiscard]] float getParam(const std::string& name) const;

    void process(float* interleavedStereo, int frames, float masterGain);

    static constexpr int kEqBands = 10;

private:
    struct Comb {
        std::vector<float> buffer;
        int index = 0;
        float store = 0.0f;
        void prepare(int size);
        void clear();
        inline float process(float input, float feedback, float damp) {
            const float output = buffer[index];
            store = output * (1.0f - damp) + store * damp;
            buffer[index] = input + store * feedback;
            if (++index >= static_cast<int>(buffer.size())) index = 0;
            return output;
        }
    };

    struct Allpass {
        std::vector<float> buffer;
        int index = 0;
        void prepare(int size);
        void clear();
        inline float process(float input, float feedback) {
            const float buffered = buffer[index];
            const float output = -input + buffered;
            buffer[index] = input + buffered * feedback;
            if (++index >= static_cast<int>(buffer.size())) index = 0;
            return output;
        }
    };

    struct Biquad {
        float b0 = 1.0f;
        float b1 = 0.0f;
        float b2 = 0.0f;
        float a1 = 0.0f;
        float a2 = 0.0f;
        float x1L = 0.0f;
        float x2L = 0.0f;
        float y1L = 0.0f;
        float y2L = 0.0f;
        float x1R = 0.0f;
        float x2R = 0.0f;
        float y1R = 0.0f;
        float y2R = 0.0f;
        void setPeaking(double sampleRate, double frequency, double gainDb, double q);
        void reset();
        inline float processL(float input) {
            const float output = b0 * input + b1 * x1L + b2 * x2L - a1 * y1L - a2 * y2L;
            x2L = x1L;
            x1L = input;
            y2L = y1L;
            y1L = output;
            return output;
        }
        inline float processR(float input) {
            const float output = b0 * input + b1 * x1R + b2 * x2R - a1 * y1R - a2 * y2R;
            x2R = x1R;
            x1R = input;
            y2R = y1R;
            y1R = output;
            return output;
        }
    };

    void processDrive(float* stereo, int frames);
    void processLoFi(float* stereo, int frames);
    void processFilter(float* stereo, int frames);
    void processPhaser(float* stereo, int frames);
    void processTremolo(float* stereo, int frames);
    void processChorus(float* stereo, int frames);
    void processDelay(float* stereo, int frames);
    void processReverb(float* stereo, int frames);
    void processEqualizer(float* stereo, int frames);
    void processCompressor(float* stereo, int frames);
    void processLimiter(float* stereo, int frames, float masterGain);

    double sampleRate_ = 48000.0;

    std::atomic<float> reverbEnabled_{1.0f};
    std::atomic<float> reverbMix_{0.18f};
    std::atomic<float> reverbSize_{0.55f};
    std::atomic<float> reverbDamp_{0.45f};
    std::atomic<float> reverbWidth_{0.9f};
    std::atomic<float> reverbPredelay_{0.018f};

    std::atomic<float> chorusEnabled_{0.0f};
    std::atomic<float> chorusMix_{0.30f};
    std::atomic<float> chorusRate_{0.8f};
    std::atomic<float> chorusDepth_{0.35f};

    std::atomic<float> delayEnabled_{0.0f};
    std::atomic<float> delayMix_{0.25f};
    std::atomic<float> delayTime_{0.38f};
    std::atomic<float> delayFeedback_{0.30f};
    std::atomic<float> delayDamp_{0.35f};
    std::atomic<float> delayPingPong_{1.0f};

    std::atomic<float> driveEnabled_{0.0f};
    std::atomic<float> driveMix_{0.45f};
    std::atomic<float> driveAmount_{0.2f};
    std::atomic<float> driveTone_{0.5f};

    // Sample-rate reduction and bit-depth degradation.
    std::atomic<float> lofiEnabled_{0.0f};
    std::atomic<float> lofiMix_{0.5f};
    std::atomic<float> lofiBits_{8.0f};
    std::atomic<float> lofiRate_{0.25f};

    // Resonant multimode filter (state-variable topology).
    std::atomic<float> filterEnabled_{0.0f};
    std::atomic<float> filterType_{0.0f};        // 0 = LP, 1 = HP, 2 = BP
    std::atomic<float> filterCutoff_{1200.0f};   // Hz
    std::atomic<float> filterResonance_{0.35f};  // 0..1 -> Q 0.5..20
    std::atomic<float> filterMix_{1.0f};

    // Phaser (four modulated first-order allpass stages).
    std::atomic<float> phaserEnabled_{0.0f};
    std::atomic<float> phaserMix_{0.35f};
    std::atomic<float> phaserRate_{0.4f};
    std::atomic<float> phaserDepth_{0.6f};
    std::atomic<float> phaserFeedback_{0.35f};

    // Tremolo / auto-pan.
    std::atomic<float> tremoloEnabled_{0.0f};
    std::atomic<float> tremoloRate_{4.5f};
    std::atomic<float> tremoloDepth_{0.5f};
    std::atomic<float> tremoloStereo_{0.6f};

    // Stereo-linked compressor before the output limiter.
    std::atomic<float> compressorEnabled_{0.0f};
    std::atomic<float> compressorThresholdDb_{-18.0f};
    std::atomic<float> compressorRatio_{4.0f};
    std::atomic<float> compressorAttackMs_{10.0f};
    std::atomic<float> compressorReleaseMs_{120.0f};
    std::atomic<float> compressorMakeupDb_{0.0f};

    // Ten-band graphic equalizer on the master output.
    std::atomic<float> eqEnabled_{0.0f};
    std::array<std::atomic<float>, kEqBands> eqGain_{};
    std::array<Biquad, kEqBands> eqL_{};
    std::array<Biquad, kEqBands> eqR_{};
    std::array<float, kEqBands> eqGainSmoothed_{};
    std::array<float, kEqBands> eqCoefficientGain_{};
    bool eqCoefficientsReady_ = false;
    bool eqBypassed_ = true;
    float eqMixSmoothed_ = 0.0f;

    // Drive state
    float driveToneStateL_ = 0.0f;
    float driveToneStateR_ = 0.0f;
    float driveMixSmoothed_ = 0.0f;

    // Lo-Fi state
    float lofiHoldL_ = 0.0f;
    float lofiHoldR_ = 0.0f;
    float lofiPhase_ = 0.0f;
    float lofiMixSmoothed_ = 0.0f;
    float lofiBitsSmoothed_ = 8.0f;

    // Filter state
    float filterCutoffSmoothed_ = 1200.0f;
    float filterResonanceSmoothed_ = 0.35f;
    float filterMixSmoothed_ = 0.0f;
    float filterIc1L_ = 0.0f;
    float filterIc2L_ = 0.0f;
    float filterIc1R_ = 0.0f;
    float filterIc2R_ = 0.0f;
    int filterLastType_ = -1;
    bool filterBypassed_ = true;

    // Phaser state
    float phaserPhase_ = 0.0f;
    float phaserFeedbackL_ = 0.0f;
    float phaserFeedbackR_ = 0.0f;
    float phaserAllpassL_[4]{};
    float phaserAllpassR_[4]{};
    float phaserMixSmoothed_ = 0.0f;
    bool phaserBypassed_ = true;

    // Tremolo state
    float tremoloPhase_ = 0.0f;
    float tremoloDepthSmoothed_ = 0.0f;

    // Chorus state
    std::vector<float> chorusBufferL_;
    std::vector<float> chorusBufferR_;
    int chorusWrite_ = 0;
    float chorusPhase_ = 0.0f;
    float chorusMixSmoothed_ = 0.0f;

    // Delay state
    std::vector<float> delayBufferL_;
    std::vector<float> delayBufferR_;
    int delayWrite_ = 0;
    float delayDampL_ = 0.0f;
    float delayDampR_ = 0.0f;
    float delayTimeSmoothed_ = 0.38f;
    float delayMixSmoothed_ = 0.0f;

    // Reverb state
    static constexpr int kCombs = 8;
    static constexpr int kAllpasses = 4;
    Comb combL_[kCombs];
    Comb combR_[kCombs];
    Allpass allpassL_[kAllpasses];
    Allpass allpassR_[kAllpasses];
    std::vector<float> preDelayBuffer_;
    int preDelayWrite_ = 0;
    float reverbMixSmoothed_ = 0.0f;
    float preDelaySmoothed_ = 0.0f;

    // Output limiter and master gain.
    std::atomic<float> limiterEnabled_{1.0f};
    std::atomic<float> limiterCeilingDb_{-0.3f};
    std::atomic<float> limiterReleaseMs_{120.0f};
    std::atomic<float> limiterLookaheadMs_{0.0f};

    float compressorGain_ = 1.0f;
    float compressorMakeupSmoothed_ = 1.0f;
    float masterGainSmoothed_ = 1.0f;
    float limiterGain_ = 1.0f;
    std::vector<float> limiterDelayL_;
    std::vector<float> limiterDelayR_;
    std::vector<int> limiterPeakQueue_;
    int limiterDelayWrite_ = 0;
    int limiterPeakHead_ = 0;
    int limiterPeakCount_ = 0;
};

} // namespace sfz

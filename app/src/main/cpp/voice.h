#pragma once

#include "common.h"
#include "envelope.h"
#include "filter.h"
#include "sample.h"
#include "sf2_modulation.h"
#include "sfz.h"

#include <atomic>
#include <cstdint>

namespace sfz {

struct Instrument;

class Voice {
public:
    Voice() = default;

    static void initializeLfo();

    void start(const Region* region, const Sample* sample, const Instrument* instrument,
               int slot, int note, int velocity, int channel, double outputSampleRate,
               bool held, uint64_t order, float slotGain, int slotTranspose,
               const Sf2ModSourceState& modState = Sf2ModSourceState{});
    void release(bool fast);
    void keyReleased(bool sustainPedal);
    void choke();
    // Starts a short click-free fade-out. The voice keeps rendering until the
    // fade reaches zero, then deactivates itself.
    void steal();
    // Immediate deactivation. Only use when the stream is stopped or as a last
    // resort when every physical voice is already in use.
    void kill();
    void renderAdd(float* interleavedStereo, int frames, float pitchBendSemitones,
                   float channelGain, float modWheel, float channelPan,
                   float channelFilterCents, float channelResonanceDb,
                   float slotGain, int slotTranspose,
                   const Sf2ModSourceState& modState);
    void markSustained(bool sustain) { sustained_ = sustain; }
    void releaseSustain();
    void setLayerGain(float gain) { layerGain_ = clampf(gain, 0.0f, 8.0f); }

    [[nodiscard]] bool active() const { return active_; }
    [[nodiscard]] bool keyHeld() const { return held_; }
    [[nodiscard]] bool sustained() const { return sustained_; }
    [[nodiscard]] int note() const { return note_; }
    [[nodiscard]] int channel() const { return channel_; }
    [[nodiscard]] int velocity() const { return velocity_; }
    [[nodiscard]] int slot() const { return slot_; }
    [[nodiscard]] const Instrument* instrument() const { return instrument_; }
    [[nodiscard]] uint64_t order() const { return order_; }
    [[nodiscard]] const Region* region() const { return region_; }
    [[nodiscard]] bool released() const { return ampEnvelope_.released(); }
    [[nodiscard]] bool fadingOut() const { return fadingOut_; }
    [[nodiscard]] float fadeGain() const { return fadeGain_; }

    // Lock-free playback hints consumed by the low-priority sample streamer.
    // The audio thread only stores to these once per rendered block.
    [[nodiscard]] const Instrument* streamInstrument() const {
        return streamInstrument_.load(std::memory_order_relaxed);
    }
    [[nodiscard]] const Sample* streamSample() const {
        return streamSample_.load(std::memory_order_relaxed);
    }
    [[nodiscard]] int64_t streamPosition() const {
        return streamPosition_.load(std::memory_order_relaxed);
    }
    [[nodiscard]] int64_t streamPrefetchStart() const {
        return streamPrefetchStart_.load(std::memory_order_relaxed);
    }
    [[nodiscard]] int64_t streamPrefetchEnd() const {
        return streamPrefetchEnd_.load(std::memory_order_relaxed);
    }
    void storeStreamPrefetchRange(int64_t start, int64_t end) {
        streamPrefetchStart_.store(start, std::memory_order_relaxed);
        streamPrefetchEnd_.store(end, std::memory_order_relaxed);
    }

private:
    void readInterpolatedPair(const Sample& sample, double position, float& outL,
                              float& outR) const;
    void readInterpolatedPairFast(const Sample& sample, double position, float& outL,
                                  float& outR) const;
    void updatePitch(double outputSampleRate, float pitchBendSemitones, float modWheel);
    void updateFilter(double outputSampleRate);
    void applySf2Modulators(const Sf2ModSourceState& state);
    void updateAmpLfoRange();
    void storeStreamHint();
    void clearStreamHint();

    const Region* region_ = nullptr;
    const Sample* sample_ = nullptr;
    const Instrument* instrument_ = nullptr;
    int slot_ = 0;
    int note_ = 60;
    int velocity_ = 100;
    int channel_ = 0;
    double position_ = 0.0;
    double increment_ = 1.0;
    double outputSampleRate_ = 48000.0;
    int64_t startFrame_ = 0;
    int64_t endFrame_ = 0;
    int64_t loopStart_ = -1;
    int64_t loopEnd_ = -1;
    int startDelayFrames_ = 0;
    bool looping_ = false;
    bool reverse_ = false;
    bool held_ = false;
    bool sustained_ = false;
    bool active_ = false;
    bool ignoreNoteOff_ = false;
    bool filterEnabled_ = false;
    bool fadingOut_ = false;
    float leftGain_ = 0.70710678f;
    float rightGain_ = 0.70710678f;
    float width_ = 1.0f;
    float gain_ = 1.0f;
    float layerGain_ = 1.0f;
    float slotGain_ = 1.0f;
    int slotTranspose_ = 0;
    int lastSlotTranspose_ = 0;
    float randomPitchCents_ = 0.0f;
    float randomFilterCents_ = 0.0f;
    float channelFilterCents_ = 0.0f;
    float channelResonanceDb_ = 0.0f;
    float lastChannelFilterCents_ = 0.0f;
    float lastChannelResonanceDb_ = 0.0f;
    float declickGain_ = 0.0f;
    float declickStep_ = 0.0f;
    float fadeGain_ = 1.0f;
    float fadeStep_ = 0.0f;
    float vibratoPhase_ = 0.0f;
    double vibratoIncrement_ = 0.0;
    float lastPitchBend_ = 0.0f;
    float lastModWheel_ = -1.0f;
    int filterCounter_ = 0;
    int filterType_ = 0;
    float currentCutoff_ = 0.0f;
    float currentQ_ = 0.707f;
    float lastFilterCutoff_ = -1.0f;
    float lastFilterQ_ = -1.0f;
    int lastFilterType_ = -1;
    int64_t loopCrossfadeFrames_ = 0;
    float ampLfoPhase_ = 0.0f;
    float filterLfoPhase_ = 0.0f;
    float pitchLfoPhase_ = 0.0f;
    float ampLfoIncrement_ = 0.0f;
    float filterLfoIncrement_ = 0.0f;
    float pitchLfoIncrement_ = 0.0f;
    float pitchLfoSemitones_ = 0.0f;
    float ampLfoMinGain_ = 1.0f;
    float ampLfoMaxGain_ = 1.0f;
    float ampLfoCenterGain_ = 1.0f;
    float ampLfoDepthDb_ = 0.0f;
    float filterLfoDepthCents_ = 0.0f;
    float pitchLfoDepthCents_ = 0.0f;
    float sf2FilterCents_ = 0.0f;
    float sf2PitchCents_ = 0.0f;
    float sf2Gain_ = 1.0f;
    float sf2Pan_ = 0.0f;
    float baseGain_ = 1.0f;
    Sf2ModSourceState modState_{};
    uint64_t lastModRevision_ = 0;
    std::atomic<const Instrument*> streamInstrument_{nullptr};
    std::atomic<const Sample*> streamSample_{nullptr};
    std::atomic<int64_t> streamPosition_{0};
    std::atomic<int64_t> streamPrefetchStart_{0};
    std::atomic<int64_t> streamPrefetchEnd_{0};
    AdsrEnvelope ampEnvelope_;
    AdsrEnvelope filterEnvelope_;
    StateVariableFilter filterLeft_;
    StateVariableFilter filterRight_;
    uint64_t order_ = 0;
};

} // namespace sfz

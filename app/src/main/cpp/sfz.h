#pragma once

#include "common.h"

#include <array>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>

namespace sfz {

enum class LoopMode {
    NoLoop,
    OneShot,
    Continuous,
    Sustain
};

enum class Trigger {
    Attack,
    Release
};

struct EnvelopeSpec {
    float delay = 0.0f;
    float attack = 0.0f;
    float hold = 0.0f;
    float decay = 0.0f;
    float sustain = 1.0f;
    float release = 0.015f;
    float velocityTrack = 0.0f;
};

struct RegionModulator {
    uint16_t source = 0;
    uint16_t destination = 0;
    int16_t amount = 0;
    uint16_t amountSource = 0;
    uint16_t transform = 0;
};

struct Region {
    std::string samplePath;
    std::string sampleName;
    // SoundFont2 regions reference a decoded sample by index; SFZ regions use
    // samplePath and leave this at -1.
    int sampleIndex = -1;
    int keyLow = 0;
    int keyHigh = 127;
    int keyCenter = 60;
    int velocityLow = 0;
    int velocityHigh = 127;
    float tuneCents = 0.0f;
    float transposeSemitones = 0.0f;
    float pitchKeytrack = 100.0f;
    float pitchVelTrack = 0.0f;
    float pitchRandomCents = 0.0f;
    float volumeDb = 0.0f;
    // Linear gain computed once at load time; used by voices and by the
    // per-note layer compensation.
    float gainLinear = 1.0f;
    float pan = 0.0f;
    float width = 1.0f;
    float ampVelocityTrack = 100.0f;
    float ampKeytrack = 0.0f;
    float ampRandomDb = 0.0f;
    // Optional SFZ v2 amp_velcurve_N table. Shared between regions so a large
    // multi-velocity library does not allocate one table per zone.
    std::shared_ptr<std::array<float, 128>> ampVelCurve;
    // Extra SFZ v2 opcodes used by the voice engine.
    float startDelaySeconds = 0.0f;
    float startDelayRandomSeconds = 0.0f;
    float rtDecayDbPerSecond = 0.0f;
    EnvelopeSpec ampEnvelope;
    int chancePercent = 100;
    int notePolyphony = 0;

    float cutoffHz = 0.0f;
    float resonanceDb = 0.0f;
    int filterType = 0; // 0 = LP, 1 = HP, 2 = BP
    float filterKeytrackCents = 0.0f;
    float filterKeyCenter = 60.0f;
    float filterVelocityTrack = 0.0f;
    float filterRandomCents = 0.0f;
    float filterEnvDepthCents = 0.0f;
    EnvelopeSpec filterEnvelope;

    // Optional SFZ LFOs. Frequencies are Hz and depths are dB (amp) or cents
    // (pitch/filter), matching the common SFZ v1/v2 opcodes.
    float ampLfoFrequency = 0.0f;
    float ampLfoDepthDb = 0.0f;
    float filterLfoFrequency = 0.0f;
    float filterLfoDepthCents = 0.0f;
    float pitchLfoFrequency = 0.0f;
    float pitchLfoDepthCents = 0.0f;

    LoopMode loopMode = LoopMode::NoLoop;
    float loopCrossfadeSeconds = 0.0f;
    int64_t offset = 0;
    int64_t end = -1;
    int64_t loopStart = -1;
    int64_t loopEnd = -1;
    bool reverse = false;
    // SFZ end=-1 is used for silent choke regions: the region must still
    // participate in group/off_by handling but must not allocate a voice.
    bool disabled = false;

    int group = 0;
    int offBy = 0;
    bool offModeFast = false;
    Trigger trigger = Trigger::Attack;
    int sequenceLength = 0;
    int sequencePosition = 1;

    int switchLow = -1;
    int switchHigh = -1;
    int switchLast = -1;
    int switchDefault = -1;
    int switchPrevious = -1;

    // SoundFont2 modulators evaluated when the voice starts. Kept as raw
    // records so the voice can apply the source curve and transform.
    std::vector<RegionModulator> sf2Modulators;

    bool matchesKey(int note) const { return note >= keyLow && note <= keyHigh; }
    bool matchesVelocity(int velocity) const {
        return velocity >= velocityLow && velocity <= velocityHigh;
    }
};

struct SfzInstrument {
    std::string sfzPath;
    std::string baseDir;
    std::string displayName;
    std::vector<Region> regions;
    std::vector<std::string> warnings;
    std::vector<std::string> usedOpcodes;
    std::vector<std::string> unsupportedOpcodes;
    std::string error;
    bool ok = false;
};

// searchRoot is the instrument/import folder used to locate samples when the
// paths in the SFZ cannot be resolved relative to the SFZ file itself (for
// example when the SFZ lives in an "SFZ" subfolder and samples are in a sibling
// "Samples" folder). Pass an empty string to use the SFZ file's directory.
SfzInstrument parseSfz(const std::string& path, const std::string& searchRoot = {});

} // namespace sfz

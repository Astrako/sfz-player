#include "voice.h"

#include <algorithm>
#include <array>
#include <cmath>

namespace sfz {

namespace {
constexpr int kLfoTableSize = 1024;
constexpr float kTwoPiF = 2.0f * kPi;

const std::array<float, kLfoTableSize + 1>& lfoTable() {
    static const auto table = [] {
        std::array<float, kLfoTableSize + 1> values{};
        for (int i = 0; i <= kLfoTableSize; ++i) {
            values[static_cast<size_t>(i)] =
                std::sin(kTwoPiF * static_cast<float>(i) /
                         static_cast<float>(kLfoTableSize));
        }
        return values;
    }();
    return table;
}

inline float lfoSin(float phase) {
    while (phase < 0.0f) phase += kTwoPiF;
    while (phase >= kTwoPiF) phase -= kTwoPiF;
    const float position = phase * (static_cast<float>(kLfoTableSize) / kTwoPiF);
    const int index = static_cast<int>(position);
    const float fraction = position - static_cast<float>(index);
    const auto& table = lfoTable();
    const float a = table[static_cast<size_t>(index)];
    const float b = table[static_cast<size_t>(index + 1)];
    return a + (b - a) * fraction;
}
} // namespace

void Voice::initializeLfo() {
    (void)lfoTable();
}

void Voice::start(const Region* region, const Sample* sample, const Instrument* instrument,
                  int slot, int note, int velocity, int channel, double outputSampleRate,
                  bool held, uint64_t order, float slotGain, int slotTranspose,
                  const Sf2ModSourceState& modState) {
    if (region == nullptr || sample == nullptr || sample->frames() <= 0) return;
    region_ = region;
    sample_ = sample;
    instrument_ = instrument;
    slot_ = clampi(slot, 0, 1);
    slotGain_ = clampf(slotGain, 0.0f, 4.0f);
    slotTranspose_ = clampi(slotTranspose, -48, 48);
    lastSlotTranspose_ = slotTranspose_;
    note_ = clampi(note, 0, 127);
    velocity_ = clampi(velocity, 1, 127);
    channel_ = clampi(channel, 0, 15);
    modState_ = modState;
    modState_.note = note_;
    modState_.velocity = velocity_;
    lastModRevision_ = modState_.revision;
    outputSampleRate_ = outputSampleRate;
    held_ = held;
    sustained_ = false;
    active_ = true;
    order_ = order;
    reverse_ = region->reverse;
    vibratoPhase_ = 0.0f;
    filterCounter_ = 0;
    channelFilterCents_ = 0.0f;
    channelResonanceDb_ = 0.0f;
    lastChannelFilterCents_ = 0.0f;
    lastChannelResonanceDb_ = 0.0f;
    declickGain_ = 0.0f;
    declickStep_ = static_cast<float>(1.0 / std::max(1.0, outputSampleRate * 0.0015));
    fadingOut_ = false;
    fadeGain_ = 1.0f;
    fadeStep_ = 0.0f;
    layerGain_ = 1.0f;
    lastPitchBend_ = 0.0f;
    lastModWheel_ = -1.0f;
    width_ = clampf(region->width, 0.0f, 2.0f);
    sf2FilterCents_ = 0.0f;
    sf2PitchCents_ = 0.0f;
    sf2Gain_ = 1.0f;
    sf2Pan_ = 0.0f;
    ampLfoDepthDb_ = region->ampLfoDepthDb;
    filterLfoDepthCents_ = region->filterLfoDepthCents;
    pitchLfoDepthCents_ = region->pitchLfoDepthCents;

    // Audio-thread-friendly deterministic RNG for SFZ rand/random opcodes.
    uint64_t seed = order * 0x9e3779b97f4a7c15ull;
    seed ^= static_cast<uint64_t>(note_) * 0xbf58476d1ce4e5b9ull;
    seed ^= static_cast<uint64_t>(velocity_) * 0x94d049bb133111ebull;
    auto random01 = [&]() {
        seed ^= seed >> 12;
        seed ^= seed << 25;
        seed ^= seed >> 27;
        const uint64_t value = seed * 2685821657736338717ull;
        return static_cast<float>((value >> 40) & 0xFFFFFFu) / 16777215.0f;
    };
    const float randomGain = region->ampRandomDb > 0.0f
                                 ? dbToGain((random01() * 2.0f - 1.0f) * region->ampRandomDb * 0.5f)
                                 : 1.0f;
    const float randomPitchCents = region->pitchRandomCents > 0.0f
                                       ? (random01() * 2.0f - 1.0f) * region->pitchRandomCents * 0.5f
                                       : 0.0f;
    randomFilterCents_ = region->filterRandomCents > 0.0f
                             ? (random01() * 2.0f - 1.0f) * region->filterRandomCents * 0.5f
                             : 0.0f;
    const float delaySeconds = region->startDelaySeconds +
                               (region->startDelayRandomSeconds > 0.0f
                                    ? random01() * region->startDelayRandomSeconds
                                    : 0.0f);
    startDelayFrames_ = static_cast<int>(
        std::max(0.0f, delaySeconds) * static_cast<float>(outputSampleRate));

    ampEnvelope_.configure(region->ampEnvelope, outputSampleRate);
    ampEnvelope_.noteOn();
    filterEnvelope_.configure(region->filterEnvelope, outputSampleRate);
    filterEnvelope_.noteOn();
    filterLeft_.reset();
    filterRight_.reset();

    endFrame_ = sample->frames();
    if (region->end >= 0) endFrame_ = std::min<int64_t>(region->end, sample->frames());
    startFrame_ = clampi(static_cast<int>(region->offset), 0, static_cast<int>(std::max<int64_t>(0, endFrame_ - 1)));
    if (endFrame_ <= startFrame_ + 1) {
        startFrame_ = 0;
        endFrame_ = sample->frames();
    }

    loopStart_ = region->loopStart;
    loopEnd_ = region->loopEnd;
    if (loopStart_ < 0 && sample->metadataLoopStart() >= 0) loopStart_ = sample->metadataLoopStart();
    if (loopEnd_ < 0 && sample->metadataLoopEnd() >= 0) loopEnd_ = sample->metadataLoopEnd() + 1;
    if (loopStart_ < 0) loopStart_ = 0;
    if (loopEnd_ < 0) loopEnd_ = endFrame_;
    loopStart_ = std::clamp<int64_t>(loopStart_, 0, std::max<int64_t>(0, endFrame_ - 2));
    loopEnd_ = std::clamp<int64_t>(loopEnd_, loopStart_ + 2, endFrame_);
    const bool validLoop = loopEnd_ - loopStart_ > 2;
    looping_ = validLoop && !reverse_ && region->trigger != Trigger::Release &&
               (region->loopMode == LoopMode::Continuous ||
                (region->loopMode == LoopMode::Sustain && held_));
    ignoreNoteOff_ = region->trigger == Trigger::Release || region->loopMode == LoopMode::OneShot;
    loopCrossfadeFrames_ = 0;
    if (looping_ && region->loopCrossfadeSeconds > 0.0f) {
        const int64_t maxFade = std::max<int64_t>(0, (loopEnd_ - loopStart_) / 2);
        loopCrossfadeFrames_ = std::min<int64_t>(
            maxFade, static_cast<int64_t>(region->loopCrossfadeSeconds * outputSampleRate));
    }

    position_ = reverse_ ? static_cast<double>(endFrame_ - 1) : static_cast<double>(startFrame_);
    randomPitchCents_ = randomPitchCents;
    const float keytrackDb =
        clampf(region->ampKeytrack * static_cast<float>(note_ - region->keyCenter), -96.0f, 24.0f);
    const float keytrackGain = dbToGain(keytrackDb);
    const float velocityGain =
        region->ampVelCurve
            ? (*region->ampVelCurve)[static_cast<size_t>(velocity_)]
            : std::pow(static_cast<float>(velocity_) / 127.0f,
                       std::max(0.0f, 2.0f * region->ampVelocityTrack / 100.0f));
    baseGain_ = region->gainLinear * keytrackGain * randomGain * velocityGain;
    applySf2Modulators(modState_);
    gain_ = baseGain_ * sf2Gain_;
    const float panNorm = clampf(region->pan / 100.0f + sf2Pan_, -1.0f, 1.0f);
    const float angle = (panNorm + 1.0f) * 0.25f * kPi;
    leftGain_ = std::cos(angle);
    rightGain_ = std::sin(angle);
    filterEnabled_ = region->cutoffHz > 0.0f;
    filterType_ = clampi(region->filterType, 0, 2);
    currentCutoff_ = region->cutoffHz;
    currentQ_ = 0.707f * std::pow(10.0f, region->resonanceDb / 40.0f);
    lastFilterCutoff_ = -1.0f;
    lastFilterQ_ = -1.0f;
    lastFilterType_ = -1;
    ampLfoPhase_ = 0.0f;
    filterLfoPhase_ = 0.0f;
    pitchLfoPhase_ = 0.0f;
    ampLfoIncrement_ = static_cast<float>(
        (2.0 * kPi * region->ampLfoFrequency) / outputSampleRate);
    filterLfoIncrement_ = static_cast<float>(
        (2.0 * kPi * region->filterLfoFrequency) / outputSampleRate);
    pitchLfoIncrement_ = static_cast<float>(
        (2.0 * kPi * region->pitchLfoFrequency) / outputSampleRate);
    pitchLfoSemitones_ = 0.0f;
    updateAmpLfoRange();
    vibratoIncrement_ = (2.0 * kPi * 5.4) / outputSampleRate;
    updatePitch(outputSampleRate, 0.0f, 0.0f);
    updateFilter(outputSampleRate);
    streamPrefetchStart_.store(0, std::memory_order_relaxed);
    streamPrefetchEnd_.store(0, std::memory_order_relaxed);
    storeStreamHint();
}

void Voice::storeStreamHint() {
    streamInstrument_.store(instrument_, std::memory_order_relaxed);
    streamSample_.store(sample_, std::memory_order_relaxed);
    streamPosition_.store(static_cast<int64_t>(position_), std::memory_order_relaxed);
}

void Voice::clearStreamHint() {
    streamInstrument_.store(nullptr, std::memory_order_relaxed);
    streamSample_.store(nullptr, std::memory_order_relaxed);
    streamPrefetchStart_.store(0, std::memory_order_relaxed);
    streamPrefetchEnd_.store(0, std::memory_order_relaxed);
}

void Voice::updateAmpLfoRange() {
    const float depth = std::fabs(ampLfoDepthDb_);
    ampLfoMinGain_ = dbToGain(-depth);
    ampLfoMaxGain_ = dbToGain(depth);
    ampLfoCenterGain_ = std::max(0.0001f, (ampLfoMinGain_ + ampLfoMaxGain_) * 0.5f);
}

void Voice::applySf2Modulators(const Sf2ModSourceState& state) {
    if (region_ == nullptr || region_->sf2Modulators.empty()) return;
    sf2FilterCents_ = 0.0f;
    sf2PitchCents_ = 0.0f;
    sf2Gain_ = 1.0f;
    sf2Pan_ = 0.0f;
    ampLfoDepthDb_ = region_->ampLfoDepthDb;
    filterLfoDepthCents_ = region_->filterLfoDepthCents;
    pitchLfoDepthCents_ = region_->pitchLfoDepthCents;
    for (const RegionModulator& modulator : region_->sf2Modulators) {
        const float value = sf2ModulatorValue(modulator, state);
        if (!std::isfinite(value) || value == 0.0f) continue;
        switch (modulator.destination) {
            case 8: // initialFilterFc (cents)
                sf2FilterCents_ += value;
                break;
            case 13: // modLfoToVolume (0.1 dB)
                ampLfoDepthDb_ += value / 10.0f;
                break;
            case 17: // pan (0.1%)
                sf2Pan_ += value / 1000.0f;
                break;
            case 48: // initialAttenuation (centibels)
                sf2Gain_ *= dbToGain(-value / 10.0f);
                break;
            case 5:  // modLfoToPitch (cents)
            case 6:  // vibLfoToPitch (cents)
                pitchLfoDepthCents_ += value;
                break;
            case 10: // modLfoToFilterFc (cents)
                filterLfoDepthCents_ += value;
                break;
            case 51: // coarseTune (modulator amount in cents)
            case 52: // fineTune (cents)
                sf2PitchCents_ += value;
                break;
            default:
                break;
        }
    }
    sf2Gain_ = clampf(sf2Gain_, 0.0f, 8.0f);
    sf2Pan_ = clampf(sf2Pan_, -1.0f, 1.0f);
    sf2FilterCents_ = clampf(sf2FilterCents_, -9600.0f, 9600.0f);
    sf2PitchCents_ = clampf(sf2PitchCents_, -9600.0f, 9600.0f);
    ampLfoDepthDb_ = clampf(ampLfoDepthDb_, -60.0f, 60.0f);
    filterLfoDepthCents_ = clampf(filterLfoDepthCents_, -9600.0f, 9600.0f);
    pitchLfoDepthCents_ = clampf(pitchLfoDepthCents_, -9600.0f, 9600.0f);
    updateAmpLfoRange();
}

void Voice::updatePitch(double outputSampleRate, float pitchBendSemitones, float modWheel) {
    if (region_ == nullptr || sample_ == nullptr) return;
    const float clampedMod = clampf(modWheel, 0.0f, 1.0f);
    const float vibratoSemitones =
        clampedMod > 0.0f ? std::sin(vibratoPhase_) * clampedMod * 0.32f : 0.0f;
    const double keySemitones = (note_ - region_->keyCenter) * region_->pitchKeytrack / 100.0;
    const double velocitySemitones =
        region_->pitchVelTrack * (static_cast<double>(velocity_) / 127.0) / 100.0;
    const double semitones = keySemitones + velocitySemitones + region_->transposeSemitones +
                             slotTranspose_ +
                             (region_->tuneCents + randomPitchCents_ + sf2PitchCents_) / 100.0 +
                             pitchBendSemitones + vibratoSemitones + pitchLfoSemitones_;
    const double ratio = std::pow(2.0, semitones / 12.0) *
                         (static_cast<double>(sample_->sampleRate()) / outputSampleRate);
    increment_ = reverse_ ? -ratio : ratio;
}

void Voice::updateFilter(double outputSampleRate) {
    if (!filterEnabled_ || region_ == nullptr) {
        filterLeft_.reset();
        filterRight_.reset();
        return;
    }
    const float velocityNorm = static_cast<float>(velocity_) / 127.0f;
    const float keyCents = (note_ - region_->filterKeyCenter) * region_->filterKeytrackCents;
    const float velocityCents = -(1.0f - velocityNorm) *
                                std::max(0.0f, region_->filterVelocityTrack) * 48.0f;
    const float envCents = region_->filterEnvDepthCents * filterEnvelope_.level();
    const float lfoCents = filterLfoDepthCents_ * lfoSin(filterLfoPhase_);
    const float channelCents = channelFilterCents_;
    float cutoff = currentCutoff_ *
                   std::pow(2.0f,
                            (keyCents + velocityCents + envCents + lfoCents +
                             randomFilterCents_ + channelCents + sf2FilterCents_) /
                                1200.0f);
    if (!std::isfinite(cutoff)) cutoff = region_->cutoffHz;
    cutoff = clampf(cutoff, 20.0f, static_cast<float>(outputSampleRate) * 0.47f);
    const float resonance = clampf(region_->resonanceDb + channelResonanceDb_, 0.0f, 40.0f);
    if (std::fabs(cutoff - lastFilterCutoff_) < 0.01f &&
        std::fabs(resonance - lastFilterQ_) < 0.001f &&
        filterType_ == lastFilterType_ && !filterLeft_.bypassed()) {
        return;
    }
    lastFilterCutoff_ = cutoff;
    lastFilterQ_ = resonance;
    lastFilterType_ = filterType_;
    currentQ_ = 0.707f * std::pow(10.0f, resonance / 40.0f);
    filterLeft_.setFilter(filterType_, cutoff, currentQ_, outputSampleRate);
    filterRight_.setFilter(filterType_, cutoff, currentQ_, outputSampleRate);
}

void Voice::readInterpolatedPair(const Sample& sample, double position, float& outL,
                                 float& outR) const {
    const int64_t limit = sample.frames();
    if (limit <= 0) {
        outL = outR = 0.0f;
        return;
    }
    if (position <= 0.0) {
        sample.readFrame(0, outL, outR);
        return;
    }
    if (position >= static_cast<double>(limit - 1)) {
        sample.readFrame(limit - 1, outL, outR);
        return;
    }
    const auto i0 = static_cast<int64_t>(position);
    const float frac = static_cast<float>(position - static_cast<double>(i0));
    float l0, r0, l1, r1;
    sample.readFramePairUnchecked(i0, l0, r0);
    sample.readFramePairUnchecked(i0 + 1, l1, r1);
    outL = l0 + (l1 - l0) * frac;
    outR = r0 + (r1 - r0) * frac;
}

void Voice::readInterpolatedPairFast(const Sample& sample, double position, float& outL,
                                     float& outR) const {
    const int64_t limit = sample.frames();
    if (position <= 0.0) {
        sample.readFramePairUnchecked(0, outL, outR);
        return;
    }
    if (position >= static_cast<double>(limit - 1)) {
        sample.readFramePairUnchecked(limit - 1, outL, outR);
        return;
    }
    const auto i0 = static_cast<int64_t>(position);
    const float fraction = static_cast<float>(position - static_cast<double>(i0));
    float l0, r0, l1, r1;
    sample.readFramePairUnchecked(i0, l0, r0);
    sample.readFramePairUnchecked(i0 + 1, l1, r1);
    outL = l0 + (l1 - l0) * fraction;
    outR = r0 + (r1 - r0) * fraction;
}

void Voice::renderAdd(float* interleavedStereo, int frames, float pitchBendSemitones,
                      float channelGain, float modWheel, float channelPan,
                      float channelFilterCents, float channelResonanceDb,
                      float slotGain, int slotTranspose,
                      const Sf2ModSourceState& modState) {
    if (!active_ || region_ == nullptr || sample_ == nullptr || interleavedStereo == nullptr) return;
    slotGain_ = clampf(slotGain, 0.0f, 4.0f);
    if (slotTranspose != lastSlotTranspose_) {
        slotTranspose_ = clampi(slotTranspose, -48, 48);
        lastSlotTranspose_ = slotTranspose_;
        updatePitch(outputSampleRate_, lastPitchBend_, clampf(lastModWheel_, 0.0f, 1.0f));
    }

    // Re-evaluate SF2 modulators only when a controller that can feed them
    // changed. Previously every block re-ran the full modulator list for every
    // SF2 voice, even when nothing had moved.
    if (region_->sf2Modulators.empty() == false &&
        modState.revision != lastModRevision_) {
        Sf2ModSourceState updated = modState;
        updated.note = note_;
        updated.velocity = velocity_;
        modState_ = updated;
        applySf2Modulators(modState_);
        gain_ = baseGain_ * sf2Gain_;
        updatePitch(outputSampleRate_, pitchBendSemitones, clampf(modWheel, 0.0f, 1.0f));
        updateFilter(outputSampleRate_);
        lastModRevision_ = modState.revision;
    }

    if (channelFilterCents != lastChannelFilterCents_ ||
        channelResonanceDb != lastChannelResonanceDb_) {
        channelFilterCents_ = channelFilterCents;
        channelResonanceDb_ = channelResonanceDb;
        lastChannelFilterCents_ = channelFilterCents;
        lastChannelResonanceDb_ = channelResonanceDb;
        if (filterEnabled_) {
            updateFilter(outputSampleRate_);
            filterCounter_ = 31;
        }
    }

    const float clampedMod = clampf(modWheel, 0.0f, 1.0f);
    const bool pitchLfoActive =
        region_->pitchLfoFrequency > 0.0f && std::fabs(pitchLfoDepthCents_) > 0.0f;
    if (pitchLfoActive) {
        pitchLfoPhase_ += pitchLfoIncrement_ * static_cast<float>(frames);
        while (pitchLfoPhase_ >= kTwoPiF) pitchLfoPhase_ -= kTwoPiF;
        pitchLfoSemitones_ =
            pitchLfoDepthCents_ * lfoSin(pitchLfoPhase_) / 100.0f;
    }
    if (pitchLfoActive || pitchBendSemitones != lastPitchBend_ ||
        clampedMod != lastModWheel_ || clampedMod > 0.0f) {
        updatePitch(outputSampleRate_, pitchBendSemitones, clampedMod);
        lastPitchBend_ = pitchBendSemitones;
        lastModWheel_ = clampedMod;
    }

    const bool stereo = sample_->channels() > 1;
    const float panNorm = clampf(region_->pan / 100.0f + sf2Pan_, -1.0f, 1.0f);
    const float channelPanNorm = clampf(channelPan, -1.0f, 1.0f);
    const float channelPanL = channelPanNorm <= 0.0f ? 1.0f : 1.0f - channelPanNorm;
    const float channelPanR = channelPanNorm >= 0.0f ? 1.0f : 1.0f + channelPanNorm;
    float balanceL = 1.0f;
    float balanceR = 1.0f;
    if (stereo) {
        if (panNorm < 0.0f) balanceR = 1.0f + panNorm;
        else if (panNorm > 0.0f) balanceL = 1.0f - panNorm;
    }
    const float voiceGain = gain_ * channelGain * layerGain_ * slotGain_;
    const bool applyWidth = stereo && std::fabs(width_ - 1.0f) > 0.0001f;
    const bool ampLfoActive =
        region_->ampLfoFrequency > 0.0f && std::fabs(ampLfoDepthDb_) > 0.0f;
    const bool filterLfoActive =
        filterEnabled_ && region_->filterLfoFrequency > 0.0f &&
        std::fabs(filterLfoDepthCents_) > 0.0f;
    const bool crossfadeLoop = loopCrossfadeFrames_ > 0 && looping_;

    // Common case: a plain looped/one-shot sample with no LFOs, width,
    // mod-wheel vibrato, crossfade or fade. Filtered voices use the same
    // specialized sample readers and skip every other feature branch.
    const bool fastPath = !fadingOut_ && startDelayFrames_ <= 0 && !reverse_ &&
                          !ampLfoActive && !filterLfoActive && !pitchLfoActive &&
                          !crossfadeLoop && !applyWidth && clampedMod <= 0.0f;
    if (fastPath) {
        const int64_t limit = sample_->frames();
        const bool ampSustain = ampEnvelope_.sustaining();
        const bool filterSustain = filterEnabled_ && filterEnvelope_.sustaining();
        float envelopeGains[64];
        int envelopeIndex = 0;
        int envelopeCount = 0;
        auto nextAmp = [&](float& value) {
            if (envelopeIndex >= envelopeCount) {
                envelopeCount = ampEnvelope_.fill(envelopeGains, 64);
                envelopeIndex = 0;
                if (envelopeCount <= 0) return false;
            }
            value = envelopeGains[envelopeIndex++];
            return true;
        };
        auto renderFast = [&](auto&& readFrame) {
            auto readAt = [&](double position, float& outL, float& outR) {
                if (position <= 0.0) {
                    readFrame(0, outL, outR);
                    return;
                }
                if (position >= static_cast<double>(limit - 1)) {
                    readFrame(limit - 1, outL, outR);
                    return;
                }
                const auto i0 = static_cast<int64_t>(position);
                const float fraction = static_cast<float>(position - static_cast<double>(i0));
                float l0, r0, l1, r1;
                readFrame(i0, l0, r0);
                readFrame(i0 + 1, l1, r1);
                outL = l0 + (l1 - l0) * fraction;
                outR = r0 + (r1 - r0) * fraction;
            };
            auto prepareFilter = [&]() {
                if (!filterEnabled_) return;
                if (!filterSustain) filterEnvelope_.next();
                if (--filterCounter_ <= 0) {
                    updateFilter(outputSampleRate_);
                    filterCounter_ = 31;
                }
            };
            auto applyFilter = [&](float& left, float& right) {
                if (!filterEnabled_) return;
                if (stereo) {
                    filterLeft_.processPair(filterRight_, left, right);
                } else {
                    left = filterLeft_.process(left);
                }
            };
            if (looping_) {
                const int64_t loopLength = loopEnd_ - loopStart_;
                for (int i = 0; i < frames; ++i) {
                    if (!active_) break;
                    while (position_ >= static_cast<double>(loopEnd_)) {
                        position_ -= static_cast<double>(loopLength);
                    }
                    float amp;
                    if (ampSustain) {
                        amp = ampEnvelope_.level();
                    } else if (!nextAmp(amp)) {
                        active_ = false;
                        break;
                    }
                    prepareFilter();
                    float sampleLeft, sampleRight;
                    readAt(position_, sampleLeft, sampleRight);
                    applyFilter(sampleLeft, sampleRight);
                    declickGain_ = std::min(1.0f, declickGain_ + declickStep_);
                    const float outGain = amp * voiceGain * declickGain_;
                    if (stereo) {
                        interleavedStereo[i * 2] +=
                            sampleLeft * outGain * balanceL * channelPanL;
                        interleavedStereo[i * 2 + 1] +=
                            sampleRight * outGain * balanceR * channelPanR;
                    } else {
                        interleavedStereo[i * 2] +=
                            sampleLeft * outGain * leftGain_ * channelPanL;
                        interleavedStereo[i * 2 + 1] +=
                            sampleLeft * outGain * rightGain_ * channelPanR;
                    }
                    position_ += increment_;
                }
            } else {
                for (int i = 0; i < frames; ++i) {
                    if (!active_) break;
                    if (position_ >= static_cast<double>(endFrame_)) {
                        active_ = false;
                        break;
                    }
                    float amp;
                    if (ampSustain) {
                        amp = ampEnvelope_.level();
                    } else if (!nextAmp(amp)) {
                        active_ = false;
                        break;
                    }
                    prepareFilter();
                    float sampleLeft, sampleRight;
                    readAt(position_, sampleLeft, sampleRight);
                    applyFilter(sampleLeft, sampleRight);
                    declickGain_ = std::min(1.0f, declickGain_ + declickStep_);
                    const float outGain = amp * voiceGain * declickGain_;
                    if (stereo) {
                        interleavedStereo[i * 2] +=
                            sampleLeft * outGain * balanceL * channelPanL;
                        interleavedStereo[i * 2 + 1] +=
                            sampleRight * outGain * balanceR * channelPanR;
                    } else {
                        interleavedStereo[i * 2] +=
                            sampleLeft * outGain * leftGain_ * channelPanL;
                        interleavedStereo[i * 2 + 1] +=
                            sampleLeft * outGain * rightGain_ * channelPanR;
                    }
                    position_ += increment_;
                }
            }
        };
        switch (sample_->storageKind()) {
            case Sample::StorageKind::Pcm16:
                renderFast([&](int64_t frame, float& l, float& r) {
                    sample_->readPcm16FrameUnchecked(frame, l, r);
                });
                break;
            case Sample::StorageKind::Pcm24:
                renderFast([&](int64_t frame, float& l, float& r) {
                    sample_->readPcm24FrameUnchecked(frame, l, r);
                });
                break;
            case Sample::StorageKind::Owned:
                renderFast([&](int64_t frame, float& l, float& r) {
                    sample_->readOwnedFrameUnchecked(frame, l, r);
                });
                break;
            case Sample::StorageKind::Generic:
                renderFast([&](int64_t frame, float& l, float& r) {
                    sample_->readGenericFrameUnchecked(frame, l, r);
                });
                break;
        }
        if (active_) {
            storeStreamHint();
        } else {
            clearStreamHint();
        }
        return;
    }

    for (int i = 0; i < frames; ++i) {
        if (!active_) break;

        if (fadingOut_) {
            fadeGain_ -= fadeStep_;
            if (fadeGain_ <= 0.0f) {
                fadeGain_ = 0.0f;
                active_ = false;
                break;
            }
        }

        // SFZ delay: keep the sample position and envelopes frozen during the
        // pre-delay so the note starts exactly after the requested time.
        if (startDelayFrames_ > 0) {
            --startDelayFrames_;
            continue;
        }

        if (reverse_) {
            if (position_ < static_cast<double>(startFrame_)) {
                active_ = false;
                break;
            }
        } else if (looping_ && loopEnd_ > loopStart_ + 1) {
            const int64_t loopLength = loopEnd_ - loopStart_;
            while (position_ >= static_cast<double>(loopEnd_)) {
                position_ -= static_cast<double>(loopLength);
            }
        } else if (position_ >= static_cast<double>(endFrame_)) {
            active_ = false;
            break;
        }

        const float amp = ampEnvelope_.next();
        if (filterEnabled_) filterEnvelope_.next();
        if (!ampEnvelope_.active()) {
            active_ = false;
            break;
        }
        if (filterLfoActive) {
            filterLfoPhase_ += filterLfoIncrement_;
            if (filterLfoPhase_ >= kTwoPiF) filterLfoPhase_ -= kTwoPiF;
        }
        if (filterEnabled_ && --filterCounter_ <= 0) {
            updateFilter(outputSampleRate_);
            filterCounter_ = 31;
        }

        float sampleLeft, sampleRight;
        readInterpolatedPairFast(*sample_, position_, sampleLeft, sampleRight);
        if (crossfadeLoop &&
            position_ >= static_cast<double>(loopEnd_ - loopCrossfadeFrames_)) {
            const int64_t fadeFrames = loopCrossfadeFrames_;
            const double fadePosition =
                position_ - static_cast<double>(loopEnd_ - fadeFrames);
            // Blend the end of the loop with the material just before the
            // loop start, so the last frame before wrapping matches the first
            // frame after wrapping.
            const double alternatePosition =
                std::max(0.0, position_ - static_cast<double>(loopEnd_ - loopStart_));
            float altLeft, altRight;
            readInterpolatedPairFast(*sample_, alternatePosition, altLeft, altRight);
            float t = static_cast<float>(fadePosition / static_cast<double>(fadeFrames));
            t = clampf(t, 0.0f, 1.0f);
            t = 0.5f - 0.5f * std::cos(kPi * t);
            sampleLeft += (altLeft - sampleLeft) * t;
            sampleRight += (altRight - sampleRight) * t;
        }
        if (filterEnabled_) {
            if (stereo) {
                filterLeft_.processPair(filterRight_, sampleLeft, sampleRight);
            } else {
                sampleLeft = filterLeft_.process(sampleLeft);
            }
        }
        if (applyWidth) {
            const float mid = (sampleLeft + sampleRight) * 0.5f;
            const float side = (sampleLeft - sampleRight) * 0.5f * width_;
            sampleLeft = mid + side;
            sampleRight = mid - side;
        }

        float ampLfoGain = 1.0f;
        if (ampLfoActive) {
            const float lfo = lfoSin(ampLfoPhase_);
            ampLfoGain = (ampLfoMinGain_ +
                          (ampLfoMaxGain_ - ampLfoMinGain_) * (lfo * 0.5f + 0.5f)) /
                         ampLfoCenterGain_;
            ampLfoPhase_ += ampLfoIncrement_;
            if (ampLfoPhase_ >= kTwoPiF) ampLfoPhase_ -= kTwoPiF;
        }

        declickGain_ = std::min(1.0f, declickGain_ + declickStep_);
        const float outGain = amp * voiceGain * declickGain_ * fadeGain_ * ampLfoGain;
        if (stereo) {
            interleavedStereo[i * 2] += sampleLeft * outGain * balanceL * channelPanL;
            interleavedStereo[i * 2 + 1] += sampleRight * outGain * balanceR * channelPanR;
        } else {
            interleavedStereo[i * 2] += sampleLeft * outGain * leftGain_ * channelPanL;
            interleavedStereo[i * 2 + 1] += sampleLeft * outGain * rightGain_ * channelPanR;
        }

        position_ += increment_;
        if (clampedMod > 0.0f) {
            vibratoPhase_ += static_cast<float>(vibratoIncrement_);
            if (vibratoPhase_ >= kTwoPiF) vibratoPhase_ -= kTwoPiF;
        }
    }
    if (active_) {
        storeStreamHint();
    } else {
        clearStreamHint();
    }
}

void Voice::release(bool fast) {
    if (!active_) return;
    held_ = false;
    sustained_ = false;
    if (ignoreNoteOff_) return;
    if (region_ != nullptr && region_->loopMode == LoopMode::Sustain) {
        looping_ = false;
    }
    if (fast) {
        ampEnvelope_.forceRelease(0.008f);
        filterEnvelope_.forceRelease(0.008f);
    } else {
        ampEnvelope_.noteOff();
        filterEnvelope_.noteOff();
    }
}

void Voice::keyReleased(bool sustainPedal) {
    if (!active_) return;
    held_ = false;
    if (ignoreNoteOff_) return;
    if (sustainPedal) {
        sustained_ = true;
        return;
    }
    sustained_ = false;
    if (region_ != nullptr && region_->loopMode == LoopMode::Sustain) {
        looping_ = false;
    }
    ampEnvelope_.noteOff();
    filterEnvelope_.noteOff();
}

void Voice::releaseSustain() {
    if (sustained_ && !held_) {
        release(false);
    }
}

void Voice::choke() {
    if (!active_) return;
    held_ = false;
    sustained_ = false;
    looping_ = false;
    ignoreNoteOff_ = false;
    ampEnvelope_.forceRelease(0.006f);
    filterEnvelope_.forceRelease(0.006f);
}

void Voice::steal() {
    if (!active_ || fadingOut_) return;
    fadingOut_ = true;
    held_ = false;
    sustained_ = false;
    fadeGain_ = 1.0f;
    // 4 ms is short enough to feel immediate but long enough to remove the
    // step discontinuity that produced an audible click.
    fadeStep_ = static_cast<float>(1.0 / std::max(1.0, outputSampleRate_ * 0.004));
}

void Voice::kill() {
    active_ = false;
    held_ = false;
    sustained_ = false;
    fadingOut_ = false;
    fadeGain_ = 0.0f;
    ampEnvelope_.forceRelease(0.001f);
    clearStreamHint();
}

} // namespace sfz

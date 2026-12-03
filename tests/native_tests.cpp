#include "audio_config.h"
#include "common.h"
#include "effects.h"
#include "envelope.h"
#include "recorder.h"
#include "sf2_modulation.h"
#include "sfz.h"

#include <array>
#include <cassert>
#include <cmath>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <utility>
#include <vector>

namespace {

void testBufferMath() {
    using sfz::computeBufferTarget;
    assert(computeBufferTarget(0, 96, 9600) == 192);
    assert(computeBufferTarget(-1, 96, 9600) == 96);
    assert(computeBufferTarget(64, 192, 9600) == 192);
    assert(computeBufferTarget(256, 96, 9600) == 256);
    assert(computeBufferTarget(4096, 96, 512) == 512);
    assert(computeBufferTarget(0, 32, 9600) == 64);
    assert(computeBufferTarget(0, 0, 9600) == 0);
    std::cout << "buffer math: ok\n";
}

void testDynamicsProcessor() {
    constexpr int sampleRate = 48000;
    constexpr int frames = sampleRate;
    std::vector<float> buffer(static_cast<size_t>(frames) * 2);

    auto fill = [&](float amplitude) {
        for (int i = 0; i < frames; ++i) {
            const float sample =
                amplitude * std::sin(2.0f * sfz::kPi * 220.0f * static_cast<float>(i) /
                                     static_cast<float>(sampleRate));
            buffer[static_cast<size_t>(i) * 2] = sample;
            buffer[static_cast<size_t>(i) * 2 + 1] = sample;
        }
    };
    auto processBlocks = [&](sfz::EffectsProcessor& effects) {
        constexpr int block = 256;
        for (int offset = 0; offset < frames; offset += block) {
            const int count = std::min(block, frames - offset);
            effects.process(buffer.data() + static_cast<size_t>(offset) * 2, count, 1.0f);
        }
    };
    auto lastQuarterPeak = [&]() {
        float peak = 0.0f;
        for (int i = frames * 3 / 4; i < frames; ++i) {
            peak = std::max(peak, std::fabs(buffer[static_cast<size_t>(i) * 2]));
            peak = std::max(peak, std::fabs(buffer[static_cast<size_t>(i) * 2 + 1]));
        }
        return peak;
    };

    sfz::EffectsProcessor compressor;
    compressor.prepare(sampleRate);
    compressor.setParam("reverbEnabled", 0.0f);
    compressor.setParam("compressorEnabled", 1.0f);
    compressor.setParam("compressorThresholdDb", -30.0f);
    compressor.setParam("compressorRatio", 10.0f);
    compressor.setParam("compressorAttackMs", 1.0f);
    compressor.setParam("compressorReleaseMs", 30.0f);
    compressor.setParam("compressorMakeupDb", 0.0f);
    compressor.setParam("limiterEnabled", 0.0f);
    fill(0.8f);
    processBlocks(compressor);
    const float compressedPeak = lastQuarterPeak();
    assert(std::isfinite(compressedPeak));
    assert(compressedPeak < 0.15f);

    sfz::EffectsProcessor limiter;
    limiter.prepare(sampleRate);
    limiter.setParam("reverbEnabled", 0.0f);
    limiter.setParam("compressorEnabled", 0.0f);
    limiter.setParam("limiterEnabled", 1.0f);
    limiter.setParam("limiterCeilingDb", -6.0f);
    limiter.setParam("limiterReleaseMs", 50.0f);
    fill(1.5f);
    processBlocks(limiter);
    const float limitedPeak = lastQuarterPeak();
    assert(std::isfinite(limitedPeak));
    assert(limitedPeak < 0.51f);

    sfz::EffectsProcessor lookaheadLimiter;
    lookaheadLimiter.prepare(sampleRate);
    lookaheadLimiter.setParam("reverbEnabled", 0.0f);
    lookaheadLimiter.setParam("compressorEnabled", 0.0f);
    lookaheadLimiter.setParam("limiterEnabled", 1.0f);
    lookaheadLimiter.setParam("limiterCeilingDb", -6.0f);
    lookaheadLimiter.setParam("limiterReleaseMs", 50.0f);
    lookaheadLimiter.setParam("limiterLookaheadMs", 2.0f);
    fill(1.5f);
    processBlocks(lookaheadLimiter);
    const float lookaheadPeak = lastQuarterPeak();
    assert(std::isfinite(lookaheadPeak));
    assert(lookaheadPeak < 0.51f);

    std::cout << "dynamics processor: ok\n";
}

void testSfzOpcodes() {
    const auto dir = std::filesystem::temp_directory_path() / "sfz-player-native-test";
    std::filesystem::create_directories(dir);
    const auto sfzPath = dir / "test.sfz";
    {
        std::ofstream out(sfzPath);
        out << "<control> default_path=.\n"
            << "<region> sample=missing.wav key=60 "
            << "fil_type=hpf_2p cutoff=1200 loop_mode=loop_continuous "
            << "loop_start=10 loop_end=100 loop_crossfade=0.1 "
            << "amplfo_freq=2.5 amplfo_depth=3 "
            << "fillfo_freq=1.5 fillfo_depth=200 "
            << "pitchlfo_freq=4 pitchlfo_depth=12\n";
    }
    const sfz::SfzInstrument instrument = sfz::parseSfz(sfzPath.string(), dir.string());
    assert(instrument.ok);
    assert(instrument.regions.size() == 1);
    const auto& region = instrument.regions.front();
    assert(region.filterType == 1);
    assert(region.cutoffHz > 1199.0f && region.cutoffHz < 1201.0f);
    assert(region.loopMode == sfz::LoopMode::Continuous);
    assert(region.loopCrossfadeSeconds > 0.09f && region.loopCrossfadeSeconds < 0.11f);
    assert(region.ampLfoFrequency > 2.4f && region.ampLfoFrequency < 2.6f);
    assert(region.ampLfoDepthDb > 2.9f && region.ampLfoDepthDb < 3.1f);
    assert(region.filterLfoDepthCents > 199.0f && region.filterLfoDepthCents < 201.0f);
    assert(region.pitchLfoFrequency > 3.9f && region.pitchLfoFrequency < 4.1f);
    assert(region.pitchLfoDepthCents > 11.9f && region.pitchLfoDepthCents < 12.1f);
    std::filesystem::remove_all(dir);
    std::cout << "SFZ parser opcodes: ok\n";
}

void testSf2ModulatorMath() {
    sfz::Sf2ModSourceState state;
    state.note = 60;
    state.velocity = 64;
    std::array<float, 128> cc{};
    cc[1] = 0.5f;
    state.cc = cc.data();
    sfz::RegionModulator velocityToAttenuation;
    velocityToAttenuation.source = 2; // note-on velocity
    velocityToAttenuation.destination = 48;
    velocityToAttenuation.amount = 960;
    const float value = sfz::sf2ModulatorValue(velocityToAttenuation, state);
    assert(value > 470.0f && value < 490.0f); // 960 * 64/127

    sfz::RegionModulator ccAmount = velocityToAttenuation;
    ccAmount.amountSource = 0x81; // CC1
    const float scaled = sfz::sf2ModulatorValue(ccAmount, state);
    assert(scaled > 235.0f && scaled < 245.0f); // value * 0.5

    sfz::RegionModulator decreasingVelocity;
    decreasingVelocity.source = 2 | (1 << 8); // negative unipolar
    decreasingVelocity.destination = 8;
    decreasingVelocity.amount = -2400;
    const float decreased = sfz::sf2ModulatorValue(decreasingVelocity, state);
    assert(decreased < -1100.0f && decreased > -1200.0f);

    std::cout << "SF2 modulator math: ok\n";
}

void testLoFiProcessor() {
    constexpr int sampleRate = 48000;
    constexpr int frames = 4096;
    std::vector<float> buffer(static_cast<size_t>(frames) * 2);
    for (int i = 0; i < frames; ++i) {
        const float sample = 0.8f * std::sin(
            2.0f * sfz::kPi * 440.0f * static_cast<float>(i) /
            static_cast<float>(sampleRate));
        buffer[static_cast<size_t>(i) * 2] = sample;
        buffer[static_cast<size_t>(i) * 2 + 1] = sample;
    }
    sfz::EffectsProcessor effects;
    effects.prepare(sampleRate);
    effects.setParam("reverbEnabled", 0.0f);
    effects.setParam("compressorEnabled", 0.0f);
    effects.setParam("limiterEnabled", 0.0f);
    effects.setParam("lofiEnabled", 1.0f);
    effects.setParam("lofiBits", 4.0f);
    effects.setParam("lofiRate", 0.1f);
    effects.setParam("lofiMix", 1.0f);
    for (int offset = 0; offset < frames; offset += 256) {
        effects.process(buffer.data() + static_cast<size_t>(offset) * 2,
                        std::min(256, frames - offset), 1.0f);
    }
    float peak = 0.0f;
    for (float sample : buffer) {
        assert(std::isfinite(sample));
        peak = std::max(peak, std::fabs(sample));
    }
    assert(peak <= 0.95f);
    std::cout << "Lo-Fi processor: ok\n";
}

void testRecorderFormats() {
    constexpr int sampleRate = 48000;
    constexpr int frames = sampleRate;
    std::vector<float> audio(static_cast<size_t>(frames) * 2);
    for (int i = 0; i < frames; ++i) {
        const float sample = 0.25f * std::sin(
            2.0f * sfz::kPi * 440.0f * static_cast<float>(i) /
            static_cast<float>(sampleRate));
        audio[static_cast<size_t>(i) * 2] = sample;
        audio[static_cast<size_t>(i) * 2 + 1] = sample;
    }
    const auto dir = std::filesystem::temp_directory_path() / "sfz-player-recorder-test";
    std::filesystem::create_directories(dir);
    const std::pair<sfz::RecordingFormat, const char*> formats[] = {
        {sfz::RecordingFormat::Flac, "test.flac"},
        {sfz::RecordingFormat::OggVorbis, "test.ogg"}
    };
    for (const auto& [format, name] : formats) {
        const auto path = dir / name;
        sfz::AudioRecorder recorder;
        std::string error;
        assert(recorder.start(path.string(), sampleRate, format, error));
        for (int offset = 0; offset < frames; offset += 512) {
            recorder.capture(audio.data() + static_cast<size_t>(offset) * 2,
                             std::min(512, frames - offset));
        }
        recorder.stop();
        assert(recorder.lastFrames() == frames);
        std::ifstream in(path, std::ios::binary);
        assert(in.good());
        char magic[4]{};
        in.read(magic, 4);
        const bool flac = format == sfz::RecordingFormat::Flac;
        assert(std::memcmp(magic, flac ? "fLaC" : "OggS", 4) == 0);
        in.seekg(0, std::ios::end);
        assert(in.tellg() > 1000);
        in.close();
    }
    std::filesystem::remove_all(dir);
    std::cout << "recorder FLAC/OGG: ok\n";
}

void testEnvelopeFillMatchesNext() {
    sfz::EnvelopeSpec spec;
    spec.delay = 0.004f;
    spec.attack = 0.01f;
    spec.hold = 0.003f;
    spec.decay = 0.02f;
    spec.sustain = 0.55f;
    spec.release = 0.03f;
    sfz::AdsrEnvelope scalar;
    sfz::AdsrEnvelope block;
    scalar.configure(spec, 48000.0);
    block.configure(spec, 48000.0);
    scalar.noteOn();
    block.noteOn();
    int processed = 0;
    bool released = false;
    while (processed < 4000) {
        const int chunk = std::min(37, 4000 - processed);
        float gains[37]{};
        const int count = block.fill(gains, chunk);
        for (int i = 0; i < count; ++i) {
            assert(std::fabs(scalar.next() - gains[i]) < 1.0e-5f);
        }
        processed += count;
        if (!released && processed >= 400) {
            scalar.noteOff();
            block.noteOff();
            released = true;
        }
        if (count < chunk) break;
    }
    assert(!scalar.active());
    assert(!block.active());
    std::cout << "envelope block fill: ok\n";
}

void testSfzMalformedInput() {
    const auto dir = std::filesystem::temp_directory_path() / "sfz-player-malformed-test";
    std::filesystem::create_directories(dir);
    const auto sfzPath = dir / "malformed.sfz";
    {
        std::ofstream out(sfzPath, std::ios::binary);
        for (int i = 0; i < 4096; ++i) {
            out.put(static_cast<char>((i * 37 + 11) & 0xff));
        }
    }
    const sfz::SfzInstrument instrument = sfz::parseSfz(sfzPath.string(), dir.string());
    assert(!instrument.ok || instrument.regions.empty());
    std::filesystem::remove_all(dir);
    std::cout << "SFZ malformed input: ok\n";
}

} // namespace

int main() {
    testBufferMath();
    testDynamicsProcessor();
    testLoFiProcessor();
    testEnvelopeFillMatchesNext();
    testSf2ModulatorMath();
    testRecorderFormats();
    testSfzOpcodes();
    testSfzMalformedInput();
    std::cout << "native tests: all ok\n";
    return 0;
}

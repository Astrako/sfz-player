#include "audio_config.h"
#include "common.h"
#include "effects.h"
#include "sfz.h"

#include <cassert>
#include <cmath>
#include <filesystem>
#include <fstream>
#include <iostream>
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
    testSfzOpcodes();
    testSfzMalformedInput();
    std::cout << "native tests: all ok\n";
    return 0;
}

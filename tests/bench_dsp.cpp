// Small host-side benchmark for the native DSP stages. It is intentionally
// dependency-free so CI can run it on every push without an Android device.
#include "effects.h"
#include "sample.h"
#include "voice.h"

#include <algorithm>
#include <array>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <vector>

namespace {

using Clock = std::chrono::steady_clock;

double elapsedSeconds(Clock::time_point start, Clock::time_point end) {
    return std::chrono::duration<double>(end - start).count();
}

void report(const char* name, int64_t frames, int blocks, double seconds) {
    const double blockMicros =
        seconds > 0.0 ? seconds * 1.0e6 / static_cast<double>(blocks) : 0.0;
    const double realtime = seconds > 0.0
                                ? static_cast<double>(frames) / 48000.0 / seconds
                                : 0.0;
    std::printf("%-24s %8.2f us/block  %8.1fx realtime\n", name, blockMicros,
                realtime);
}

void benchmarkEffects() {
    constexpr int kFrames = 512;
    constexpr int kBlocks = 4000;
    sfz::EffectsProcessor effects;
    effects.prepare(48000.0);
    effects.setParam("filterEnabled", 1.0f);
    effects.setParam("driveEnabled", 1.0f);
    effects.setParam("lofiEnabled", 1.0f);
    effects.setParam("phaserEnabled", 1.0f);
    effects.setParam("tremoloEnabled", 1.0f);
    effects.setParam("chorusEnabled", 1.0f);
    effects.setParam("delayEnabled", 1.0f);
    effects.setParam("reverbEnabled", 1.0f);
    effects.setParam("eqEnabled", 1.0f);
    effects.setParam("compressorEnabled", 1.0f);
    effects.setParam("limiterEnabled", 1.0f);
    std::vector<float> buffer(static_cast<size_t>(kFrames) * 2);
    for (int i = 0; i < kFrames; ++i) {
        const float sample = 0.25f * std::sin(
            2.0f * sfz::kPi * 220.0f * static_cast<float>(i) / 48000.0f);
        buffer[static_cast<size_t>(i) * 2] = sample;
        buffer[static_cast<size_t>(i) * 2 + 1] = sample;
    }
    auto start = Clock::now();
    for (int block = 0; block < kBlocks; ++block) {
        effects.process(buffer.data(), kFrames, 0.8f);
    }
    auto end = Clock::now();
    report("effects (all on)", static_cast<int64_t>(kFrames) * kBlocks, kBlocks,
           elapsedSeconds(start, end));
}

void benchmarkVoices(bool useFilter) {
    constexpr int kSampleRate = 48000;
    constexpr int kFrames = 512;
    constexpr int kBlocks = 1500;
    constexpr int kVoices = 64;
    const int64_t sampleFrames = kSampleRate * 2;
    std::vector<int16_t> pcm(static_cast<size_t>(sampleFrames) * 2);
    for (int64_t i = 0; i < sampleFrames; ++i) {
        const float value = 0.5f * std::sin(
            2.0f * sfz::kPi * 220.0f * static_cast<float>(i) / kSampleRate);
        const auto sample = static_cast<int16_t>(value * 32767.0f);
        pcm[static_cast<size_t>(i) * 2] = sample;
        pcm[static_cast<size_t>(i) * 2 + 1] = sample;
    }
    auto sample = sfz::Sample::fromPcm16(
        pcm.data(), sampleFrames, 2, kSampleRate, "bench", 64ull * 1024ull * 1024ull);
    if (!sample) {
        std::printf("voices                   skipped (sample creation failed)\n");
        return;
    }

    sfz::Region region;
    region.loopMode = sfz::LoopMode::Continuous;
    region.loopStart = 0;
    region.loopEnd = sampleFrames - 1;
    region.cutoffHz = useFilter ? 9000.0f : 0.0f;
    region.resonanceDb = 2.0f;
    region.gainLinear = 0.12f;

    std::vector<sfz::Voice> voices(kVoices);
    sfz::Sf2ModSourceState modState;
    std::array<float, 128> cc{};
    cc[1] = 0.35f;
    cc[7] = 1.0f;
    cc[11] = 1.0f;
    modState.cc = cc.data();
    modState.revision = 1;
    for (int i = 0; i < kVoices; ++i) {
        voices[static_cast<size_t>(i)].start(
            &region, sample.get(), nullptr, i & 1, 36 + (i % 48), 100, 0,
            kSampleRate, true, static_cast<uint64_t>(i) + 1, 1.0f, 0, modState);
    }

    std::vector<float> output(static_cast<size_t>(kFrames) * 2);
    auto start = Clock::now();
    for (int block = 0; block < kBlocks; ++block) {
        std::fill(output.begin(), output.end(), 0.0f);
        for (auto& voice : voices) {
            if (!voice.active()) continue;
            voice.renderAdd(output.data(), kFrames, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f,
                            0.0f, 1.0f, 0, modState);
        }
    }
    auto end = Clock::now();
    report(useFilter ? "64 voices + filter" : "64 voices fast path",
           static_cast<int64_t>(kFrames) * kBlocks, kBlocks,
           elapsedSeconds(start, end));
}

} // namespace

int main() {
    sfz::Voice::initializeLfo();
    benchmarkEffects();
    benchmarkVoices(false);
    benchmarkVoices(true);
    return 0;
}

#include "audio_config.h"
#include "sfz.h"

#include <cassert>
#include <filesystem>
#include <fstream>
#include <iostream>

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

} // namespace

int main() {
    testBufferMath();
    testSfzOpcodes();
    std::cout << "native tests: all ok\n";
    return 0;
}

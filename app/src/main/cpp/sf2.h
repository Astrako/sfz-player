#pragma once

#include "sample.h"
#include "sfz.h"

#include <memory>
#include <string>
#include <vector>

namespace sfz {

struct Sf2PresetInfo {
    std::string name;
    int bank = 0;
    int program = 0;
};

struct Sf2LoadResult {
    bool ok = false;
    std::string error;
    std::string displayName;
    std::vector<Region> regions;
    std::vector<std::shared_ptr<Sample>> samples;
    std::vector<Sf2PresetInfo> presets;
    std::vector<std::string> warnings;
    int selectedPreset = -1;
};

// Loads a SoundFont2 file. When presetIndex is negative the first preset that
// yields at least one playable region is selected. Embedded 16-bit samples are
// read directly from the font mapping, so no decoded-size limit is needed.
Sf2LoadResult loadSf2(const std::string& path, int presetIndex);

// Drops parsed-font metadata while active instruments keep their own sample
// views and mapping owners alive.
void clearSf2Cache();

} // namespace sfz

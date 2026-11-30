#include "sf2.h"

#include "path_utils.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <fcntl.h>
#include <functional>
#include <limits>
#include <map>
#include <memory>
#include <mutex>
#include <sys/mman.h>
#include <sys/stat.h>
#include <tuple>
#include <unistd.h>
#include <unordered_map>
#include <utility>
#include <vector>

namespace sfz {

namespace {

// RIFF sizes are 32-bit, so a font cannot exceed 4 GiB. Keep a generous
// region guard only to protect against malformed files; it is far above what
// real-world fonts use.
constexpr size_t kMaxRegionsPerLoad = 1000000;

struct MappingDeleter {
    size_t size = 0;
    void operator()(const uint8_t* data) const noexcept {
        if (data != nullptr && size > 0) {
            ::munmap(const_cast<uint8_t*>(data), size);
        }
    }
};

uint16_t readU16LE(const uint8_t* p) {
    return static_cast<uint16_t>(p[0] | (p[1] << 8));
}
int16_t readS16LE(const uint8_t* p) {
    return static_cast<int16_t>(readU16LE(p));
}
uint32_t readU32LE(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) | (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) | (static_cast<uint32_t>(p[3]) << 24);
}

std::string fixedName(const uint8_t* p, size_t length) {
    size_t n = 0;
    while (n < length && p[n] != 0) ++n;
    std::string name(reinterpret_cast<const char*>(p), n);
    while (!name.empty() && (name.back() == ' ' || name.back() == '\t')) name.pop_back();
    return name;
}

struct Chunk {
    const uint8_t* data = nullptr;
    uint32_t size = 0;
    explicit operator bool() const { return data != nullptr; }
};

bool findChunk(const uint8_t* data, uint32_t size, const char* id, Chunk& out) {
    uint32_t pos = 0;
    while (pos + 8 <= size) {
        const uint8_t* chunk = data + pos;
        uint32_t chunkSize = readU32LE(chunk + 4);
        const uint32_t body = pos + 8;
        const uint32_t available = std::min<uint32_t>(chunkSize, size - body);
        if (std::memcmp(chunk, id, 4) == 0) {
            out.data = data + body;
            out.size = available;
            return true;
        }
        const uint64_t next = static_cast<uint64_t>(body) + chunkSize + (chunkSize & 1u);
        if (next <= pos || next > size) break;
        pos = static_cast<uint32_t>(next);
    }
    return false;
}

bool findList(const uint8_t* data, uint32_t size, const char* type, Chunk& out) {
    uint32_t pos = 0;
    while (pos + 8 <= size) {
        const uint8_t* chunk = data + pos;
        uint32_t chunkSize = readU32LE(chunk + 4);
        const uint32_t body = pos + 8;
        const uint32_t available = std::min<uint32_t>(chunkSize, size - body);
        if (std::memcmp(chunk, "LIST", 4) == 0 && available >= 4 &&
            std::memcmp(data + body, type, 4) == 0) {
            out.data = data + body + 4;
            out.size = available - 4;
            return true;
        }
        const uint64_t next = static_cast<uint64_t>(body) + chunkSize + (chunkSize & 1u);
        if (next <= pos || next > size) break;
        pos = static_cast<uint32_t>(next);
    }
    return false;
}

struct PresetHeader {
    std::string name;
    int program = 0;
    int bank = 0;
    int bagIndex = 0;
};

struct InstrumentHeader {
    std::string name;
    int bagIndex = 0;
};

struct SampleHeader {
    std::string name;
    uint32_t start = 0;
    uint32_t end = 0;
    uint32_t startLoop = 0;
    uint32_t endLoop = 0;
    uint32_t sampleRate = 44100;
    int originalPitch = 60;
    int pitchCorrection = 0;
    int sampleLink = 0;
    int sampleType = 1;
};

struct Bag {
    int genIndex = 0;
    int modIndex = 0;
};

struct RawZone {
    std::unordered_map<int, int> generators;
    std::vector<RegionModulator> modulators;
    bool hasKeyRange = false;
    int keyLow = 0;
    int keyHigh = 127;
    bool hasVelocityRange = false;
    int velocityLow = 0;
    int velocityHigh = 127;
    bool hasInstrument = false;
    int instrument = -1;
    bool hasSample = false;
    int sampleId = -1;

    int value(int op, int fallback) const {
        const auto it = generators.find(op);
        return it == generators.end() ? fallback : it->second;
    }
    bool contains(int op) const { return generators.find(op) != generators.end(); }
};

struct RangeValues {
    int keyLow = 0;
    int keyHigh = 127;
    int velocityLow = 0;
    int velocityHigh = 127;

    void intersectKey(const RawZone& zone) {
        if (!zone.hasKeyRange) return;
        keyLow = std::max(keyLow, zone.keyLow);
        keyHigh = std::min(keyHigh, zone.keyHigh);
    }
    void intersectVelocity(const RawZone& zone) {
        if (!zone.hasVelocityRange) return;
        velocityLow = std::max(velocityLow, zone.velocityLow);
        velocityHigh = std::min(velocityHigh, zone.velocityHigh);
    }
};

std::vector<RegionModulator> parseModulators(const uint8_t* modulators, int modulatorCount,
                                             int begin, int end) {
    std::vector<RegionModulator> result;
    if (modulators == nullptr || modulatorCount <= 0) return result;
    begin = clampi(begin, 0, modulatorCount);
    end = clampi(end, begin, modulatorCount);
    for (int i = begin; i < end; ++i) {
        const uint8_t* record = modulators + static_cast<size_t>(i) * 10;
        RegionModulator modulator;
        modulator.source = readU16LE(record);
        modulator.destination = readU16LE(record + 2);
        modulator.amount = readS16LE(record + 4);
        modulator.amountSource = readU16LE(record + 6);
        modulator.transform = readU16LE(record + 8);
        if (modulator.source != 0 || modulator.destination != 0 ||
            modulator.amount != 0 || modulator.amountSource != 0) {
            result.push_back(modulator);
        }
    }
    return result;
}

RawZone parseZone(const uint8_t* generators, int generatorCount, int begin, int end,
                  const uint8_t* modulators, int modulatorCount, int modBegin, int modEnd) {
    RawZone zone;
    zone.modulators = parseModulators(modulators, modulatorCount, modBegin, modEnd);
    begin = clampi(begin, 0, generatorCount);
    end = clampi(end, begin, generatorCount);
    for (int i = begin; i < end; ++i) {
        const uint8_t* record = generators + static_cast<size_t>(i) * 4;
        const int op = readU16LE(record);
        const uint16_t raw = readU16LE(record + 2);
        if (op == 43) {
            zone.hasKeyRange = true;
            zone.keyLow = clampi(raw & 0x7F, 0, 127);
            zone.keyHigh = clampi((raw >> 8) & 0x7F, 0, 127);
            if (zone.keyLow > zone.keyHigh) std::swap(zone.keyLow, zone.keyHigh);
        } else if (op == 44) {
            zone.hasVelocityRange = true;
            zone.velocityLow = clampi(raw & 0x7F, 0, 127);
            zone.velocityHigh = clampi((raw >> 8) & 0x7F, 0, 127);
            if (zone.velocityLow > zone.velocityHigh) {
                std::swap(zone.velocityLow, zone.velocityHigh);
            }
        } else {
            zone.generators[op] = static_cast<int16_t>(raw);
            if (op == 41) {
                zone.hasInstrument = true;
                zone.instrument = raw;
            } else if (op == 53) {
                zone.hasSample = true;
                zone.sampleId = raw;
            }
        }
    }
    return zone;
}

bool isLeftSample(int type) {
    return (type & 0x0F) == 4 || (type & 0x0F) == 0x0C;
}
bool isRightSample(int type) {
    return (type & 0x0F) == 2 || (type & 0x0F) == 0x0A;
}
float timecentsToSeconds(int value) {
    if (value <= -12000) return 0.0f;
    const double seconds = std::pow(2.0, static_cast<double>(value) / 1200.0);
    return static_cast<float>(clampd(seconds, 0.0, 60.0));
}

float centibelsToGain(int value) {
    if (value <= 0) return 1.0f;
    return static_cast<float>(std::pow(10.0, -static_cast<double>(value) / 200.0));
}

float absoluteCentsToHz(int value) {
    return static_cast<float>(8.176 * std::pow(2.0, static_cast<double>(value) / 1200.0));
}

// SoundFont preset-level generators are offsets relative to the instrument
// value (or the generator's default when the instrument does not set it).
// Without the defaults, a preset offset such as initialFilterFc = -884 would
// be interpreted as an absolute 4.9 Hz cutoff instead of 13500 - 884 cents.
int defaultGeneratorValue(int op) {
    switch (op) {
        case 8:  // initialFilterFc
            return 13500;
        case 33: // delayVolEnv
        case 34: // attackVolEnv
        case 35: // holdVolEnv
        case 36: // decayVolEnv
        case 38: // releaseVolEnv
        case 25: // delayModEnv
        case 26: // attackModEnv
        case 27: // holdModEnv
        case 28: // decayModEnv
        case 30: // releaseModEnv
        case 21: // delayModLFO
        case 23: // delayVibLFO
            return -12000;
        case 56: // scaleTuning
            return 100;
        default:
            return 0;
    }
}

struct FontData {
    const uint8_t* smpl = nullptr;
    uint32_t smplSize = 0;
    const uint8_t* sm24 = nullptr;
    uint32_t sm24Size = 0;
    const uint8_t* phdr = nullptr;
    uint32_t phdrSize = 0;
    const uint8_t* pbag = nullptr;
    uint32_t pbagSize = 0;
    const uint8_t* pgen = nullptr;
    uint32_t pgenSize = 0;
    const uint8_t* pmod = nullptr;
    uint32_t pmodSize = 0;
    const uint8_t* inst = nullptr;
    uint32_t instSize = 0;
    const uint8_t* ibag = nullptr;
    uint32_t ibagSize = 0;
    const uint8_t* igen = nullptr;
    uint32_t igenSize = 0;
    const uint8_t* imod = nullptr;
    uint32_t imodSize = 0;
    const uint8_t* shdr = nullptr;
    uint32_t shdrSize = 0;
};

struct SampleSliceKey {
    int header = -1;
    int pairHeader = -1;
    int64_t start = 0;
    int64_t end = 0;
    int64_t rightFrames = 0;

    bool operator==(const SampleSliceKey& other) const {
        return header == other.header && pairHeader == other.pairHeader &&
               start == other.start && end == other.end &&
               rightFrames == other.rightFrames;
    }
};

struct SampleSliceKeyHash {
    size_t operator()(const SampleSliceKey& key) const noexcept {
        size_t hash = static_cast<size_t>(key.header);
        hash = hash * 1000003u + static_cast<size_t>(key.pairHeader);
        hash = hash * 1000003u + std::hash<int64_t>{}(key.start);
        hash = hash * 1000003u + std::hash<int64_t>{}(key.end);
        hash = hash * 1000003u + std::hash<int64_t>{}(key.rightFrames);
        return hash;
    }
};

class Sf2Loader {
public:
    // Opens and parses the RIFF tables once. The mapping stays alive in the
    // cache so subsequent preset changes can reuse the same sample views.
    bool open(const std::string& path) {
        result_ = Sf2LoadResult{};
        displayName_ = fileStem(path);
        result_.displayName = displayName_;
        presets_.clear();
        decoded_.clear();
        selectedPreset_ = -1;
        fontPath_ = path;
        int fd = ::open(path.c_str(), O_RDONLY | O_CLOEXEC);
        if (fd < 0) {
            result_.error = "cannot open " + path;
            return false;
        }
        struct stat st {};
        if (::fstat(fd, &st) != 0 || st.st_size < 12) {
            ::close(fd);
            result_.error = "cannot read " + path;
            return false;
        }
        const uint64_t fileBytes = static_cast<uint64_t>(st.st_size);
        // The RIFF container itself caps the size at 4 GiB. Do not impose a
        // smaller arbitrary limit: large orchestral fonts are common and are
        // sampled lazily through the mapping below.
        if (fileBytes > static_cast<uint64_t>(std::numeric_limits<uint32_t>::max())) {
            ::close(fd);
            result_.error = "SoundFont is too large";
            return false;
        }
        void* map = ::mmap(nullptr, static_cast<size_t>(fileBytes), PROT_READ, MAP_PRIVATE, fd, 0);
        ::close(fd);
        if (map == MAP_FAILED) {
            result_.error = "cannot map " + path;
            return false;
        }
        // The font is sampled lazily and the loader/prewarm path already warms
        // the pages that are actually needed. Asking the kernel to read ahead
        // the whole mapping here only delays the first visible load phase.
        fileSize_ = static_cast<size_t>(fileBytes);
        mapping_ = std::shared_ptr<const void>(
            static_cast<const uint8_t*>(map), MappingDeleter{fileSize_});
        file_ = static_cast<const uint8_t*>(mapping_.get());
        if (!parseFont()) {
            mapping_.reset();
            file_ = nullptr;
            fileSize_ = 0;
            return false;
        }
        return true;
    }

    // Builds one preset from the already parsed font. Region and sample lists
    // are rebuilt, but the underlying mapped sample views are reused.
    Sf2LoadResult build(int requestedPreset) {
        result_.ok = false;
        result_.error.clear();
        result_.regions.clear();
        result_.samples.clear();
        result_.warnings.clear();
        result_.displayName = displayName_;
        result_.presets = presets_;
        result_.selectedPreset = -1;
        selectedPreset_ = -1;
        if (requestedPreset == -2) {
            // Metadata-only request used by the preset picker.
            result_.ok = true;
            return std::move(result_);
        }
        const bool ok = buildInstrument(requestedPreset);
        if (!ok && result_.error.empty()) result_.error = "SoundFont has no playable presets";
        return std::move(result_);
    }

    Sf2LoadResult takeResult() { return std::move(result_); }

private:
    bool parseFont() {
        if (fileSize_ < 12 || std::memcmp(file_, "RIFF", 4) != 0 ||
            std::memcmp(file_ + 8, "sfbk", 4) != 0) {
            result_.error = "not a SoundFont2 (RIFF/sfbk) file";
            return false;
        }
        const uint64_t riffTotal = static_cast<uint64_t>(readU32LE(file_ + 4)) + 8ull;
        const uint64_t boundedTotal = std::min<uint64_t>(fileSize_, riffTotal);
        if (boundedTotal < 12 || boundedTotal > std::numeric_limits<uint32_t>::max()) {
            result_.error = "invalid RIFF header";
            return false;
        }
        const uint32_t total = static_cast<uint32_t>(boundedTotal);
        Chunk sdta;
        Chunk pdta;
        if (!findList(file_ + 12, total - 12, "sdta", sdta) ||
            !findList(file_ + 12, total - 12, "pdta", pdta)) {
            result_.error = "SoundFont is missing sdta/pdta chunks";
            return false;
        }
        Chunk smpl;
        if (!findChunk(sdta.data, sdta.size, "smpl", smpl) || smpl.size < 2) {
            result_.error = "SoundFont has no 16-bit sample data";
            return false;
        }
        font_.smpl = smpl.data;
        font_.smplSize = smpl.size & ~1u;
        Chunk sm24;
        if (findChunk(sdta.data, sdta.size, "sm24", sm24) && sm24.size >= 3) {
            font_.sm24 = sm24.data;
            font_.sm24Size = sm24.size;
        }
        if (!requireChunk(pdta, "phdr", font_.phdr, font_.phdrSize) ||
            !requireChunk(pdta, "pbag", font_.pbag, font_.pbagSize) ||
            !requireChunk(pdta, "pgen", font_.pgen, font_.pgenSize) ||
            !requireChunk(pdta, "inst", font_.inst, font_.instSize) ||
            !requireChunk(pdta, "ibag", font_.ibag, font_.ibagSize) ||
            !requireChunk(pdta, "igen", font_.igen, font_.igenSize) ||
            !requireChunk(pdta, "shdr", font_.shdr, font_.shdrSize)) {
            return false;
        }
        Chunk pmod;
        if (findChunk(pdta.data, pdta.size, "pmod", pmod)) {
            font_.pmod = pmod.data;
            font_.pmodSize = pmod.size;
        }
        Chunk imod;
        if (findChunk(pdta.data, pdta.size, "imod", imod)) {
            font_.imod = imod.data;
            font_.imodSize = imod.size;
        }
        if (font_.phdrSize < 38 * 2 || font_.shdrSize < 46 * 2 || font_.pbagSize < 8 ||
            font_.ibagSize < 8) {
            result_.error = "SoundFont preset/sample tables are incomplete";
            return false;
        }
        presetHeaderCount_ = static_cast<int>(font_.phdrSize / 38);
        instrumentHeaderCount_ = static_cast<int>(font_.instSize / 22);
        sampleHeaderCount_ = static_cast<int>(font_.shdrSize / 46);
        presetBagCount_ = static_cast<int>(font_.pbagSize / 4);
        instrumentBagCount_ = static_cast<int>(font_.ibagSize / 4);
        presetGenCount_ = static_cast<int>(font_.pgenSize / 4);
        instrumentGenCount_ = static_cast<int>(font_.igenSize / 4);
        // The last record of each table is a terminal marker.
        --presetHeaderCount_;
        --instrumentHeaderCount_;
        --sampleHeaderCount_;
        if (presetHeaderCount_ <= 0 || instrumentHeaderCount_ <= 0 || sampleHeaderCount_ <= 0) {
            result_.error = "SoundFont contains no presets or samples";
            return false;
        }
        presetHeader_.resize(static_cast<size_t>(presetHeaderCount_));
        for (int i = 0; i < presetHeaderCount_; ++i) {
            const uint8_t* record = font_.phdr + static_cast<size_t>(i) * 38;
            PresetHeader& header = presetHeader_[static_cast<size_t>(i)];
            header.name = fixedName(record, 20);
            header.program = readU16LE(record + 20);
            header.bank = readU16LE(record + 22);
            header.bagIndex = readU16LE(record + 24);
        }
        instrumentHeader_.resize(static_cast<size_t>(instrumentHeaderCount_));
        for (int i = 0; i < instrumentHeaderCount_; ++i) {
            const uint8_t* record = font_.inst + static_cast<size_t>(i) * 22;
            InstrumentHeader& header = instrumentHeader_[static_cast<size_t>(i)];
            header.name = fixedName(record, 20);
            header.bagIndex = readU16LE(record + 20);
        }
        sampleHeader_.resize(static_cast<size_t>(sampleHeaderCount_));
        for (int i = 0; i < sampleHeaderCount_; ++i) {
            const uint8_t* record = font_.shdr + static_cast<size_t>(i) * 46;
            SampleHeader& header = sampleHeader_[static_cast<size_t>(i)];
            header.name = fixedName(record, 20);
            header.start = readU32LE(record + 20);
            header.end = readU32LE(record + 24);
            header.startLoop = readU32LE(record + 28);
            header.endLoop = readU32LE(record + 32);
            header.sampleRate = readU32LE(record + 36);
            header.originalPitch = record[40];
            header.pitchCorrection = static_cast<int8_t>(record[41]);
            header.sampleLink = readU16LE(record + 42);
            header.sampleType = readU16LE(record + 44);
        }
        presetBag_.resize(static_cast<size_t>(presetBagCount_));
        presetBag_[0].genIndex = font_.pbagSize >= 4 ? readU16LE(font_.pbag) : 0;
        presetBag_[0].modIndex = font_.pbagSize >= 4 ? readU16LE(font_.pbag + 2) : 0;
        for (int i = 1; i < presetBagCount_; ++i) {
            presetBag_[static_cast<size_t>(i)].genIndex =
                readU16LE(font_.pbag + static_cast<size_t>(i) * 4);
            presetBag_[static_cast<size_t>(i)].modIndex =
                readU16LE(font_.pbag + static_cast<size_t>(i) * 4 + 2);
        }
        instrumentBag_.resize(static_cast<size_t>(instrumentBagCount_));
        instrumentBag_[0].genIndex = 0;
        instrumentBag_[0].modIndex = 0;
        for (int i = 1; i < instrumentBagCount_; ++i) {
            instrumentBag_[static_cast<size_t>(i)].genIndex =
                readU16LE(font_.ibag + static_cast<size_t>(i) * 4);
            instrumentBag_[static_cast<size_t>(i)].modIndex =
                readU16LE(font_.ibag + static_cast<size_t>(i) * 4 + 2);
        }
        presets_.reserve(static_cast<size_t>(presetHeaderCount_));
        for (const auto& header : presetHeader_) {
            presets_.push_back(Sf2PresetInfo{header.name, header.bank, header.program});
        }
        return true;
    }

    bool requireChunk(const Chunk& parent, const char* id, const uint8_t*& out,
                      uint32_t& outSize) {
        Chunk chunk;
        if (!findChunk(parent.data, parent.size, id, chunk)) {
            result_.error = std::string("SoundFont is missing the ") + id + " table";
            return false;
        }
        out = chunk.data;
        outSize = chunk.size;
        return true;
    }

    std::vector<RawZone> presetZones(int presetIndex) const {
        std::vector<RawZone> zones;
        if (presetIndex < 0 || presetIndex >= presetHeaderCount_) return zones;
        const int start = clampi(presetHeader_[static_cast<size_t>(presetIndex)].bagIndex, 0,
                                 presetBagCount_ - 1);
        int end = presetBagCount_ - 1;
        if (presetIndex + 1 < presetHeaderCount_) {
            end = clampi(presetHeader_[static_cast<size_t>(presetIndex) + 1].bagIndex, start,
                         presetBagCount_ - 1);
        }
        for (int bag = start; bag < end; ++bag) {
            const int genStart = presetBag_[static_cast<size_t>(bag)].genIndex;
            const int genEnd = bag + 1 < presetBagCount_
                                   ? presetBag_[static_cast<size_t>(bag) + 1].genIndex
                                   : presetGenCount_;
            const int modStart = presetBag_[static_cast<size_t>(bag)].modIndex;
            const int modEnd = bag + 1 < presetBagCount_
                                   ? presetBag_[static_cast<size_t>(bag) + 1].modIndex
                                   : static_cast<int>(font_.pmodSize / 10);
            zones.push_back(parseZone(font_.pgen, presetGenCount_, genStart, genEnd,
                                      font_.pmod, static_cast<int>(font_.pmodSize / 10),
                                      modStart, modEnd));
        }
        return zones;
    }

    std::vector<RawZone> instrumentZones(int instrumentIndex) const {
        std::vector<RawZone> zones;
        if (instrumentIndex < 0 || instrumentIndex >= instrumentHeaderCount_) return zones;
        const int start = clampi(instrumentHeader_[static_cast<size_t>(instrumentIndex)].bagIndex,
                                 0, instrumentBagCount_ - 1);
        int end = instrumentBagCount_ - 1;
        if (instrumentIndex + 1 < instrumentHeaderCount_) {
            end = clampi(
                instrumentHeader_[static_cast<size_t>(instrumentIndex) + 1].bagIndex, start,
                instrumentBagCount_ - 1);
        }
        for (int bag = start; bag < end; ++bag) {
            const int genStart = instrumentBag_[static_cast<size_t>(bag)].genIndex;
            const int genEnd = bag + 1 < instrumentBagCount_
                                   ? instrumentBag_[static_cast<size_t>(bag) + 1].genIndex
                                   : instrumentGenCount_;
            const int modStart = instrumentBag_[static_cast<size_t>(bag)].modIndex;
            const int modEnd = bag + 1 < instrumentBagCount_
                                   ? instrumentBag_[static_cast<size_t>(bag) + 1].modIndex
                                   : static_cast<int>(font_.imodSize / 10);
            zones.push_back(parseZone(font_.igen, instrumentGenCount_, genStart, genEnd,
                                      font_.imod, static_cast<int>(font_.imodSize / 10),
                                      modStart, modEnd));
        }
        return zones;
    }

    void warn(const std::string& message) {
        if (result_.warnings.size() < 80) result_.warnings.push_back(message);
    }

    bool buildInstrument(int requestedPreset) {
        std::vector<int> order;
        if (requestedPreset >= 0) {
            order.push_back(requestedPreset);
        } else {
            // Prefer the General MIDI default patch when the font provides
            // one. This is usually a piano and is a sensible first impression;
            // otherwise fall back to the first playable preset in the file.
            for (int i = 0; i < presetHeaderCount_; ++i) {
                if (presetHeader_[static_cast<size_t>(i)].bank == 0 &&
                    presetHeader_[static_cast<size_t>(i)].program == 0) {
                    order.push_back(i);
                    break;
                }
            }
            for (int i = 0; i < presetHeaderCount_; ++i) {
                if (std::find(order.begin(), order.end(), i) == order.end()) {
                    order.push_back(i);
                }
            }
        }
        for (int preset : order) {
            if (preset < 0 || preset >= presetHeaderCount_) continue;
            buildPreset(preset);
            if (!result_.regions.empty()) {
                result_.ok = true;
                result_.error.clear();
                selectedPreset_ = preset;
                result_.selectedPreset = preset;
                return true;
            }
        }
        if (requestedPreset >= presetHeaderCount_) {
            result_.error = "SoundFont preset index is out of range";
        } else if (result_.error.empty()) {
            result_.error = "SoundFont has no playable preset regions";
        }
        return false;
    }

    void buildPreset(int presetIndex) {
        const auto pzones = presetZones(presetIndex);
        if (pzones.empty()) return;
        RawZone presetGlobal;
        size_t firstZone = 0;
        if (!pzones[0].hasInstrument) {
            presetGlobal = pzones[0];
            firstZone = 1;
        }
        for (size_t p = firstZone; p < pzones.size(); ++p) {
            const RawZone& presetZone = pzones[p];
            if (!presetZone.hasInstrument || presetZone.instrument < 0 ||
                presetZone.instrument >= instrumentHeaderCount_) {
                continue;
            }
            const auto izones = instrumentZones(presetZone.instrument);
            if (izones.empty()) continue;
            RawZone instrumentGlobal;
            size_t firstInstrumentZone = 0;
            if (!izones[0].hasSample) {
                instrumentGlobal = izones[0];
                firstInstrumentZone = 1;
            }
            for (size_t i = firstInstrumentZone; i < izones.size(); ++i) {
                const RawZone& instrumentZone = izones[i];
                if (!instrumentZone.hasSample || instrumentZone.sampleId < 0 ||
                    instrumentZone.sampleId >= sampleHeaderCount_) {
                    continue;
                }
                if (result_.regions.size() >= kMaxRegionsPerLoad) {
                    warn("SoundFont region limit reached");
                    return;
                }
                std::unordered_map<int, int> presetValues = presetGlobal.generators;
                for (const auto& [op, value] : presetZone.generators) {
                    presetValues[op] = value;
                }
                std::unordered_map<int, int> instrumentValues = instrumentGlobal.generators;
                for (const auto& [op, value] : instrumentZone.generators) {
                    instrumentValues[op] = value;
                }
                RangeValues ranges;
                ranges.intersectKey(presetGlobal);
                ranges.intersectVelocity(presetGlobal);
                ranges.intersectKey(presetZone);
                ranges.intersectVelocity(presetZone);
                ranges.intersectKey(instrumentGlobal);
                ranges.intersectVelocity(instrumentGlobal);
                ranges.intersectKey(instrumentZone);
                ranges.intersectVelocity(instrumentZone);
                if (ranges.keyLow > ranges.keyHigh || ranges.velocityLow > ranges.velocityHigh) {
                    continue;
                }
                // Instrument values are absolute (local zone wins over the
                // instrument global zone). Preset values are relative and
                // additive to the instrument value or to the SF2 default.
                std::unordered_map<int, int> merged = instrumentValues;
                for (const auto& [op, value] : presetValues) {
                    if (op == 41) continue; // instrument reference, not a parameter
                    // The root key is an instrument-level generator. Some
                    // converters also write it to the preset zone; adding it
                    // to the sample root would transpose the note by an
                    // arbitrary number of octaves.
                    if (op == 58) continue;
                    const auto it = merged.find(op);
                    const int base = it != merged.end() ? it->second : defaultGeneratorValue(op);
                    merged[op] = base + value;
                }
                // The sample id must remain the unmodified instrument value.
                merged[53] = instrumentZone.sampleId;
                std::vector<RegionModulator> modulators = presetGlobal.modulators;
                modulators.insert(modulators.end(), presetZone.modulators.begin(),
                                  presetZone.modulators.end());
                modulators.insert(modulators.end(), instrumentGlobal.modulators.begin(),
                                  instrumentGlobal.modulators.end());
                modulators.insert(modulators.end(), instrumentZone.modulators.begin(),
                                  instrumentZone.modulators.end());
                addRegion(merged, ranges, instrumentZone.sampleId, modulators);
            }
        }
    }

    void addRegion(const std::unordered_map<int, int>& gens, const RangeValues& ranges,
                   int sampleId, const std::vector<RegionModulator>& modulators) {
        const SampleHeader& header = sampleHeader_[static_cast<size_t>(sampleId)];
        if (header.start >= header.end || header.sampleRate == 0) return;
        const auto value = [&](int op, int fallback) {
            const auto it = gens.find(op);
            return it == gens.end() ? fallback : it->second;
        };
        int pairId = -1;
        if ((isLeftSample(header.sampleType) || isRightSample(header.sampleType)) &&
            header.sampleLink >= 0 && header.sampleLink < sampleHeaderCount_ &&
            header.sampleLink != sampleId) {
            pairId = header.sampleLink;
        }
        int primaryId = sampleId;
        int secondaryId = -1;
        if (pairId >= 0) {
            const SampleHeader& pair = sampleHeader_[static_cast<size_t>(pairId)];
            if ((isLeftSample(header.sampleType) && isRightSample(pair.sampleType)) ||
                (isRightSample(header.sampleType) && isLeftSample(pair.sampleType))) {
                // A stereo pair is represented by one left and one right
                // instrument zone. The left zone creates the combined stereo
                // region; the right zone is its mirror and must not create a
                // second, duplicated voice.
                if (isRightSample(header.sampleType)) return;
                primaryId = sampleId;
                secondaryId = pairId;
            }
        }
        const SampleHeader& primary = sampleHeader_[static_cast<size_t>(primaryId)];
        const int64_t smplFrames = static_cast<int64_t>(font_.smplSize / 2);
        int64_t rawStart = static_cast<int64_t>(primary.start) + value(0, 0) +
                           static_cast<int64_t>(value(4, 0)) * 32768;
        int64_t rawEnd = static_cast<int64_t>(primary.end) + value(1, 0) +
                         static_cast<int64_t>(value(12, 0)) * 32768;
        rawStart = std::clamp<int64_t>(rawStart, 0, std::max<int64_t>(0, smplFrames - 1));
        rawEnd = std::clamp<int64_t>(rawEnd, rawStart + 1, smplFrames);
        const int64_t frames = rawEnd - rawStart;
        if (frames <= 0) return;

        int64_t secondaryStart = -1;
        int64_t secondaryFrames = 0;
        if (secondaryId >= 0) {
            const SampleHeader& secondary = sampleHeader_[static_cast<size_t>(secondaryId)];
            secondaryStart = static_cast<int64_t>(secondary.start) + value(0, 0) +
                             static_cast<int64_t>(value(4, 0)) * 32768;
            int64_t secondaryEnd = static_cast<int64_t>(secondary.end) + value(1, 0) +
                                   static_cast<int64_t>(value(12, 0)) * 32768;
            secondaryEnd = std::clamp<int64_t>(secondaryEnd, 0, smplFrames);
            secondaryFrames = secondaryEnd - secondaryStart;
            if (secondaryStart < 0 || secondaryStart >= smplFrames || secondaryFrames <= 0) {
                secondaryId = -1;
                secondaryStart = -1;
                secondaryFrames = 0;
            }
        }

        SampleSliceKey key{primaryId, secondaryId, rawStart, rawEnd, secondaryFrames};
        const auto cached = decoded_.find(key);
        if (cached != decoded_.end()) {
            const int slot = static_cast<int>(result_.samples.size());
            result_.samples.push_back(cached->second);
            appendRegion(gens, ranges, sampleHeader_[static_cast<size_t>(primaryId)], rawStart,
                         frames, slot, secondaryId >= 0, modulators);
            return;
        }

        if (mapping_ == nullptr) {
            warn("Could not access SoundFont sample data for " + header.name);
            return;
        }
        const bool use24 =
            font_.sm24 != nullptr &&
            font_.sm24Size >= static_cast<uint64_t>(smplFrames) * 3ull &&
            rawEnd <= smplFrames;
        std::shared_ptr<Sample> sample;
        if (use24) {
            const uint8_t* left = font_.sm24 + rawStart * 3;
            const uint8_t* right = secondaryId >= 0
                                       ? font_.sm24 + secondaryStart * 3
                                       : nullptr;
            sample = Sample::fromPcm24View(
                left, right, frames, static_cast<int>(primary.sampleRate),
                fontPath_ + "#" + header.name, mapping_, secondaryFrames);
        } else {
            const auto* pcm = reinterpret_cast<const int16_t*>(font_.smpl);
            const int16_t* left = pcm + rawStart;
            const int16_t* right = secondaryId >= 0 ? pcm + secondaryStart : nullptr;
            sample = Sample::fromPcm16View(
                left, right, frames, static_cast<int>(primary.sampleRate),
                fontPath_ + "#" + header.name, mapping_, secondaryFrames);
        }
        if (!sample) {
            warn("Could not decode SoundFont sample " + header.name);
            return;
        }
        const int slot = static_cast<int>(result_.samples.size());
        result_.samples.push_back(sample);
        decoded_.emplace(key, std::move(sample));
        appendRegion(gens, ranges, sampleHeader_[static_cast<size_t>(primaryId)], rawStart, frames,
                     slot, secondaryId >= 0, modulators);
    }

    void appendRegion(const std::unordered_map<int, int>& gens, const RangeValues& ranges,
                      const SampleHeader& header, int64_t rawStart, int64_t frames,
                      int sampleSlot, bool stereo,
                      const std::vector<RegionModulator>& modulators) {
        const auto value = [&](int op, int fallback) {
            const auto it = gens.find(op);
            return it == gens.end() ? fallback : it->second;
        };
        Region region;
        region.sampleIndex = sampleSlot;
        region.sampleName = header.name;
        region.samplePath = fontPath_ + "#" + header.name;
        region.keyLow = ranges.keyLow;
        region.keyHigh = ranges.keyHigh;
        region.velocityLow = ranges.velocityLow;
        region.velocityHigh = ranges.velocityHigh;
        const int root = value(58, header.originalPitch);
        // 255 is used by some fonts as an "unpitched" marker. Clamping it to
        // 127 would transpose those samples down by more than five octaves.
        region.keyCenter = (root >= 0 && root <= 127) ? root : 60;
        // Generator 51 is coarseTune (semitones) and 52 is fineTune (cents).
        // Generator 50 is an end-loop address offset, not a tuning parameter.
        region.tuneCents = static_cast<float>(value(51, 0) * 100 + value(52, 0) +
                                              header.pitchCorrection);
        region.transposeSemitones = 0.0f;
        region.pitchKeytrack = clampf(static_cast<float>(value(56, 100)), 0.0f, 200.0f);
        region.volumeDb = clampf(-static_cast<float>(value(48, 0)) / 10.0f, -96.0f, 24.0f);
        // A linked stereo sample already contains its left/right image. The
        // per-zone pan values are used only when the channels are played as
        // separate mono zones.
        region.pan = stereo
                         ? 0.0f
                         : clampf(static_cast<float>(value(17, 0)) / 10.0f, -100.0f, 100.0f);
        region.ampVelocityTrack = 100.0f;
        region.sf2Modulators = modulators;
        region.ampEnvelope.delay = timecentsToSeconds(value(33, -12000));
        region.ampEnvelope.attack = timecentsToSeconds(value(34, -12000));
        region.ampEnvelope.hold = timecentsToSeconds(value(35, -12000));
        region.ampEnvelope.decay = timecentsToSeconds(value(36, -12000));
        region.ampEnvelope.sustain = centibelsToGain(value(37, 0));
        const float release = timecentsToSeconds(value(38, -12000));
        region.ampEnvelope.release = release > 0.001f ? release : 0.05f;
        region.ampEnvelope.velocityTrack = 50.0f;

        const int filterCents = value(8, 13500);
        const int filterEnvDepth = value(11, 0);
        float cutoff = static_cast<float>(8.176 * std::pow(2.0, filterCents / 1200.0));
        if (cutoff > 18000.0f && filterEnvDepth == 0) {
            cutoff = 0.0f;
        } else {
            cutoff = clampf(cutoff, 20.0f, 22000.0f);
        }
        region.cutoffHz = cutoff;
        region.resonanceDb = clampf(static_cast<float>(value(9, 0)) / 10.0f, 0.0f, 40.0f);
        region.filterKeytrackCents = 0.0f;
        region.filterKeyCenter = 60.0f;
        // SF2 default modulator: note-on velocity to initialFilterFc (-2400
        // cents at zero velocity). The voice applies this as a positive
        // velocity track in 48-cent units.
        region.filterVelocityTrack = 50.0f;
        region.filterEnvDepthCents = clampf(static_cast<float>(filterEnvDepth), -9600.0f, 9600.0f);
        region.filterEnvelope.delay = timecentsToSeconds(value(25, -12000));
        region.filterEnvelope.attack = timecentsToSeconds(value(26, -12000));
        region.filterEnvelope.hold = timecentsToSeconds(value(27, -12000));
        region.filterEnvelope.decay = timecentsToSeconds(value(28, -12000));
        region.filterEnvelope.sustain = centibelsToGain(value(29, 0));
        region.filterEnvelope.release = timecentsToSeconds(value(30, -12000));

        // Basic SF2 LFO support: vibrato/modulation LFO to pitch, modulation
        // LFO to filter cutoff and volume. The engine's SFZ LFO fields are
        // reused, so these are applied per voice without extra state.
        const int vibPitch = value(6, 0);
        const int modPitch = value(5, 0);
        const int modFilter = value(10, 0);
        const int modVolume = value(13, 0);
        if (vibPitch != 0 || modPitch != 0) {
            const int pitchDepth = vibPitch != 0 ? vibPitch : modPitch;
            const int pitchFreq = vibPitch != 0 ? value(24, 0) : value(22, 0);
            region.pitchLfoDepthCents =
                clampf(std::fabs(static_cast<float>(pitchDepth)), 0.0f, 9600.0f);
            region.pitchLfoFrequency =
                clampf(absoluteCentsToHz(pitchFreq), 0.01f, 100.0f);
        }
        if (modFilter != 0) {
            region.filterLfoDepthCents =
                clampf(std::fabs(static_cast<float>(modFilter)), 0.0f, 9600.0f);
            region.filterLfoFrequency =
                clampf(absoluteCentsToHz(value(22, 0)), 0.01f, 100.0f);
        }
        if (modVolume != 0) {
            region.ampLfoDepthDb =
                clampf(std::fabs(static_cast<float>(modVolume)) / 10.0f, 0.0f, 60.0f);
            region.ampLfoFrequency =
                clampf(absoluteCentsToHz(value(22, 0)), 0.01f, 100.0f);
        }

        // SF2 loop points are absolute indices into the smpl chunk. The
        // decoded sample begins at rawStart, so translate the loop points to
        // offsets inside the decoded slice.
        const int64_t loopStartAbs = static_cast<int64_t>(header.startLoop) + value(2, 0) +
                                     static_cast<int64_t>(value(45, 0)) * 32768;
        const int64_t loopEndAbs = static_cast<int64_t>(header.endLoop) + value(3, 0) +
                                   static_cast<int64_t>(value(50, 0)) * 32768;
        const int64_t loopStart = loopStartAbs - rawStart;
        const int64_t loopEnd = loopEndAbs - rawStart;
        const bool loopValid = loopStart >= 0 && loopEnd > loopStart + 2 &&
                               loopEnd <= frames;
        const int sampleModes = value(54, 0) & 0x03;
        if (loopValid && sampleModes != 0) {
            region.loopMode = sampleModes == 2 ? LoopMode::Sustain : LoopMode::Continuous;
            region.loopStart = loopStart;
            region.loopEnd = loopEnd;
        } else {
            region.loopMode = LoopMode::NoLoop;
            region.loopStart = -1;
            region.loopEnd = -1;
        }
        region.offset = 0;
        region.end = -1;
        region.reverse = false;
        const int exclusive = clampi(value(57, 0), 0, 127);
        region.group = exclusive;
        region.offBy = exclusive;
        region.trigger = Trigger::Attack;
        result_.regions.push_back(std::move(region));
    }

    const uint8_t* file_ = nullptr;
    size_t fileSize_ = 0;
    std::shared_ptr<const void> mapping_;
    std::string fontPath_;
    FontData font_;
    int presetHeaderCount_ = 0;
    int instrumentHeaderCount_ = 0;
    int sampleHeaderCount_ = 0;
    int presetBagCount_ = 0;
    int instrumentBagCount_ = 0;
    int presetGenCount_ = 0;
    int instrumentGenCount_ = 0;
    std::vector<PresetHeader> presetHeader_;
    std::vector<InstrumentHeader> instrumentHeader_;
    std::vector<SampleHeader> sampleHeader_;
    std::vector<Bag> presetBag_;
    std::vector<Bag> instrumentBag_;
    std::unordered_map<SampleSliceKey, std::shared_ptr<Sample>, SampleSliceKeyHash> decoded_;
    std::vector<Sf2PresetInfo> presets_;
    std::string displayName_;
    int selectedPreset_ = -1;
    Sf2LoadResult result_;
};

// Small LRU of parsed fonts. Switching presets inside a large SoundFont used
// to remap and reparse the whole RIFF container; keeping the parsed tables and
// sample views alive makes the next preset build almost instant.
constexpr size_t kMaxCachedFonts = 2;

struct CachedFont {
    std::string path;
    uint64_t size = 0;
    uint64_t inode = 0;
    int64_t mtime = 0;
    std::shared_ptr<Sf2Loader> loader;
};

std::mutex gFontCacheMutex;
std::vector<CachedFont> gFontCache;

} // namespace

Sf2LoadResult loadSf2(const std::string& path, int presetIndex) {
    std::lock_guard<std::mutex> lock(gFontCacheMutex);
    struct stat st {};
    const bool haveStat = ::stat(path.c_str(), &st) == 0;
    const uint64_t size = haveStat ? static_cast<uint64_t>(st.st_size) : 0;
    const uint64_t inode = haveStat ? static_cast<uint64_t>(st.st_ino) : 0;
    const int64_t mtime = haveStat ? static_cast<int64_t>(st.st_mtime) : 0;
    for (size_t i = 0; i < gFontCache.size(); ++i) {
        CachedFont& entry = gFontCache[i];
        if (entry.path != path) continue;
        if (entry.size == size && entry.inode == inode && entry.mtime == mtime) {
            auto loader = entry.loader;
            if (i + 1 < gFontCache.size()) {
                std::rotate(gFontCache.begin() + static_cast<std::ptrdiff_t>(i),
                            gFontCache.begin() + static_cast<std::ptrdiff_t>(i + 1),
                            gFontCache.end());
            }
            return loader->build(presetIndex);
        }
        gFontCache.erase(gFontCache.begin() + static_cast<std::ptrdiff_t>(i));
        break;
    }

    auto loader = std::make_shared<Sf2Loader>();
    if (!loader->open(path)) return loader->takeResult();
    if (gFontCache.size() >= kMaxCachedFonts) {
        gFontCache.erase(gFontCache.begin());
    }
    gFontCache.push_back(CachedFont{path, size, inode, mtime, loader});
    return loader->build(presetIndex);
}

void clearSf2Cache() {
    std::lock_guard<std::mutex> lock(gFontCacheMutex);
    gFontCache.clear();
}

} // namespace sfz

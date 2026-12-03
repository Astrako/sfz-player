#include "engine.h"

#include "audio_config.h"
#include "path_utils.h"
#include "sf2.h"
#include "trace.h"

#include <android/log.h>

#include <algorithm>
#include <cctype>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <dlfcn.h>
#include <limits>
#include <sstream>
#include <sys/resource.h>
#include <sys/syscall.h>
#include <unistd.h>
#include <unordered_set>

namespace sfz {

namespace {

// Filter and reverb state can decay into denormals when many voices fade.
// Loading/storing denormals is very slow on some ARM cores, so enable
// flush-to-zero for the audio thread.
inline void enableFlushToZero() {
#if defined(__aarch64__)
    uint64_t fpcr = 0;
    asm volatile("mrs %0, fpcr" : "=r"(fpcr));
    if ((fpcr & (1ull << 24)) == 0) {
        fpcr |= (1ull << 24);
        asm volatile("msr fpcr, %0" : : "r"(fpcr));
    }
#elif defined(__arm__)
    uint32_t fpscr = 0;
    asm volatile("vmrs %0, fpscr" : "=r"(fpscr));
    if ((fpscr & (1u << 24)) == 0) {
        fpscr |= (1u << 24);
        asm volatile("vmsr fpscr, %0" : : "r"(fpscr));
    }
#endif
}

std::string jsonEscape(const std::string& input) {
    std::string out;
    out.reserve(input.size() + 8);
    for (unsigned char c : input) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[7];
                    std::snprintf(buf, sizeof(buf), "\\u%04x", c);
                    out += buf;
                } else {
                    out.push_back(static_cast<char>(c));
                }
        }
    }
    return out;
}

struct LoadReportDetails {
    std::string path;
    std::string format;
    int maxAttackRegionsPerNote = 0;
    int maxReleaseRegionsPerNote = 0;
    long long loadMs = 0;
    size_t mappedBytes = 0;
    size_t ownedBytes = 0;
    std::vector<std::string> opcodes;
    std::vector<std::string> unsupportedOpcodes;
};

std::string buildLoadReport(bool ok, const std::string& error, int regions, int samples,
                            const std::vector<std::string>& warnings, int presetIndex = -1,
                            const std::string& presetName = {},
                            const LoadReportDetails* details = nullptr) {
    std::ostringstream json;
    json << "{\"ok\":" << (ok ? "true" : "false")
         << ",\"regions\":" << regions
         << ",\"samples\":" << samples
         << ",\"presetIndex\":" << presetIndex
         << ",\"presetName\":\"" << jsonEscape(presetName) << "\""
         << ",\"error\":\"" << jsonEscape(error) << "\",\"warnings\":[";
    const size_t limit = std::min<size_t>(warnings.size(), 60);
    for (size_t i = 0; i < limit; ++i) {
        if (i) json << ',';
        json << '"' << jsonEscape(warnings[i]) << '"';
    }
    json << ']';
    if (details != nullptr) {
        json << ",\"path\":\"" << jsonEscape(details->path) << "\""
             << ",\"format\":\"" << jsonEscape(details->format) << "\""
             << ",\"maxAttackRegionsPerNote\":" << details->maxAttackRegionsPerNote
             << ",\"maxReleaseRegionsPerNote\":" << details->maxReleaseRegionsPerNote
             << ",\"loadMs\":" << details->loadMs
             << ",\"mappedBytes\":" << details->mappedBytes
             << ",\"ownedBytes\":" << details->ownedBytes
             << ",\"opcodes\":[";
        for (size_t i = 0; i < details->opcodes.size(); ++i) {
            if (i) json << ',';
            json << '"' << jsonEscape(details->opcodes[i]) << '"';
        }
        json << "],\"unsupportedOpcodes\":[";
        for (size_t i = 0; i < details->unsupportedOpcodes.size(); ++i) {
            if (i) json << ',';
            json << '"' << jsonEscape(details->unsupportedOpcodes[i]) << '"';
        }
        json << ']';
    }
    json << "}";
    return json.str();
}

const char* audioApiName(int value) {
    switch (value) {
        case 2: return "AAudio";
        case 1: return "OpenSL ES";
        default: return "Audio";
    }
}

bool regionMatches(const Region& region, int note, int velocity, const Instrument& instrument,
                   Trigger trigger, int sequencePosition, int ignoreSequence) {
    if (region.trigger != trigger) return false;
    if (!region.matchesKey(note) || !region.matchesVelocity(velocity)) return false;
    if (region.switchLast >= 0 && instrument.currentSwitch != region.switchLast) return false;
    if (region.switchPrevious >= 0 && instrument.previousSwitch != region.switchPrevious) {
        return false;
    }
    if (!ignoreSequence && region.sequenceLength > 0 && region.sequencePosition != sequencePosition) {
        return false;
    }
    return true;
}

// Keep the lookup tables bounded even for malformed fonts with a million
// full-range zones. Regions that do not fit the budget go into a shared list
// and are still matched correctly, just without the per-note shortcut.
constexpr size_t kRegionIndexEntryBudget = 4'000'000;

void addRegionToIndex(std::array<std::vector<uint32_t>, 128>& byNote,
                      std::vector<uint32_t>& broad, uint32_t regionIndex, const Region& region,
                      size_t& indexEntries) {
    const int low = clampi(region.keyLow, 0, 127);
    const int high = clampi(region.keyHigh, 0, 127);
    if (low > high) return;
    const size_t span = static_cast<size_t>(high - low + 1);
    if (indexEntries + span > kRegionIndexEntryBudget) {
        broad.push_back(regionIndex);
        return;
    }
    for (int note = low; note <= high; ++note) {
        byNote[static_cast<size_t>(note)].push_back(regionIndex);
    }
    indexEntries += span;
}

void buildRegionIndex(Instrument& instrument) {
    size_t indexEntries = 0;
    for (size_t i = 0; i < instrument.regions.size(); ++i) {
        const auto regionIndex = static_cast<uint32_t>(i);
        Region& region = instrument.regions[i].definition;
        region.gainLinear = dbToGain(region.volumeDb);
        if (region.trigger == Trigger::Attack) {
            addRegionToIndex(instrument.attackByNote, instrument.broadAttack, regionIndex, region,
                             indexEntries);
        } else {
            addRegionToIndex(instrument.releaseByNote, instrument.broadRelease, regionIndex, region,
                             indexEntries);
        }
        if (region.switchLow >= 0 && region.switchHigh >= 0) {
            const int low = clampi(region.switchLow, 0, 127);
            const int high = clampi(region.switchHigh, 0, 127);
            for (int note = low; note <= high; ++note) {
                instrument.switchNotes[static_cast<size_t>(note)] = 1;
            }
        }
    }
    // Count the maximum number of regions that can start for a single
    // note AND velocity, not the total number of velocity layers on a note.
    // A font with 114 velocity layers should not be reported as 228 layers
    // when only one velocity layer is active at a time.
    std::array<std::array<int32_t, 129>, 129> attackDiff{};
    std::array<std::array<int32_t, 129>, 129> releaseDiff{};
    auto addRange = [](std::array<std::array<int32_t, 129>, 129>& diff, const Region& region) {
        const int keyLow = clampi(region.keyLow, 0, 127);
        const int keyHigh = clampi(region.keyHigh, 0, 127) + 1;
        const int velLow = clampi(region.velocityLow, 0, 127);
        const int velHigh = clampi(region.velocityHigh, 0, 127) + 1;
        diff[keyLow][velLow]++;
        diff[keyHigh][velLow]--;
        diff[keyLow][velHigh]--;
        diff[keyHigh][velHigh]++;
    };
    for (const auto& loadedRegion : instrument.regions) {
        const Region& region = loadedRegion.definition;
        addRange(region.trigger == Trigger::Attack ? attackDiff : releaseDiff, region);
    }
    auto prefixMax = [](std::array<std::array<int32_t, 129>, 129>& diff) {
        int maximum = 0;
        for (int note = 0; note < 128; ++note) {
            for (int velocity = 0; velocity < 128; ++velocity) {
                if (note > 0) diff[note][velocity] += diff[note - 1][velocity];
                if (velocity > 0) diff[note][velocity] += diff[note][velocity - 1];
                if (note > 0 && velocity > 0) {
                    diff[note][velocity] -= diff[note - 1][velocity - 1];
                }
                maximum = std::max(maximum, diff[note][velocity]);
            }
        }
        return maximum;
    };
    instrument.maxAttackRegionsPerNote = prefixMax(attackDiff);
    instrument.maxReleaseRegionsPerNote = prefixMax(releaseDiff);
}

} // namespace

AudioEngine::AudioEngine() {
    for (auto& w : waveform_) w.store(0.0f, std::memory_order_relaxed);
    for (auto& us : callbackUs_) us.store(0, std::memory_order_relaxed);
    for (auto& channel : channels_) channel = ChannelState{};
    for (auto& slot : slotGainDb_) slot.store(0.0f, std::memory_order_relaxed);
    for (auto& slot : slotTranspose_) slot.store(0, std::memory_order_relaxed);
    effects_.prepare(48000.0);
    metronome_.prepare(48000.0);
    Voice::initializeLfo();
    initPerformanceHint();
}

AudioEngine::~AudioEngine() {
    stop();
    closePerformanceHint();
    std::lock_guard<std::mutex> lock(performanceMutex_);
    audioPerformance_.store(nullptr, std::memory_order_release);
    performance_.reset();
    retiredPerformances_.clear();
}

AudioEngine::EventQueue::EventQueue() {
    for (size_t i = 0; i < kCapacity; ++i) {
        cells_[i].sequence.store(i, std::memory_order_relaxed);
    }
}

bool AudioEngine::EventQueue::push(const Event& event) {
    size_t pos = enqueuePos_.load(std::memory_order_relaxed);
    for (;;) {
        Cell& cell = cells_[pos & kMask];
        const size_t sequence = cell.sequence.load(std::memory_order_acquire);
        const auto difference = static_cast<intptr_t>(sequence) -
                                static_cast<intptr_t>(pos);
        if (difference == 0) {
            if (enqueuePos_.compare_exchange_weak(pos, pos + 1,
                                                  std::memory_order_relaxed)) {
                cell.data = event;
                cell.sequence.store(pos + 1, std::memory_order_release);
                return true;
            }
        } else if (difference < 0) {
            return false;
        } else {
            pos = enqueuePos_.load(std::memory_order_relaxed);
        }
    }
}

int AudioEngine::EventQueue::popAll(Event* events, int maxEvents) {
    size_t pos = dequeuePos_.load(std::memory_order_relaxed);
    int count = 0;
    while (count < maxEvents) {
        Cell& cell = cells_[pos & kMask];
        const size_t sequence = cell.sequence.load(std::memory_order_acquire);
        const auto difference = static_cast<intptr_t>(sequence) -
                                static_cast<intptr_t>(pos + 1);
        if (difference == 0) {
            if (dequeuePos_.compare_exchange_weak(pos, pos + 1,
                                                  std::memory_order_relaxed)) {
                events[count++] = cell.data;
                cell.sequence.store(pos + kCapacity, std::memory_order_release);
            }
        } else if (difference < 0) {
            break;
        } else {
            pos = dequeuePos_.load(std::memory_order_relaxed);
        }
    }
    return count;
}

void AudioEngine::EventQueue::clear() {
    // Only called while the stream is stopped, so no producer or consumer is
    // using the queue.
    enqueuePos_.store(0, std::memory_order_relaxed);
    dequeuePos_.store(0, std::memory_order_relaxed);
    for (size_t i = 0; i < kCapacity; ++i) {
        cells_[i].sequence.store(i, std::memory_order_relaxed);
    }
}

std::string AudioEngine::start(int sampleRate, int desiredBufferFrames, int maxSampleRate,
                               int deviceId) {
    stop();
    int requestedRate = sampleRate > 0 ? clampi(sampleRate, 8000, 384000) : 0;
    if (maxSampleRate > 0 && requestedRate > maxSampleRate) {
        // Never ask the hardware for a rate it did not advertise. Auto lets
        // Android/Oboe choose the native rate of the current route.
        requestedRate = 0;
    }
    // -1 (or any negative value) requests the smallest safe queue: one
    // hardware burst. 0 keeps Auto at two bursts; positive values are manual
    // frame sizes.
    const int requestedFrames = desiredBufferFrames > 0
                                    ? clampi(desiredBufferFrames, 32, 4096)
                                    : desiredBufferFrames;
    std::string error;
    {
        std::lock_guard<std::mutex> lock(streamMutex_);
        lastErrorCode_.store(0);
        xRuns_.store(0);
        xRunRaw_.store(0);
        xRunBaseline_.store(0);
        voiceSteals_.store(0);
        voiceDrops_.store(0);
        streamError_.store(false);
        streamerPaused_.store(false, std::memory_order_relaxed);
        resetAudioStats();
        if (!openStream(requestedRate, requestedFrames, deviceId, error)) {
            lastErrorCode_.store(static_cast<int>(oboe::Result::ErrorInvalidState));
            running_.store(false);
            return statusJson();
        }
        effects_.prepare(static_cast<double>(sampleRate_.load()));
        metronome_.prepare(static_cast<double>(sampleRate_.load()));
        clearVoices();
        events_.clear();
        effectivePolyphony_.store(
            std::min(kMaxPolyphony, polyphony_.load(std::memory_order_relaxed)));
        dspLoad_.store(0.0f);
        highLoadCallbacks_ = 0;
        lowLoadFrames_ = 0;
        adaptiveWarmupCallbacks_ = 8;
        const float initialBendRange = pitchBendRange_.load(std::memory_order_relaxed);
        for (auto& channel : channels_) {
            channel = ChannelState{};
            channel.bendRange = initialBendRange;
        }
        for (auto& row : noteOnTime_) row.fill(0.0);
        playbackTime_ = 0.0;
        dcX1L_ = dcX1R_ = dcY1L_ = dcY1R_ = 0.0f;
        meterL_.store(0.0f, std::memory_order_relaxed);
        meterR_.store(0.0f, std::memory_order_relaxed);
        truePeakL_.store(0.0f, std::memory_order_relaxed);
        truePeakR_.store(0.0f, std::memory_order_relaxed);
        lufs_.store(-70.0f, std::memory_order_relaxed);
        meterLastL_ = meterLastR_ = 0.0f;
        k1z1L_ = k1z2L_ = k1z1R_ = k1z2R_ = 0.0f;
        k2z1L_ = k2z2L_ = k2z1R_ = k2z2R_ = 0.0f;
        loudnessEnergy_ = 0.0;
        loudnessFrames_ = 0;
        audioThreadId_.store(0, std::memory_order_relaxed);
        const oboe::Result startResult = stream_->requestStart();
        if (startResult != oboe::Result::OK) {
            lastErrorCode_.store(static_cast<int>(startResult));
            running_.store(false);
            stream_->close();
            stream_.reset();
            return statusJson();
        }
        running_.store(true);
    }
    startStatusMonitor();
    return statusJson();
}

void AudioEngine::stop() {
    stopBackgroundPrefetch();
    stopStatusMonitor();
    {
        std::lock_guard<std::mutex> lock(streamMutex_);
        running_.store(false);
        if (stream_) {
            stream_->stop();
            stream_->close();
            stream_.reset();
        }
    }
    closePerformanceHint();
    events_.clear();
    clearVoices();
    activeVoices_.store(0);
    recorder_.stop();
    metronome_.reset();
    collectRetiredPerformances();
}

bool AudioEngine::openStream(int requestedRate, int desiredBufferFrames, int deviceId,
                             std::string& error) {
    stream_.reset();
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output);
    builder.setPerformanceMode(oboe::PerformanceMode::LowLatency);
    builder.setFormat(oboe::AudioFormat::Float);
    builder.setChannelCount(oboe::ChannelCount::Stereo);
    builder.setUsage(oboe::Usage::Media);
    builder.setContentType(oboe::ContentType::Music);
    builder.setChannelConversionAllowed(true);
    builder.setFormatConversionAllowed(true);
    builder.setSpatializationBehavior(oboe::SpatializationBehavior::Never);
    builder.setDataCallback(this);
    builder.setErrorCallback(this);

    auto openWithDevice = [&](int id) {
        builder.setDeviceId(id > 0 ? id : oboe::kUnspecified);
        oboe::Result opened = oboe::Result::ErrorInternal;
        const int rates[2] = {requestedRate, 0};
        for (int r : rates) {
            for (int sharing = 0; sharing < 2; ++sharing) {
                builder.setSampleRate(r);
                builder.setSharingMode(sharing == 0 ? oboe::SharingMode::Exclusive
                                                    : oboe::SharingMode::Shared);
                opened = builder.openStream(stream_);
                if (opened == oboe::Result::OK) return opened;
                stream_.reset();
            }
        }
        return opened;
    };

    oboe::Result result = openWithDevice(deviceId);
    if (result != oboe::Result::OK && deviceId > 0) {
        // The selected route can disappear between detection and stream
        // creation. Fall back to Android's default output instead of leaving
        // the engine offline.
        result = openWithDevice(0);
    }
    if (result != oboe::Result::OK || !stream_) {
        lastErrorCode_.store(static_cast<int>(result));
        error = oboe::convertToText(result);
        return false;
    }

    const int actualRate = static_cast<int>(stream_->getSampleRate());
    const int burst = static_cast<int>(stream_->getFramesPerBurst());
    if (actualRate <= 0) {
        error = "invalid sample rate";
        lastErrorCode_.store(static_cast<int>(oboe::Result::ErrorInternal));
        stream_->close();
        stream_.reset();
        return false;
    }

    {
        const int capacity = static_cast<int>(stream_->getBufferCapacityInFrames());
        const int target = computeBufferTarget(desiredBufferFrames, burst, capacity);
        if (target > 0) stream_->setBufferSizeInFrames(target);
    }

    sampleRate_.store(actualRate);
    framesPerBurst_.store(burst);
    bufferFrames_.store(static_cast<int>(stream_->getBufferSizeInFrames()));
    audioApi_.store(static_cast<int>(stream_->getAudioApi()));
    sharingMode_.store(static_cast<int>(stream_->getSharingMode()));
    deviceId_.store(static_cast<int>(stream_->getDeviceId()));
    __android_log_print(ANDROID_LOG_INFO, "SfzPlayerNative",
                        "Audio stream: API=%d rate=%d burst=%d capacity=%d buffer=%d "
                        "sharing=%d device=%d",
                        audioApi_.load(), actualRate, burst,
                        static_cast<int>(stream_->getBufferCapacityInFrames()),
                        bufferFrames_.load(), sharingMode_.load(), deviceId_.load());
    lastErrorCode_.store(0);
    error.clear();
    return true;
}

std::string AudioEngine::loadInstrument(const std::string& path, const std::string& searchRoot,
                                        int slot) {
    return loadInstrumentInternal(path, -1, searchRoot, slot);
}

std::string AudioEngine::loadInstrumentPreset(const std::string& path, int presetIndex,
                                              int slot) {
    return loadInstrumentInternal(path, presetIndex, {}, slot);
}

std::string AudioEngine::listSf2PresetsJson(const std::string& path) const {
    const Sf2LoadResult parsed = loadSf2(path, -2);
    if (!parsed.ok) {
        return "{\"ok\":false,\"presets\":[],\"error\":\"" + jsonEscape(parsed.error) + "\"}";
    }
    std::ostringstream json;
    json << "{\"ok\":true,\"presets\":[";
    for (size_t i = 0; i < parsed.presets.size(); ++i) {
        if (i) json << ',';
        json << "{\"name\":\"" << jsonEscape(parsed.presets[i].name)
             << "\",\"bank\":" << parsed.presets[i].bank
             << ",\"program\":" << parsed.presets[i].program << '}';
    }
    json << "]}";
    return json.str();
}

std::string AudioEngine::loadInstrumentInternal(const std::string& path, int presetIndex,
                                                 const std::string& searchRoot, int slot) {
    std::lock_guard<std::mutex> loadLock(loadMutex_);
    stopBackgroundPrefetch(slot);
    loadProgress_.store(0.0f);
    auto publishReport = [&](const std::string& report) {
        {
            std::lock_guard<std::mutex> lock(reportMutex_);
            loadReport_ = report;
        }
        return report;
    };

    if (path.empty()) {
        unloadInstrument(slot);
        return publishReport(buildLoadReport(true, "", 0, 0, {}));
    }

    const auto dot = path.find_last_of('.');
    std::string extension;
    if (dot != std::string::npos) {
        extension = path.substr(dot + 1);
        std::transform(extension.begin(), extension.end(), extension.begin(),
                       [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    }
    const bool isSf2 = extension == "sf2";
    const auto loadStart = std::chrono::steady_clock::now();
    LoadReportDetails details;
    details.path = path;
    details.format = isSf2 ? "SoundFont2" : "SFZ";

    // Compressed samples are normally expanded into file-backed scratch
    // mappings (see Sample::load), which do not consume this budget. These
    // limits only apply to the heap fallback used on unusual filesystems.
    constexpr size_t kMaxDecodedPerSample = 1024ull * 1024ull * 1024ull;
    constexpr size_t kMaxDecodedTotal = 1024ull * 1024ull * 1024ull;
    std::vector<Region> definitions;
    std::vector<std::string> warnings;
    std::string displayName;
    int selectedPresetIndex = -1;
    std::string selectedPresetName;
    std::unordered_map<std::string, std::shared_ptr<Sample>> cache;
    std::vector<std::shared_ptr<Sample>> embeddedSamples;

    if (isSf2) {
        Sf2LoadResult parsed = loadSf2(path, presetIndex);
        if (!parsed.ok) {
            return publishReport(
                buildLoadReport(false, parsed.error, 0, 0, parsed.warnings, -1, {}, &details));
        }
        definitions = std::move(parsed.regions);
        embeddedSamples = std::move(parsed.samples);
        warnings = std::move(parsed.warnings);
        displayName = std::move(parsed.displayName);
        selectedPresetIndex = parsed.selectedPreset;
        if (selectedPresetIndex >= 0 &&
            static_cast<size_t>(selectedPresetIndex) < parsed.presets.size()) {
            selectedPresetName = parsed.presets[static_cast<size_t>(selectedPresetIndex)].name;
        }
        loadProgress_.store(0.70f, std::memory_order_relaxed);
    } else {
        SfzInstrument parsed = parseSfz(path, searchRoot);
        details.opcodes = std::move(parsed.usedOpcodes);
        details.unsupportedOpcodes = std::move(parsed.unsupportedOpcodes);
        if (!parsed.ok) {
            return publishReport(
                buildLoadReport(false, parsed.error, 0, 0, parsed.warnings, -1, {}, &details));
        }
        warnings = std::move(parsed.warnings);
        displayName = std::move(parsed.displayName);
        definitions = std::move(parsed.regions);

        std::unordered_set<std::string> uniquePaths;
        for (const auto& region : definitions) {
            if (!region.samplePath.empty()) uniquePaths.insert(region.samplePath);
        }
        if (uniquePaths.empty()) {
            return publishReport(buildLoadReport(false, "the SFZ file contains no sample paths", 0, 0,
                                                 warnings, -1, {}, &details));
        }

        size_t decodedTotal = 0;
        int processed = 0;
        for (const auto& samplePath : uniquePaths) {
            std::string sampleError;
            std::shared_ptr<Sample> sample;
            if (!pathExists(samplePath)) {
                if (warnings.size() < 60) warnings.push_back("Sample not found: " + samplePath);
            } else {
                sample = Sample::load(samplePath, sampleError, kMaxDecodedPerSample);
                if (!sample) {
                    if (warnings.size() < 60) {
                        warnings.push_back(fileName(samplePath) + ": " + sampleError);
                    }
                } else if (!sample->memoryBytes() ||
                           decodedTotal + sample->memoryBytes() <= kMaxDecodedTotal) {
                    decodedTotal += sample->memoryBytes();
                } else {
                    if (warnings.size() < 60) {
                        warnings.push_back("Decoded sample memory limit reached; skipped " +
                                           fileName(samplePath));
                    }
                    sample.reset();
                }
            }
            cache[samplePath] = sample;
            ++processed;
            loadProgress_.store(0.70f * static_cast<float>(processed) /
                                    static_cast<float>(std::max<size_t>(1, uniquePaths.size())),
                                std::memory_order_relaxed);
        }
    }

    if (definitions.empty()) {
        return publishReport(buildLoadReport(false,
                                             isSf2 ? "the SoundFont contains no playable preset"
                                                   : "no playable <region> with a sample was found",
                                             0, 0, warnings, -1, {}, &details));
    }

    auto loaded = std::make_shared<Instrument>();
    loaded->name = displayName;
    loaded->path = path;
    std::unordered_set<const Sample*> countedSamples;
    int sampleCount = 0;
    for (const auto& definition : definitions) {
        std::shared_ptr<Sample> sample;
        if (isSf2) {
            const int index = definition.sampleIndex;
            if (index >= 0 && static_cast<size_t>(index) < embeddedSamples.size()) {
                sample = embeddedSamples[static_cast<size_t>(index)];
            }
        } else {
            const auto it = cache.find(definition.samplePath);
            if (it != cache.end()) sample = it->second;
        }
        if (!sample) continue;
        LoadedRegion loadedRegion;
        loadedRegion.definition = definition;
        loadedRegion.sample = std::move(sample);
        if (countedSamples.insert(loadedRegion.sample.get()).second) ++sampleCount;
        loaded->regions.push_back(std::move(loadedRegion));
    }
    if (loaded->regions.empty()) {
        std::string message = "none of the referenced samples could be loaded";
        if (!warnings.empty()) {
            std::string first = warnings.front();
            if (first.size() > 240) first.resize(240);
            message += ": " + first;
            if (warnings.size() > 1) {
                message += " (" + std::to_string(warnings.size()) + " warnings)";
            }
        }
        return publishReport(
            buildLoadReport(false, message, 0, sampleCount, warnings, -1, {}, &details));
    }

    int defaultSwitch = -1;
    int firstSwitch = -1;
    for (const auto& region : loaded->regions) {
        const Region& def = region.definition;
        if (def.switchDefault >= 0 && defaultSwitch < 0) defaultSwitch = def.switchDefault;
        if (def.switchLast >= 0 && firstSwitch < 0) firstSwitch = def.switchLast;
    }
    loaded->defaultSwitch = defaultSwitch >= 0 ? defaultSwitch : firstSwitch;
    loaded->currentSwitch = loaded->defaultSwitch;
    loaded->previousSwitch = loaded->defaultSwitch;
    loaded->sampleCount = sampleCount;

    buildRegionIndex(*loaded);
    if (loaded->maxAttackRegionsPerNote > 32 && warnings.size() < 60) {
        warnings.push_back("Heavy layering: up to " +
                           std::to_string(loaded->maxAttackRegionsPerNote) +
                           " regions can start on a single note; the engine caps layers per note "
                           "(see Settings > Performance)");
    }
    loaded->warnings = warnings;

    loadProgress_.store(0.78f, std::memory_order_relaxed);
    prewarmSamples(*loaded);

    const int regionCount = static_cast<int>(loaded->regions.size());
    __android_log_print(
        ANDROID_LOG_INFO, "SfzPlayerNative",
        "Loaded '%s': %d regions, %d samples, max attack regions/note=%d, max release regions/note=%d",
        loaded->name.c_str(), regionCount, sampleCount, loaded->maxAttackRegionsPerNote,
        loaded->maxReleaseRegionsPerNote);
    details.maxAttackRegionsPerNote = loaded->maxAttackRegionsPerNote;
    details.maxReleaseRegionsPerNote = loaded->maxReleaseRegionsPerNote;
    {
        std::unordered_set<const Sample*> measured;
        for (const auto& region : loaded->regions) {
            const Sample* sample = region.sample.get();
            if (sample == nullptr || !measured.insert(sample).second) continue;
            details.mappedBytes += sample->mappedBytes();
            details.ownedBytes += sample->memoryBytes();
        }
    }
    loaded->slot = clampi(slot, 0, 1);
    auto toWarm = loaded;
    streamerPaused_.store(false, std::memory_order_relaxed);
    installInstrument(loaded->slot, std::move(loaded));
    startBackgroundPrefetch(std::move(toWarm));
    loadProgress_.store(1.0f, std::memory_order_relaxed);
    details.loadMs = static_cast<long long>(
        std::chrono::duration_cast<std::chrono::milliseconds>(
            std::chrono::steady_clock::now() - loadStart)
            .count());
    return publishReport(buildLoadReport(true, "", regionCount, sampleCount, warnings,
                                         selectedPresetIndex, selectedPresetName, &details));
}

void AudioEngine::prewarmSamples(const Instrument& instrument) {
    std::vector<const Sample*> samples;
    samples.reserve(instrument.regions.size());
    std::unordered_set<const Sample*> seen;
    for (const auto& region : instrument.regions) {
        const Sample* sample = region.sample.get();
        if (sample != nullptr && seen.insert(sample).second) samples.push_back(sample);
    }
    if (samples.empty()) {
        loadProgress_.store(1.0f, std::memory_order_relaxed);
        return;
    }

    // Page-faulting the first notes is one of the main causes of crackle on
    // large mapped libraries. Warm the attack of every sample first, then
    // spend the remaining budget on complete samples and loop regions.
    // Leave more of the library to the low-priority streamer so the load
    // dialog closes earlier; attacks still get a generous synchronous warmup.
    constexpr size_t kFullPrefetchBudget = 96ull * 1024ull * 1024ull;
    constexpr size_t kAttackPrefetchBudget = 96ull * 1024ull * 1024ull;
    constexpr size_t kLoopPrefetchBudget = 32ull * 1024ull * 1024ull;
    constexpr float kAttackSeconds = 0.35f;
    constexpr float kLoopWarmSeconds = 1.0f;

    size_t fullBytes = 0;
    size_t attackBytes = 0;
    std::unordered_set<const Sample*> fullyPrefetched;
    fullyPrefetched.reserve(samples.size());

    int processed = 0;
    for (const Sample* sample : samples) {
        const int64_t frames = sample->frames();
        const int sampleRate = std::max(1, sample->sampleRate());
        if (frames > 0 && sample->mappedBytes() > 0) {
            const size_t bytes = sample->mappedBytes();
            if (fullBytes + bytes <= kFullPrefetchBudget) {
                sample->prefetch(0, frames);
                fullBytes += bytes;
                fullyPrefetched.insert(sample);
            } else {
                const int64_t attackFrames =
                    std::min<int64_t>(frames, static_cast<int64_t>(sampleRate) * kAttackSeconds);
                const size_t attackSize =
                    static_cast<size_t>(attackFrames) * sample->frameBytes();
                if (attackFrames > 0 && attackBytes + attackSize <= kAttackPrefetchBudget) {
                    sample->prefetch(0, attackFrames);
                    attackBytes += attackSize;
                }
            }
        }
        ++processed;
        loadProgress_.store(
            0.78f + 0.20f * static_cast<float>(processed) /
                        static_cast<float>(std::max<size_t>(1, samples.size())),
            std::memory_order_relaxed);
    }

    size_t loopBytes = 0;
    std::unordered_set<const Sample*> loopWarmed;
    for (const auto& loadedRegion : instrument.regions) {
        const Region& region = loadedRegion.definition;
        const Sample* sample = loadedRegion.sample.get();
        if (sample == nullptr || region.loopStart < 0 || region.loopEnd <= region.loopStart + 2) {
            continue;
        }
        if (fullyPrefetched.find(sample) != fullyPrefetched.end() ||
            !loopWarmed.insert(sample).second) {
            continue;
        }
        const int64_t warmFrames =
            std::min<int64_t>(region.loopEnd,
                              region.loopStart + static_cast<int64_t>(std::max(1, sample->sampleRate())) *
                                                       static_cast<int64_t>(kLoopWarmSeconds));
        const size_t bytes =
            static_cast<size_t>(std::max<int64_t>(0, warmFrames - region.loopStart)) *
            sample->frameBytes();
        if (bytes == 0 || loopBytes + bytes > kLoopPrefetchBudget) continue;
        sample->prefetch(region.loopStart, warmFrames);
        loopBytes += bytes;
    }

    loadProgress_.store(1.0f, std::memory_order_relaxed);
}

void AudioEngine::startBackgroundPrefetch(std::shared_ptr<Instrument> instrument) {
    if (!instrument) return;
    const int slot = instrument->slot & 1;
    std::lock_guard<std::mutex> lock(prefetchMutex_);
    auto& job = prefetchJobs_[static_cast<size_t>(slot)];
    if (job.cancel) job.cancel->store(true, std::memory_order_relaxed);
    if (job.thread.joinable()) job.thread.join();
    auto cancel = std::make_shared<std::atomic<bool>>(false);
    job.cancel = cancel;
    job.thread =
        std::thread([this, instrument = std::move(instrument), cancel] {
            // Keep this below the audio thread and any UI work. Page faults
            // are far cheaper here than inside onAudioReady().
            setpriority(PRIO_PROCESS, 0, 10);
            const Instrument* target = instrument.get();
            std::vector<const Sample*> samples;
            std::unordered_set<const Sample*> seen;
            for (const auto& region : instrument->regions) {
                const Sample* sample = region.sample.get();
                if (sample != nullptr && sample->mappedBytes() > 0 &&
                    seen.insert(sample).second) {
                    samples.push_back(sample);
                }
            }
            std::vector<int64_t> cursors(samples.size(), 0);
            size_t cursorIndex = 0;
            // Bounded sequential warming for material that has not been
            // requested yet. The voice-following path below keeps streaming
            // the windows that are actually being played.
            constexpr size_t kIdleStreamBudget = 512ull * 1024ull * 1024ull;
            size_t idleBytes = 0;
            size_t voiceCursor = 0;
            while (!cancel->load(std::memory_order_relaxed)) {
                if (streamerPaused_.load(std::memory_order_relaxed)) {
                    std::this_thread::sleep_for(std::chrono::milliseconds(80));
                    continue;
                }
                bool followed = false;
                int followedVoices = 0;
                size_t checked = 0;
                const int active = activeVoices_.load(std::memory_order_relaxed);
                const int windowSeconds = active > 48 ? 1 : 2;
                std::array<const Sample*, 16> followedSamples{};
                size_t followedSampleCount = 0;
                while (checked < voices_.size() && followedVoices < 16) {
                    auto& voice = voices_[voiceCursor++ % voices_.size()];
                    ++checked;
                    if (voice.streamInstrument() != target) continue;
                    const Sample* sample = voice.streamSample();
                    if (sample == nullptr || sample->mappedBytes() == 0) continue;
                    bool alreadyFollowed = false;
                    for (size_t i = 0; i < followedSampleCount; ++i) {
                        if (followedSamples[i] == sample) {
                            alreadyFollowed = true;
                            break;
                        }
                    }
                    if (alreadyFollowed) {
                        ++followedVoices;
                        continue;
                    }
                    if (followedSampleCount < followedSamples.size()) {
                        followedSamples[followedSampleCount++] = sample;
                    }
                    const int64_t frames = sample->frames();
                    const int64_t position = voice.streamPosition();
                    if (frames <= 0 || position < 0 || position >= frames) {
                        ++followedVoices;
                        continue;
                    }
                    const int64_t rate = std::max<int64_t>(1, sample->sampleRate());
                    const int64_t window = rate * windowSeconds;
                    const int64_t topUp = rate / (active > 48 ? 4 : 2);
                    const int64_t warmedStart = voice.streamPrefetchStart();
                    const int64_t warmedEnd = voice.streamPrefetchEnd();
                    const bool wrapped = position < warmedStart;
                    if (warmedEnd >= frames && !wrapped) {
                        ++followedVoices;
                        continue;
                    }
                    const bool contiguous =
                        !wrapped && position + topUp < warmedEnd && warmedEnd > 0;
                    if (contiguous) {
                        ++followedVoices;
                        continue;
                    }
                    const int64_t start = wrapped
                                              ? position
                                              : (warmedEnd > position ? warmedEnd : position);
                    const int64_t end = std::min(frames, start + window);
                    if (end > start) {
                        sample->prefetch(start, end);
                        voice.storeStreamPrefetchRange(start, end);
                        followed = true;
                    }
                    ++followedVoices;
                }

                if (!followed && idleBytes < kIdleStreamBudget && !samples.empty()) {
                    for (size_t attempt = 0; attempt < samples.size(); ++attempt) {
                        const size_t index = cursorIndex++ % samples.size();
                        const Sample* sample = samples[index];
                        if (sample == nullptr || sample->mappedBytes() == 0) continue;
                        const int64_t frames = sample->frames();
                        int64_t& cursor = cursors[index];
                        if (cursor >= frames) continue;
                        const int64_t chunkFrames =
                            std::max<int64_t>(1, sample->sampleRate());
                        const int64_t end = std::min(frames, cursor + chunkFrames);
                        const size_t bytes =
                            static_cast<size_t>(end - cursor) * sample->frameBytes();
                        if (idleBytes + bytes > kIdleStreamBudget) {
                            idleBytes = kIdleStreamBudget;
                            break;
                        }
                        sample->prefetch(cursor, end);
                        cursor = end;
                        idleBytes += bytes;
                        followed = true;
                        break;
                    }
                }

                const bool busy = active > 0;
                const int delayMs = followed
                                        ? (active > 48 ? 70 : (active > 24 ? 50 : 40))
                                        : (busy ? 80 : 8);
                std::this_thread::sleep_for(std::chrono::milliseconds(delayMs));
            }
        });
}

void AudioEngine::stopBackgroundPrefetch(int slot) {
    std::lock_guard<std::mutex> lock(prefetchMutex_);
    auto stopJob = [](PrefetchJob& job) {
        if (job.cancel) job.cancel->store(true, std::memory_order_relaxed);
        if (job.thread.joinable()) job.thread.join();
        job.cancel.reset();
    };
    if (slot < 0 || slot > 1) {
        stopJob(prefetchJobs_[0]);
        stopJob(prefetchJobs_[1]);
    } else {
        stopJob(prefetchJobs_[static_cast<size_t>(slot)]);
    }
}

void AudioEngine::trimMemory() {
    clearSf2Cache();
    streamerPaused_.store(true, std::memory_order_relaxed);
    if (activeVoices_.load(std::memory_order_relaxed) > 0 || recorder_.active()) {
        return;
    }
    std::shared_ptr<Performance> performance;
    {
        std::lock_guard<std::mutex> lock(performanceMutex_);
        performance = performance_;
    }
    if (!performance) return;
    std::unordered_set<const Sample*> seen;
    for (const auto& instrument : performance->instruments) {
        if (!instrument) continue;
        for (const auto& region : instrument->regions) {
            const Sample* sample = region.sample.get();
            if (sample == nullptr || !seen.insert(sample).second) continue;
            sample->dropPages();
        }
    }
}

void AudioEngine::resetAudioStats() {
    xRuns_.store(0, std::memory_order_relaxed);
    xRunBaseline_.store(xRunRaw_.load(std::memory_order_relaxed),
                        std::memory_order_relaxed);
    voiceSteals_.store(0, std::memory_order_relaxed);
    voiceDrops_.store(0, std::memory_order_relaxed);
    callbackUsWrite_.store(0, std::memory_order_relaxed);
    for (auto& value : callbackUs_) value.store(0, std::memory_order_relaxed);
}

void AudioEngine::initPerformanceHint() {
    if (hintLibrary_ != nullptr) return;
    hintLibrary_ = ::dlopen("libandroid.so", RTLD_NOW | RTLD_LOCAL);
    if (hintLibrary_ == nullptr) return;
    hintGetManager_ = ::dlsym(hintLibrary_, "APerformanceHint_getManager");
    hintCreateSession_ = ::dlsym(hintLibrary_, "APerformanceHint_createSession");
    hintUpdateTarget_ = ::dlsym(hintLibrary_, "APerformanceHint_updateTargetWorkDuration");
    hintReportActual_ = ::dlsym(hintLibrary_, "APerformanceHint_reportActualWorkDuration");
    hintCloseSession_ = ::dlsym(hintLibrary_, "APerformanceHint_closeSession");
    hintSetThreads_ = ::dlsym(hintLibrary_, "APerformanceHint_setThreads");
}

void AudioEngine::closePerformanceHint() {
    void* session = performanceHintSession_.exchange(nullptr, std::memory_order_acq_rel);
    if (session != nullptr && hintCloseSession_ != nullptr) {
        reinterpret_cast<void (*)(void*)>(hintCloseSession_)(session);
    }
}

void AudioEngine::reportPerformanceHint(int64_t actualNanos, int frames, int rate) {
    (void)frames;
    (void)rate;
    void* session = performanceHintSession_.load(std::memory_order_acquire);
    if (session == nullptr || hintReportActual_ == nullptr || actualNanos <= 0) return;
    reinterpret_cast<int (*)(void*, int64_t)>(hintReportActual_)(session, actualNanos);
}

void AudioEngine::startStatusMonitor() {
    stopStatusMonitor();
    statusMonitorStop_.store(false, std::memory_order_release);
    statusMonitorThread_ = std::thread([this] {
        setpriority(PRIO_PROCESS, 0, 5);
        while (!statusMonitorStop_.load(std::memory_order_acquire)) {
            std::this_thread::sleep_for(std::chrono::milliseconds(400));
            if (statusMonitorStop_.load(std::memory_order_acquire)) break;

            std::shared_ptr<oboe::AudioStream> stream;
            {
                std::lock_guard<std::mutex> lock(streamMutex_);
                stream = stream_;
            }
            if (stream) {
                const auto xrun = stream->getXRunCount();
                if (xrun) {
                    const int raw = std::max(0, xrun.value());
                    xRunRaw_.store(raw, std::memory_order_relaxed);
                    const int displayed = std::max(
                        xRuns_.load(std::memory_order_relaxed),
                        std::max(0, raw - xRunBaseline_.load(std::memory_order_relaxed)));
                    xRuns_.store(displayed, std::memory_order_relaxed);
                }
            }
            // Retire old instrument snapshots on this low-priority thread,
            // never on the UI thread that polls statusJson().
            collectRetiredPerformances();

            // Create the Android Dynamic Performance Framework session on a
            // background thread, once the audio callback has published its
            // thread id. It is only available on Android 13+.
            if (hintGetManager_ != nullptr && hintCreateSession_ != nullptr &&
                performanceHintSession_.load(std::memory_order_relaxed) == nullptr) {
                const int32_t threadId = audioThreadId_.load(std::memory_order_relaxed);
                const int frames = lastCallbackFrames_.load(std::memory_order_relaxed);
                const int rate = sampleRate_.load(std::memory_order_relaxed);
                if (threadId > 0 && frames > 0 && rate > 0) {
                    auto* manager = reinterpret_cast<void* (*)()>(hintGetManager_)();
                    if (manager != nullptr) {
                        const int64_t target =
                            static_cast<int64_t>(frames) * 1000000000LL / rate;
                        performanceHintTargetNanos_.store(target, std::memory_order_relaxed);
                        auto* session = reinterpret_cast<void* (*)(
                            void*, const int32_t*, size_t, int64_t)>(hintCreateSession_)(
                            manager, &threadId, 1, std::max<int64_t>(1, target));
                        if (session != nullptr) {
                            performanceHintSession_.store(session,
                                                          std::memory_order_release);
                        }
                    }
                }
            } else if (hintUpdateTarget_ != nullptr) {
                void* session = performanceHintSession_.load(std::memory_order_acquire);
                const int frames = lastCallbackFrames_.load(std::memory_order_relaxed);
                const int rate = sampleRate_.load(std::memory_order_relaxed);
                if (session != nullptr && frames > 0 && rate > 0) {
                    const int64_t target =
                        static_cast<int64_t>(frames) * 1000000000LL / rate;
                    if (target != performanceHintTargetNanos_.load(
                                      std::memory_order_relaxed)) {
                        performanceHintTargetNanos_.store(target,
                                                          std::memory_order_relaxed);
                        reinterpret_cast<int (*)(void*, int64_t)>(hintUpdateTarget_)(
                            session, std::max<int64_t>(1, target));
                    }
                }
            }
        }
    });
}

void AudioEngine::stopStatusMonitor() {
    statusMonitorStop_.store(true, std::memory_order_release);
    if (statusMonitorThread_.joinable()) statusMonitorThread_.join();
}

void AudioEngine::installInstrument(int slot, std::shared_ptr<Instrument> instrument) {
    slot = clampi(slot, 0, 1);
    // Fade only the voices that belong to the replaced slot. The audio thread
    // consumes this event in its next callback, so no voice state is touched
    // from the loader thread.
    Event stop;
    stop.type = EventType::StopSlot;
    stop.data1 = static_cast<uint8_t>(slot);
    events_.push(stop);

    std::lock_guard<std::mutex> lock(performanceMutex_);
    std::shared_ptr<Performance> old = performance_;
    auto next = std::make_shared<Performance>();
    if (old) *next = *old;
    next->instruments[slot] = std::move(instrument);
    next->generation = performanceGeneration_.fetch_add(1, std::memory_order_relaxed) + 1;
    performance_ = next;
    audioPerformance_.store(next.get(), std::memory_order_release);
    if (old) {
        retiredPerformances_.push_back(
            RetiredPerformance{std::move(old), callbackSerial_.load(std::memory_order_acquire),
                               slot});
    }
}

void AudioEngine::collectRetiredPerformances() {
    std::lock_guard<std::mutex> lock(performanceMutex_);
    const uint64_t serial = callbackSerial_.load(std::memory_order_acquire);
    const bool running = running_.load(std::memory_order_acquire);
    for (auto it = retiredPerformances_.begin(); it != retiredPerformances_.end();) {
        const bool audioMovedOn = !running || serial >= it->retireSerial + 2;
        const bool slotIdle = !running ||
                              slotActiveVoices_[it->slot].load(std::memory_order_relaxed) == 0;
        if (audioMovedOn && slotIdle) {
            it = retiredPerformances_.erase(it);
        } else {
            ++it;
        }
    }
}

void AudioEngine::unloadInstrument(int slot) {
    stopBackgroundPrefetch(slot);
    if (slot < 0 || slot > 1) {
        installInstrument(0, nullptr);
        installInstrument(1, nullptr);
    } else {
        installInstrument(slot, nullptr);
    }
    if (!running_.load()) {
        clearVoices();
        collectRetiredPerformances();
    }
}

void AudioEngine::noteOn(int note, int velocity, int channel) {
    streamerPaused_.store(false, std::memory_order_relaxed);
    Event event;
    event.type = EventType::NoteOn;
    event.channel = static_cast<uint8_t>(clampi(channel, 0, 15));
    event.data1 = static_cast<uint8_t>(clampi(note, 0, 127));
    event.data2 = static_cast<uint8_t>(clampi(velocity, 0, 127));
    events_.push(event);
}

void AudioEngine::noteOff(int note, int channel) {
    Event event;
    event.type = EventType::NoteOff;
    event.channel = static_cast<uint8_t>(clampi(channel, 0, 15));
    event.data1 = static_cast<uint8_t>(clampi(note, 0, 127));
    events_.push(event);
}

void AudioEngine::controlChange(int channel, int controller, int value) {
    Event event;
    event.type = EventType::ControlChange;
    event.channel = static_cast<uint8_t>(clampi(channel, 0, 15));
    event.data1 = static_cast<uint8_t>(clampi(controller, 0, 127));
    event.data2 = static_cast<uint8_t>(clampi(value, 0, 127));
    events_.push(event);
}

void AudioEngine::channelPressure(int channel, int value) {
    Event event;
    event.type = EventType::ChannelPressure;
    event.channel = static_cast<uint8_t>(clampi(channel, 0, 15));
    event.data1 = static_cast<uint8_t>(clampi(value, 0, 127));
    events_.push(event);
}

void AudioEngine::polyPressure(int note, int value, int channel) {
    Event event;
    event.type = EventType::PolyPressure;
    event.channel = static_cast<uint8_t>(clampi(channel, 0, 15));
    event.data1 = static_cast<uint8_t>(clampi(note, 0, 127));
    event.data2 = static_cast<uint8_t>(clampi(value, 0, 127));
    events_.push(event);
}

void AudioEngine::pitchBend(int channel, int value) {
    Event event;
    event.type = EventType::PitchBend;
    event.channel = static_cast<uint8_t>(clampi(channel, 0, 15));
    event.value = clampi(value, 0, 16383);
    events_.push(event);
}

void AudioEngine::allNotesOff() {
    Event event;
    event.type = EventType::AllNotesOff;
    events_.push(event);
}

void AudioEngine::allSoundOff() {
    Event event;
    event.type = EventType::AllSoundOff;
    events_.push(event);
}

std::string AudioEngine::startRecording(const std::string& path, RecordingFormat format) {
    if (!running_.load(std::memory_order_acquire)) {
        return "{\"ok\":false,\"error\":\"audio engine is not running\"}";
    }
    if (recorder_.active()) {
        return "{\"ok\":false,\"error\":\"a recording is already in progress\"}";
    }
    const int rate = sampleRate_.load(std::memory_order_relaxed);
    std::string error;
    if (!recorder_.start(path, rate, format, error)) {
        return "{\"ok\":false,\"error\":\"" + jsonEscape(error) + "\"}";
    }
    std::ostringstream json;
    json << "{\"ok\":true,\"sampleRate\":" << rate << "}";
    return json.str();
}

std::string AudioEngine::stopRecording() {
    recorder_.stop();
    const long long frames = recorder_.lastFrames();
    const int rate = recorder_.sampleRate();
    const double seconds = rate > 0 ? static_cast<double>(frames) / static_cast<double>(rate) : 0.0;
    std::ostringstream json;
    json << "{\"ok\":true,\"frames\":" << frames
         << ",\"seconds\":" << seconds
         << ",\"dropped\":" << recorder_.lastDropped()
         << ",\"sampleRate\":" << rate << "}";
    return json.str();
}

oboe::DataCallbackResult AudioEngine::onAudioReady(oboe::AudioStream* audioStream, void* audioData,
                                                   int32_t numFrames) {
    auto* output = static_cast<float*>(audioData);
    if (output == nullptr || numFrames <= 0) return oboe::DataCallbackResult::Continue;
    const bool trace = tracingEnabled();
    TraceSection callbackTrace("sfz.audio.callback", trace);
    const auto callbackStart = std::chrono::steady_clock::now();
    enableFlushToZero();
    callbackSerial_.fetch_add(1, std::memory_order_relaxed);
    lastCallbackFrames_.store(numFrames, std::memory_order_relaxed);
    if (audioThreadId_.load(std::memory_order_relaxed) == 0) {
        audioThreadId_.store(static_cast<pid_t>(::syscall(SYS_gettid)),
                             std::memory_order_relaxed);
    }
    std::fill(output, output + static_cast<size_t>(numFrames) * 2, 0.0f);

    Performance* performance = audioPerformance_.load(std::memory_order_acquire);

    {
        TraceSection eventTrace("sfz.audio.events", trace);
        Event batch[256];
        int count = 0;
        while ((count = events_.popAll(batch, 256)) > 0) {
            for (int i = 0; i < count; ++i) {
                handleEvent(batch[i], performance, static_cast<double>(sampleRate_.load()));
            }
        }
    }

    const float slotGains[2] = {
        dbToGain(slotGainDb_[0].load(std::memory_order_relaxed)),
        dbToGain(slotGainDb_[1].load(std::memory_order_relaxed))
    };
    const int slotTransposes[2] = {
        slotTranspose_[0].load(std::memory_order_relaxed),
        slotTranspose_[1].load(std::memory_order_relaxed)
    };
    {
    TraceSection voiceTrace("sfz.audio.voices", trace);
    // Snapshot the controller state once per block. Voices consume this
    // instead of rebuilding a modulator source state for every render call.
    std::array<Sf2ModSourceState, 16> modStates{};
    for (size_t ch = 0; ch < modStates.size(); ++ch) {
        const auto& channel = channels_[ch];
        auto& state = modStates[ch];
        state.cc = channel.cc.data();
        state.channelPressure = channel.channelPressure;
        state.polyPressure = channel.polyPressure;
        state.pitchWheel =
            clampf((static_cast<float>(channel.bendRaw) - 8192.0f) / 8192.0f, -1.0f, 1.0f);
        state.pitchWheelRange = channel.bendRange;
        state.revision = channel.revision;
    }
    for (auto& voice : voices_) {
        if (!voice.active()) continue;
        const auto& channel = channels_[voice.channel()];
        const float bend = clampf(static_cast<float>(channel.bendRaw - 8192) / 8192.0f, -1.0f,
                                  1.0f) * channel.bendRange;
        const int voiceSlot = voice.slot() & 1;
        voice.renderAdd(output, numFrames, bend,
                        channel.volume * channel.expression * channel.softPedal,
                        channel.modWheel, channel.pan, channel.filterCutoffCents,
                        channel.filterResonanceDb, slotGains[voiceSlot],
                        slotTransposes[voiceSlot],
                        modStates[static_cast<size_t>(voice.channel())]);
    }
    }

    // Some SoundFonts (and especially reverse/soundboard samples) contain a
    // DC offset. Retriggering those samples produces a low-frequency thump on
    // every attack. A gentle one-pole DC blocker removes it without touching
    // the audible bass range.
    constexpr float kDcPole = 0.9995f;
    {
        TraceSection dcTrace("sfz.audio.dc", trace);
        for (int i = 0; i < numFrames; ++i) {
            const float inL = output[static_cast<size_t>(i) * 2];
            const float inR = output[static_cast<size_t>(i) * 2 + 1];
            const float outL = inL - dcX1L_ + kDcPole * dcY1L_;
            const float outR = inR - dcX1R_ + kDcPole * dcY1R_;
            dcX1L_ = inL;
            dcX1R_ = inR;
            dcY1L_ = outL;
            dcY1R_ = outR;
            output[static_cast<size_t>(i) * 2] = outL;
            output[static_cast<size_t>(i) * 2 + 1] = outR;
        }
    }

    {
        TraceSection effectsTrace("sfz.audio.effects", trace);
        effects_.process(output, numFrames,
                         dbToGain(masterGainDb_.load(std::memory_order_relaxed)));
    }
    {
        TraceSection recordTrace("sfz.audio.record", trace);
        if (recordMetronome_.load(std::memory_order_relaxed)) {
            metronome_.process(output, numFrames);
            recorder_.capture(output, numFrames);
        } else {
            recorder_.capture(output, numFrames);
            metronome_.process(output, numFrames);
        }
    }
    {
        TraceSection meterTrace("sfz.audio.meters", trace);
        updateMeters(output, numFrames);
    }

    int slotCounts[2] = {0, 0};
    for (const auto& voice : voices_) {
        if (voice.active()) ++slotCounts[voice.slot() & 1];
    }
    slotActiveVoices_[0].store(slotCounts[0], std::memory_order_relaxed);
    slotActiveVoices_[1].store(slotCounts[1], std::memory_order_relaxed);
    activeVoices_.store(slotCounts[0] + slotCounts[1], std::memory_order_relaxed);
    if (trace) {
        traceCounter("sfz.audio.active_voices", slotCounts[0] + slotCounts[1]);
    }

    const int rate = sampleRate_.load(std::memory_order_relaxed);
    if (rate > 0) {
        const auto callbackEnd = std::chrono::steady_clock::now();
        const auto elapsedNs = std::chrono::duration_cast<std::chrono::nanoseconds>(
                                   callbackEnd - callbackStart)
                                   .count();
        const double elapsed = static_cast<double>(elapsedNs) / 1.0e9;
        const double deadline = static_cast<double>(numFrames) / static_cast<double>(rate);
        const float load = deadline > 0.0
                               ? clampf(static_cast<float>(elapsed / deadline), 0.0f, 4.0f)
                               : 0.0f;
        const float smoothed =
            dspLoad_.load(std::memory_order_relaxed) * 0.9f + load * 0.1f;
        dspLoad_.store(smoothed, std::memory_order_relaxed);
        if (trace) {
            traceCounter("sfz.audio.dsp_load_permille",
                         static_cast<int64_t>(smoothed * 1000.0f));
        }
        const uint32_t micros = static_cast<uint32_t>(
            std::min<int64_t>(elapsedNs / 1000, std::numeric_limits<uint32_t>::max()));
        const uint32_t write = callbackUsWrite_.load(std::memory_order_relaxed);
        callbackUs_[write & 511u].store(micros, std::memory_order_relaxed);
        callbackUsWrite_.store(write + 1, std::memory_order_relaxed);
        reportPerformanceHint(elapsedNs, numFrames, rate);

        if (adaptiveWarmupCallbacks_ > 0) {
            --adaptiveWarmupCallbacks_;
        } else {
            const int requested =
                clampi(polyphony_.load(std::memory_order_relaxed), 8, kMaxPolyphony);
            int limit = clampi(effectivePolyphony_.load(std::memory_order_relaxed), 8,
                               kMaxPolyphony);
            if (load > 1.0f) {
                limit = std::max(16, limit - std::max(16, limit / 4));
                highLoadCallbacks_ = 0;
                lowLoadFrames_ = 0;
            } else if (load > 0.82f) {
                if (++highLoadCallbacks_ >= 3) {
                    limit = std::max(16, limit - std::max(8, limit / 8));
                    highLoadCallbacks_ = 0;
                    lowLoadFrames_ = 0;
                }
            } else {
                highLoadCallbacks_ = 0;
                if (load < 0.55f) {
                    lowLoadFrames_ += numFrames;
                    if (lowLoadFrames_ >= rate) {
                        const int step = requested > 256 ? 32 : (requested > 128 ? 16 : 8);
                        limit = std::min(requested, limit + step);
                        lowLoadFrames_ = 0;
                    }
                } else {
                    lowLoadFrames_ = 0;
                }
            }
            const int lower = std::min(16, requested);
            limit = clampi(limit, lower, requested);
            effectivePolyphony_.store(limit, std::memory_order_relaxed);
        }
    }

    if (rate > 0) {
        playbackTime_ += static_cast<double>(numFrames) / static_cast<double>(rate);
    }
    (void)audioStream;
    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::handleEvent(const Event& event, Performance* performance, double sampleRate) {
    auto& channel = channels_[event.channel];
    switch (event.type) {
        case EventType::NoteOn: {
            if (event.data2 == 0) {
                releaseNote(performance, event.data1, event.channel, channel.sustain);
                return;
            }
            if (performance == nullptr) return;
            noteOnTime_[event.channel][event.data1] = playbackTime_;
            lastRegionsTriggered_.store(0, std::memory_order_relaxed);
            const int mode = performanceMode_.load(std::memory_order_relaxed);
            const int split = splitNote_.load(std::memory_order_relaxed);
            for (int slot = 0; slot < 2; ++slot) {
                auto& instrument = performance->instruments[slot];
                if (!instrument) continue;
                const int note = event.data1;
                bool play = mode == 1 || (mode == 0 ? slot == 0
                                                     : (note < split ? slot == 0 : slot == 1));
                if (mode == 2 && !performance->instruments[0]) play = slot == 1;
                if (mode == 2 && !performance->instruments[1]) play = slot == 0;
                if (!play) continue;
                if (instrument->switchNotes[static_cast<size_t>(note)] != 0) {
                    instrument->previousSwitch = instrument->currentSwitch;
                    instrument->currentSwitch = note;
                    continue;
                }
                triggerNoteOn(*performance, note, event.data2, event.channel, slot,
                              *instrument);
            }
            break;
        }
        case EventType::NoteOff:
            releaseNote(performance, event.data1, event.channel, channel.sustain);
            break;
        case EventType::ControlChange: {
            const int cc = event.data1;
            const int value = event.data2;
            const uint64_t controllerRevision = channel.revision + 1;
            channel.revision = controllerRevision;
            if (cc >= 0 && cc < 128) {
                channel.cc[static_cast<size_t>(cc)] = static_cast<float>(value) / 127.0f;
            }
            if (cc == 1) {
                channel.modWheel = static_cast<float>(value) / 127.0f;
            } else if (cc == 7) {
                channel.volume = std::pow(static_cast<float>(value) / 127.0f, 2.0f);
            } else if (cc == 10) {
                channel.pan = clampf((static_cast<float>(value) - 64.0f) / 63.0f, -1.0f, 1.0f);
            } else if (cc == 11) {
                channel.expression = std::pow(static_cast<float>(value) / 127.0f, 1.5f);
            } else if (cc == 64) {
                const bool wasOn = channel.sustain;
                channel.sustain = value >= 64;
                if (wasOn && !channel.sustain) handleSustainOff(performance, event.channel);
            } else if (cc == 67) {
                channel.softPedal = value >= 64 ? dbToGain(-6.0f) : 1.0f;
            } else if (cc == 71) {
                channel.filterResonanceDb =
                    (static_cast<float>(value) - 64.0f) / 64.0f * 12.0f;
            } else if (cc == 74) {
                channel.filterCutoffCents =
                    (static_cast<float>(value) - 64.0f) / 64.0f * 4800.0f;
            } else if (cc == 100) {
                channel.rpnLsb = value;
            } else if (cc == 101) {
                channel.rpnMsb = value;
            } else if (cc == 6) {
                channel.dataMsb = value;
                if (channel.rpnMsb == 0 && channel.rpnLsb == 0) {
                    channel.bendRange = clampf(
                        static_cast<float>(channel.dataMsb) +
                            static_cast<float>(channel.dataLsb) / 100.0f,
                        0.0f, 24.0f);
                }
            } else if (cc == 38) {
                channel.dataLsb = value;
                if (channel.rpnMsb == 0 && channel.rpnLsb == 0) {
                    channel.bendRange = clampf(
                        static_cast<float>(channel.dataMsb) +
                            static_cast<float>(channel.dataLsb) / 100.0f,
                        0.0f, 24.0f);
                }
            } else if (cc == 120) {
                stopChannelVoices(event.channel, true);
            } else if (cc == 121) {
                const bool wasSustain = channel.sustain;
                const float keepBendRange = pitchBendRange_.load(std::memory_order_relaxed);
                channel = ChannelState{};
                channel.bendRange = keepBendRange;
                channel.revision = controllerRevision;
                if (wasSustain) handleSustainOff(performance, event.channel);
            } else if (cc == 123) {
                stopChannelVoices(event.channel, false);
            }
            break;
        }
        case EventType::ChannelPressure:
            ++channel.revision;
            channel.channelPressure = static_cast<float>(event.data1) / 127.0f;
            break;
        case EventType::PolyPressure:
            ++channel.revision;
            channel.polyPressure = static_cast<float>(event.data2) / 127.0f;
            break;
        case EventType::PitchBend:
            ++channel.revision;
            channel.bendRaw = event.value;
            break;
        case EventType::AllNotesOff:
            for (auto& ch : channels_) {
                ch.sustain = false;
            }
            for (auto& voice : voices_) {
                if (voice.active()) voice.release(false);
            }
            break;
        case EventType::AllSoundOff:
            for (auto& voice : voices_) {
                if (voice.active()) voice.steal();
            }
            break;
        case EventType::ResetControllers: {
            const float keepBendRange = pitchBendRange_.load(std::memory_order_relaxed);
            for (auto& ch : channels_) {
                const uint64_t revision = ch.revision + 1;
                ch = ChannelState{};
                ch.bendRange = keepBendRange;
                ch.revision = revision;
            }
            for (auto& voice : voices_) {
                if (voice.active() && voice.sustained()) voice.release(false);
            }
            break;
        }
        case EventType::StopSlot: {
            const int slot = event.data1;
            for (auto& voice : voices_) {
                if (voice.active() && voice.slot() == slot) voice.steal();
            }
            break;
        }
    }
}

uint32_t AudioEngine::nextRandom() {
    uint64_t x = randomState_;
    x ^= x >> 12;
    x ^= x << 25;
    x ^= x >> 27;
    randomState_ = x;
    return static_cast<uint32_t>((x * 2685821657736338717ull) >> 32);
}

bool AudioEngine::chancePasses(const Region& region) {
    if (region.chancePercent >= 100) return true;
    if (region.chancePercent <= 0) return false;
    return static_cast<int>(nextRandom() % 100u) < region.chancePercent;
}

double AudioEngine::noteHoldSeconds(int note, int channel) const {
    if (channel < 0 || channel >= 16 || note < 0 || note > 127) return 0.0;
    const double start = noteOnTime_[static_cast<size_t>(channel)][static_cast<size_t>(note)];
    const double held = playbackTime_ - start;
    return std::isfinite(held) && held > 0.0 ? std::min(held, 3600.0) : 0.0;
}

void AudioEngine::triggerNoteOn(Performance&, int note, int velocity, int channel, int slot,
                                Instrument& instrument) {
    const int rrIndex = channel * 128 + note;
    const uint32_t safeNote = static_cast<uint32_t>(clampi(note, 0, 127));
    const float slotGain = dbToGain(slotGainDb_[slot & 1].load(std::memory_order_relaxed));
    const int slotTranspose = slotTranspose_[slot & 1].load(std::memory_order_relaxed);

    // Retriggering the same key while its previous voices are still held (or
    // sustained) should replace them instead of piling up an ever-growing
    // stack. On a long piano sample this buildup is what makes fast repeated
    // notes overload the engine and produce clicks/low-frequency thumps.
    for (auto& voice : voices_) {
        if (!voice.active() || voice.slot() != slot || voice.channel() != channel ||
            voice.note() != note) {
            continue;
        }
        // Keep dedicated release-trigger samples (pedal/damper noise) intact;
        // they are part of the previous note's tail. Everything else for this
        // key is replaced so fast repeats do not stack dozens of nearly
        // identical voices.
        if (voice.region() != nullptr && voice.region()->trigger == Trigger::Release) continue;
        voice.steal();
    }

    int maxSequence = 0;
    int matchingRegions = 0;
    auto considerRegion = [&](uint32_t index) {
        const auto& region = instrument.regions[index];
        if (regionMatches(region.definition, note, velocity, instrument, Trigger::Attack, 1, true)) {
            maxSequence = std::max(maxSequence, region.definition.sequenceLength);
            ++matchingRegions;
        }
    };
    for (uint32_t index : instrument.broadAttack) considerRegion(index);
    for (uint32_t index : instrument.attackByNote[safeNote]) considerRegion(index);
    lastRegionsTriggered_.fetch_add(matchingRegions, std::memory_order_relaxed);

    int sequencePosition = 0;
    if (maxSequence > 0) {
        sequencePosition = static_cast<int>(instrument.roundRobin[rrIndex] % maxSequence) + 1;
        instrument.roundRobin[rrIndex] = (instrument.roundRobin[rrIndex] + 1) % 1000003u;
    }

    int chokeGroups[24];
    int chokeCount = 0;
    int playableRegions = 0;
    float totalGain = 0.0f;
    float totalEnergy = 0.0f;
    std::array<const Sample*, 8> uniqueSamples{};
    int uniqueSampleCount = 0;
    auto collectChoke = [&](uint32_t index) {
        const auto& region = instrument.regions[index];
        if (!regionMatches(region.definition, note, velocity, instrument, Trigger::Attack,
                           sequencePosition, maxSequence == 0)) {
            return;
        }
        ++playableRegions;
        totalGain += region.definition.gainLinear;
        totalEnergy += region.definition.gainLinear * region.definition.gainLinear;
        if (uniqueSampleCount < static_cast<int>(uniqueSamples.size())) {
            const Sample* sample = region.sample.get();
            bool found = false;
            for (int i = 0; i < uniqueSampleCount; ++i) {
                if (uniqueSamples[static_cast<size_t>(i)] == sample) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                uniqueSamples[static_cast<size_t>(uniqueSampleCount++)] = sample;
            }
        } else if (uniqueSampleCount == static_cast<int>(uniqueSamples.size())) {
            const Sample* sample = region.sample.get();
            bool found = false;
            for (const Sample* known : uniqueSamples) {
                if (known == sample) {
                    found = true;
                    break;
                }
            }
            if (!found) ++uniqueSampleCount;
        }
        const int offBy = region.definition.offBy;
        if (offBy > 0) {
            bool exists = false;
            for (int i = 0; i < chokeCount; ++i) {
                if (chokeGroups[i] == offBy) {
                    exists = true;
                    break;
                }
            }
            if (!exists && chokeCount < 24) chokeGroups[chokeCount++] = offBy;
        }
    };
    for (uint32_t index : instrument.broadAttack) collectChoke(index);
    for (uint32_t index : instrument.attackByNote[safeNote]) collectChoke(index);
    for (int i = 0; i < chokeCount; ++i) {
        chokeGroup(instrument, slot, chokeGroups[i], channel);
    }

    const int noteVoiceLimit =
        std::min({clampi(polyphony_.load(std::memory_order_relaxed), 8, kMaxPolyphony),
                  clampi(effectivePolyphony_.load(std::memory_order_relaxed), 8, kMaxPolyphony),
                  clampi(maxLayersPerNote_.load(std::memory_order_relaxed), 1, kMaxLayersPerNote)});
    bool exhausted = false;
    int started = 0;
    float startedGain = 0.0f;
    float startedEnergy = 0.0f;
    std::array<Voice*, kMaxPolyphony> startedVoices{};
    auto startRegion = [&](uint32_t index) {
        if (exhausted) return;
        if (started >= noteVoiceLimit) {
            voiceDrops_.fetch_add(1, std::memory_order_relaxed);
            exhausted = true;
            return;
        }
        const auto& region = instrument.regions[index];
        if (!regionMatches(region.definition, note, velocity, instrument, Trigger::Attack,
                           sequencePosition, maxSequence == 0)) {
            return;
        }
        if (region.definition.disabled) return;
        if (!chancePasses(region.definition)) return;
        if (region.definition.notePolyphony > 0) {
            int sameRegion = 0;
            Voice* oldest = nullptr;
            uint64_t oldestOrder = std::numeric_limits<uint64_t>::max();
            for (auto& candidate : voices_) {
                if (!candidate.active() || candidate.slot() != slot ||
                    candidate.channel() != channel || candidate.note() != note ||
                    candidate.region() != &region.definition) {
                    continue;
                }
                ++sameRegion;
                if (candidate.order() < oldestOrder) {
                    oldestOrder = candidate.order();
                    oldest = &candidate;
                }
            }
            if (sameRegion >= region.definition.notePolyphony && oldest != nullptr) {
                oldest->steal();
            }
        }
        Voice* voice = allocateVoice();
        if (voice == nullptr) {
            voiceDrops_.fetch_add(1, std::memory_order_relaxed);
            exhausted = true;
            return;
        }
        const ChannelState& channelState = channels_[static_cast<size_t>(clampi(channel, 0, 15))];
        Sf2ModSourceState modState;
        modState.note = note;
        modState.velocity = velocity;
        modState.cc = channelState.cc.data();
        modState.channelPressure = channelState.channelPressure;
        modState.polyPressure = channelState.polyPressure;
        modState.pitchWheel =
            clampf((static_cast<float>(channelState.bendRaw) - 8192.0f) / 8192.0f, -1.0f, 1.0f);
        modState.pitchWheelRange = channelState.bendRange;
        modState.revision = channelState.revision;
        voice->start(&region.definition, region.sample.get(), &instrument, slot, note, velocity,
                     channel, static_cast<double>(sampleRate_.load()), true, ++voiceOrder_,
                     slotGain, slotTranspose, modState);
        startedGain += region.definition.gainLinear;
        startedEnergy += region.definition.gainLinear * region.definition.gainLinear;
        if (started < static_cast<int>(startedVoices.size())) {
            startedVoices[static_cast<size_t>(started)] = voice;
        }
        ++started;
    };
    for (uint32_t index : instrument.broadAttack) startRegion(index);
    for (uint32_t index : instrument.attackByNote[safeNote]) startRegion(index);

    // If the note had more playable regions than the engine could start,
    // compensate the energy loss so a heavily layered SF2 does not become
    // quiet simply because layers were capped. Correlated layers add
    // linearly; independent samples add in RMS. The number of distinct
    // samples gives a conservative blend between the two.
    if (started > 0 && totalGain > startedGain + 0.0001f && startedGain > 0.000001f) {
        const float linearRatio = totalGain / startedGain;
        const float energyRatio =
            startedEnergy > 0.0000001f ? std::sqrt(totalEnergy / startedEnergy) : 1.0f;
        const int distinct = std::max(1, uniqueSampleCount);
        const float correlatedWeight =
            distinct <= static_cast<int>(uniqueSamples.size()) ? 1.0f / static_cast<float>(distinct)
                                                              : 0.0f;
        float compensation = energyRatio;
        if (energyRatio > 0.0001f && linearRatio > 0.0001f) {
            compensation =
                energyRatio * std::pow(linearRatio / energyRatio, correlatedWeight);
        }
        compensation = clampf(compensation, 1.0f, 8.0f);
        for (int i = 0; i < started; ++i) {
            if (startedVoices[static_cast<size_t>(i)] != nullptr) {
                startedVoices[static_cast<size_t>(i)]->setLayerGain(compensation);
            }
        }
    }
}

void AudioEngine::triggerReleaseRegions(const Instrument& instrument, int slot, int note,
                                        int velocity, int channel) {
    const uint32_t safeNote = static_cast<uint32_t>(clampi(note, 0, 127));
    const double holdSeconds = noteHoldSeconds(note, channel);
    const float slotGain = dbToGain(slotGainDb_[slot & 1].load(std::memory_order_relaxed));
    const int slotTranspose = slotTranspose_[slot & 1].load(std::memory_order_relaxed);
    const int noteVoiceLimit =
        std::min({clampi(polyphony_.load(std::memory_order_relaxed), 8, kMaxPolyphony),
                  clampi(effectivePolyphony_.load(std::memory_order_relaxed), 8, kMaxPolyphony),
                  clampi(maxLayersPerNote_.load(std::memory_order_relaxed), 1, kMaxLayersPerNote)});
    bool exhausted = false;
    int started = 0;
    auto startRegion = [&](uint32_t index) {
        if (exhausted) return;
        if (started >= noteVoiceLimit) {
            voiceDrops_.fetch_add(1, std::memory_order_relaxed);
            exhausted = true;
            return;
        }
        const auto& region = instrument.regions[index];
        if (!regionMatches(region.definition, note, velocity, instrument, Trigger::Release, 1, true)) {
            return;
        }
        if (region.definition.disabled) return;
        if (!chancePasses(region.definition)) return;
        Voice* voice = allocateVoice();
        if (voice == nullptr) {
            voiceDrops_.fetch_add(1, std::memory_order_relaxed);
            exhausted = true;
            return;
        }
        const ChannelState& channelState =
            channels_[static_cast<size_t>(clampi(channel, 0, 15))];
        Sf2ModSourceState modState;
        modState.note = note;
        modState.velocity = velocity;
        modState.cc = channelState.cc.data();
        modState.channelPressure = channelState.channelPressure;
        modState.polyPressure = channelState.polyPressure;
        modState.pitchWheel =
            clampf((static_cast<float>(channelState.bendRaw) - 8192.0f) / 8192.0f, -1.0f, 1.0f);
        modState.pitchWheelRange = channelState.bendRange;
        modState.revision = channelState.revision;
        voice->start(&region.definition, region.sample.get(), &instrument, slot, note, velocity,
                     channel, static_cast<double>(sampleRate_.load()), false, ++voiceOrder_,
                     slotGain, slotTranspose, modState);
        if (region.definition.rtDecayDbPerSecond > 0.0f && holdSeconds > 0.0) {
            // rt_decay attenuates release samples according to how long the
            // key was held, which is how real piano/damper noise behaves.
            const float gain = dbToGain(-region.definition.rtDecayDbPerSecond *
                                        static_cast<float>(holdSeconds));
            voice->setLayerGain(gain);
        }
        ++started;
    };
    for (uint32_t index : instrument.broadRelease) startRegion(index);
    for (uint32_t index : instrument.releaseByNote[safeNote]) startRegion(index);
}

void AudioEngine::releaseNote(Performance* performance, int note, int channel,
                              bool sustainHeld) {
    (void)performance;
    bool heldFound = false;
    int releaseVelocity = 100;
    const Instrument* instruments[4]{};
    int slots[4]{};
    int sourceCount = 0;
    for (auto& voice : voices_) {
        if (!voice.active() || voice.channel() != channel || voice.note() != note) continue;
        if (voice.keyHeld()) {
            heldFound = true;
            releaseVelocity = voice.velocity();
            voice.keyReleased(sustainHeld);
            const Instrument* source = voice.instrument();
            if (source != nullptr) {
                bool known = false;
                for (int i = 0; i < sourceCount; ++i) {
                    if (instruments[i] == source && slots[i] == voice.slot()) {
                        known = true;
                        break;
                    }
                }
                if (!known && sourceCount < static_cast<int>(std::size(instruments))) {
                    instruments[sourceCount] = source;
                    slots[sourceCount] = voice.slot();
                    ++sourceCount;
                }
            }
        }
    }
    if (!sustainHeld && heldFound) {
        for (int i = 0; i < sourceCount; ++i) {
            triggerReleaseRegions(*instruments[i], slots[i], note, releaseVelocity, channel);
        }
    }
}

void AudioEngine::handleSustainOff(Performance* performance, int channel) {
    (void)performance;
    struct PendingRelease {
        const Instrument* instrument;
        int slot;
        int note;
        int velocity;
    };
    PendingRelease pending[256];
    int count = 0;
    for (auto& voice : voices_) {
        if (!voice.active() || voice.channel() != channel || !voice.sustained()) continue;
        const Instrument* source = voice.instrument();
        bool known = false;
        if (source != nullptr) {
            for (int i = 0; i < count; ++i) {
                if (pending[i].instrument == source && pending[i].slot == voice.slot() &&
                    pending[i].note == voice.note()) {
                    known = true;
                    break;
                }
            }
            if (!known && count < static_cast<int>(std::size(pending))) {
                pending[count++] = {source, voice.slot(), voice.note(), voice.velocity()};
            }
        }
        voice.keyReleased(false);
    }
    for (int i = 0; i < count; ++i) {
        triggerReleaseRegions(*pending[i].instrument, pending[i].slot, pending[i].note,
                              pending[i].velocity, channel);
    }
}

void AudioEngine::stopChannelVoices(int channel, bool immediate) {
    for (auto& voice : voices_) {
        if (!voice.active()) continue;
        if (channel >= 0 && voice.channel() != channel) continue;
        if (immediate) {
            voice.steal();
        } else {
            voice.release(false);
        }
    }
}

void AudioEngine::chokeGroup(Instrument& instrument, int slot, int group, int channel) {
    (void)instrument;
    if (group <= 0) return;
    for (auto& voice : voices_) {
        if (!voice.active() || voice.slot() != slot || voice.channel() != channel ||
            voice.region() == nullptr) {
            continue;
        }
        if (voice.region()->group == group) voice.choke();
    }
}

Voice* AudioEngine::allocateVoice() {
    const int requested = clampi(polyphony_.load(std::memory_order_relaxed), 8, kMaxPolyphony);
    const int adaptive =
        clampi(effectivePolyphony_.load(std::memory_order_relaxed), 8, kMaxPolyphony);
    const int limit = std::min(requested, adaptive);
    Voice* freeVoice = nullptr;
    Voice* victim = nullptr;
    Voice* fadingVictim = nullptr;
    float lowestFade = 2.0f;
    int sounding = 0;
    int bestPriority = 10;
    uint64_t bestOrder = std::numeric_limits<uint64_t>::max();

    for (auto& voice : voices_) {
        if (!voice.active()) {
            if (freeVoice == nullptr) freeVoice = &voice;
            continue;
        }
        if (voice.fadingOut()) {
            if (voice.fadeGain() < lowestFade) {
                lowestFade = voice.fadeGain();
                fadingVictim = &voice;
            }
            continue;
        }
        ++sounding;
        const int priority = voice.released() ? 0 : (!voice.keyHeld() ? 1 : 2);
        if (priority < bestPriority || (priority == bestPriority && voice.order() < bestOrder)) {
            bestPriority = priority;
            bestOrder = voice.order();
            victim = &voice;
        }
    }

    // Enforce the user-visible polyphony limit before handing out a free
    // physical slot. The stolen voice fades for a few milliseconds while the
    // new note starts in another slot.
    if (sounding >= limit && victim != nullptr) {
        victim->steal();
        voiceSteals_.fetch_add(1, std::memory_order_relaxed);
    }

    if (freeVoice != nullptr) return freeVoice;
    // The physical pool is larger than the polyphony limit, so a free slot is
    // normally available even while stolen voices fade. If every slot is
    // occupied, only reuse a voice whose fade is already nearly silent; hard
    // cutting a sounding voice is what produced audible clicks on fast
    // repeated notes.
    if (fadingVictim != nullptr && fadingVictim->fadeGain() < 0.03f) {
        fadingVictim->kill();
        return fadingVictim;
    }
    return nullptr;
}

int AudioEngine::activeVoiceCountNow() const {
    int count = 0;
    for (const auto& voice : voices_) {
        if (voice.active()) ++count;
    }
    return count;
}

void AudioEngine::clearVoices() {
    for (auto& voice : voices_) voice.kill();
    activeVoices_.store(0);
    slotActiveVoices_[0].store(0, std::memory_order_relaxed);
    slotActiveVoices_[1].store(0, std::memory_order_relaxed);
}

void AudioEngine::updateMeters(const float* stereo, int frames) {
    // K-weighting coefficients for the ITU-R BS.1770 loudness pre-filter at
    // 48 kHz. The engine's usual output rate is 48 kHz; the value shown in the
    // UI is labelled as approximate for other rates.
    constexpr float kShelfB0 = 1.53512485958697f;
    constexpr float kShelfB1 = -2.69169618940638f;
    constexpr float kShelfB2 = 1.19839281085285f;
    constexpr float kShelfA1 = -1.69065929318241f;
    constexpr float kShelfA2 = 0.73248077421585f;
    constexpr float kHighPassB0 = 1.0f;
    constexpr float kHighPassB1 = -2.0f;
    constexpr float kHighPassB2 = 1.0f;
    constexpr float kHighPassA1 = -1.99004745483398f;
    constexpr float kHighPassA2 = 0.99007225036621f;
    auto biquad = [](float x, float b0, float b1, float b2, float a1, float a2,
                     float& z1, float& z2) {
        const float y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        return y;
    };

    float peakL = 0.0f;
    float peakR = 0.0f;
    float trueL = 0.0f;
    float trueR = 0.0f;
    float previousL = meterLastL_;
    float previousR = meterLastR_;
    int write = waveformWrite_.load(std::memory_order_relaxed);
    for (int i = 0; i < frames; ++i) {
        const float l = stereo[i * 2];
        const float r = stereo[i * 2 + 1];
        peakL = std::max(peakL, std::fabs(l));
        peakR = std::max(peakR, std::fabs(r));
        // 4x linear oversampling gives a cheap true-peak approximation.
        for (int step = 1; step <= 4; ++step) {
            const float t = static_cast<float>(step) * 0.25f;
            trueL = std::max(trueL, std::fabs(previousL + (l - previousL) * t));
            trueR = std::max(trueR, std::fabs(previousR + (r - previousR) * t));
        }
        previousL = l;
        previousR = r;

        const float shelfL = biquad(l, kShelfB0, kShelfB1, kShelfB2, kShelfA1, kShelfA2,
                                    k1z1L_, k1z2L_);
        const float shelfR = biquad(r, kShelfB0, kShelfB1, kShelfB2, kShelfA1, kShelfA2,
                                    k1z1R_, k1z2R_);
        const float weightedL =
            biquad(shelfL, kHighPassB0, kHighPassB1, kHighPassB2, kHighPassA1,
                   kHighPassA2, k2z1L_, k2z2L_);
        const float weightedR =
            biquad(shelfR, kHighPassB0, kHighPassB1, kHighPassB2, kHighPassA1,
                   kHighPassA2, k2z1R_, k2z2R_);
        loudnessEnergy_ += static_cast<double>(weightedL) * weightedL +
                           static_cast<double>(weightedR) * weightedR;
        ++loudnessFrames_;

        if ((i & 7) == 0) {
            const float mono = (l + r) * 0.5f;
            waveform_[write].store(clampf(mono, -1.0f, 1.0f), std::memory_order_relaxed);
            write = (write + 1) % static_cast<int>(waveform_.size());
        }
    }
    meterLastL_ = previousL;
    meterLastR_ = previousR;
    waveformWrite_.store(write, std::memory_order_relaxed);

    const float prevL = meterL_.load(std::memory_order_relaxed);
    const float prevR = meterR_.load(std::memory_order_relaxed);
    meterL_.store(std::max(peakL, prevL * 0.86f), std::memory_order_relaxed);
    meterR_.store(std::max(peakR, prevR * 0.86f), std::memory_order_relaxed);
    truePeakL_.store(std::max(trueL, truePeakL_.load(std::memory_order_relaxed) * 0.98f),
                     std::memory_order_relaxed);
    truePeakR_.store(std::max(trueR, truePeakR_.load(std::memory_order_relaxed) * 0.98f),
                     std::memory_order_relaxed);

    const int rate = sampleRate_.load(std::memory_order_relaxed);
    const int64_t window = std::max<int64_t>(1, static_cast<int64_t>(rate) * 2 / 5);
    if (loudnessFrames_ >= window) {
        const double mean = loudnessEnergy_ / static_cast<double>(loudnessFrames_);
        const float value = mean > 1.0e-12
                                ? clampf(static_cast<float>(10.0 * std::log10(mean) - 0.691),
                                         -70.0f, 0.0f)
                                : -70.0f;
        lufs_.store(value, std::memory_order_relaxed);
        loudnessEnergy_ = 0.0;
        loudnessFrames_ = 0;
    }
}

void AudioEngine::copyMeters(float* out, int count) const {
    if (out == nullptr || count <= 0) return;
    if (count > 0) out[0] = meterL_.load(std::memory_order_relaxed);
    if (count > 1) out[1] = meterR_.load(std::memory_order_relaxed);
    if (count > 2) out[2] = truePeakL_.load(std::memory_order_relaxed);
    if (count > 3) out[3] = truePeakR_.load(std::memory_order_relaxed);
    if (count > 4) out[4] = lufs_.load(std::memory_order_relaxed);
}

void AudioEngine::copyWaveform(float* out, int count) const {
    if (out == nullptr || count <= 0) return;
    count = std::min(count, static_cast<int>(waveform_.size()));
    int start = waveformWrite_.load(std::memory_order_relaxed);
    for (int i = 0; i < count; ++i) {
        out[i] = waveform_[(start + i) % static_cast<int>(waveform_.size())].load(
            std::memory_order_relaxed);
    }
}

std::string AudioEngine::statusJson() {
    const int rate = sampleRate_.load(std::memory_order_relaxed);
    const int buffer = bufferFrames_.load(std::memory_order_relaxed);
    const double latency = rate > 0 ? 1000.0 * static_cast<double>(buffer) / rate : 0.0;
    const int errorCode = lastErrorCode_.load(std::memory_order_relaxed);
    std::string error;
    if (errorCode != 0) error = oboe::convertToText(static_cast<oboe::Result>(errorCode));

    const uint32_t write = callbackUsWrite_.load(std::memory_order_relaxed);
    const uint32_t samples = std::min<uint32_t>(write, 511u);
    std::array<uint32_t, 511> durations{};
    for (uint32_t i = 0; i < samples; ++i) {
        durations[i] = callbackUs_[(write - 1u - i) & 511u].load(std::memory_order_relaxed);
    }
    std::sort(durations.begin(), durations.begin() + samples);
    const uint32_t maxUs = samples > 0 ? durations[samples - 1] : 0;
    const uint32_t p99Us = samples > 0 ? durations[(samples * 99u) / 100u] : 0;

    std::ostringstream json;
    json << "{\"running\":" << (running_.load() ? "true" : "false")
         << ",\"sampleRate\":" << rate
         << ",\"framesPerBurst\":" << framesPerBurst_.load()
         << ",\"bufferFrames\":" << buffer
         << ",\"latencyMs\":" << latency
         << ",\"xRuns\":" << xRuns_.load()
         << ",\"activeVoices\":" << activeVoices_.load()
         << ",\"slot0Voices\":" << slotActiveVoices_[0].load()
         << ",\"slot1Voices\":" << slotActiveVoices_[1].load()
         << ",\"lastRegions\":" << lastRegionsTriggered_.load()
         << ",\"voiceSteals\":" << voiceSteals_.load()
         << ",\"voiceDrops\":" << voiceDrops_.load()
         << ",\"polyphony\":" << polyphony_.load()
         << ",\"effectivePolyphony\":" << effectivePolyphony_.load()
         << ",\"maxLayersPerNote\":" << maxLayersPerNote_.load()
         << ",\"dspLoad\":" << dspLoad_.load()
         << ",\"callbackMaxUs\":" << maxUs
         << ",\"callbackP99Us\":" << p99Us
         << ",\"sharingMode\":\""
         << (sharingMode_.load() == static_cast<int>(oboe::SharingMode::Exclusive)
                 ? "exclusive"
                 : "shared")
         << "\",\"deviceId\":" << deviceId_.load()
         << ",\"performanceMode\":" << performanceMode_.load()
         << ",\"splitNote\":" << splitNote_.load()
         << ",\"slot0GainDb\":" << slotGainDb_[0].load()
         << ",\"slot1GainDb\":" << slotGainDb_[1].load()
         << ",\"slot0Transpose\":" << slotTranspose_[0].load()
         << ",\"slot1Transpose\":" << slotTranspose_[1].load()
         << ",\"performanceHint\":" << (performanceHintSession_.load() != nullptr ? "true" : "false")
         << ",\"audioApi\":\"" << audioApiName(audioApi_.load()) << "\""
         << ",\"error\":\"" << jsonEscape(error) << "\"}";
    return json.str();
}

std::string AudioEngine::loadReportJson() const {
    std::lock_guard<std::mutex> lock(reportMutex_);
    return loadReport_;
}

void AudioEngine::onErrorBeforeClose(oboe::AudioStream* audioStream, oboe::Result error) {
    (void)audioStream;
    xRuns_.fetch_add(1);
    lastErrorCode_.store(static_cast<int>(error));
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) {
    (void)audioStream;
    streamError_.store(true);
    running_.store(false);
    xRuns_.fetch_add(1);
    lastErrorCode_.store(static_cast<int>(error));
}

} // namespace sfz

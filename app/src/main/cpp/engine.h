#pragma once

#include "common.h"
#include "effects.h"
#include "metronome.h"
#include "recorder.h"
#include "sample.h"
#include "sfz.h"
#include "voice.h"

#include <oboe/Oboe.h>

#include <array>
#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

#include <sys/types.h>

namespace sfz {

struct LoadedRegion {
    Region definition;
    std::shared_ptr<Sample> sample;
};

struct Instrument {
    std::string name;
    std::string path;
    std::vector<LoadedRegion> regions;
    int slot = 0;

    // Region lookup tables built once at load time. The audio thread must
    // never scan all regions: a 20k-zone SoundFont would miss its deadline
    // immediately. Narrow key ranges are expanded per note; unusually wide
    // ranges are kept in a small broad list to bound index memory.
    std::array<std::vector<uint32_t>, 128> attackByNote;
    std::array<std::vector<uint32_t>, 128> releaseByNote;
    std::vector<uint32_t> broadAttack;
    std::vector<uint32_t> broadRelease;
    std::array<uint8_t, 128> switchNotes{};

    std::array<uint32_t, 128 * 16> roundRobin{};
    int currentSwitch = -1;
    int previousSwitch = -1;
    int defaultSwitch = -1;
    int sampleCount = 0;
    int maxAttackRegionsPerNote = 0;
    int maxReleaseRegionsPerNote = 0;
    std::vector<std::string> warnings;
};

// Immutable snapshot shared with the audio thread. Loading builds a new
// Performance and publishes it atomically; old snapshots are retired only
// after the audio thread has moved on and no voice still references them.
struct Performance {
    std::array<std::shared_ptr<Instrument>, 2> instruments;
    uint64_t generation = 0;
};

class AudioEngine : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine() override;

    AudioEngine(const AudioEngine&) = delete;
    AudioEngine& operator=(const AudioEngine&) = delete;

    std::string start(int sampleRate, int desiredBufferFrames, int maxSampleRate = 0,
                      int deviceId = 0);
    void stop();
    [[nodiscard]] bool running() const { return running_.load(std::memory_order_acquire); }

    std::string loadInstrument(const std::string& path, const std::string& searchRoot = {},
                               int slot = 0);
    std::string loadInstrumentPreset(const std::string& path, int presetIndex, int slot = 0);
    std::string listSf2PresetsJson(const std::string& path) const;
    void unloadInstrument(int slot = -1);
    void setPerformanceMode(int mode) { performanceMode_.store(clampi(mode, 0, 2)); }
    void setSplitNote(int note) { splitNote_.store(clampi(note, 0, 127)); }
    void setSlotVolume(int slot, float db) {
        if (slot < 0 || slot > 1) return;
        slotGainDb_[slot].store(clampf(db, -60.0f, 12.0f));
    }
    void setSlotTranspose(int slot, int semitones) {
        if (slot < 0 || slot > 1) return;
        slotTranspose_[slot].store(clampi(semitones, -48, 48));
    }
    void resetAudioStats();
    void trimMemory();
    [[nodiscard]] float loadProgress() const { return loadProgress_.load(std::memory_order_relaxed); }

    void noteOn(int note, int velocity, int channel);
    void noteOff(int note, int channel);
    void controlChange(int channel, int controller, int value);
    void channelPressure(int channel, int value);
    void polyPressure(int note, int value, int channel);
    void pitchBend(int channel, int value);
    void allNotesOff();
    void allSoundOff();

    void setMasterGain(float db) { masterGainDb_.store(clampf(db, -60.0f, 12.0f)); }
    void setPitchBendRange(float semitones) {
        const float value = clampf(semitones, 0.0f, 24.0f);
        pitchBendRange_.store(value);
        for (auto& channel : channels_) channel.bendRange = value;
    }
    void setChannelPitchBendRange(int channel, float semitones) {
        if (channel < 0 || channel >= static_cast<int>(channels_.size())) return;
        channels_[static_cast<size_t>(channel)].bendRange =
            clampf(semitones, 0.0f, 96.0f);
    }
    void setPolyphony(int voices) {
        const int value = clampi(voices, 8, kMaxPolyphony);
        polyphony_.store(value);
        effectivePolyphony_.store(value);
    }
    void setMaxLayersPerNote(int layers) {
        maxLayersPerNote_.store(clampi(layers, 1, kMaxLayersPerNote));
    }
    void setEffect(const std::string& name, float value) { effects_.setParam(name, value); }
    void setMetronomeParam(const std::string& name, float value) {
        metronome_.setParam(name, value);
    }

    std::string startRecording(const std::string& path,
                               RecordingFormat format = RecordingFormat::WavPcm16);
    std::string stopRecording();
    void setRecordMetronome(bool enabled) {
        recordMetronome_.store(enabled, std::memory_order_relaxed);
    }
    [[nodiscard]] bool recording() const { return recorder_.active(); }

    std::string statusJson();
    std::string loadReportJson() const;
    // Writes meterL, meterR, truePeakL, truePeakR and LUFS (approximate).
    void copyMeters(float* out, int count) const;
    void copyWaveform(float* out, int count) const;
    [[nodiscard]] int activeVoiceCount() const { return activeVoices_.load(std::memory_order_relaxed); }

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* audioStream, void* audioData,
                                          int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) override;
    void onErrorBeforeClose(oboe::AudioStream* audioStream, oboe::Result error) override;

private:
    std::string loadInstrumentInternal(const std::string& path, int presetIndex,
                                       const std::string& searchRoot, int slot);
    void prewarmSamples(const Instrument& instrument);
    void startBackgroundPrefetch(std::shared_ptr<Instrument> instrument);
    // Stops the streamer for one slot, or both when slot < 0.
    void stopBackgroundPrefetch(int slot = -1);

    enum class EventType : uint8_t {
        NoteOn,
        NoteOff,
        ControlChange,
        ChannelPressure,
        PolyPressure,
        PitchBend,
        AllNotesOff,
        AllSoundOff,
        ResetControllers,
        StopSlot
    };

    struct Event {
        EventType type = EventType::NoteOn;
        uint8_t channel = 0;
        uint8_t data1 = 0;
        uint8_t data2 = 0;
        int32_t value = 0;
    };

    // Bounded MPMC queue. Producers and the audio consumer never spin on a
    // mutex: a producer that is preempted cannot delay the audio callback.
    class EventQueue {
    public:
        EventQueue();
        bool push(const Event& event);
        int popAll(Event* events, int maxEvents);
        void clear();

    private:
        static constexpr size_t kCapacity = 4096;
        static constexpr size_t kMask = kCapacity - 1;
        struct Cell {
            std::atomic<size_t> sequence{0};
            Event data{};
        };
        std::array<Cell, kCapacity> cells_{};
        std::atomic<size_t> enqueuePos_{0};
        std::atomic<size_t> dequeuePos_{0};
    };

    struct ChannelState {
        float volume = 1.0f;
        float expression = 1.0f;
        float modWheel = 0.0f;
        float pan = 0.0f;
        float softPedal = 1.0f;
        float filterCutoffCents = 0.0f;
        float filterResonanceDb = 0.0f;
        float bendRange = 2.0f;
        float pitchBendSemitones = 0.0f;
        std::array<float, 128> cc{};
        float channelPressure = 0.0f;
        float polyPressure = 0.0f;
        bool sustain = false;
        int bendRaw = 8192;
        int rpnMsb = 127;
        int rpnLsb = 127;
        int dataMsb = 0;
        int dataLsb = 0;
        // Incremented for every controller/pressure/pitch-bend change so SF2
        // voices only re-evaluate their modulators when the state changed.
        uint64_t revision = 0;
    };

    void clearVoices();
    void handleEvent(const Event& event, Performance* performance, double sampleRate);
    void triggerNoteOn(Performance& performance, int note, int velocity, int channel,
                       int slot, Instrument& instrument);
    void triggerReleaseRegions(const Instrument& instrument, int slot, int note, int velocity,
                               int channel);
    void releaseNote(Performance* performance, int note, int channel, bool sustainHeld);
    void handleSustainOff(Performance* performance, int channel);
    void stopChannelVoices(int channel, bool immediate);
    void chokeGroup(Instrument& instrument, int slot, int group, int channel);
    Voice* allocateVoice();
    int activeVoiceCountNow() const;
    void updateMeters(const float* stereo, int frames);
    bool openStream(int requestedRate, int desiredBufferFrames, int deviceId,
                    std::string& error);
    uint32_t nextRandom();
    bool chancePasses(const Region& region);
    double noteHoldSeconds(int note, int channel) const;
    void installInstrument(int slot, std::shared_ptr<Instrument> instrument);
    void collectRetiredPerformances();
    void startStatusMonitor();
    void stopStatusMonitor();
    void initPerformanceHint();
    void closePerformanceHint();
    void reportPerformanceHint(int64_t actualNanos, int frames, int rate);

    std::shared_ptr<oboe::AudioStream> stream_;
    mutable std::mutex streamMutex_;
    std::atomic<bool> running_{false};
    std::atomic<bool> streamError_{false};
    std::atomic<int> sampleRate_{0};
    std::atomic<int> framesPerBurst_{0};
    std::atomic<int> bufferFrames_{0};
    std::atomic<int> xRuns_{0};
    std::atomic<int> xRunRaw_{0};
    std::atomic<int> xRunBaseline_{0};
    std::atomic<int> lastCallbackFrames_{0};
    std::atomic<int> audioApi_{0};
    std::atomic<int> sharingMode_{0};
    std::atomic<int> deviceId_{0};
    std::atomic<int> activeVoices_{0};
    std::array<std::atomic<int>, 2> slotActiveVoices_{{{0}, {0}}};
    std::atomic<int> performanceMode_{0};
    std::atomic<int> splitNote_{60};
    std::array<std::atomic<float>, 2> slotGainDb_{{{0.0f}, {0.0f}}};
    std::array<std::atomic<int>, 2> slotTranspose_{{{0}, {0}}};
    std::atomic<uint32_t> callbackUsWrite_{0};
    std::array<std::atomic<uint32_t>, 512> callbackUs_{};
    std::atomic<int> lastRegionsTriggered_{0};
    std::atomic<int> voiceSteals_{0};
    std::atomic<int> voiceDrops_{0};
    std::atomic<int> polyphony_{64};
    std::atomic<int> effectivePolyphony_{64};
    std::atomic<int> maxLayersPerNote_{32};
    std::atomic<float> dspLoad_{0.0f};
    int highLoadCallbacks_ = 0;
    int64_t lowLoadFrames_ = 0;
    int adaptiveWarmupCallbacks_ = 0;
    std::atomic<float> masterGainDb_{0.0f};
    std::atomic<float> pitchBendRange_{2.0f};
    std::atomic<float> loadProgress_{0.0f};
    std::atomic<int> lastErrorCode_{0};
    std::atomic<bool> recordMetronome_{false};

    std::array<Voice, kMaxVoices> voices_{};
    uint64_t voiceOrder_ = 0;
    uint64_t randomState_ = 0x9e3779b97f4a7c15ull;
    double playbackTime_ = 0.0;
    std::array<std::array<double, 128>, 16> noteOnTime_{};
    std::array<ChannelState, 16> channels_{};
    EventQueue events_;
    EffectsProcessor effects_;
    Metronome metronome_;
    AudioRecorder recorder_;

    mutable std::mutex performanceMutex_;
    std::shared_ptr<Performance> performance_;
    std::atomic<Performance*> audioPerformance_{nullptr};
    std::atomic<uint64_t> performanceGeneration_{0};
    std::atomic<uint64_t> callbackSerial_{0};
    struct RetiredPerformance {
        std::shared_ptr<Performance> performance;
        uint64_t retireSerial = 0;
        int slot = 0;
    };
    std::vector<RetiredPerformance> retiredPerformances_;
    std::mutex loadMutex_;
    std::atomic<bool> streamerPaused_{false};
    std::mutex prefetchMutex_;
    struct PrefetchJob {
        std::thread thread;
        std::shared_ptr<std::atomic<bool>> cancel;
    };
    std::array<PrefetchJob, 2> prefetchJobs_{};
    std::thread statusMonitorThread_;
    std::atomic<bool> statusMonitorStop_{false};
    std::atomic<pid_t> audioThreadId_{0};
    std::atomic<void*> performanceHintManager_{nullptr};
    std::atomic<void*> performanceHintSession_{nullptr};
    std::atomic<int64_t> performanceHintTargetNanos_{0};
    void* hintLibrary_ = nullptr;
    void* hintGetManager_ = nullptr;
    void* hintCreateSession_ = nullptr;
    void* hintUpdateTarget_ = nullptr;
    void* hintReportActual_ = nullptr;
    void* hintCloseSession_ = nullptr;
    void* hintSetThreads_ = nullptr;
    mutable std::mutex reportMutex_;
    std::string loadReport_ = "{}";

    std::array<std::atomic<float>, 512> waveform_{};
    std::atomic<int> waveformWrite_{0};
    std::atomic<float> meterL_{0.0f};
    std::atomic<float> meterR_{0.0f};
    std::atomic<float> truePeakL_{0.0f};
    std::atomic<float> truePeakR_{0.0f};
    std::atomic<float> lufs_{-70.0f};
    float meterLastL_ = 0.0f;
    float meterLastR_ = 0.0f;
    float k1z1L_ = 0.0f;
    float k1z2L_ = 0.0f;
    float k1z1R_ = 0.0f;
    float k1z2R_ = 0.0f;
    float k2z1L_ = 0.0f;
    float k2z2L_ = 0.0f;
    float k2z1R_ = 0.0f;
    float k2z2R_ = 0.0f;
    double loudnessEnergy_ = 0.0;
    int64_t loudnessFrames_ = 0;
    float dcX1L_ = 0.0f;
    float dcX1R_ = 0.0f;
    float dcY1L_ = 0.0f;
    float dcY1R_ = 0.0f;
    std::vector<float> scratch_; // reserved for future block processing
};

} // namespace sfz

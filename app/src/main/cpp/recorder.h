#pragma once

#include <atomic>
#include <cstdint>
#include <cstdio>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

namespace sfz {

struct OggVorbisEncoder;

enum class RecordingFormat : int {
    WavPcm16 = 0,
    WavPcm24 = 1,
    WavFloat32 = 2,
    Flac = 3,
    OggVorbis = 4
};

// Lock-free capture path for the master output. Audio callbacks only append
// float frames to a ring buffer; a writer thread converts to the selected WAV
// format and updates the header when recording stops.
class AudioRecorder {
public:
    AudioRecorder();
    ~AudioRecorder();

    AudioRecorder(const AudioRecorder&) = delete;
    AudioRecorder& operator=(const AudioRecorder&) = delete;

    bool start(const std::string& path, int sampleRate, RecordingFormat format,
               std::string& error);
    void stop();
    [[nodiscard]] bool active() const { return active_.load(std::memory_order_acquire); }
    void capture(const float* interleavedStereo, int frames);

    [[nodiscard]] long long lastFrames() const {
        return lastFrames_.load(std::memory_order_relaxed);
    }
    [[nodiscard]] long long lastDropped() const {
        return lastDropped_.load(std::memory_order_relaxed);
    }
    [[nodiscard]] int sampleRate() const { return sampleRate_; }

private:
    void writerLoop();
    void writeHeader(long long frames);
    bool startFlac(std::string& error);
    bool startOgg(std::string& error);
    bool writeFlacChunk(const uint8_t* data, int frames);
    bool writeOggChunk(const float* data, int frames);
    void finishFlac();
    void finishOgg();

    static constexpr size_t kRingFrames = 1u << 18;
    static constexpr size_t kRingMask = kRingFrames - 1;

    std::vector<float> ring_;
    std::atomic<uint64_t> writeFrame_{0};
    std::atomic<uint64_t> readFrame_{0};
    std::atomic<bool> active_{false};
    std::atomic<bool> stopRequested_{false};
    std::atomic<long long> dropped_{0};
    std::atomic<long long> lastFrames_{0};
    std::atomic<long long> lastDropped_{0};

    std::mutex mutex_;
    std::thread writer_;
    FILE* file_ = nullptr;
    int sampleRate_ = 48000;
    RecordingFormat format_ = RecordingFormat::WavPcm16;
    void* flacEncoder_ = nullptr;
    std::unique_ptr<OggVorbisEncoder> oggEncoder_;
    long long writtenFrames_ = 0;
    std::string path_;
    std::string lastError_;
};

} // namespace sfz

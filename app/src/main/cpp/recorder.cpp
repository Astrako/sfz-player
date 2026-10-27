#include "recorder.h"

#include <algorithm>
#include <array>
#include <chrono>
#include <cstring>

namespace sfz {

namespace {
constexpr size_t kChunkFrames = 2048;

void put16(unsigned char* out, uint16_t value) {
    out[0] = static_cast<unsigned char>(value & 0xff);
    out[1] = static_cast<unsigned char>((value >> 8) & 0xff);
}

void put32(unsigned char* out, uint32_t value) {
    out[0] = static_cast<unsigned char>(value & 0xff);
    out[1] = static_cast<unsigned char>((value >> 8) & 0xff);
    out[2] = static_cast<unsigned char>((value >> 16) & 0xff);
    out[3] = static_cast<unsigned char>((value >> 24) & 0xff);
}

int bytesPerSample(WavFormat format) {
    return format == WavFormat::Pcm16 ? 2 : (format == WavFormat::Pcm24 ? 3 : 4);
}

void buildHeader(unsigned char* header, int sampleRate, long long frames, WavFormat format) {
    const int bps = bytesPerSample(format);
    const int blockAlign = bps * 2;
    const uint32_t dataBytes = static_cast<uint32_t>(
        std::min<long long>(frames * blockAlign, 0xffffffffLL - 36));
    std::memset(header, 0, 44);
    std::memcpy(header, "RIFF", 4);
    put32(header + 4, 36 + dataBytes);
    std::memcpy(header + 8, "WAVE", 4);
    std::memcpy(header + 12, "fmt ", 4);
    put32(header + 16, 16);
    put16(header + 20, format == WavFormat::Float32 ? 3 : 1);
    put16(header + 22, 2); // stereo
    put32(header + 24, static_cast<uint32_t>(sampleRate));
    put32(header + 28, static_cast<uint32_t>(sampleRate) * static_cast<uint32_t>(blockAlign));
    put16(header + 32, static_cast<uint16_t>(blockAlign));
    put16(header + 34, static_cast<uint16_t>(bps * 8));
    std::memcpy(header + 36, "data", 4);
    put32(header + 40, dataBytes);
}
} // namespace

AudioRecorder::AudioRecorder() {
    ring_.assign(kRingFrames * 2, 0.0f);
}

AudioRecorder::~AudioRecorder() {
    stop();
}

bool AudioRecorder::start(const std::string& path, int sampleRate, WavFormat format,
                          std::string& error) {
    stop();
    std::lock_guard<std::mutex> lock(mutex_);
    if (path.empty() || sampleRate <= 0) {
        error = "invalid recording path or sample rate";
        return false;
    }
    sampleRate_ = sampleRate;
    format_ = format;
    path_ = path;
    file_ = std::fopen(path.c_str(), "wb");
    if (file_ == nullptr) {
        error = "could not create the recording file";
        return false;
    }
    unsigned char header[44]{};
    buildHeader(header, sampleRate_, 0, format_);
    if (std::fwrite(header, 1, sizeof(header), file_) != sizeof(header)) {
        std::fclose(file_);
        file_ = nullptr;
        error = "could not write the recording header";
        return false;
    }
    writtenFrames_ = 0;
    dropped_.store(0, std::memory_order_relaxed);
    lastFrames_.store(0, std::memory_order_relaxed);
    lastDropped_.store(0, std::memory_order_relaxed);
    writeFrame_.store(0, std::memory_order_relaxed);
    readFrame_.store(0, std::memory_order_relaxed);
    stopRequested_.store(false, std::memory_order_release);
    active_.store(true, std::memory_order_release);
    writer_ = std::thread([this] { writerLoop(); });
    error.clear();
    return true;
}

void AudioRecorder::stop() {
    active_.store(false, std::memory_order_release);
    stopRequested_.store(true, std::memory_order_release);
    if (writer_.joinable()) writer_.join();
    std::lock_guard<std::mutex> lock(mutex_);
    lastFrames_.store(writtenFrames_, std::memory_order_relaxed);
    lastDropped_.store(dropped_.load(std::memory_order_relaxed), std::memory_order_relaxed);
    if (file_ != nullptr) {
        writeHeader(static_cast<long long>(writtenFrames_));
        std::fflush(file_);
        std::fclose(file_);
        file_ = nullptr;
    }
    stopRequested_.store(false, std::memory_order_relaxed);
    writeFrame_.store(0, std::memory_order_relaxed);
    readFrame_.store(0, std::memory_order_relaxed);
}

void AudioRecorder::capture(const float* interleavedStereo, int frames) {
    if (interleavedStereo == nullptr || frames <= 0) return;
    if (!active_.load(std::memory_order_acquire)) return;
    const uint64_t write = writeFrame_.load(std::memory_order_relaxed);
    const uint64_t read = readFrame_.load(std::memory_order_acquire);
    if ((write - read) + static_cast<uint64_t>(frames) > kRingFrames) {
        dropped_.fetch_add(frames, std::memory_order_relaxed);
        return;
    }
    const size_t start = static_cast<size_t>(write) & kRingMask;
    const size_t first = std::min(static_cast<size_t>(frames), kRingFrames - start);
    const size_t second = static_cast<size_t>(frames) - first;
    std::memcpy(ring_.data() + start * 2, interleavedStereo,
                first * 2 * sizeof(float));
    if (second > 0) {
        std::memcpy(ring_.data(), interleavedStereo + first * 2,
                    second * 2 * sizeof(float));
    }
    writeFrame_.store(write + static_cast<uint64_t>(frames), std::memory_order_release);
}

void AudioRecorder::writerLoop() {
    std::array<uint8_t, kChunkFrames * 2 * 4> pcm{};
    const int bps = bytesPerSample(format_);
    while (true) {
        const uint64_t write = writeFrame_.load(std::memory_order_acquire);
        const uint64_t read = readFrame_.load(std::memory_order_relaxed);
        if (read == write) {
            if (stopRequested_.load(std::memory_order_acquire)) break;
            std::this_thread::sleep_for(std::chrono::milliseconds(4));
            continue;
        }
        const size_t count = static_cast<size_t>(
            std::min<uint64_t>(write - read, kChunkFrames));
        size_t offset = 0;
        for (size_t i = 0; i < count; ++i) {
            const size_t index = (static_cast<size_t>(read + i) & kRingMask) * 2;
            float left = ring_[index];
            float right = ring_[index + 1];
            left = left < -1.0f ? -1.0f : (left > 1.0f ? 1.0f : left);
            right = right < -1.0f ? -1.0f : (right > 1.0f ? 1.0f : right);
            if (format_ == WavFormat::Float32) {
                std::memcpy(pcm.data() + offset, &left, sizeof(float));
                std::memcpy(pcm.data() + offset + 4, &right, sizeof(float));
            } else if (format_ == WavFormat::Pcm24) {
                const int32_t l = static_cast<int32_t>(left * 8388607.0f);
                const int32_t r = static_cast<int32_t>(right * 8388607.0f);
                pcm[offset] = static_cast<uint8_t>(l & 0xff);
                pcm[offset + 1] = static_cast<uint8_t>((l >> 8) & 0xff);
                pcm[offset + 2] = static_cast<uint8_t>((l >> 16) & 0xff);
                pcm[offset + 3] = static_cast<uint8_t>(r & 0xff);
                pcm[offset + 4] = static_cast<uint8_t>((r >> 8) & 0xff);
                pcm[offset + 5] = static_cast<uint8_t>((r >> 16) & 0xff);
            } else {
                const int16_t l = static_cast<int16_t>(left * 32767.0f);
                const int16_t r = static_cast<int16_t>(right * 32767.0f);
                pcm[offset] = static_cast<uint8_t>(l & 0xff);
                pcm[offset + 1] = static_cast<uint8_t>((l >> 8) & 0xff);
                pcm[offset + 2] = static_cast<uint8_t>(r & 0xff);
                pcm[offset + 3] = static_cast<uint8_t>((r >> 8) & 0xff);
            }
            offset += static_cast<size_t>(bps * 2);
        }
        if (std::fwrite(pcm.data(), 1, offset, file_) != offset) {
            lastError_ = "storage write failed";
            active_.store(false, std::memory_order_release);
            break;
        }
        writtenFrames_ += static_cast<long long>(count);
        readFrame_.store(read + static_cast<uint64_t>(count), std::memory_order_release);
    }
}

void AudioRecorder::writeHeader(long long frames) {
    if (file_ == nullptr) return;
    unsigned char header[44]{};
    buildHeader(header, sampleRate_, frames, format_);
    if (std::fseek(file_, 0, SEEK_SET) == 0) {
        std::fwrite(header, 1, sizeof(header), file_);
    }
    if (std::fseek(file_, 0, SEEK_END) != 0) {
        lastError_ = "could not finalise the recording file";
    }
}

} // namespace sfz

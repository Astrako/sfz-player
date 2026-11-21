#include "recorder.h"

#include <FLAC/stream_encoder.h>
#include <ogg/ogg.h>
#include <vorbis/vorbisenc.h>

#include <algorithm>
#include <array>
#include <chrono>
#include <cmath>
#include <cstring>
#include <sys/resource.h>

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

int bytesPerSample(RecordingFormat format) {
    return format == RecordingFormat::WavPcm16
               ? 2
               : (format == RecordingFormat::WavPcm24 ? 3 : 4);
}

void buildHeader(unsigned char* header, int sampleRate, long long frames,
                 RecordingFormat format) {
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
    put16(header + 20, format == RecordingFormat::WavFloat32 ? 3 : 1);
    put16(header + 22, 2); // stereo
    put32(header + 24, static_cast<uint32_t>(sampleRate));
    put32(header + 28, static_cast<uint32_t>(sampleRate) * static_cast<uint32_t>(blockAlign));
    put16(header + 32, static_cast<uint16_t>(blockAlign));
    put16(header + 34, static_cast<uint16_t>(bps * 8));
    std::memcpy(header + 36, "data", 4);
    put32(header + 40, dataBytes);
}

bool writePage(FILE* file, const ogg_page& page) {
    return std::fwrite(page.header, 1, static_cast<size_t>(page.header_len), file) ==
               static_cast<size_t>(page.header_len) &&
           std::fwrite(page.body, 1, static_cast<size_t>(page.body_len), file) ==
               static_cast<size_t>(page.body_len);
}

} // namespace

struct OggVorbisEncoder {
    ogg_stream_state stream{};
    vorbis_info info{};
    vorbis_comment comment{};
    vorbis_dsp_state dsp{};
    vorbis_block block{};
    bool streamReady = false;
    bool infoReady = false;
    bool dspReady = false;
    bool blockReady = false;
};

AudioRecorder::AudioRecorder() {
    ring_.assign(kRingFrames * 2, 0.0f);
}

AudioRecorder::~AudioRecorder() {
    stop();
}

bool AudioRecorder::startFlac(std::string& error) {
    auto* encoder = FLAC__stream_encoder_new();
    if (encoder == nullptr) {
        error = "could not create the FLAC encoder";
        return false;
    }
    FLAC__stream_encoder_set_channels(encoder, 2);
    FLAC__stream_encoder_set_bits_per_sample(encoder, 24);
    FLAC__stream_encoder_set_sample_rate(encoder, static_cast<uint32_t>(sampleRate_));
    FLAC__stream_encoder_set_compression_level(encoder, 5);
    FLAC__stream_encoder_set_verify(encoder, false);
    const FLAC__StreamEncoderInitStatus status =
        FLAC__stream_encoder_init_FILE(encoder, file_, nullptr, nullptr);
    if (status != FLAC__STREAM_ENCODER_INIT_STATUS_OK) {
        const char* message = FLAC__StreamEncoderInitStatusString[status];
        error = message != nullptr ? message : "could not initialise FLAC";
        FLAC__stream_encoder_delete(encoder);
        return false;
    }
    flacEncoder_ = encoder;
    return true;
}

bool AudioRecorder::startOgg(std::string& error) {
    oggEncoder_ = std::make_unique<OggVorbisEncoder>();
    auto& state = *oggEncoder_;
    vorbis_info_init(&state.info);
    if (vorbis_encode_init_vbr(&state.info, 2, sampleRate_, 0.45f) != 0) {
        error = "could not initialise OGG Vorbis";
        vorbis_info_clear(&state.info);
        oggEncoder_.reset();
        return false;
    }
    state.infoReady = true;
    vorbis_comment_init(&state.comment);
    vorbis_comment_add_tag(&state.comment, "ENCODER", "SFZ Player");

    if (vorbis_analysis_init(&state.dsp, &state.info) != 0) {
        error = "could not start OGG analysis";
        return false;
    }
    state.dspReady = true;
    if (vorbis_block_init(&state.dsp, &state.block) != 0) {
        error = "could not allocate the OGG block";
        return false;
    }
    state.blockReady = true;

    const unsigned int serial = static_cast<unsigned int>(
        std::chrono::steady_clock::now().time_since_epoch().count() & 0x7fffffff);
    if (ogg_stream_init(&state.stream, static_cast<int>(serial)) != 0) {
        error = "could not create the OGG stream";
        return false;
    }
    state.streamReady = true;

    ogg_packet header{};
    ogg_packet headerComment{};
    ogg_packet headerCode{};
    if (vorbis_analysis_headerout(
            &state.dsp, &state.comment, &header, &headerComment, &headerCode) != 0) {
        error = "could not build the OGG headers";
        return false;
    }
    ogg_stream_packetin(&state.stream, &header);
    ogg_stream_packetin(&state.stream, &headerComment);
    ogg_stream_packetin(&state.stream, &headerCode);
    ogg_page page{};
    while (ogg_stream_flush(&state.stream, &page) == 1) {
        if (!writePage(file_, page)) {
            error = "could not write the OGG headers";
            return false;
        }
    }
    return true;
}

bool AudioRecorder::start(const std::string& path, int sampleRate, RecordingFormat format,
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

    bool encoderReady = true;
    if (format_ == RecordingFormat::Flac) {
        encoderReady = startFlac(error);
    } else if (format_ == RecordingFormat::OggVorbis) {
        encoderReady = startOgg(error);
    } else {
        unsigned char header[44]{};
        buildHeader(header, sampleRate_, 0, format_);
        if (std::fwrite(header, 1, sizeof(header), file_) != sizeof(header)) {
            error = "could not write the recording header";
            encoderReady = false;
        }
    }
    if (!encoderReady) {
        if (format_ == RecordingFormat::Flac) {
            if (flacEncoder_ != nullptr) {
                FLAC__stream_encoder_delete(
                    static_cast<FLAC__StreamEncoder*>(flacEncoder_));
                flacEncoder_ = nullptr;
            }
        } else if (format_ == RecordingFormat::OggVorbis) {
            finishOgg();
        }
        std::fclose(file_);
        file_ = nullptr;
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

    if (format_ == RecordingFormat::Flac) {
        finishFlac();
        // FLAC__stream_encoder_finish() closes a FILE initialised with
        // FLAC__stream_encoder_init_FILE().
        file_ = nullptr;
    } else if (format_ == RecordingFormat::OggVorbis) {
        finishOgg();
    } else if (file_ != nullptr) {
        writeHeader(static_cast<long long>(writtenFrames_));
    }
    if (file_ != nullptr) {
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
    // Encoding FLAC/OGG is CPU intensive. Keep the writer below the audio
    // callback and UI threads so a long recording cannot starve the engine.
    setpriority(PRIO_PROCESS, 0, 10);
    std::array<float, kChunkFrames * 2> samples{};
    std::array<uint8_t, kChunkFrames * 2 * 4> pcm{};
    std::array<FLAC__int32, kChunkFrames * 2> flacSamples{};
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
            samples[i * 2] = left;
            samples[i * 2 + 1] = right;
            if (format_ == RecordingFormat::WavFloat32) {
                std::memcpy(pcm.data() + offset, &left, sizeof(float));
                std::memcpy(pcm.data() + offset + 4, &right, sizeof(float));
            } else if (format_ == RecordingFormat::WavPcm24) {
                const int32_t l = static_cast<int32_t>(left * 8388607.0f);
                const int32_t r = static_cast<int32_t>(right * 8388607.0f);
                pcm[offset] = static_cast<uint8_t>(l & 0xff);
                pcm[offset + 1] = static_cast<uint8_t>((l >> 8) & 0xff);
                pcm[offset + 2] = static_cast<uint8_t>((l >> 16) & 0xff);
                pcm[offset + 3] = static_cast<uint8_t>(r & 0xff);
                pcm[offset + 4] = static_cast<uint8_t>((r >> 8) & 0xff);
                pcm[offset + 5] = static_cast<uint8_t>((r >> 16) & 0xff);
            } else if (format_ == RecordingFormat::WavPcm16) {
                const int16_t l = static_cast<int16_t>(left * 32767.0f);
                const int16_t r = static_cast<int16_t>(right * 32767.0f);
                pcm[offset] = static_cast<uint8_t>(l & 0xff);
                pcm[offset + 1] = static_cast<uint8_t>((l >> 8) & 0xff);
                pcm[offset + 2] = static_cast<uint8_t>(r & 0xff);
                pcm[offset + 3] = static_cast<uint8_t>((r >> 8) & 0xff);
            }
            offset += static_cast<size_t>(bps * 2);
        }

        bool written = true;
        if (format_ == RecordingFormat::Flac) {
            for (size_t i = 0; i < count * 2; ++i) {
                flacSamples[i] = static_cast<FLAC__int32>(
                    std::lrintf(samples[i] * 8388607.0f));
            }
            written = writeFlacChunk(
                reinterpret_cast<const uint8_t*>(flacSamples.data()),
                static_cast<int>(count));
        } else if (format_ == RecordingFormat::OggVorbis) {
            written = writeOggChunk(samples.data(), static_cast<int>(count));
        } else if (std::fwrite(pcm.data(), 1, offset, file_) != offset) {
            lastError_ = "storage write failed";
            written = false;
        }
        if (!written) {
            lastError_ = "encoder write failed";
            active_.store(false, std::memory_order_release);
            break;
        }
        writtenFrames_ += static_cast<long long>(count);
        readFrame_.store(read + static_cast<uint64_t>(count), std::memory_order_release);
    }
}

bool AudioRecorder::writeFlacChunk(const uint8_t* data, int frames) {
    if (flacEncoder_ == nullptr) return false;
    const auto* samples = reinterpret_cast<const FLAC__int32*>(data);
    return FLAC__stream_encoder_process_interleaved(
               static_cast<FLAC__StreamEncoder*>(flacEncoder_), samples,
               static_cast<uint32_t>(frames)) != 0;
}

bool AudioRecorder::writeOggChunk(const float* data, int frames) {
    if (!oggEncoder_ || !oggEncoder_->dspReady || !oggEncoder_->blockReady) return false;
    auto& state = *oggEncoder_;
    float** buffer = vorbis_analysis_buffer(&state.dsp, frames);
    if (buffer == nullptr) return false;
    for (int i = 0; i < frames; ++i) {
        buffer[0][i] = data[i * 2];
        buffer[1][i] = data[i * 2 + 1];
    }
    if (vorbis_analysis_wrote(&state.dsp, frames) != 0) return false;
    while (vorbis_analysis_blockout(&state.dsp, &state.block) == 1) {
        if (vorbis_analysis(&state.block, nullptr) != 0) return false;
        if (vorbis_bitrate_addblock(&state.block) != 0) return false;
        ogg_packet packet{};
        while (vorbis_bitrate_flushpacket(&state.dsp, &packet) == 1) {
            if (ogg_stream_packetin(&state.stream, &packet) != 0) return false;
            ogg_page page{};
            while (ogg_stream_pageout(&state.stream, &page) == 1) {
                if (!writePage(file_, page)) return false;
            }
        }
    }
    return true;
}

void AudioRecorder::finishFlac() {
    if (flacEncoder_ != nullptr) {
        auto* encoder = static_cast<FLAC__StreamEncoder*>(flacEncoder_);
        FLAC__stream_encoder_finish(encoder);
        FLAC__stream_encoder_delete(encoder);
        flacEncoder_ = nullptr;
    }
}

void AudioRecorder::finishOgg() {
    if (!oggEncoder_) return;
    auto& state = *oggEncoder_;
    if (state.dspReady) {
        vorbis_analysis_wrote(&state.dsp, 0);
        if (state.blockReady) {
            while (vorbis_analysis_blockout(&state.dsp, &state.block) == 1) {
                vorbis_analysis(&state.block, nullptr);
                vorbis_bitrate_addblock(&state.block);
                ogg_packet packet{};
                while (vorbis_bitrate_flushpacket(&state.dsp, &packet) == 1) {
                    ogg_stream_packetin(&state.stream, &packet);
                    ogg_page page{};
                    while (ogg_stream_pageout(&state.stream, &page) == 1) {
                        writePage(file_, page);
                    }
                }
            }
        }
    }
    if (state.streamReady) {
        ogg_page page{};
        while (ogg_stream_flush(&state.stream, &page) == 1) {
            writePage(file_, page);
        }
    }
    if (state.blockReady) vorbis_block_clear(&state.block);
    if (state.dspReady) vorbis_dsp_clear(&state.dsp);
    if (state.infoReady) vorbis_info_clear(&state.info);
    vorbis_comment_clear(&state.comment);
    if (state.streamReady) ogg_stream_clear(&state.stream);
    oggEncoder_.reset();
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

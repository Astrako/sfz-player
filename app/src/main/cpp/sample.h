#pragma once

#include "common.h"

#include <cstdint>
#include <cstring>
#include <memory>
#include <string>
#include <vector>

namespace sfz {

class Sample {
public:
    enum class Encoding {
        U8,
        S8,
        S16,
        S24,
        S32,
        F32,
        F64
    };

    enum class StorageKind {
        Pcm16,
        Pcm24,
        Owned,
        Generic
    };

    [[nodiscard]] StorageKind storageKind() const {
        if (pcm24Left_ != nullptr) return StorageKind::Pcm24;
        if (pcmLeft_ != nullptr) return StorageKind::Pcm16;
        if (!owned_.empty()) return StorageKind::Owned;
        return StorageKind::Generic;
    }

    ~Sample();

    Sample(const Sample&) = delete;
    Sample& operator=(const Sample&) = delete;

    // Returns nullptr on failure and fills error.
    static std::shared_ptr<Sample> load(const std::string& path, std::string& error,
                                        size_t maxDecodedBytes);

    // Builds a sample from decoded 16-bit PCM. Used by the SoundFont2 loader,
    // whose sample data is embedded in the font file. The data is copied into
    // an owned float buffer so the font mapping can be released after loading.
    static std::shared_ptr<Sample> fromPcm16(const int16_t* data, int64_t frames, int channels,
                                             int sampleRate, const std::string& label,
                                             size_t maxDecodedBytes);

    // Builds a zero-copy sample that reads 16-bit PCM straight from the
    // SoundFont mapping. Keeping the mapping alive through `owner` avoids
    // expanding the whole font to float and removes the decoded-memory limit
    // for embedded samples. `right` may be null for mono slices. A stereo pair
    // in a SoundFont can have channels of slightly different length; rightFrames
    // lets the reader clamp the right channel instead of reading the next
    // sample's data past its end.
    static std::shared_ptr<Sample> fromPcm16View(const int16_t* left, const int16_t* right,
                                                 int64_t frames, int sampleRate,
                                                 const std::string& label,
                                                 std::shared_ptr<const void> owner,
                                                 int64_t rightFrames = -1);

    // Zero-copy view of SoundFont sm24 data (24-bit little-endian PCM).
    static std::shared_ptr<Sample> fromPcm24View(const uint8_t* left, const uint8_t* right,
                                                 int64_t frames, int sampleRate,
                                                 const std::string& label,
                                                 std::shared_ptr<const void> owner,
                                                 int64_t rightFrames = -1);

    [[nodiscard]] int sampleRate() const { return sampleRate_; }
    [[nodiscard]] int channels() const { return channels_; }
    [[nodiscard]] int64_t frames() const { return frames_; }
    [[nodiscard]] const std::string& path() const { return path_; }
    [[nodiscard]] int64_t metadataLoopStart() const { return metadataLoopStart_; }
    [[nodiscard]] int64_t metadataLoopEnd() const { return metadataLoopEnd_; }
    [[nodiscard]] size_t memoryBytes() const { return owned_.empty() ? 0 : owned_.size() * sizeof(float); }
    [[nodiscard]] size_t frameBytes() const {
        return static_cast<size_t>(channels_) * static_cast<size_t>(bytesPerSample_);
    }
    // Approximate number of bytes touched by this sample. For a stereo SF2
    // view the two channels may live in separate slices, so this is an upper
    // bound used only for prefetch budgeting.
    [[nodiscard]] size_t mappedBytes() const {
        return owned_.empty() ? static_cast<size_t>(frames_) * frameBytes() : 0;
    }

    // Storage-specific readers used by the voice fast path. They assume the
    // frame is valid and that storageKind() matches the called method.
    inline void readPcm16FrameUnchecked(int64_t frame, float& outL, float& outR) const {
        outL = static_cast<float>(pcmLeft_[frame]) / 32768.0f;
        if (pcmRight_ != nullptr) {
            int64_t rightFrame = frame;
            if (pcmRightFrames_ > 0 && rightFrame >= pcmRightFrames_) {
                rightFrame = pcmRightFrames_ - 1;
            }
            if (rightFrame < 0) rightFrame = 0;
            outR = static_cast<float>(pcmRight_[rightFrame]) / 32768.0f;
        } else {
            outR = outL;
        }
    }

    inline void readPcm24FrameUnchecked(int64_t frame, float& outL, float& outR) const {
        const auto read24 = [](const uint8_t* p) {
            int32_t v = static_cast<int32_t>(p[0]) |
                        (static_cast<int32_t>(p[1]) << 8) |
                        (static_cast<int32_t>(p[2]) << 16);
            if (v & 0x00800000) v |= static_cast<int32_t>(0xFF000000);
            return static_cast<float>(v) / 8388608.0f;
        };
        outL = read24(pcm24Left_ + frame * 3);
        if (pcm24Right_ != nullptr) {
            int64_t rightFrame = frame;
            if (pcm24RightFrames_ > 0 && rightFrame >= pcm24RightFrames_) {
                rightFrame = pcm24RightFrames_ - 1;
            }
            if (rightFrame < 0) rightFrame = 0;
            outR = read24(pcm24Right_ + rightFrame * 3);
        } else {
            outR = outL;
        }
    }

    inline void readOwnedFrameUnchecked(int64_t frame, float& outL, float& outR) const {
        const size_t index = static_cast<size_t>(frame) * static_cast<size_t>(channels_);
        outL = owned_[index];
        outR = channels_ > 1 ? owned_[index + 1] : outL;
    }

    inline void readGenericFrameUnchecked(int64_t frame, float& outL, float& outR) const {
        readFramePairUnchecked(frame, outL, outR);
    }

    // Prefaults a frame range into the process address space. This must be
    // called from a background/loader thread, never from the audio callback.
    void prefetch(int64_t startFrame = 0, int64_t endFrame = -1) const;

    // Drops clean file-backed pages under memory pressure. The next read will
    // fault the pages back in from the mapping. Must only be called when the
    // sample is not being rendered.
    void dropPages() const;

    inline void readFramePairUnchecked(int64_t frame, float& outL, float& outR) const {
        if (pcm24Left_ != nullptr) {
            const auto read24 = [](const uint8_t* p) {
                int32_t v = static_cast<int32_t>(p[0]) |
                            (static_cast<int32_t>(p[1]) << 8) |
                            (static_cast<int32_t>(p[2]) << 16);
                if (v & 0x00800000) v |= static_cast<int32_t>(0xFF000000);
                return static_cast<float>(v) / 8388608.0f;
            };
            outL = read24(pcm24Left_ + frame * 3);
            if (pcm24Right_ != nullptr) {
                int64_t rightFrame = frame;
                if (pcm24RightFrames_ > 0 && rightFrame >= pcm24RightFrames_) {
                    rightFrame = pcm24RightFrames_ - 1;
                }
                if (rightFrame < 0) rightFrame = 0;
                outR = read24(pcm24Right_ + rightFrame * 3);
            } else {
                outR = outL;
            }
            return;
        }
        if (pcmLeft_ != nullptr) {
            outL = static_cast<float>(pcmLeft_[frame]) / 32768.0f;
            if (pcmRight_ != nullptr) {
                int64_t rightFrame = frame;
                if (pcmRightFrames_ > 0 && rightFrame >= pcmRightFrames_) {
                    rightFrame = pcmRightFrames_ - 1;
                }
                if (rightFrame < 0) rightFrame = 0;
                outR = static_cast<float>(pcmRight_[rightFrame]) / 32768.0f;
            } else {
                outR = outL;
            }
            return;
        }
        if (!owned_.empty()) {
            const size_t index = static_cast<size_t>(frame) * static_cast<size_t>(channels_);
            outL = owned_[index];
            outR = channels_ > 1 ? owned_[index + 1] : outL;
            return;
        }
        if (encoding_ == Encoding::S16 && !bigEndian_) {
            const auto* base = reinterpret_cast<const int16_t*>(
                data_ + static_cast<size_t>(frame) * frameBytes());
            // WAV data is normally aligned, but avoid undefined unaligned
            // access for unusual files.
            if ((reinterpret_cast<std::uintptr_t>(base) & (sizeof(int16_t) - 1)) == 0) {
                outL = static_cast<float>(base[0]) / 32768.0f;
                outR = channels_ > 1 ? static_cast<float>(base[1]) / 32768.0f : outL;
                return;
            }
        }
        if (encoding_ == Encoding::F32 && !bigEndian_) {
            const auto* base = reinterpret_cast<const float*>(
                data_ + static_cast<size_t>(frame) * frameBytes());
            if ((reinterpret_cast<std::uintptr_t>(base) & (sizeof(float) - 1)) == 0) {
                outL = std::isfinite(base[0]) ? base[0] : 0.0f;
                outR = channels_ > 1 ? (std::isfinite(base[1]) ? base[1] : 0.0f) : outL;
                return;
            }
        }
        const auto* base =
            data_ + static_cast<size_t>(frame) * frameBytes();
        outL = readOne(base, 0);
        outR = channels_ > 1 ? readOne(base, 1) : outL;
    }

    inline void readFramePair(int64_t frame, float& outL, float& outR) const {
        if (frame < 0 || frame >= frames_) {
            outL = outR = 0.0f;
            return;
        }
        readFramePairUnchecked(frame, outL, outR);
    }

    inline void readFrame(int64_t frame, float& outL, float& outR) const {
        readFramePair(frame, outL, outR);
    }

private:
    Sample() = default;

    inline float readOne(const uint8_t* frameBase, int channel) const {
        const uint8_t* p = frameBase + static_cast<size_t>(channel) * bytesPerSample_;
        switch (encoding_) {
            case Encoding::U8: {
                return (static_cast<int>(*p) - 128) / 128.0f;
            }
            case Encoding::S8: {
                return static_cast<int8_t>(*p) / 128.0f;
            }
            case Encoding::S16: {
                int16_t v;
                if (bigEndian_) {
                    v = static_cast<int16_t>((static_cast<uint16_t>(p[0]) << 8) | p[1]);
                } else {
                    std::memcpy(&v, p, sizeof(v));
                }
                return v / 32768.0f;
            }
            case Encoding::S24: {
                int32_t v;
                if (bigEndian_) {
                    v = (static_cast<int32_t>(p[0]) << 16) | (static_cast<int32_t>(p[1]) << 8) | p[2];
                } else {
                    v = (static_cast<int32_t>(p[2]) << 16) | (static_cast<int32_t>(p[1]) << 8) | p[0];
                }
                if (v & 0x00800000) v |= static_cast<int32_t>(0xFF000000);
                return v / 8388608.0f;
            }
            case Encoding::S32: {
                int32_t v;
                if (bigEndian_) {
                    v = (static_cast<int32_t>(p[0]) << 24) | (static_cast<int32_t>(p[1]) << 16) |
                        (static_cast<int32_t>(p[2]) << 8) | p[3];
                } else {
                    std::memcpy(&v, p, sizeof(v));
                }
                return v / 2147483648.0f;
            }
            case Encoding::F32: {
                uint32_t bits;
                if (bigEndian_) {
                    bits = (static_cast<uint32_t>(p[0]) << 24) | (static_cast<uint32_t>(p[1]) << 16) |
                           (static_cast<uint32_t>(p[2]) << 8) | p[3];
                } else {
                    std::memcpy(&bits, p, sizeof(bits));
                }
                float v;
                std::memcpy(&v, &bits, sizeof(v));
                return std::isfinite(v) ? v : 0.0f;
            }
            case Encoding::F64: {
                uint64_t bits = 0;
                if (bigEndian_) {
                    for (int i = 0; i < 8; ++i) bits = (bits << 8) | p[i];
                } else {
                    std::memcpy(&bits, p, sizeof(bits));
                }
                double d;
                std::memcpy(&d, &bits, sizeof(d));
                return std::isfinite(d) ? static_cast<float>(d) : 0.0f;
            }
        }
        return 0.0f;
    }

    std::string path_;
    int sampleRate_ = 0;
    int channels_ = 0;
    int64_t frames_ = 0;
    int bytesPerSample_ = 0;
    bool bigEndian_ = false;
    Encoding encoding_ = Encoding::S16;
    uint8_t* map_ = nullptr;
    size_t mapSize_ = 0;
    const uint8_t* data_ = nullptr;
    const int16_t* pcmLeft_ = nullptr;
    const int16_t* pcmRight_ = nullptr;
    const uint8_t* pcm24Left_ = nullptr;
    const uint8_t* pcm24Right_ = nullptr;
    int64_t pcmRightFrames_ = 0;
    int64_t pcm24RightFrames_ = 0;
    std::shared_ptr<const void> owner_;
    std::vector<float> owned_;
    int64_t metadataLoopStart_ = -1;
    int64_t metadataLoopEnd_ = -1;
};

} // namespace sfz

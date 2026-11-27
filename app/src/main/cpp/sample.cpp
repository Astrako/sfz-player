#include "sample.h"

#include "path_utils.h"

#include <algorithm>
#include <cctype>
#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fcntl.h>
#include <limits>
#include <sys/mman.h>
#include <sys/stat.h>
#include <sys/statvfs.h>
#include <unistd.h>

#define DR_FLAC_IMPLEMENTATION
#include "third_party/dr_flac.h"
#define DR_MP3_IMPLEMENTATION
#include "third_party/dr_mp3.h"

extern "C" {
#define STB_VORBIS_HEADER_ONLY
#include "third_party/stb_vorbis.c"
}

namespace sfz {

namespace {

uint16_t readU16LE(const uint8_t* p) {
    return static_cast<uint16_t>(p[0] | (p[1] << 8));
}
uint32_t readU32LE(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) | (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) | (static_cast<uint32_t>(p[3]) << 24);
}
uint16_t readU16BE(const uint8_t* p) {
    return static_cast<uint16_t>((p[0] << 8) | p[1]);
}
uint32_t readU32BE(const uint8_t* p) {
    return (static_cast<uint32_t>(p[0]) << 24) | (static_cast<uint32_t>(p[1]) << 16) |
           (static_cast<uint32_t>(p[2]) << 8) | static_cast<uint32_t>(p[3]);
}
uint64_t readU64BE(const uint8_t* p) {
    uint64_t v = 0;
    for (int i = 0; i < 8; ++i) v = (v << 8) | p[i];
    return v;
}

std::string lowerExt(const std::string& path) {
    const auto dot = path.find_last_of('.');
    if (dot == std::string::npos) return {};
    std::string ext = path.substr(dot + 1);
    std::transform(ext.begin(), ext.end(), ext.begin(), [](unsigned char c) {
        return static_cast<char>(std::tolower(c));
    });
    return ext;
}

bool readWholeFile(const std::string& path, std::vector<uint8_t>& out, size_t limit) {
    int fd = ::open(path.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0) return false;
    struct stat st {};
    if (::fstat(fd, &st) != 0 || st.st_size <= 0) {
        ::close(fd);
        return false;
    }
    if (static_cast<uint64_t>(st.st_size) > limit) {
        ::close(fd);
        return false;
    }
    out.resize(static_cast<size_t>(st.st_size));
    size_t readTotal = 0;
    while (readTotal < out.size()) {
        const ssize_t n = ::read(fd, out.data() + readTotal, out.size() - readTotal);
        if (n <= 0) {
            ::close(fd);
            return false;
        }
        readTotal += static_cast<size_t>(n);
    }
    ::close(fd);
    return true;
}

// Compressed formats have to be expanded before they can be played. Backing
// the expanded PCM with an unlinked scratch file instead of the heap keeps the
// pages reclaimable and, more importantly, means large sample libraries do
// not run into an arbitrary in-memory decoded-size cap. The file is removed
// from the namespace immediately; the mapping keeps it alive until the sample
// is released.
uint8_t* mapScratchBuffer(const std::string& sourcePath, size_t bytes) {
    if (bytes == 0) return nullptr;
    std::string dir = parentDir(sourcePath);
    if (dir.empty()) dir = ".";
    struct statvfs vfs {};
    if (::statvfs(dir.c_str(), &vfs) == 0 && vfs.f_frsize > 0) {
        const uint64_t available =
            static_cast<uint64_t>(vfs.f_bavail) * static_cast<uint64_t>(vfs.f_frsize);
        if (available < static_cast<uint64_t>(bytes) + 8ull * 1024ull * 1024ull) {
            return nullptr;
        }
    }
    std::string pattern = joinPath(dir, ".sfzplayer-scratch-XXXXXX");
    std::vector<char> name(pattern.begin(), pattern.end());
    name.push_back('\0');
    const int fd = ::mkstemp(name.data());
    if (fd < 0) return nullptr;
    ::unlink(name.data());
    if (::ftruncate(fd, static_cast<off_t>(bytes)) != 0) {
        ::close(fd);
        return nullptr;
    }
    void* map = ::mmap(nullptr, bytes, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
    ::close(fd);
    if (map == MAP_FAILED) return nullptr;
    ::madvise(map, bytes, MADV_WILLNEED);
    return static_cast<uint8_t*>(map);
}

void unmapScratchBuffer(uint8_t* data, size_t bytes) {
    if (data != nullptr && bytes > 0) ::munmap(data, bytes);
}

thread_local volatile uint8_t g_prefetchSink = 0;

void dropMappedRange(const void* address, size_t bytes) {
    if (address == nullptr || bytes == 0) return;
    static const size_t pageSize = [] {
        const long value = ::sysconf(_SC_PAGESIZE);
        return value > 0 ? static_cast<size_t>(value) : static_cast<size_t>(4096);
    }();
    const std::uintptr_t begin = reinterpret_cast<std::uintptr_t>(address);
    const std::uintptr_t alignedBegin =
        begin & ~(static_cast<std::uintptr_t>(pageSize) - 1u);
    const std::uintptr_t end = begin + bytes;
    const std::uintptr_t alignedEnd =
        (end + static_cast<std::uintptr_t>(pageSize) - 1u) &
        ~(static_cast<std::uintptr_t>(pageSize) - 1u);
    if (alignedEnd <= alignedBegin) return;
    ::madvise(reinterpret_cast<void*>(alignedBegin),
              static_cast<size_t>(alignedEnd - alignedBegin), MADV_DONTNEED);
}

void prefetchMappedRange(const void* address, size_t bytes) {
    if (address == nullptr || bytes == 0) return;
    static const size_t pageSize = [] {
        const long value = ::sysconf(_SC_PAGESIZE);
        return value > 0 ? static_cast<size_t>(value) : static_cast<size_t>(4096);
    }();
    const std::uintptr_t begin = reinterpret_cast<std::uintptr_t>(address);
    const std::uintptr_t alignedBegin =
        begin & ~(static_cast<std::uintptr_t>(pageSize) - 1u);
    const std::uintptr_t end = begin + bytes;
    const std::uintptr_t alignedEnd =
        (end + static_cast<std::uintptr_t>(pageSize) - 1u) &
        ~(static_cast<std::uintptr_t>(pageSize) - 1u);
    if (alignedEnd <= alignedBegin) return;
    const size_t length = static_cast<size_t>(alignedEnd - alignedBegin);

    // Ask the kernel to start readahead, then touch one byte per page. The
    // touch is what establishes the page-table entries; without it the audio
    // thread can still take minor faults even when the page cache is warm.
    ::madvise(reinterpret_cast<void*>(alignedBegin), length, MADV_WILLNEED);
    const auto* pages = reinterpret_cast<const volatile uint8_t*>(alignedBegin);
    for (size_t offset = 0; offset < length; offset += pageSize) {
        g_prefetchSink = pages[offset];
    }
}

bool encodePcm(int bits, bool isFloat, bool bigEndian, bool unsigned8, Sample::Encoding& encoding,
               int& bytesPerSample) {
    if (isFloat) {
        if (bits == 32) {
            encoding = Sample::Encoding::F32;
            bytesPerSample = 4;
            return true;
        }
        if (bits == 64) {
            encoding = Sample::Encoding::F64;
            bytesPerSample = 8;
            return true;
        }
        return false;
    }
    switch (bits) {
        case 8:
            encoding = unsigned8 ? Sample::Encoding::U8 : Sample::Encoding::S8;
            bytesPerSample = 1;
            return true;
        case 16:
            encoding = Sample::Encoding::S16;
            bytesPerSample = 2;
            return true;
        case 24:
            encoding = Sample::Encoding::S24;
            bytesPerSample = 3;
            return true;
        case 32:
            encoding = Sample::Encoding::S32;
            bytesPerSample = 4;
            return true;
        default:
            return false;
    }
}

} // namespace

Sample::~Sample() {
    if (map_ != nullptr) {
        ::munmap(map_, mapSize_);
        map_ = nullptr;
    }
}

void Sample::dropPages() const {
    if (pcm24Left_ != nullptr) {
        dropMappedRange(pcm24Left_, static_cast<size_t>(frames_) * 3);
        if (pcm24Right_ != nullptr) {
            const int64_t rightFrames =
                pcm24RightFrames_ > 0 ? pcm24RightFrames_ : frames_;
            dropMappedRange(pcm24Right_, static_cast<size_t>(rightFrames) * 3);
        }
        return;
    }
    if (pcmLeft_ != nullptr) {
        dropMappedRange(pcmLeft_, static_cast<size_t>(frames_) * sizeof(int16_t));
        if (pcmRight_ != nullptr) {
            const int64_t rightFrames =
                pcmRightFrames_ > 0 ? pcmRightFrames_ : frames_;
            dropMappedRange(pcmRight_, static_cast<size_t>(rightFrames) * sizeof(int16_t));
        }
        return;
    }
    if (owned_.empty() && map_ != nullptr && mapSize_ > 0) {
        ::madvise(map_, mapSize_, MADV_DONTNEED);
    }
}

void Sample::prefetch(int64_t startFrame, int64_t endFrame) const {
    if (frames_ <= 0 || frames_ <= startFrame) return;
    if (endFrame < 0 || endFrame > frames_) endFrame = frames_;
    if (startFrame < 0) startFrame = 0;
    if (endFrame <= startFrame) return;

    if (pcm24Left_ != nullptr) {
        const auto* left = pcm24Left_ + startFrame * 3;
        prefetchMappedRange(left, static_cast<size_t>(endFrame - startFrame) * 3);
        if (pcm24Right_ != nullptr) {
            int64_t rightEnd = endFrame;
            if (pcm24RightFrames_ > 0 && rightEnd > pcm24RightFrames_) {
                rightEnd = pcm24RightFrames_;
            }
            if (rightEnd > startFrame) {
                prefetchMappedRange(pcm24Right_ + startFrame * 3,
                                    static_cast<size_t>(rightEnd - startFrame) * 3);
            }
        }
        return;
    }
    if (pcmLeft_ != nullptr) {
        const auto* left = reinterpret_cast<const uint8_t*>(pcmLeft_ + startFrame);
        prefetchMappedRange(left, static_cast<size_t>(endFrame - startFrame) * sizeof(int16_t));
        if (pcmRight_ != nullptr) {
            int64_t rightEnd = endFrame;
            if (pcmRightFrames_ > 0 && rightEnd > pcmRightFrames_) rightEnd = pcmRightFrames_;
            if (rightEnd > startFrame) {
                const auto* right = reinterpret_cast<const uint8_t*>(pcmRight_ + startFrame);
                prefetchMappedRange(right,
                                    static_cast<size_t>(rightEnd - startFrame) * sizeof(int16_t));
            }
        }
        return;
    }
    if (!owned_.empty() || data_ == nullptr) return;
    const size_t frameBytes = this->frameBytes();
    if (frameBytes == 0) return;
    const auto* begin = data_ + static_cast<size_t>(startFrame) * frameBytes;
    prefetchMappedRange(begin, static_cast<size_t>(endFrame - startFrame) * frameBytes);
}

std::shared_ptr<Sample> Sample::fromPcm16(const int16_t* data, int64_t frames, int channels,
                                          int sampleRate, const std::string& label,
                                          size_t maxDecodedBytes) {
    if (data == nullptr || frames <= 0 || channels <= 0 || channels > 2 || sampleRate <= 0) {
        return nullptr;
    }
    const uint64_t sampleCount = static_cast<uint64_t>(frames) * static_cast<uint64_t>(channels);
    if (sampleCount > static_cast<uint64_t>(maxDecodedBytes) / sizeof(float)) return nullptr;
    auto sample = std::shared_ptr<Sample>(new Sample());
    sample->path_ = label;
    sample->sampleRate_ = sampleRate;
    sample->channels_ = channels;
    sample->frames_ = frames;
    sample->encoding_ = Encoding::S16;
    sample->bytesPerSample_ = 2;
    sample->owned_.resize(static_cast<size_t>(sampleCount));
    for (uint64_t i = 0; i < sampleCount; ++i) {
        sample->owned_[static_cast<size_t>(i)] = static_cast<float>(data[i]) / 32768.0f;
    }
    return sample;
}

std::shared_ptr<Sample> Sample::fromPcm16View(const int16_t* left, const int16_t* right,
                                              int64_t frames, int sampleRate,
                                              const std::string& label,
                                              std::shared_ptr<const void> owner,
                                              int64_t rightFrames) {
    if (left == nullptr || owner == nullptr || frames <= 0 || sampleRate <= 0) return nullptr;
    auto sample = std::shared_ptr<Sample>(new Sample());
    sample->path_ = label;
    sample->sampleRate_ = sampleRate;
    sample->channels_ = right != nullptr ? 2 : 1;
    sample->frames_ = frames;
    sample->encoding_ = Encoding::S16;
    sample->bytesPerSample_ = 2;
    sample->bigEndian_ = false;
    sample->pcmLeft_ = left;
    sample->pcmRight_ = right;
    if (right != nullptr) {
        if (rightFrames < 0) rightFrames = frames;
        sample->pcmRightFrames_ = rightFrames > 0 ? rightFrames : 0;
    }
    sample->owner_ = std::move(owner);
    return sample;
}

std::shared_ptr<Sample> Sample::fromPcm24View(const uint8_t* left, const uint8_t* right,
                                              int64_t frames, int sampleRate,
                                              const std::string& label,
                                              std::shared_ptr<const void> owner,
                                              int64_t rightFrames) {
    if (left == nullptr || owner == nullptr || frames <= 0 || sampleRate <= 0) return nullptr;
    auto sample = std::shared_ptr<Sample>(new Sample());
    sample->path_ = label;
    sample->sampleRate_ = sampleRate;
    sample->channels_ = right != nullptr ? 2 : 1;
    sample->frames_ = frames;
    sample->encoding_ = Encoding::S24;
    sample->bytesPerSample_ = 3;
    sample->bigEndian_ = false;
    sample->pcm24Left_ = left;
    sample->pcm24Right_ = right;
    if (right != nullptr) {
        if (rightFrames < 0) rightFrames = frames;
        sample->pcm24RightFrames_ = rightFrames > 0 ? rightFrames : 0;
    }
    sample->owner_ = std::move(owner);
    return sample;
}

std::shared_ptr<Sample> Sample::load(const std::string& path, std::string& error,
                                     size_t maxDecodedBytes) {
    int fd = ::open(path.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0) {
        error = "cannot open " + path;
        return nullptr;
    }
    struct stat st {};
    if (::fstat(fd, &st) != 0 || st.st_size <= 0) {
        ::close(fd);
        error = "cannot stat " + path;
        return nullptr;
    }
    if (static_cast<uint64_t>(st.st_size) < 12) {
        ::close(fd);
        error = "file too small";
        return nullptr;
    }

    void* map = ::mmap(nullptr, static_cast<size_t>(st.st_size), PROT_READ, MAP_PRIVATE, fd, 0);
    if (map == MAP_FAILED) {
        ::close(fd);
        error = "cannot map " + path;
        return nullptr;
    }
    ::close(fd);
    if (static_cast<uint64_t>(st.st_size) <= 512ull * 1024ull * 1024ull) {
        ::madvise(map, static_cast<size_t>(st.st_size), MADV_WILLNEED);
    }

    auto sample = std::shared_ptr<Sample>(new Sample());
    sample->path_ = path;
    sample->map_ = static_cast<uint8_t*>(map);
    sample->mapSize_ = static_cast<size_t>(st.st_size);
    const auto* data = sample->map_;
    const size_t size = sample->mapSize_;
    const bool isRiff = size >= 12 && std::memcmp(data, "RIFF", 4) == 0 &&
                        std::memcmp(data + 8, "WAVE", 4) == 0;
    const bool isAiff = size >= 12 && std::memcmp(data, "FORM", 4) == 0 &&
                        (std::memcmp(data + 8, "AIFF", 4) == 0 || std::memcmp(data + 8, "AIFC", 4) == 0);
    const bool isFlac = size >= 4 && std::memcmp(data, "fLaC", 4) == 0;
    const bool isOgg = size >= 4 && std::memcmp(data, "OggS", 4) == 0;
    const bool isMp3 = size >= 3 && (std::memcmp(data, "ID3", 3) == 0 ||
                                     (data[0] == 0xFF && (data[1] & 0xE0) == 0xE0));
    const std::string ext = lowerExt(path);

    if (isRiff) {
        uint32_t fmtTag = 0;
        uint32_t channels = 0;
        uint32_t rate = 0;
        uint32_t blockAlign = 0;
        uint32_t bits = 0;
        uint32_t dataOffset = 0;
        uint32_t dataSize = 0;
        bool haveFmt = false;
        bool haveData = false;
        uint32_t pos = 12;
        while (pos + 8 <= size) {
            const uint8_t* chunk = data + pos;
            const uint32_t chunkSize = readU32LE(chunk + 4);
            const uint32_t body = pos + 8;
            if (body > size) break;
            const uint32_t available = static_cast<uint32_t>(std::min<size_t>(chunkSize, size - body));
            if (std::memcmp(chunk, "fmt ", 4) == 0 && available >= 16) {
                const uint8_t* p = data + body;
                fmtTag = readU16LE(p);
                channels = readU16LE(p + 2);
                rate = readU32LE(p + 4);
                blockAlign = readU16LE(p + 12);
                bits = readU16LE(p + 14);
                if (fmtTag == 0xFFFE && available >= 40) {
                    fmtTag = readU16LE(p + 24);
                }
                haveFmt = true;
            } else if (std::memcmp(chunk, "data", 4) == 0) {
                dataOffset = body;
                dataSize = available;
                haveData = true;
            } else if (std::memcmp(chunk, "smpl", 4) == 0 && available >= 36) {
                const uint8_t* p = data + body;
                const uint32_t loops = readU32LE(p + 28);
                if (loops > 0 && available >= 36 + 24) {
                    const uint8_t* loop = p + 36;
                    const uint32_t type = readU32LE(loop + 4);
                    if (type == 0) {
                        sample->metadataLoopStart_ = readU32LE(loop + 8);
                        sample->metadataLoopEnd_ = readU32LE(loop + 12);
                    }
                }
            }
            const uint64_t next = static_cast<uint64_t>(body) + chunkSize + (chunkSize & 1u);
            if (next <= pos || next > size) break;
            pos = static_cast<uint32_t>(next);
        }

        if (!haveFmt || !haveData || channels == 0 || channels > 8 || rate == 0 ||
            blockAlign == 0) {
            error = "unsupported WAV header";
            return nullptr;
        }
        if (fmtTag != 1 && fmtTag != 3) {
            error = "unsupported WAV encoding";
            return nullptr;
        }
        const bool isFloat = fmtTag == 3;
        if (!encodePcm(static_cast<int>(bits), isFloat, false, true, sample->encoding_,
                       sample->bytesPerSample_)) {
            error = "unsupported WAV bit depth";
            return nullptr;
        }
        const uint32_t frameBytes = channels * static_cast<uint32_t>(sample->bytesPerSample_);
        if (frameBytes == 0 || dataSize < frameBytes) {
            error = "empty WAV data";
            return nullptr;
        }
        if (dataOffset + dataSize > size) dataSize = static_cast<uint32_t>(size - dataOffset);
        sample->channels_ = static_cast<int>(channels);
        sample->sampleRate_ = static_cast<int>(rate);
        sample->frames_ = dataSize / frameBytes;
        sample->data_ = data + dataOffset;
        if (sample->frames_ <= 0) {
            error = "empty WAV";
            return nullptr;
        }
        if (sample->metadataLoopEnd_ >= sample->frames_) sample->metadataLoopEnd_ = sample->frames_ - 1;
        if (sample->metadataLoopStart_ > sample->metadataLoopEnd_) {
            sample->metadataLoopStart_ = sample->metadataLoopEnd_ = -1;
        }
        return sample;
    }

    if (isAiff) {
        uint32_t channels = 0;
        uint32_t frames = 0;
        uint32_t bits = 0;
        double rate = 0.0;
        uint32_t dataOffset = 0;
        uint32_t dataSize = 0;
        bool haveComm = false;
        bool haveSsnd = false;
        bool littleEndian = false;
        bool floatPcm = false;
        uint32_t pos = 12;
        while (pos + 8 <= size) {
            const uint8_t* chunk = data + pos;
            const uint32_t chunkSize = readU32BE(chunk + 4);
            const uint32_t body = pos + 8;
            if (body > size) break;
            const uint32_t available = static_cast<uint32_t>(std::min<size_t>(chunkSize, size - body));
            if (std::memcmp(chunk, "COMM", 4) == 0 && available >= 18) {
                const uint8_t* p = data + body;
                channels = readU16BE(p);
                frames = readU32BE(p + 2);
                bits = readU16BE(p + 6);
                const uint16_t exp = readU16BE(p + 8);
                const uint64_t mantissa = readU64BE(p + 10);
                if (exp != 0 && exp != 0x7FFF) {
                    const int e = static_cast<int>(exp & 0x7FFF) - 16383;
                    rate = std::ldexp(static_cast<double>(mantissa), e - 63);
                }
                if (std::memcmp(data + 8, "AIFC", 4) == 0 && available >= 22) {
                    const char* compression = reinterpret_cast<const char*>(p + 18);
                    if (std::memcmp(compression, "sowt", 4) == 0) littleEndian = true;
                    if (std::memcmp(compression, "fl32", 4) == 0 ||
                        std::memcmp(compression, "FL32", 4) == 0) floatPcm = true;
                    if (std::memcmp(compression, "fl64", 4) == 0 ||
                        std::memcmp(compression, "FL64", 4) == 0) floatPcm = true;
                }
                haveComm = true;
            } else if (std::memcmp(chunk, "SSND", 4) == 0 && available >= 8) {
                const uint32_t offset = readU32BE(data + body);
                dataOffset = body + 8 + offset;
                if (dataOffset < size) {
                    dataSize = available > 8 + offset ? available - 8 - offset : 0;
                    haveSsnd = dataSize > 0;
                }
            }
            const uint64_t next = static_cast<uint64_t>(body) + chunkSize + (chunkSize & 1u);
            if (next <= pos || next > size) break;
            pos = static_cast<uint32_t>(next);
        }
        if (!haveComm || !haveSsnd || channels == 0 || channels > 8 || rate < 1000 || bits == 0) {
            error = "unsupported AIFF header";
            return nullptr;
        }
        if (!encodePcm(static_cast<int>(bits), floatPcm, !littleEndian, false, sample->encoding_,
                       sample->bytesPerSample_)) {
            error = "unsupported AIFF bit depth";
            return nullptr;
        }
        const uint32_t frameBytes = channels * static_cast<uint32_t>(sample->bytesPerSample_);
        if (frameBytes == 0) {
            error = "unsupported AIFF layout";
            return nullptr;
        }
        if (dataOffset + dataSize > size) dataSize = static_cast<uint32_t>(size - dataOffset);
        sample->channels_ = static_cast<int>(channels);
        sample->sampleRate_ = static_cast<int>(std::lround(rate));
        sample->bigEndian_ = !littleEndian;
        sample->frames_ = std::min<uint32_t>(frames, dataSize / frameBytes);
        sample->data_ = data + dataOffset;
        if (sample->frames_ <= 0) {
            error = "empty AIFF";
            return nullptr;
        }
        return sample;
    }

    // Compressed formats are expanded before they can be played. Prefer a
    // file-backed scratch mapping so large libraries are not limited by the
    // process heap; fall back to the owned heap buffer for unusual layouts.
    if (isFlac || isOgg || isMp3) {
        ::munmap(sample->map_, sample->mapSize_);
        sample->map_ = nullptr;
        sample->mapSize_ = 0;
        sample->data_ = nullptr;

        int srcChannels = 0;
        int srcRate = 0;
        int64_t srcFrames = 0;
        uint8_t* mappedData = nullptr;
        size_t mappedBytes = 0;
        int mappedBytesPerSample = 4;
        Sample::Encoding mappedEncoding = Sample::Encoding::F32;
        std::vector<float> decoded;

        if (isFlac || ext == "flac") {
            drflac* flac = drflac_open_file(path.c_str(), nullptr);
            if (flac == nullptr) {
                error = "cannot decode FLAC";
                return nullptr;
            }
            srcChannels = flac->channels;
            srcRate = static_cast<int>(flac->sampleRate);
            srcFrames = static_cast<int64_t>(flac->totalPCMFrameCount);
            if (srcChannels < 1 || srcChannels > 8 || srcFrames <= 0) {
                drflac_close(flac);
                error = "FLAC too large or invalid";
                return nullptr;
            }
            if (srcChannels <= 2) {
                const bool useS16 = flac->bitsPerSample <= 16;
                mappedBytesPerSample = useS16 ? 2 : 4;
                mappedEncoding = useS16 ? Sample::Encoding::S16 : Sample::Encoding::F32;
                const uint64_t count = static_cast<uint64_t>(srcFrames) *
                                       static_cast<uint64_t>(srcChannels);
                if (count <= std::numeric_limits<size_t>::max() /
                                 static_cast<size_t>(mappedBytesPerSample)) {
                    mappedBytes = static_cast<size_t>(count) *
                                  static_cast<size_t>(mappedBytesPerSample);
                    mappedData = mapScratchBuffer(path, mappedBytes);
                }
                if (mappedData != nullptr) {
                    const uint64_t got =
                        useS16 ? drflac_read_pcm_frames_s16(
                                     flac, static_cast<uint64_t>(srcFrames),
                                     reinterpret_cast<drflac_int16*>(mappedData))
                               : drflac_read_pcm_frames_f32(
                                     flac, static_cast<uint64_t>(srcFrames),
                                     reinterpret_cast<float*>(mappedData));
                    if (got != static_cast<uint64_t>(srcFrames)) {
                        unmapScratchBuffer(mappedData, mappedBytes);
                        mappedData = nullptr;
                        mappedBytes = 0;
                        drflac_seek_to_pcm_frame(flac, 0);
                    }
                }
            }
            if (mappedData == nullptr) {
                const size_t count =
                    static_cast<size_t>(srcFrames) * static_cast<size_t>(srcChannels);
                if (count > maxDecodedBytes / sizeof(float)) {
                    drflac_close(flac);
                    error = "FLAC too large or invalid";
                    return nullptr;
                }
                decoded.resize(count);
                const uint64_t got =
                    drflac_read_pcm_frames_f32(flac, static_cast<uint64_t>(srcFrames),
                                               decoded.data());
                if (got != static_cast<uint64_t>(srcFrames)) {
                    drflac_close(flac);
                    error = "cannot decode FLAC";
                    return nullptr;
                }
            }
            drflac_close(flac);
        } else if (isOgg || ext == "ogg" || ext == "oga") {
            int vorbisError = 0;
            stb_vorbis* vorbis = stb_vorbis_open_filename(path.c_str(), &vorbisError, nullptr);
            if (vorbis != nullptr) {
                const stb_vorbis_info info = stb_vorbis_get_info(vorbis);
                srcChannels = info.channels;
                srcRate = info.sample_rate;
                srcFrames = static_cast<int64_t>(stb_vorbis_stream_length_in_samples(vorbis));
                if (srcChannels >= 1 && srcChannels <= 2 && srcFrames > 0) {
                    const uint64_t count = static_cast<uint64_t>(srcFrames) *
                                           static_cast<uint64_t>(srcChannels);
                    if (count <= std::numeric_limits<size_t>::max() / sizeof(int16_t)) {
                        mappedBytes = static_cast<size_t>(count) * sizeof(int16_t);
                        mappedData = mapScratchBuffer(path, mappedBytes);
                    }
                    if (mappedData != nullptr) {
                        auto* output = reinterpret_cast<int16_t*>(mappedData);
                        int64_t done = 0;
                        while (done < srcFrames) {
                            const int remaining =
                                static_cast<int>(std::min<int64_t>(
                                    srcFrames - done,
                                    std::numeric_limits<int>::max() /
                                        std::max(1, srcChannels)));
                            const int frames = stb_vorbis_get_samples_short_interleaved(
                                vorbis, srcChannels,
                                output + done * srcChannels, remaining * srcChannels);
                            if (frames <= 0) break;
                            done += frames;
                        }
                        if (done != srcFrames) {
                            unmapScratchBuffer(mappedData, mappedBytes);
                            mappedData = nullptr;
                            mappedBytes = 0;
                        } else {
                            mappedEncoding = Sample::Encoding::S16;
                            mappedBytesPerSample = 2;
                        }
                    }
                }
                stb_vorbis_close(vorbis);
            }
            if (mappedData == nullptr) {
                std::vector<uint8_t> fileData;
                if (!readWholeFile(path, fileData, maxDecodedBytes)) {
                    error = "cannot read OGG";
                    return nullptr;
                }
                int channels = 0;
                int rate = 0;
                short* output = nullptr;
                const int frameCount = stb_vorbis_decode_memory(
                    fileData.data(), static_cast<int>(fileData.size()), &channels, &rate,
                    &output);
                if (frameCount <= 0 || output == nullptr || channels < 1 || channels > 8) {
                    if (output) std::free(output);
                    error = "cannot decode OGG";
                    return nullptr;
                }
                srcChannels = channels;
                srcRate = rate;
                srcFrames = frameCount;
                const size_t count =
                    static_cast<size_t>(srcFrames) * static_cast<size_t>(srcChannels);
                if (count > maxDecodedBytes / sizeof(float)) {
                    std::free(output);
                    error = "OGG too large";
                    return nullptr;
                }
                decoded.resize(count);
                for (size_t i = 0; i < count; ++i) {
                    decoded[i] = output[i] / 32768.0f;
                }
                std::free(output);
            }
        } else {
            drmp3 mp3;
            if (!drmp3_init_file(&mp3, path.c_str(), nullptr)) {
                error = "cannot decode MP3";
                return nullptr;
            }
            srcChannels = mp3.channels;
            srcRate = static_cast<int>(mp3.sampleRate);
            srcFrames = static_cast<int64_t>(drmp3_get_pcm_frame_count(&mp3));
            if (srcChannels < 1 || srcChannels > 8 || srcFrames <= 0) {
                drmp3_uninit(&mp3);
                error = "MP3 too large or invalid";
                return nullptr;
            }
            if (srcChannels <= 2) {
                const uint64_t count = static_cast<uint64_t>(srcFrames) *
                                       static_cast<uint64_t>(srcChannels);
                if (count <= std::numeric_limits<size_t>::max() / sizeof(int16_t)) {
                    mappedBytes = static_cast<size_t>(count) * sizeof(int16_t);
                    mappedData = mapScratchBuffer(path, mappedBytes);
                }
                if (mappedData != nullptr) {
                    const uint64_t got = drmp3_read_pcm_frames_s16(
                        &mp3, static_cast<uint64_t>(srcFrames),
                        reinterpret_cast<drmp3_int16*>(mappedData));
                    if (got != static_cast<uint64_t>(srcFrames)) {
                        unmapScratchBuffer(mappedData, mappedBytes);
                        mappedData = nullptr;
                        mappedBytes = 0;
                        drmp3_seek_to_pcm_frame(&mp3, 0);
                    } else {
                        mappedEncoding = Sample::Encoding::S16;
                        mappedBytesPerSample = 2;
                    }
                }
            }
            if (mappedData == nullptr) {
                const size_t count =
                    static_cast<size_t>(srcFrames) * static_cast<size_t>(srcChannels);
                if (count > maxDecodedBytes / sizeof(float)) {
                    drmp3_uninit(&mp3);
                    error = "MP3 too large or invalid";
                    return nullptr;
                }
                decoded.resize(count);
                const uint64_t got =
                    drmp3_read_pcm_frames_f32(&mp3, static_cast<uint64_t>(srcFrames),
                                              decoded.data());
                if (got != static_cast<uint64_t>(srcFrames)) {
                    drmp3_uninit(&mp3);
                    error = "cannot decode MP3";
                    return nullptr;
                }
            }
            drmp3_uninit(&mp3);
        }

        if (mappedData != nullptr) {
            sample->map_ = mappedData;
            sample->mapSize_ = mappedBytes;
            sample->data_ = mappedData;
            sample->encoding_ = mappedEncoding;
            sample->bytesPerSample_ = mappedBytesPerSample;
            sample->bigEndian_ = false;
            sample->channels_ = srcChannels;
            sample->sampleRate_ = srcRate;
            sample->frames_ = srcFrames;
            if (sample->sampleRate_ <= 0 || sample->channels_ <= 0 || sample->frames_ <= 0) {
                error = "invalid decoded sample";
                return nullptr;
            }
            return sample;
        }

        if (srcChannels <= 2) {
            sample->owned_ = std::move(decoded);
            sample->channels_ = srcChannels;
        } else {
            sample->owned_.resize(static_cast<size_t>(srcFrames) * 2);
            for (int64_t f = 0; f < srcFrames; ++f) {
                float l = 0.0f;
                float r = 0.0f;
                int lc = 0;
                int rc = 0;
                for (int c = 0; c < srcChannels; ++c) {
                    const float v = decoded[static_cast<size_t>(f) * srcChannels + c];
                    if ((c & 1) == 0) {
                        l += v;
                        ++lc;
                    } else {
                        r += v;
                        ++rc;
                    }
                }
                sample->owned_[static_cast<size_t>(f) * 2] = lc ? l / lc : 0.0f;
                sample->owned_[static_cast<size_t>(f) * 2 + 1] = rc ? r / rc : 0.0f;
            }
            sample->channels_ = 2;
        }
        sample->sampleRate_ = srcRate;
        sample->frames_ = srcFrames;
        if (sample->sampleRate_ <= 0 || sample->channels_ <= 0 || sample->frames_ <= 0) {
            error = "invalid decoded sample";
            return nullptr;
        }
        return sample;
    }

    (void)ext;
    ::munmap(sample->map_, sample->mapSize_);
    sample->map_ = nullptr;
    sample->mapSize_ = 0;
    error = "unsupported sample format (WAV, AIFF, FLAC, OGG and MP3 are supported)";
    return nullptr;
}

} // namespace sfz

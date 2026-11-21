#include "sf2.h"

#include <atomic>
#include <cstdint>
#include <filesystem>
#include <fstream>
#include <string>

extern "C" int LLVMFuzzerTestOneInput(const uint8_t* data, size_t size) {
    if (data == nullptr || size == 0 || size > 200000) return 0;
    static std::atomic<uint64_t> counter{0};
    const auto directory =
        std::filesystem::temp_directory_path() / "sfz-player-sf2-fuzz";
    std::error_code error;
    std::filesystem::create_directories(directory, error);
    if (error) return 0;
    const auto path = directory /
                      ("input-" + std::to_string(counter.fetch_add(1)) + ".sf2");
    {
        std::ofstream output(path, std::ios::binary);
        output.write(reinterpret_cast<const char*>(data),
                     static_cast<std::streamsize>(size));
    }
    const auto metadata = sfz::loadSf2(path.string(), -2);
    if (metadata.ok) {
        (void)sfz::loadSf2(path.string(), 0);
    }
    std::filesystem::remove(path, error);
    return 0;
}

#include "sfz.h"

#include <cstdint>
#include <filesystem>
#include <fstream>

extern "C" int LLVMFuzzerTestOneInput(const uint8_t* data, size_t size) {
    if (data == nullptr || size == 0 || size > 200000) return 0;
    const auto directory =
        std::filesystem::temp_directory_path() / "sfz-player-fuzz";
    std::error_code error;
    std::filesystem::create_directories(directory, error);
    if (error) return 0;
    const auto path = directory / "input.sfz";
    {
        std::ofstream output(path, std::ios::binary);
        output.write(reinterpret_cast<const char*>(data), static_cast<std::streamsize>(size));
    }
    (void)sfz::parseSfz(path.string(), directory.string());
    std::filesystem::remove(path, error);
    return 0;
}

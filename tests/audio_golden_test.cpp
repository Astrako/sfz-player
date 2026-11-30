// Host-side regression test for the SF2 cache, embedded sample reader and
// voice render path. It builds a minimal valid SoundFont at runtime so the
// test has no external asset dependency.
#include "sf2.h"
#include "voice.h"

#include <algorithm>
#include <cassert>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <string>
#include <vector>

namespace {

void put16(std::vector<uint8_t>& out, uint16_t value) {
    out.push_back(static_cast<uint8_t>(value & 0xff));
    out.push_back(static_cast<uint8_t>((value >> 8) & 0xff));
}

void put32(std::vector<uint8_t>& out, uint32_t value) {
    out.push_back(static_cast<uint8_t>(value & 0xff));
    out.push_back(static_cast<uint8_t>((value >> 8) & 0xff));
    out.push_back(static_cast<uint8_t>((value >> 16) & 0xff));
    out.push_back(static_cast<uint8_t>((value >> 24) & 0xff));
}

void putName(std::vector<uint8_t>& out, const std::string& name) {
    std::vector<uint8_t> text(20, 0);
    std::memcpy(text.data(), name.data(), std::min<size_t>(name.size(), 19));
    out.insert(out.end(), text.begin(), text.end());
}

void appendChunk(std::vector<uint8_t>& out, const char* id,
                 const std::vector<uint8_t>& data) {
    out.insert(out.end(), id, id + 4);
    put32(out, static_cast<uint32_t>(data.size()));
    out.insert(out.end(), data.begin(), data.end());
    if ((data.size() & 1u) != 0) out.push_back(0);
}

void appendList(std::vector<uint8_t>& out, const char* type,
                const std::vector<uint8_t>& payload) {
    std::vector<uint8_t> data;
    data.insert(data.end(), type, type + 4);
    data.insert(data.end(), payload.begin(), payload.end());
    appendChunk(out, "LIST", data);
}

std::filesystem::path writeTestFont() {
    const auto directory =
        std::filesystem::temp_directory_path() / "sfz-player-audio-golden-data";
    std::error_code error;
    std::filesystem::create_directories(directory, error);
    const auto path = directory / "cache-test.sf2";

    std::vector<uint8_t> infoPayload;
    {
        std::vector<uint8_t> ifil;
        put16(ifil, 2);
        put16(ifil, 1);
        appendChunk(infoPayload, "ifil", ifil);
        std::vector<uint8_t> name{'T', 'e', 's', 't'};
        appendChunk(infoPayload, "INAM", name);
    }

    std::vector<uint8_t> smpl;
    constexpr int kFrames = 1000;
    for (int i = 0; i < kFrames; ++i) {
        const float value = 0.5f * std::sin(
            2.0f * sfz::kPi * 440.0f * static_cast<float>(i) / 48000.0f);
        put16(smpl, static_cast<uint16_t>(static_cast<int16_t>(value * 32767.0f)));
    }

    std::vector<uint8_t> pdta;
    {
        std::vector<uint8_t> phdr;
        putName(phdr, "Test Preset");
        put16(phdr, 0);
        put16(phdr, 0);
        put16(phdr, 0);
        put32(phdr, 0);
        put32(phdr, 0);
        put32(phdr, 0);
        putName(phdr, "EOP");
        phdr.resize(phdr.size() + 18, 0);
        appendChunk(pdta, "phdr", phdr);

        std::vector<uint8_t> pbag;
        put16(pbag, 0);
        put16(pbag, 0);
        put16(pbag, 1);
        put16(pbag, 0);
        appendChunk(pdta, "pbag", pbag);

        std::vector<uint8_t> pgen;
        put16(pgen, 41);
        put16(pgen, 0);
        put16(pgen, 0);
        put16(pgen, 0);
        appendChunk(pdta, "pgen", pgen);

        std::vector<uint8_t> inst;
        putName(inst, "Test Instrument");
        put16(inst, 0);
        putName(inst, "EOI");
        put16(inst, 1);
        appendChunk(pdta, "inst", inst);

        std::vector<uint8_t> ibag;
        put16(ibag, 0);
        put16(ibag, 0);
        put16(ibag, 1);
        put16(ibag, 0);
        appendChunk(pdta, "ibag", ibag);

        std::vector<uint8_t> igen;
        put16(igen, 53);
        put16(igen, 0);
        put16(igen, 0);
        put16(igen, 0);
        appendChunk(pdta, "igen", igen);

        std::vector<uint8_t> shdr;
        putName(shdr, "Test Sample");
        put32(shdr, 0);
        put32(shdr, kFrames);
        put32(shdr, 0);
        put32(shdr, kFrames);
        put32(shdr, 48000);
        shdr.push_back(60);
        shdr.push_back(0);
        put16(shdr, 0);
        put16(shdr, 1);
        shdr.resize(shdr.size() + 46, 0);
        appendChunk(pdta, "shdr", shdr);
    }

    std::vector<uint8_t> body;
    body.insert(body.end(), {'s', 'f', 'b', 'k'});
    appendList(body, "INFO", infoPayload);
    appendList(body, "sdta", [&] {
        std::vector<uint8_t> payload;
        appendChunk(payload, "smpl", smpl);
        return payload;
    }());
    appendList(body, "pdta", pdta);

    std::vector<uint8_t> file;
    file.insert(file.end(), {'R', 'I', 'F', 'F'});
    put32(file, static_cast<uint32_t>(body.size()));
    file.insert(file.end(), body.begin(), body.end());

    std::ofstream output(path, std::ios::binary);
    output.write(reinterpret_cast<const char*>(file.data()),
                 static_cast<std::streamsize>(file.size()));
    return path;
}

} // namespace

int main() {
    const auto path = writeTestFont();
    const auto metadata = sfz::loadSf2(path.string(), -2);
    if (!metadata.ok) std::cerr << "metadata error: " << metadata.error << "\n";
    assert(metadata.ok);
    assert(metadata.presets.size() == 1);
    assert(metadata.regions.empty());

    const auto first = sfz::loadSf2(path.string(), 0);
    assert(first.ok);
    assert(!first.regions.empty());
    assert(!first.samples.empty());

    // A second load must reuse the parsed font and the exact same sample view.
    const auto second = sfz::loadSf2(path.string(), 0);
    assert(second.ok);
    assert(!second.samples.empty());
    assert(second.samples.front().get() == first.samples.front().get());

    const auto& region = first.regions.front();
    const auto& sample = first.samples[static_cast<size_t>(region.sampleIndex)];
    sfz::Voice voice;
    sfz::Sf2ModSourceState state;
    voice.start(&region, sample.get(), nullptr, 0, 60, 100, 0, 48000.0, true, 1,
                1.0f, 0, state);
    std::vector<float> output(512 * 2, 0.0f);
    voice.renderAdd(output.data(), 512, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f,
                    1.0f, 0, state);
    float peak = 0.0f;
    for (float value : output) {
        assert(std::isfinite(value));
        peak = std::max(peak, std::fabs(value));
    }
    assert(peak > 0.05f && peak < 0.8f);

    sfz::Region filtered = region;
    filtered.cutoffHz = 1800.0f;
    filtered.resonanceDb = 2.0f;
    sfz::Voice filteredVoice;
    filteredVoice.start(&filtered, sample.get(), nullptr, 0, 60, 100, 0, 48000.0,
                        true, 2, 1.0f, 0, state);
    std::vector<float> filteredOutput(512 * 2, 0.0f);
    filteredVoice.renderAdd(filteredOutput.data(), 512, 0.0f, 1.0f, 0.0f, 0.0f,
                            0.0f, 0.0f, 1.0f, 0, state);
    float filteredPeak = 0.0f;
    for (float value : filteredOutput) {
        assert(std::isfinite(value));
        filteredPeak = std::max(filteredPeak, std::fabs(value));
    }
    assert(filteredPeak > 0.001f && filteredPeak < 0.8f);

    std::error_code error;
    std::filesystem::remove(path, error);
    std::cout << "SF2 cache, sample reader and voice golden: ok\n";
    return 0;
}

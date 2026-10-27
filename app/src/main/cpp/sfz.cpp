#include "sfz.h"

#include "path_utils.h"

#include <algorithm>
#include <cctype>
#include <cerrno>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <sstream>
#include <string_view>
#include <unordered_map>
#include <unordered_set>

namespace fs = std::filesystem;

namespace sfz {

namespace {

std::string trim(std::string s) {
    while (!s.empty() && std::isspace(static_cast<unsigned char>(s.front()))) s.erase(s.begin());
    while (!s.empty() && std::isspace(static_cast<unsigned char>(s.back()))) s.pop_back();
    return s;
}

std::string lowerAscii(std::string s) {
    std::transform(s.begin(), s.end(), s.begin(), [](unsigned char c) {
        return static_cast<char>(std::tolower(c));
    });
    return s;
}

// Opcodes that the parser turns into Region/Voice parameters. Anything else
// is reported in the load report instead of being silently ignored, which
// makes it much easier to see why a third-party SFZ does not sound as
// expected.
bool isSupportedOpcode(const std::string& key) {
    if (key.rfind("amp_velcurve_", 0) == 0) return true;
    static const std::unordered_set<std::string> supported = {
        "sample", "default_path",
        "key", "lokey", "hikey", "pitch_keycenter", "pitch_keytrack",
        "pitch_veltrack", "pitch_random", "tune", "transpose",
        "lovel", "hivel",
        "volume", "pan", "width", "amp_veltrack", "amp_keytrack", "amp_random",
        "ampeg_delay", "ampeg_attack", "ampeg_hold", "ampeg_decay",
        "ampeg_sustain", "ampeg_release", "ampeg_veltrack",
        "fileg_delay", "fileg_attack", "fileg_hold", "fileg_decay",
        "fileg_sustain", "fileg_release", "fileg_veltrack", "fileg_depth",
        "fil_env_depth",
        "cutoff", "resonance", "fil_type", "fil_keytrack", "fil_keycenter",
        "fil_veltrack", "fil_random",
        "amplfo_freq", "amplfo_depth", "fillfo_freq", "fillfo_depth",
        "pitchlfo_freq", "pitchlfo_depth",
        "loop_mode", "loop_start", "loop_end", "loop_crossfade", "offset", "end", "direction",
        "group", "off_by", "off_mode", "trigger", "seq_length", "seq_position",
        "sw_lokey", "sw_hikey", "sw_last", "sw_default", "sw_previous",
        "delay", "delay_random", "rt_decay", "chance", "note_polyphony",
    };
    return supported.find(key) != supported.end();
}

std::string stripSurroundingQuotes(std::string s) {
    s = trim(std::move(s));
    if (s.size() >= 2 && ((s.front() == '"' && s.back() == '"') ||
                          (s.front() == '\'' && s.back() == '\''))) {
        s = s.substr(1, s.size() - 2);
    }
    return s;
}

float parseFloatValue(const std::string& input, float fallback) {
    const std::string s = trim(input);
    if (s.empty()) return fallback;
    char* end = nullptr;
    errno = 0;
    const float v = std::strtof(s.c_str(), &end);
    if (end == s.c_str() || errno == ERANGE || !std::isfinite(v)) return fallback;
    return v;
}

float parseTimeValue(const std::string& input, float fallback) {
    std::string s = lowerAscii(trim(input));
    if (s.empty()) return fallback;
    if (s.size() > 2 && s.substr(s.size() - 2) == "ms") {
        return parseFloatValue(s.substr(0, s.size() - 2), fallback) * 0.001f;
    }
    if (!s.empty() && s.back() == 's') {
        s.pop_back();
        return parseFloatValue(s, fallback);
    }
    return parseFloatValue(s, fallback);
}

float parseFrequencyValue(const std::string& input, float fallback) {
    std::string s = lowerAscii(trim(input));
    if (s.empty()) return fallback;
    if (s.size() > 2 && s.substr(s.size() - 2) == "hz") s.resize(s.size() - 2);
    double multiplier = 1.0;
    if (!s.empty() && s.back() == 'k') {
        multiplier = 1000.0;
        s.pop_back();
    }
    return static_cast<float>(parseFloatValue(s, fallback) * multiplier);
}

int noteNumberFromName(const std::string& input, int fallback) {
    std::string s = trim(input);
    if (s.empty()) return fallback;
    char* end = nullptr;
    errno = 0;
    const long direct = std::strtol(s.c_str(), &end, 10);
    if (end != s.c_str() && *end == '\0' && errno != ERANGE) {
        return clampi(static_cast<int>(direct), 0, 127);
    }

    // Scientific pitch notation, C4 = 60 (MIDI note 60).
    size_t i = 0;
    int base = -1;
    switch (std::toupper(static_cast<unsigned char>(s[i]))) {
        case 'C': base = 0; break;
        case 'D': base = 2; break;
        case 'E': base = 4; break;
        case 'F': base = 5; break;
        case 'G': base = 7; break;
        case 'A': base = 9; break;
        case 'B': base = 11; break;
        default: return fallback;
    }
    ++i;
    if (i < s.size() && (s[i] == '#' || s[i] == 'b' || s[i] == 'B')) {
        base += (s[i] == '#') ? 1 : -1;
        ++i;
    }
    if (i >= s.size()) return fallback;
    char* octaveEnd = nullptr;
    const long octave = std::strtol(s.c_str() + i, &octaveEnd, 10);
    if (octaveEnd == s.c_str() + i || *octaveEnd != '\0') return fallback;
    return clampi(static_cast<int>((octave + 1) * 12 + base), 0, 127);
}

struct Layer {
    std::unordered_map<std::string, std::string> values;
    std::unordered_map<std::string, std::string> originDirs;

    void clear() {
        values.clear();
        originDirs.clear();
    }

    bool empty() const { return values.empty(); }

    void set(const std::string& key, const std::string& value, const std::string& dir) {
        values[key] = value;
        originDirs[key] = dir;
    }
};

class SfzParser {
public:
    SfzInstrument parse(const std::string& path, const std::string& searchRoot) {
        result_.sfzPath = path;
        result_.baseDir = parentDir(path);
        result_.displayName = fileStem(path);
        searchRoot_ = searchRoot.empty() ? result_.baseDir : searchRoot;
        std::unordered_set<std::string> stack;
        if (!processFile(path, parentDir(path), 0, stack)) {
            if (result_.error.empty()) result_.error = "could not read " + path;
            result_.ok = false;
            return result_;
        }
        finalizeRegion();
        result_.usedOpcodes.assign(usedOpcodes_.begin(), usedOpcodes_.end());
        result_.unsupportedOpcodes.assign(unsupportedOpcodes_.begin(), unsupportedOpcodes_.end());
        std::sort(result_.usedOpcodes.begin(), result_.usedOpcodes.end());
        std::sort(result_.unsupportedOpcodes.begin(), result_.unsupportedOpcodes.end());
        if (!result_.unsupportedOpcodes.empty()) {
            std::string list;
            const size_t limit = std::min<size_t>(result_.unsupportedOpcodes.size(), 24);
            for (size_t i = 0; i < limit; ++i) {
                if (i) list += ", ";
                list += result_.unsupportedOpcodes[i];
            }
            if (result_.unsupportedOpcodes.size() > limit) list += ", …";
            warn("unsupported SFZ opcodes ignored: " + list);
        }
        if (result_.regions.empty() && result_.error.empty()) {
            result_.error = "no playable <region> with a sample was found";
        }
        result_.ok = !result_.regions.empty();
        return result_;
    }

private:
    enum class Level {
        Control,
        Global,
        Master,
        Group,
        Region,
        Ignore
    };

    SfzInstrument result_;
    Layer control_;
    Layer global_;
    Layer master_;
    Layer group_;
    Layer region_;
    Level level_ = Level::Global;
    std::unordered_map<std::string, std::string> macros_;
    std::string regionSource_;
    std::string searchRoot_;
    std::unordered_map<std::string, std::vector<std::string>> sampleIndex_;
    bool sampleIndexBuilt_ = false;
    std::unordered_set<std::string> usedOpcodes_;
    std::unordered_set<std::string> unsupportedOpcodes_;
    bool hasAmpVelCurve_ = false;

    void warn(const std::string& message) {
        if (result_.warnings.size() < 100) result_.warnings.push_back(message);
    }

    static std::string stripComments(const std::string& input, bool& inBlock) {
        std::string out;
        out.reserve(input.size());
        bool inQuote = false;
        char quoteChar = 0;
        for (size_t i = 0; i < input.size(); ++i) {
            const char c = input[i];
            const char next = i + 1 < input.size() ? input[i + 1] : '\0';
            if (inBlock) {
                if (c == '*' && next == '/') {
                    inBlock = false;
                    ++i;
                }
                continue;
            }
            if (inQuote) {
                out.push_back(c);
                if (c == quoteChar) inQuote = false;
                continue;
            }
            if (c == '"' || c == '\'') {
                inQuote = true;
                quoteChar = c;
                out.push_back(c);
                continue;
            }
            if (c == '/' && next == '/') break;
            if (c == '/' && next == '*') {
                inBlock = true;
                ++i;
                continue;
            }
            out.push_back(c);
        }
        return out;
    }

    std::string expandMacros(std::string value) const {
        for (int pass = 0; pass < 8; ++pass) {
            std::string out;
            out.reserve(value.size());
            bool changed = false;
            for (size_t i = 0; i < value.size();) {
                if (value[i] != '$') {
                    out.push_back(value[i++]);
                    continue;
                }
                size_t j = i + 1;
                while (j < value.size() &&
                       (std::isalnum(static_cast<unsigned char>(value[j])) || value[j] == '_')) {
                    ++j;
                }
                if (j == i + 1) {
                    out.push_back(value[i++]);
                    continue;
                }
                const std::string name = value.substr(i + 1, j - i - 1);
                const auto it = macros_.find(name);
                if (it == macros_.end()) {
                    out.append(value, i, j - i);
                } else {
                    out.append(it->second);
                    changed = true;
                }
                i = j;
            }
            value = std::move(out);
            if (!changed) break;
        }
        return value;
    }

    Layer& currentLayer() {
        switch (level_) {
            case Level::Control: return control_;
            case Level::Global: return global_;
            case Level::Master: return master_;
            case Level::Group: return group_;
            case Level::Region: return region_;
            case Level::Ignore: return region_;
        }
        return global_;
    }

    int intValue(const std::string& key, int fallback) const {
        const std::string* value = lookup(key);
        return value ? noteNumberFromName(*value, fallback) : fallback;
    }

    float floatValue(const std::string& key, float fallback) const {
        const std::string* value = lookup(key);
        return value ? parseFloatValue(*value, fallback) : fallback;
    }

    int rawIntValue(const std::string& key, int fallback) const {
        const std::string* value = lookup(key);
        return value ? static_cast<int>(parseFloatValue(*value, static_cast<float>(fallback))) : fallback;
    }

    static bool isOpcodeKeyChar(char c) {
        const auto u = static_cast<unsigned char>(c);
        return std::isalnum(u) || c == '_' || c == '.' || c == '$';
    }

    static bool isPathOpcode(const std::string& key) {
        return key == "sample" || key == "default_path";
    }

    // Returns the end of an unquoted value. Some SFZ writers (including
    // commercial piano libraries) put spaces in sample and default_path values
    // without quoting them. Stop only when the next whitespace-delimited token
    // looks like another opcode ("key=" or "key =") instead of the value's
    // continuation.
    static size_t unquotedValueEnd(const std::string& text, size_t start) {
        size_t i = start;
        while (i < text.size()) {
            if (!std::isspace(static_cast<unsigned char>(text[i]))) {
                ++i;
                continue;
            }
            size_t next = i;
            while (next < text.size() &&
                   std::isspace(static_cast<unsigned char>(text[next]))) {
                ++next;
            }
            size_t tokenEnd = next;
            while (tokenEnd < text.size() && isOpcodeKeyChar(text[tokenEnd])) ++tokenEnd;
            if (tokenEnd > next) {
                size_t equals = tokenEnd;
                while (equals < text.size() &&
                       std::isspace(static_cast<unsigned char>(text[equals]))) {
                    ++equals;
                }
                if (equals < text.size() && text[equals] == '=') return i;
            }
            i = next;
        }
        return text.size();
    }

    // Parses one or more opcodes from a line (or from the remainder of a
    // section-header line). SFZ allows several key=value pairs per line, e.g.
    // "<region> sample=foo.wav key=60 lokey=48 hikey=72". Spaces around '='
    // are also accepted by most players.
    void parseOpcodes(const std::string& text, const std::string& fileDir) {
        size_t i = 0;
        while (i < text.size()) {
            while (i < text.size() && std::isspace(static_cast<unsigned char>(text[i]))) ++i;
            if (i >= text.size()) break;
            const size_t keyStart = i;
            while (i < text.size() && text[i] != '=' &&
                   !std::isspace(static_cast<unsigned char>(text[i]))) {
                ++i;
            }
            const size_t keyEnd = i;
            size_t equals = i;
            while (equals < text.size() &&
                   std::isspace(static_cast<unsigned char>(text[equals]))) {
                ++equals;
            }
            if (equals >= text.size() || text[equals] != '=') {
                while (i < text.size() && !std::isspace(static_cast<unsigned char>(text[i]))) ++i;
                continue;
            }
            const std::string key = lowerAscii(trim(text.substr(keyStart, keyEnd - keyStart)));
            i = equals + 1;
            while (i < text.size() && std::isspace(static_cast<unsigned char>(text[i]))) ++i;
            std::string value;
            if (i < text.size() && (text[i] == '"' || text[i] == '\'')) {
                const char quote = text[i++];
                const size_t valueStart = i;
                while (i < text.size() && text[i] != quote) ++i;
                value = text.substr(valueStart, i - valueStart);
                if (i < text.size()) ++i;
            } else {
                const size_t valueStart = i;
                if (isPathOpcode(key)) {
                    i = unquotedValueEnd(text, i);
                } else {
                    while (i < text.size() && !std::isspace(static_cast<unsigned char>(text[i]))) ++i;
                }
                value = text.substr(valueStart, i - valueStart);
            }
            if (key.empty()) continue;
            if (!isSupportedOpcode(key)) {
                unsupportedOpcodes_.insert(key);
                continue;
            }
            usedOpcodes_.insert(key);
            if (key.rfind("amp_velcurve_", 0) == 0) hasAmpVelCurve_ = true;
            Layer& layer = currentLayer();
            layer.set(key, expandMacros(trim(value)), fileDir);
            if (level_ == Level::Region) regionSource_ = fileDir;
        }
    }

    std::string stringValue(const std::string& key) const {
        const std::string* value = lookup(key);
        return value ? *value : std::string{};
    }

    void buildSampleIndex() {
        if (sampleIndexBuilt_) return;
        sampleIndexBuilt_ = true;
        const std::string root = searchRoot_.empty() ? result_.baseDir : searchRoot_;
        if (root.empty()) return;
        std::error_code ec;
        fs::recursive_directory_iterator it(root, fs::directory_options::follow_directory_symlink, ec),
            end;
        if (ec) return;
        int visited = 0;
        for (; it != end && visited < 500000; it.increment(ec), ++visited) {
            if (ec) break;
            std::error_code typeError;
            if (it->is_directory(typeError)) continue;
            const std::string name = lowerAscii(it->path().filename().string());
            if (!name.empty()) sampleIndex_[name].push_back(it->path().string());
        }
    }

    std::string resolveSamplePath(const std::vector<std::string>& relatives,
                                  const std::vector<std::string>& roots,
                                  const std::string& fallback) {
        for (const auto& relative : relatives) {
            if (relative.empty()) continue;
            for (const auto& root : roots) {
                if (root.empty()) continue;
                const std::string direct = resolveRelativePath(root, relative);
                if (!direct.empty()) return direct;
            }
        }

        // The direct component lookup failed. Many SFZ authors put the samples
        // in a sibling folder without adding ".." to default_path, or use a
        // path that only matches in a different case on another platform. Find
        // the file by basename under the instrument root as a last resort.
        buildSampleIndex();
        std::string firstCandidate;
        for (const auto& relative : relatives) {
            const std::string base = lowerAscii(fileName(relative));
            if (base.empty()) continue;
            const auto it = sampleIndex_.find(base);
            if (it == sampleIndex_.end()) continue;
            const std::string wanted = lowerAscii(normalizeSlashes(relative));
            for (const auto& candidate : it->second) {
                const std::string lower = lowerAscii(candidate);
                if (lower.size() >= wanted.size() &&
                    lower.compare(lower.size() - wanted.size(), wanted.size(), wanted) == 0) {
                    return candidate;
                }
            }
            if (firstCandidate.empty() && !it->second.empty()) firstCandidate = it->second.front();
        }
        return firstCandidate.empty() ? fallback : firstCandidate;
    }

    const std::string* lookup(const std::string& key) const {
        auto it = region_.values.find(key);
        if (it != region_.values.end()) return &it->second;
        it = group_.values.find(key);
        if (it != group_.values.end()) return &it->second;
        it = master_.values.find(key);
        if (it != master_.values.end()) return &it->second;
        // <control> is instrument-wide. It is checked before <global> so that
        // default_path declared in <control> is not hidden by a global section.
        it = control_.values.find(key);
        if (it != control_.values.end()) return &it->second;
        it = global_.values.find(key);
        if (it != global_.values.end()) return &it->second;
        return nullptr;
    }

    std::string originFor(const std::string& key) const {
        auto find = [&](const Layer& layer) -> const std::string* {
            auto it = layer.originDirs.find(key);
            return it == layer.originDirs.end() ? nullptr : &it->second;
        };
        if (const auto* p = find(region_)) return *p;
        if (const auto* p = find(group_)) return *p;
        if (const auto* p = find(master_)) return *p;
        if (const auto* p = find(control_)) return *p;
        if (const auto* p = find(global_)) return *p;
        return result_.baseDir;
    }

    EnvelopeSpec envelope(const std::string& prefix, bool amp) const {
        EnvelopeSpec env;
        env.delay = std::max(0.0f, parseTimeValue(stringValue(prefix + "_delay"), 0.0f));
        env.attack = std::max(0.0f, parseTimeValue(stringValue(prefix + "_attack"), 0.0f));
        env.hold = std::max(0.0f, parseTimeValue(stringValue(prefix + "_hold"), 0.0f));
        env.decay = std::max(0.0f, parseTimeValue(stringValue(prefix + "_decay"), 0.0f));
        const float sustain = floatValue(prefix + "_sustain", 100.0f);
        env.sustain = clampf(sustain * 0.01f, 0.0f, 1.0f);
        env.release = std::max(0.0005f, parseTimeValue(stringValue(prefix + "_release"), amp ? 0.015f : 0.05f));
        env.velocityTrack = clampf(floatValue(prefix + "_veltrack", 0.0f), -100.0f, 100.0f);
        return env;
    }

    int noteFor(const std::string& key, int fallback) const {
        const std::string* value = lookup(key);
        return value ? noteNumberFromName(*value, fallback) : fallback;
    }

    bool processFile(const std::string& path, const std::string& sourceDir, int depth,
                     std::unordered_set<std::string>& stack) {
        if (depth > 24) {
            warn("include depth limit reached at " + fileName(path));
            return true;
        }
        std::error_code ec;
        const auto canonical = fs::weakly_canonical(path, ec);
        const std::string canonicalStr = ec ? path : canonical.string();
        if (stack.count(canonicalStr) != 0) {
            warn("recursive include skipped: " + fileName(path));
            return true;
        }
        std::ifstream file(path, std::ios::binary);
        if (!file) {
            if (depth == 0) result_.error = "could not open " + path;
            else warn("could not open include " + path);
            return depth != 0;
        }
        std::ostringstream buffer;
        buffer << file.rdbuf();
        std::string text = buffer.str();
        if (text.size() > 16 * 1024 * 1024) {
            warn("SFZ file is unexpectedly large: " + fileName(path));
        }
        if (text.size() >= 3 && static_cast<unsigned char>(text[0]) == 0xEF &&
            static_cast<unsigned char>(text[1]) == 0xBB && static_cast<unsigned char>(text[2]) == 0xBF) {
            text.erase(0, 3);
        }
        // A few Windows editors can produce classic-Mac CR-only files.
        if (text.find('\n') == std::string::npos && text.find('\r') != std::string::npos) {
            std::replace(text.begin(), text.end(), '\r', '\n');
        }

        stack.insert(canonicalStr);
        const std::string fileDir = sourceDir.empty() ? parentDir(path) : sourceDir;
        std::istringstream input(text);
        std::string rawLine;
        bool inBlockComment = false;
        int lineNumber = 0;
        while (std::getline(input, rawLine)) {
            ++lineNumber;
            if (!rawLine.empty() && rawLine.back() == '\r') rawLine.pop_back();
            std::string line = trim(stripComments(rawLine, inBlockComment));
            if (line.empty()) continue;

            if (line.front() == '#') {
                std::string directive = line.substr(1);
                directive = trim(directive);
                const auto space = directive.find_first_of(" \t");
                std::string command = lowerAscii(space == std::string::npos ? directive : directive.substr(0, space));
                std::string args = space == std::string::npos ? "" : trim(directive.substr(space + 1));
                if (command == "include") {
                    std::string includeName = stripSurroundingQuotes(expandMacros(args));
                    if (!includeName.empty()) {
                        std::string includePath = resolveExistingPath(fileDir, includeName);
                        if (includePath.empty()) includePath = resolveExistingPath(result_.baseDir, includeName);
                        if (includePath.empty()) {
                            warn("include not found: " + includeName);
                        } else {
                            processFile(includePath, parentDir(includePath), depth + 1, stack);
                        }
                    }
                } else if (command == "define") {
                    std::string rest = trim(expandMacros(args));
                    if (!rest.empty()) {
                        size_t endName = 0;
                        if (rest[0] == '$') ++endName;
                        while (endName < rest.size() &&
                               (std::isalnum(static_cast<unsigned char>(rest[endName])) || rest[endName] == '_')) {
                            ++endName;
                        }
                        std::string name = rest.substr(rest[0] == '$' ? 1 : 0, endName - (rest[0] == '$' ? 1 : 0));
                        std::string value = trim(rest.substr(endName));
                        if (!name.empty() && !value.empty()) macros_[name] = value;
                    }
                } else if (!command.empty()) {
                    warn("unsupported directive #" + command + " at line " + std::to_string(lineNumber));
                }
                continue;
            }

            if (line.front() == '<') {
                const auto close = line.find('>');
                if (close == std::string::npos) continue;
                finalizeRegion();
                const std::string header = lowerAscii(trim(line.substr(1, close - 1)));
                if (header == "control") {
                    // <control> carries instrument-wide settings. In particular
                    // default_path (SFZ v2) lives here in many piano libraries.
                    // Do not reset it when a new control section appears: later
                    // sections may only override individual settings.
                    level_ = Level::Control;
                } else if (header == "global") {
                    global_.clear();
                    master_.clear();
                    group_.clear();
                    level_ = Level::Global;
                } else if (header == "master") {
                    master_.clear();
                    group_.clear();
                    level_ = Level::Master;
                } else if (header == "group") {
                    group_.clear();
                    level_ = Level::Group;
                } else if (header == "region") {
                    region_.clear();
                    regionSource_ = fileDir;
                    level_ = Level::Region;
                } else {
                    level_ = Level::Ignore;
                }
                if (level_ != Level::Ignore) {
                    const std::string remainder = trim(line.substr(close + 1));
                    if (!remainder.empty()) parseOpcodes(remainder, fileDir);
                }
                continue;
            }

            if (level_ == Level::Ignore) continue;
            parseOpcodes(line, fileDir);
        }
        stack.erase(canonicalStr);
        return true;
    }

    void finalizeRegion() {
        if (region_.empty()) return;

        const std::string* sampleValue = lookup("sample");
        if (sampleValue == nullptr || trim(*sampleValue).empty()) {
            region_.clear();
            return;
        }

        const std::string sampleRaw = stripSurroundingQuotes(trim(expandMacros(*sampleValue)));
        if (sampleRaw.empty()) {
            region_.clear();
            return;
        }
        const std::string sampleOrigin = originFor("sample");
        std::string defaultPath =
            stripSurroundingQuotes(trim(expandMacros(stringValue("default_path"))));
        defaultPath = normalizeSlashes(defaultPath);
        while (!defaultPath.empty() && defaultPath.back() == '/') defaultPath.pop_back();
        const std::string defaultOrigin = originFor("default_path");
        const std::string normalizedSample = normalizeSlashes(sampleRaw);
        const bool sampleIsAbsolute =
            !normalizedSample.empty() &&
            (normalizedSample.front() == '/' ||
             (normalizedSample.size() > 2 &&
              std::isalpha(static_cast<unsigned char>(normalizedSample[0])) &&
              normalizedSample[1] == ':' &&
              (normalizedSample[2] == '/' || normalizedSample[2] == '\\')));

        std::vector<std::string> relatives;
        if (!defaultPath.empty() && !sampleIsAbsolute) {
            relatives.push_back(joinPath(defaultPath, normalizedSample));
        }
        if (relatives.empty() || relatives.front() != normalizedSample) {
            relatives.push_back(normalizedSample);
        }

        std::vector<std::string> roots;
        const auto addRoot = [&](const std::string& root) {
            if (root.empty()) return;
            if (std::find(roots.begin(), roots.end(), root) == roots.end()) roots.push_back(root);
        };
        addRoot(defaultOrigin);
        addRoot(sampleOrigin);
        addRoot(result_.baseDir);
        addRoot(searchRoot_);
        if (roots.empty()) addRoot(".");

        const std::string fallbackRelative =
            relatives.empty() ? normalizedSample : relatives.front();
        const std::string fallbackRoot = !sampleOrigin.empty() ? sampleOrigin : result_.baseDir;
        const std::string fallback = joinPath(fallbackRoot, fallbackRelative);
        const std::string resolved = resolveSamplePath(relatives, roots, fallback);

        Region region;
        region.samplePath = resolved;
        region.sampleName = fallbackRelative;
        region.keyCenter = noteNumberFromName(stringValue("pitch_keycenter"),
                                             noteFor("key", 60));
        region.tuneCents = floatValue("tune", 0.0f);
        region.transposeSemitones = parseFloatValue(stringValue("transpose"), 0.0f);
        region.pitchKeytrack = clampf(floatValue("pitch_keytrack", 100.0f), 0.0f, 200.0f);
        region.pitchVelTrack = clampf(floatValue("pitch_veltrack", 0.0f), -2400.0f, 2400.0f);
        region.pitchRandomCents =
            clampf(std::fabs(floatValue("pitch_random", 0.0f)), 0.0f, 2400.0f);
        region.volumeDb = clampf(parseFloatValue(stringValue("volume"), 0.0f), -96.0f, 24.0f);
        region.pan = clampf(parseFloatValue(stringValue("pan"), 0.0f), -100.0f, 100.0f);
        region.width = clampf(floatValue("width", 1.0f), 0.0f, 2.0f);
        region.ampVelocityTrack = clampf(floatValue("amp_veltrack", 100.0f), 0.0f, 100.0f);
        region.ampKeytrack = clampf(floatValue("amp_keytrack", 0.0f), -100.0f, 100.0f);
        region.ampRandomDb = clampf(std::fabs(floatValue("amp_random", 0.0f)), 0.0f, 48.0f);
        if (hasAmpVelCurve_) {
            std::array<float, 128> curve{};
            std::array<bool, 128> defined{};
            bool any = false;
            for (int velocity = 1; velocity < 128; ++velocity) {
                const std::string key = "amp_velcurve_" + std::to_string(velocity);
                const std::string* value = lookup(key);
                if (value == nullptr) continue;
                curve[static_cast<size_t>(velocity)] =
                    clampf(parseFloatValue(*value, static_cast<float>(velocity) / 127.0f), 0.0f,
                           1.0f);
                defined[static_cast<size_t>(velocity)] = true;
                any = true;
            }
            if (any) {
                int first = -1;
                int last = -1;
                for (int velocity = 1; velocity < 128; ++velocity) {
                    if (!defined[static_cast<size_t>(velocity)]) continue;
                    if (first < 0) first = velocity;
                    last = velocity;
                }
                for (int velocity = 0; velocity < first; ++velocity) {
                    curve[static_cast<size_t>(velocity)] = curve[static_cast<size_t>(first)];
                }
                int previous = first;
                for (int velocity = first + 1; velocity < 128; ++velocity) {
                    if (!defined[static_cast<size_t>(velocity)]) continue;
                    const float from = curve[static_cast<size_t>(previous)];
                    const float to = curve[static_cast<size_t>(velocity)];
                    const int span = velocity - previous;
                    for (int step = 1; step < span; ++step) {
                        const float t = static_cast<float>(step) / static_cast<float>(span);
                        curve[static_cast<size_t>(previous + step)] = from + (to - from) * t;
                    }
                    previous = velocity;
                }
                for (int velocity = last + 1; velocity < 128; ++velocity) {
                    curve[static_cast<size_t>(velocity)] = curve[static_cast<size_t>(last)];
                }
                region.ampVelCurve = std::make_shared<std::array<float, 128>>(curve);
            }
        }
        region.startDelaySeconds =
            clampf(parseTimeValue(stringValue("delay"), 0.0f), 0.0f, 60.0f);
        region.startDelayRandomSeconds =
            clampf(parseTimeValue(stringValue("delay_random"), 0.0f), 0.0f, 60.0f);
        region.rtDecayDbPerSecond = clampf(floatValue("rt_decay", 0.0f), 0.0f, 120.0f);
        region.chancePercent = clampi(rawIntValue("chance", 100), 0, 100);
        region.notePolyphony = clampi(rawIntValue("note_polyphony", 0), 0, 128);
        region.ampEnvelope = envelope("ampeg", true);

        const int key = noteFor("key", -1);
        region.keyLow = noteFor("lokey", 0);
        region.keyHigh = noteFor("hikey", 127);
        if (key >= 0) {
            if (lookup("lokey") == nullptr) region.keyLow = key;
            if (lookup("hikey") == nullptr) region.keyHigh = key;
            if (lookup("pitch_keycenter") == nullptr) region.keyCenter = key;
        }
        if (region.keyLow > region.keyHigh) std::swap(region.keyLow, region.keyHigh);
        region.velocityLow = clampi(rawIntValue("lovel", 0), 0, 127);
        region.velocityHigh = clampi(rawIntValue("hivel", 127), 0, 127);
        if (region.velocityLow > region.velocityHigh) std::swap(region.velocityLow, region.velocityHigh);

        region.cutoffHz = clampf(parseFrequencyValue(stringValue("cutoff"), 0.0f), 0.0f, 22000.0f);
        region.resonanceDb = clampf(parseFloatValue(stringValue("resonance"), 0.0f), 0.0f, 40.0f);
        region.filterKeytrackCents = clampf(parseFloatValue(stringValue("fil_keytrack"), 0.0f), -2400.0f, 2400.0f);
        region.filterKeyCenter = static_cast<float>(noteFor("fil_keycenter", 60));
        region.filterVelocityTrack = clampf(parseFloatValue(stringValue("fil_veltrack"), 0.0f), -100.0f, 100.0f);
        region.filterRandomCents =
            clampf(std::fabs(parseFloatValue(stringValue("fil_random"), 0.0f)), 0.0f, 4800.0f);
        const std::string depth = stringValue("fileg_depth").empty() ? stringValue("fil_env_depth")
                                                                    : stringValue("fileg_depth");
        region.filterEnvDepthCents = clampf(parseFloatValue(depth, 0.0f), -9600.0f, 9600.0f);
        region.filterEnvelope = envelope("fileg", false);
        const std::string filterType = lowerAscii(trim(stringValue("fil_type")));
        if (filterType.rfind("hpf", 0) == 0 || filterType == "hp") {
            region.filterType = 1;
        } else if (filterType.rfind("bpf", 0) == 0 || filterType == "bp") {
            region.filterType = 2;
        } else {
            region.filterType = 0;
        }
        region.ampLfoFrequency =
            clampf(parseFloatValue(stringValue("amplfo_freq"), 0.0f), 0.0f, 100.0f);
        region.ampLfoDepthDb =
            clampf(parseFloatValue(stringValue("amplfo_depth"), 0.0f), -60.0f, 60.0f);
        region.filterLfoFrequency =
            clampf(parseFloatValue(stringValue("fillfo_freq"), 0.0f), 0.0f, 100.0f);
        region.filterLfoDepthCents =
            clampf(parseFloatValue(stringValue("fillfo_depth"), 0.0f), -9600.0f, 9600.0f);
        region.pitchLfoFrequency =
            clampf(parseFloatValue(stringValue("pitchlfo_freq"), 0.0f), 0.0f, 100.0f);
        region.pitchLfoDepthCents =
            clampf(parseFloatValue(stringValue("pitchlfo_depth"), 0.0f), -9600.0f, 9600.0f);

        const std::string loop = lowerAscii(trim(stringValue("loop_mode")));
        if (loop == "one_shot") region.loopMode = LoopMode::OneShot;
        else if (loop == "loop_continuous") region.loopMode = LoopMode::Continuous;
        else if (loop == "loop_sustain" || loop == "loop_until_release") {
            region.loopMode = LoopMode::Sustain;
        } else {
            region.loopMode = LoopMode::NoLoop;
        }

        region.offset = static_cast<int64_t>(parseFloatValue(stringValue("offset"), 0.0f));
        if (lookup("end") != nullptr) {
            const int64_t end = static_cast<int64_t>(parseFloatValue(stringValue("end"), -1.0f));
            if (end < 0) {
                // SFZ uses end=-1 for silent choke regions. They must still
                // take part in off_by/group handling, but must not play.
                region.disabled = true;
                region.end = 0;
            } else {
                region.end = end + 1; // SFZ end is inclusive; the engine uses an exclusive bound.
            }
        }
        region.loopCrossfadeSeconds =
            clampf(parseTimeValue(stringValue("loop_crossfade"), 0.0f), 0.0f, 60.0f);
        region.loopStart = static_cast<int64_t>(parseFloatValue(stringValue("loop_start"), -1.0f));
        const int64_t loopEnd =
            static_cast<int64_t>(parseFloatValue(stringValue("loop_end"), -1.0f));
        // SFZ loop_end is inclusive, while the voice engine wraps at an
        // exclusive end index.
        region.loopEnd = loopEnd >= 0 ? loopEnd + 1 : -1;
        if (region.offset < 0) region.offset = 0;
        region.reverse = lowerAscii(trim(stringValue("direction"))) == "reverse";

        region.group = clampi(rawIntValue("group", 0), 0, 1 << 20);
        region.offBy = clampi(rawIntValue("off_by", 0), 0, 1 << 20);
        region.offModeFast = lowerAscii(trim(stringValue("off_mode"))) == "fast";
        const std::string triggerValue = lowerAscii(trim(stringValue("trigger")));
        region.trigger = (triggerValue == "release" || triggerValue == "release_key")
                             ? Trigger::Release
                             : Trigger::Attack;
        if (!triggerValue.empty() && triggerValue != "attack" && triggerValue != "release" &&
            triggerValue != "release_key" && triggerValue != "first" &&
            triggerValue != "legato") {
            warn("unsupported trigger=" + triggerValue + "; using attack");
        }
        region.sequenceLength = clampi(rawIntValue("seq_length", 0), 0, 128);
        region.sequencePosition = clampi(rawIntValue("seq_position", 1), 1, 128);
        if (region.sequenceLength > 0 && region.sequencePosition > region.sequenceLength) {
            region.sequencePosition = 1;
        }

        region.switchLow = lookup("sw_lokey") ? noteFor("sw_lokey", 0) : -1;
        region.switchHigh = lookup("sw_hikey") ? noteFor("sw_hikey", 127) : -1;
        if (region.switchLow >= 0 && region.switchHigh < 0) region.switchHigh = region.switchLow;
        if (region.switchHigh >= 0 && region.switchLow < 0) region.switchLow = region.switchHigh;
        region.switchLast = lookup("sw_last") ? noteFor("sw_last", -1) : -1;
        region.switchDefault = lookup("sw_default") ? noteFor("sw_default", -1) : -1;
        region.switchPrevious = lookup("sw_previous") ? noteFor("sw_previous", -1) : -1;

        result_.regions.push_back(std::move(region));
        region_.clear();
    }
};

} // namespace

SfzInstrument parseSfz(const std::string& path, const std::string& searchRoot) {
    SfzParser parser;
    return parser.parse(path, searchRoot);
}

} // namespace sfz

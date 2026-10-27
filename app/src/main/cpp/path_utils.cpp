#include "path_utils.h"

#include <algorithm>
#include <cctype>
#include <chrono>
#include <filesystem>
#include <system_error>
#include <vector>

namespace fs = std::filesystem;

namespace sfz {

static std::string lowerAscii(std::string s) {
    std::transform(s.begin(), s.end(), s.begin(), [](unsigned char c) {
        return static_cast<char>(std::tolower(c));
    });
    return s;
}

std::string normalizeSlashes(std::string path) {
    std::replace(path.begin(), path.end(), '\\', '/');
    // Collapse duplicate slashes, but keep a potential leading pair.
    std::string out;
    out.reserve(path.size());
    bool lastSlash = false;
    for (char c : path) {
        if (c == '/') {
            if (!lastSlash) out.push_back(c);
            lastSlash = true;
        } else {
            out.push_back(c);
            lastSlash = false;
        }
    }
    return out;
}

std::string joinPath(const std::string& base, const std::string& child) {
    if (child.empty()) return base;
    if (base.empty()) return child;
    if (child.front() == '/') return normalizeSlashes(child);
    if (base.back() == '/' || base.back() == '\\') return normalizeSlashes(base + child);
    return normalizeSlashes(base + "/" + child);
}

std::string parentDir(const std::string& path) {
    const auto pos = path.find_last_of("/\\");
    if (pos == std::string::npos) return {};
    if (pos == 0) return path.substr(0, 1);
    return path.substr(0, pos);
}

std::string fileName(const std::string& path) {
    const auto pos = path.find_last_of("/\\");
    return pos == std::string::npos ? path : path.substr(pos + 1);
}

std::string fileStem(const std::string& path) {
    std::string name = fileName(path);
    const auto pos = name.find_last_of('.');
    if (pos != std::string::npos && pos > 0) name.resize(pos);
    return name;
}

bool pathExists(const std::string& path) {
    std::error_code ec;
    return fs::exists(path, ec);
}

bool isDirectory(const std::string& path) {
    std::error_code ec;
    return fs::is_directory(path, ec);
}

std::string findCaseInsensitive(const std::string& dir, const std::string& name) {
    const std::string wanted = lowerAscii(name);
    std::error_code ec;
    for (const auto& entry : fs::directory_iterator(dir, ec)) {
        if (ec) break;
        const auto candidate = entry.path().filename().string();
        if (lowerAscii(candidate) == wanted) {
            return entry.path().string();
        }
    }
    return {};
}

static std::string resolveComponents(const std::string& base, const std::string& relative) {
    std::string current = base.empty() ? "." : base;
    std::string component;
    size_t start = 0;
    while (start <= relative.size()) {
        const auto end = relative.find('/', start);
        component = relative.substr(start, end == std::string::npos ? std::string::npos : end - start);
        if (!component.empty()) {
            if (component == ".") {
                // nothing
            } else if (component == "..") {
                current = parentDir(current);
                if (current.empty()) current = ".";
            } else {
                std::string next = joinPath(current, component);
                if (!pathExists(next)) {
                    const auto ci = findCaseInsensitive(current, component);
                    if (ci.empty()) return {};
                    next = ci;
                }
                current = next;
            }
        }
        if (end == std::string::npos) break;
        start = end + 1;
    }
    return pathExists(current) ? current : std::string{};
}

static std::string cleanSfzPath(std::string path) {
    path = normalizeSlashes(std::move(path));
    // Strip surrounding whitespace and quotes.
    while (!path.empty() && (path.front() == ' ' || path.front() == '\t')) path.erase(path.begin());
    while (!path.empty() && (path.back() == ' ' || path.back() == '\t' || path.back() == '\r')) path.pop_back();
    if (path.size() >= 2 && ((path.front() == '"' && path.back() == '"') ||
                             (path.front() == '\'' && path.back() == '\''))) {
        path = path.substr(1, path.size() - 2);
    }
    return path;
}

std::string resolveRelativePath(const std::string& rootDir, const std::string& input) {
    std::string path = cleanSfzPath(input);
    if (path.empty()) return {};

    // Some libraries ship Windows drive paths. Treat those as relative when the
    // absolute path does not exist on Android.
    const bool looksLikeWindowsDrive = path.size() > 2 && std::isalpha(static_cast<unsigned char>(path[0])) &&
                                       path[1] == ':' && (path[2] == '/' || path[2] == '\\');
    if (looksLikeWindowsDrive) path = path.substr(3);

    if (path.front() == '/') {
        if (pathExists(path)) return path;
        path.erase(path.begin());
    }

    return resolveComponents(rootDir, path);
}

std::string resolveExistingPath(const std::string& rootDir, const std::string& input) {
    const std::string path = cleanSfzPath(input);
    if (path.empty()) return {};

    const std::string direct = resolveRelativePath(rootDir, path);
    if (!direct.empty()) return direct;

    // Last resort: find the requested basename anywhere below the library root.
    // This rescues SFZ files with stale absolute paths or moved sample folders.
    const std::string base = fileName(path);
    if (base.empty()) return {};

    std::error_code ec;
    fs::recursive_directory_iterator it(rootDir, fs::directory_options::follow_directory_symlink, ec),
        end;
    if (ec) return {};
    const std::string wanted = lowerAscii(base);
    int visited = 0;
    for (; it != end && visited < 200000; it.increment(ec), ++visited) {
        if (ec) break;
        const auto& p = it->path();
        if (p.filename().string().size() == base.size() &&
            lowerAscii(p.filename().string()) == wanted && !it->is_directory(ec)) {
            return p.string();
        }
    }
    return {};
}

} // namespace sfz

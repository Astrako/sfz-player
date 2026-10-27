#pragma once

#include <string>

namespace sfz {

std::string normalizeSlashes(std::string path);
std::string joinPath(const std::string& base, const std::string& child);
std::string parentDir(const std::string& path);
std::string fileName(const std::string& path);
std::string fileStem(const std::string& path);
bool pathExists(const std::string& path);
bool isDirectory(const std::string& path);

// Resolves a path as read from an SFZ file. Handles Windows separators,
// absolute paths and case differences (common when files come from Windows).
// Only direct path components are checked; no recursive basename scan.
std::string resolveRelativePath(const std::string& rootDir, const std::string& path);

// Like resolveRelativePath, but falls back to a recursive basename search
// under rootDir when the direct path does not exist.
std::string resolveExistingPath(const std::string& rootDir, const std::string& path);

// Case-insensitive lookup of a single entry inside a directory.
std::string findCaseInsensitive(const std::string& dir, const std::string& name);

} // namespace sfz

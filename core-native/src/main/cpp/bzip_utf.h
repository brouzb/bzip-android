#pragma once

#include <cstdint>
#include <string>
#include <vector>

#include "Common/MyWindows.h"
#include "Common/MyString.h"
#include "Common/UTFConvert.h"

namespace bzip {

inline UString Utf8ToUString(const std::string& utf8) {
    UString out;
    if (!utf8.empty()) {
        ConvertUTF8ToUnicode(AString(utf8.c_str()), out);
    }
    return out;
}

inline std::string UStringToUtf8(const UString& ustr) {
    if (ustr.IsEmpty()) return {};
    AString utf8;
    ConvertUnicodeToUTF8(ustr, utf8);
    return std::string(utf8.Ptr(), utf8.Len());
}

inline std::string WidePtrToUtf8(const wchar_t* ptr) {
    if (!ptr || !ptr[0]) return {};
    return UStringToUtf8(UString(ptr));
}

inline int64_t FileTimeToEpochMillis(const FILETIME& ft) {
    const uint64_t raw = (static_cast<uint64_t>(ft.dwHighDateTime) << 32) |
                         static_cast<uint64_t>(ft.dwLowDateTime);
    constexpr uint64_t kEpochDiff100Ns = 116444736000000000ULL;
    if (raw <= kEpochDiff100Ns) return 0;
    return static_cast<int64_t>((raw - kEpochDiff100Ns) / 10000ULL);
}

inline FILETIME EpochSecondsToFileTime(int64_t epochSec) {
    FILETIME ft{};
    if (epochSec <= 0) return ft;
    constexpr uint64_t kEpochDiff100Ns = 116444736000000000ULL;
    const uint64_t raw = static_cast<uint64_t>(epochSec) * 10000000ULL + kEpochDiff100Ns;
    ft.dwLowDateTime = static_cast<DWORD>(raw & 0xFFFFFFFFULL);
    ft.dwHighDateTime = static_cast<DWORD>(raw >> 32);
    return ft;
}

inline std::string ParentDirOf(const std::string& path) {
    const size_t pos = path.find_last_of('/');
    return (pos == std::string::npos) ? std::string() : path.substr(0, pos);
}

inline std::string FileNameOf(const std::string& path) {
    const size_t pos = path.find_last_of('/');
    return (pos == std::string::npos) ? path : path.substr(pos + 1);
}

inline std::string SanitizeRelativePath(const std::string& raw) {
    std::string norm = raw;
    for (char& c : norm) {
        if (c == '\\') c = '/';
    }
    std::vector<std::string> segments;
    size_t start = 0;
    while (start <= norm.size()) {
        const size_t slash = norm.find('/', start);
        const std::string seg = (slash == std::string::npos)
            ? norm.substr(start)
            : norm.substr(start, slash - start);
        if (!seg.empty() && seg != "." && seg != "..") {
            segments.push_back(seg);
        }
        if (slash == std::string::npos) break;
        start = slash + 1;
    }
    std::string clean;
    for (size_t i = 0; i < segments.size(); ++i) {
        if (i > 0) clean.push_back('/');
        clean += segments[i];
    }
    return clean;
}

} // namespace bzip
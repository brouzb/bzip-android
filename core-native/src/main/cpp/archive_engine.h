#pragma once

#include <atomic>
#include <cstdint>
#include <string>
#include <vector>

#include "bzip_streams.h"

namespace bzip {

enum class EngineStatus : int32_t {
    Ok = 0,
    PasswordRequired = 1,
    WrongPassword = 2,
    Cancelled = 3,
    Error = 4
};

struct NativeEntry {
    int32_t index = 0;
    std::string path;
    bool isDirectory = false;
    int64_t sizeBytes = 0;
    int64_t packedSizeBytes = 0;
    int64_t modifiedEpochMillis = 0;
    bool isEncrypted = false;
    std::string method;
};

struct ListResult {
    EngineStatus status = EngineStatus::Error;
    std::string formatName;
    std::string errorMessage;
    bool headerEncrypted = false;
    std::vector<NativeEntry> entries;
};

struct ExtractResult {
    EngineStatus status = EngineStatus::Error;
    int32_t extractedCount = 0;
    std::string errorMessage;
};

void InitializeEngineRuntime();
int32_t GetRegisteredFormatCount();
bool FindFormatClsidByName(const std::string& formatNameLower, GUID& outClsid);

ListResult ListArchiveEntries(const std::string& archivePath, const std::string& password);

EngineStatus TestArchivePassword(
    const std::string& archivePath,
    const std::string& password,
    std::atomic<bool>* cancelFlag);

ExtractResult ExtractArchiveEntries(
    const std::string& archivePath,
    const std::string& destDir,
    const std::string& password,
    const std::vector<uint32_t>& indices,
    const std::string& singleFileDestPath,
    std::atomic<bool>* cancelFlag,
    ProgressFn progressFn);

} // namespace bzip
#pragma once

#include <atomic>
#include <cstdint>
#include <string>
#include <vector>

#include "archive_engine.h"

namespace bzip {

struct ArchiveInputItem {
    std::string diskPath;
    std::string archivePath;
    bool isDirectory = false;
    uint64_t sizeBytes = 0;
    int64_t mtimeSec = 0;
};

struct CreateResult {
    EngineStatus status = EngineStatus::Error;
    int32_t writtenCount = 0;
    std::string errorMessage;
};

CreateResult CreateArchiveFile(
    const std::string& outputArchivePath,
    const std::string& formatNameLower,
    const std::string& password,
    const std::vector<ArchiveInputItem>& items,
    std::atomic<bool>* cancelFlag,
    ProgressFn progressFn);

} // namespace bzip
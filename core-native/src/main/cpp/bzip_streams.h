#pragma once

#include <atomic>
#include <cstdint>
#include <functional>
#include <string>

#include "Common/MyWindows.h"
#include "Common/MyCom.h"
#include "7zip/IStream.h"
#include "7zip/IPassword.h"
#include "7zip/Archive/IArchive.h"

namespace bzip {

bool EnsureDirectoriesExist(const std::string& dirPath);

class BzipFileInStream final : public IInStream, public IStreamGetSize {
    std::atomic<ULONG> refCount_{0};
    int fd_ = -1;
    uint64_t size_ = 0;

public:
    BzipFileInStream() = default;
    ~BzipFileInStream();

    bool Open(const std::string& path);
    uint64_t Size() const { return size_; }

    STDMETHOD(QueryInterface)(REFGUID iid, void** outObject) override;
    STDMETHOD_(ULONG, AddRef)() override;
    STDMETHOD_(ULONG, Release)() override;

    STDMETHOD(Read)(void* data, UInt32 size, UInt32* processedSize) override;
    STDMETHOD(Seek)(Int64 offset, UInt32 seekOrigin, UInt64* newPosition) override;
    STDMETHOD(GetSize)(UInt64* size) override;
};

class BzipFileOutStream final : public ISequentialOutStream {
    std::atomic<ULONG> refCount_{0};
    int fd_ = -1;

public:
    BzipFileOutStream() = default;
    ~BzipFileOutStream();

    bool Open(const std::string& path);
    void Close();

    STDMETHOD(QueryInterface)(REFGUID iid, void** outObject) override;
    STDMETHOD_(ULONG, AddRef)() override;
    STDMETHOD_(ULONG, Release)() override;

    STDMETHOD(Write)(const void* data, UInt32 size, UInt32* processedSize) override;
};

class BzipOpenCallback final
    : public IArchiveOpenCallback
    , public IArchiveOpenVolumeCallback
    , public ICryptoGetTextPassword {
    std::atomic<ULONG> refCount_{0};
    std::string primaryPath_;
    std::string baseDir_;
    std::string password_;
    bool hasPassword_ = false;
    bool passwordRequested_ = false;

public:
    BzipOpenCallback(std::string primaryPath, const std::string& password);

    bool PasswordRequested() const { return passwordRequested_; }

    STDMETHOD(QueryInterface)(REFGUID iid, void** outObject) override;
    STDMETHOD_(ULONG, AddRef)() override;
    STDMETHOD_(ULONG, Release)() override;

    STDMETHOD(SetTotal)(const UInt64* files, const UInt64* bytes) override;
    STDMETHOD(SetCompleted)(const UInt64* files, const UInt64* bytes) override;

    STDMETHOD(GetProperty)(PROPID propID, PROPVARIANT* value) override;
    STDMETHOD(GetStream)(const wchar_t* name, IInStream** inStream) override;

    STDMETHOD(CryptoGetTextPassword)(BSTR* password) override;
};

enum class ExtractMode {
    TestOnly,
    ExtractToDir,
    SingleFileToPath
};

using ProgressFn = std::function<void(uint64_t completed, uint64_t total)>;

class BzipExtractCallback final
    : public IArchiveExtractCallback
    , public ICryptoGetTextPassword {
    std::atomic<ULONG> refCount_{0};
    IInArchive* archive_ = nullptr;
    ExtractMode mode_ = ExtractMode::TestOnly;
    std::string destDir_;
    std::string singleFileDestPath_;
    std::string fallbackFileName_;
    std::string password_;
    bool hasPassword_ = false;
    std::atomic<bool>* cancelFlag_ = nullptr;
    ProgressFn progressFn_;

    CMyComPtr<BzipFileOutStream> currentOut_;
    uint64_t totalBytes_ = 0;
    uint64_t lastReportedBytes_ = 0;
    bool passwordRequested_ = false;
    int32_t worstOpResult_ = NArchive::NExtract::NOperationResult::kOK;
    int32_t extractedCount_ = 0;

public:
    BzipExtractCallback(
        IInArchive* archive,
        ExtractMode mode,
        std::string destDir,
        std::string singleFileDestPath,
        std::string fallbackFileName,
        const std::string& password,
        std::atomic<bool>* cancelFlag,
        ProgressFn progressFn);

    bool PasswordRequested() const { return passwordRequested_; }
    int32_t WorstOpResult() const { return worstOpResult_; }
    int32_t ExtractedCount() const { return extractedCount_; }

    STDMETHOD(QueryInterface)(REFGUID iid, void** outObject) override;
    STDMETHOD_(ULONG, AddRef)() override;
    STDMETHOD_(ULONG, Release)() override;

    STDMETHOD(SetTotal)(UInt64 total) override;
    STDMETHOD(SetCompleted)(const UInt64* completeValue) override;
    STDMETHOD(GetStream)(UInt32 index, ISequentialOutStream** outStream, Int32 askExtractMode) override;
    STDMETHOD(PrepareOperation)(Int32 askExtractMode) override;
    STDMETHOD(SetOperationResult)(Int32 opRes) override;
    STDMETHOD(CryptoGetTextPassword)(BSTR* password) override;
};

} // namespace bzip
#include "archive_writer.h"
#include "bzip_utf.h"

#include <atomic>
#include <cerrno>
#include <fcntl.h>
#include <mutex>
#include <sys/stat.h>
#include <unistd.h>

#include "Windows/PropVariant.h"
#include "7zip/PropID.h"
#include "7zip/ICoder.h"

STDAPI CreateObject(const GUID* clsid, const GUID* iid, void** outObject);

namespace bzip {

namespace {

class BzipSeekableOutStream final : public IOutStream {
    std::atomic<ULONG> refCount_{0};
    int fd_ = -1;

public:
    BzipSeekableOutStream() = default;
    ~BzipSeekableOutStream() { Close(); }

    bool Open(const std::string& path) {
        Close();
        if (!EnsureDirectoriesExist(ParentDirOf(path))) return false;
        fd_ = ::open(path.c_str(), O_RDWR | O_CREAT | O_TRUNC, 0644);
        return fd_ >= 0;
    }

    void Close() {
        if (fd_ >= 0) {
            ::close(fd_);
            fd_ = -1;
        }
    }

    STDMETHOD(QueryInterface)(REFGUID iid, void** outObject) override {
        if (!outObject) return E_INVALIDARG;
        if (iid == IID_IUnknown || iid == IID_ISequentialOutStream || iid == IID_IOutStream) {
            *outObject = static_cast<IOutStream*>(this);
            AddRef();
            return S_OK;
        }
        *outObject = nullptr;
        return E_NOINTERFACE;
    }

    STDMETHOD_(ULONG, AddRef)() override { return ++refCount_; }
    STDMETHOD_(ULONG, Release)() override {
        const ULONG n = --refCount_;
        if (n == 0) delete this;
        return n;
    }

    STDMETHOD(Write)(const void* data, UInt32 size, UInt32* processedSize) override {
        if (processedSize) *processedSize = 0;
        if (fd_ < 0) return E_FAIL;
        const uint8_t* ptr = static_cast<const uint8_t*>(data);
        UInt32 rem = size;
        while (rem > 0) {
            const ssize_t w = ::write(fd_, ptr, rem);
            if (w <= 0) {
                if (w < 0 && errno == EINTR) continue;
                return E_FAIL;
            }
            ptr += w;
            rem -= static_cast<UInt32>(w);
        }
        if (processedSize) *processedSize = size;
        return S_OK;
    }

    STDMETHOD(Seek)(Int64 offset, UInt32 seekOrigin, UInt64* newPosition) override {
        if (fd_ < 0) return E_FAIL;
        int whence = SEEK_SET;
        if (seekOrigin == STREAM_SEEK_CUR) whence = SEEK_CUR;
        else if (seekOrigin == STREAM_SEEK_END) whence = SEEK_END;
        else if (seekOrigin != STREAM_SEEK_SET) return STG_E_INVALIDFUNCTION;
        const off_t pos = ::lseek(fd_, static_cast<off_t>(offset), whence);
        if (pos < 0) return E_FAIL;
        if (newPosition) *newPosition = static_cast<UInt64>(pos);
        return S_OK;
    }

    STDMETHOD(SetSize)(UInt64 newSize) override {
        if (fd_ < 0) return E_FAIL;
        return (::ftruncate(fd_, static_cast<off_t>(newSize)) == 0) ? S_OK : E_FAIL;
    }
};

class BzipUpdateCallback final
    : public IArchiveUpdateCallback
    , public ICryptoGetTextPassword2 {
    std::atomic<ULONG> refCount_{0};
    const std::vector<ArchiveInputItem>& items_;
    std::string password_;
    bool hasPassword_ = false;
    std::atomic<bool>* cancelFlag_ = nullptr;
    ProgressFn progressFn_;
    std::mutex progressMutex_;
    std::atomic<uint64_t> totalBytes_{0};
    uint64_t lastReportedBytes_ = 0;
    std::atomic<int32_t> okCount_{0};

public:
    BzipUpdateCallback(
        const std::vector<ArchiveInputItem>& items,
        const std::string& password,
        std::atomic<bool>* cancelFlag,
        ProgressFn progressFn)
        : items_(items)
        , password_(password)
        , hasPassword_(!password.empty())
        , cancelFlag_(cancelFlag)
        , progressFn_(std::move(progressFn)) {}

    int32_t OkCount() const { return okCount_.load(std::memory_order_relaxed); }

    STDMETHOD(QueryInterface)(REFGUID iid, void** outObject) override {
        if (!outObject) return E_INVALIDARG;
        if (iid == IID_IUnknown || iid == IID_IProgress || iid == IID_IArchiveUpdateCallback) {
            *outObject = static_cast<IArchiveUpdateCallback*>(this);
            AddRef();
            return S_OK;
        }
        if (iid == IID_ICryptoGetTextPassword2) {
            *outObject = static_cast<ICryptoGetTextPassword2*>(this);
            AddRef();
            return S_OK;
        }
        *outObject = nullptr;
        return E_NOINTERFACE;
    }

    STDMETHOD_(ULONG, AddRef)() override { return ++refCount_; }
    STDMETHOD_(ULONG, Release)() override {
        const ULONG n = --refCount_;
        if (n == 0) delete this;
        return n;
    }

    STDMETHOD(SetTotal)(UInt64 total) override {
        totalBytes_.store(total, std::memory_order_relaxed);
        return S_OK;
    }

    STDMETHOD(SetCompleted)(const UInt64* completeValue) override {
        if (cancelFlag_ && cancelFlag_->load(std::memory_order_relaxed)) return E_ABORT;
        if (progressFn_ && completeValue) {
            const uint64_t cur = *completeValue;
            const uint64_t tot = totalBytes_.load(std::memory_order_relaxed);
            bool shouldReport = false;
            {
                std::lock_guard<std::mutex> lock(progressMutex_);
                if (cur >= lastReportedBytes_ + 131072 || (tot > 0 && cur >= tot && cur != lastReportedBytes_)) {
                    lastReportedBytes_ = cur;
                    shouldReport = true;
                }
            }
            if (shouldReport) {
                progressFn_(cur, tot);
            }
        }
        return S_OK;
    }

    STDMETHOD(GetUpdateItemInfo)(UInt32, Int32* newData, Int32* newProperties, UInt32* indexInArchive) override {
        if (newData) *newData = 1;
        if (newProperties) *newProperties = 1;
        if (indexInArchive) *indexInArchive = static_cast<UInt32>(-1);
        return S_OK;
    }

    STDMETHOD(GetProperty)(UInt32 index, PROPID propID, PROPVARIANT* value) override {
        if (!value || index >= items_.size()) return E_INVALIDARG;
        const auto& item = items_[index];
        NWindows::NCOM::CPropVariant prop;
        switch (propID) {
            case kpidPath:
                prop = Utf8ToUString(item.archivePath);
                break;
            case kpidIsDir:
                prop = item.isDirectory;
                break;
            case kpidSize:
                prop = static_cast<UInt64>(item.isDirectory ? 0ULL : item.sizeBytes);
                break;
            case kpidAttrib:
                prop = static_cast<UInt32>(item.isDirectory ? 0x10U : 0x80U);
                break;
            case kpidMTime:
                prop.vt = VT_FILETIME;
                prop.filetime = EpochSecondsToFileTime(item.mtimeSec);
                break;
            default:
                break;
        }
        prop.Detach(value);
        return S_OK;
    }

    STDMETHOD(GetStream)(UInt32 index, ISequentialInStream** inStream) override {
        if (!inStream || index >= items_.size()) return E_INVALIDARG;
        *inStream = nullptr;
        if (cancelFlag_ && cancelFlag_->load(std::memory_order_relaxed)) return E_ABORT;
        const auto& item = items_[index];
        if (item.isDirectory) return S_OK;

        CMyComPtr<BzipFileInStream> stream(new BzipFileInStream());
        if (!stream->Open(item.diskPath)) return E_FAIL;
        *inStream = stream.Detach();
        return S_OK;
    }

    STDMETHOD(SetOperationResult)(Int32 opRes) override {
        if (opRes == NArchive::NUpdate::NOperationResult::kOK) {
            okCount_.fetch_add(1, std::memory_order_relaxed);
        }
        return (cancelFlag_ && cancelFlag_->load(std::memory_order_relaxed)) ? E_ABORT : S_OK;
    }

    STDMETHOD(CryptoGetTextPassword2)(Int32* passwordIsDefined, BSTR* password) override {
        if (passwordIsDefined) *passwordIsDefined = hasPassword_ ? 1 : 0;
        if (!password) return E_INVALIDARG;
        if (!hasPassword_) {
            return StringToBstr(UString(), password);
        }
        return StringToBstr(Utf8ToUString(password_), password);
    }
};

} // namespace

CreateResult CreateArchiveFile(
    const std::string& outputArchivePath,
    const std::string& formatNameLower,
    const std::string& password,
    const std::vector<ArchiveInputItem>& items,
    std::atomic<bool>* cancelFlag,
    ProgressFn progressFn) {
    InitializeEngineRuntime();
    CreateResult res;
    if (cancelFlag && cancelFlag->load(std::memory_order_relaxed)) {
        res.status = EngineStatus::Cancelled;
        return res;
    }
    if (items.empty()) {
        res.errorMessage = "No files selected to compress";
        return res;
    }

    GUID clsid{};
    if (!FindFormatClsidByName(formatNameLower, clsid)) {
        res.errorMessage = "Unsupported output format: " + formatNameLower;
        return res;
    }

    CMyComPtr<IOutArchive> outArc;
    if (CreateObject(&clsid, &IID_IOutArchive, reinterpret_cast<void**>(&outArc)) != S_OK || !outArc) {
        res.errorMessage = "Failed to initialize encoder for " + formatNameLower;
        return res;
    }

    CMyComPtr<ISetProperties> setProps;
    if (outArc->QueryInterface(IID_ISetProperties, reinterpret_cast<void**>(&setProps)) == S_OK && setProps) {
        std::vector<const wchar_t*> names;
        std::vector<NWindows::NCOM::CPropVariant> values;
        names.reserve(5);
        values.reserve(5);

        names.push_back(L"x");
        values.emplace_back(static_cast<UInt32>(5));
        names.push_back(L"mt");
        values.emplace_back(static_cast<UInt32>(2)); // Balanced multi-threading for mobile CPU & RAM

        if (formatNameLower == "zip") {
            names.push_back(L"cu");
            values.emplace_back(true); // Always UTF-8 filenames for Persian/Unicode compatibility
            if (!password.empty()) {
                names.push_back(L"em");
                values.emplace_back(L"AES256");
            }
        } else if (formatNameLower == "7z") {
            if (!password.empty()) {
                names.push_back(L"he");
                values.emplace_back(true); // Encrypt archive headers/filenames
            }
        }
        setProps->SetProperties(names.data(), values.data(), static_cast<UInt32>(names.size()));
    }

    CMyComPtr<BzipSeekableOutStream> outStream(new BzipSeekableOutStream());
    if (!outStream->Open(outputArchivePath)) {
        res.errorMessage = "Cannot create output archive file";
        return res;
    }

    CMyComPtr<BzipUpdateCallback> cb(new BzipUpdateCallback(items, password, cancelFlag, std::move(progressFn)));
    const HRESULT hr = outArc->UpdateItems(outStream, static_cast<UInt32>(items.size()), cb);
    outStream->Close();

    if (cancelFlag && cancelFlag->load(std::memory_order_relaxed)) {
        ::unlink(outputArchivePath.c_str());
        res.status = EngineStatus::Cancelled;
        return res;
    }
    if (hr != S_OK) {
        ::unlink(outputArchivePath.c_str());
        res.status = EngineStatus::Error;
        res.errorMessage = "Compression failed (hr=" + std::to_string(static_cast<int32_t>(hr)) + ")";
        return res;
    }

    res.status = EngineStatus::Ok;
    res.writtenCount = cb->OkCount();
    return res;
}

} // namespace bzip
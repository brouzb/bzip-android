#include "bzip_streams.h"
#include "bzip_utf.h"

#include <algorithm>
#include <cctype>
#include <cerrno>
#include <dirent.h>
#include <fcntl.h>
#include <sys/stat.h>
#include <unistd.h>

#include "Windows/PropVariant.h"
#include "7zip/PropID.h"

namespace bzip {

namespace {

std::string ToLowerAscii(std::string s) {
    for (char& c : s) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return s;
}

std::string ResolveSiblingCaseInsensitive(const std::string& dir, const std::string& name) {
    const std::string exact = dir.empty() ? name : (dir + "/" + name);
    struct stat st{};
    if (::stat(exact.c_str(), &st) == 0 && S_ISREG(st.st_mode)) {
        return exact;
    }
    if (dir.empty()) return {};
    DIR* d = ::opendir(dir.c_str());
    if (!d) return {};
    const std::string targetLower = ToLowerAscii(name);
    std::string found;
    while (dirent* ent = ::readdir(d)) {
        if (ToLowerAscii(ent->d_name) == targetLower) {
            found = dir + "/" + ent->d_name;
            break;
        }
    }
    ::closedir(d);
    return found;
}

} // namespace

bool EnsureDirectoriesExist(const std::string& dirPath) {
    if (dirPath.empty()) return true;
    struct stat st{};
    if (::stat(dirPath.c_str(), &st) == 0) return S_ISDIR(st.st_mode);

    std::string current;
    size_t pos = 0;
    if (dirPath[0] == '/') {
        current = "/";
        pos = 1;
    }
    while (pos <= dirPath.size()) {
        const size_t next = dirPath.find('/', pos);
        const std::string part = (next == std::string::npos)
            ? dirPath.substr(pos)
            : dirPath.substr(pos, next - pos);
        if (!part.empty()) {
            if (!current.empty() && current.back() != '/') current.push_back('/');
            current += part;
            if (::mkdir(current.c_str(), 0755) != 0 && errno != EEXIST) {
                return false;
            }
        }
        if (next == std::string::npos) break;
        pos = next + 1;
    }
    return true;
}

// ---------- BzipFileInStream ----------
BzipFileInStream::~BzipFileInStream() {
    if (fd_ >= 0) ::close(fd_);
}

bool BzipFileInStream::Open(const std::string& path) {
    if (fd_ >= 0) ::close(fd_);
    fd_ = ::open(path.c_str(), O_RDONLY);
    if (fd_ < 0) return false;
    struct stat st{};
    if (::fstat(fd_, &st) != 0) {
        ::close(fd_);
        fd_ = -1;
        return false;
    }
    size_ = static_cast<uint64_t>(st.st_size);
    return true;
}

HRESULT BzipFileInStream::QueryInterface(REFGUID iid, void** outObject) {
    if (!outObject) return E_INVALIDARG;
    if (iid == IID_IUnknown || iid == IID_ISequentialInStream || iid == IID_IInStream) {
        *outObject = static_cast<IInStream*>(this);
        AddRef();
        return S_OK;
    }
    if (iid == IID_IStreamGetSize) {
        *outObject = static_cast<IStreamGetSize*>(this);
        AddRef();
        return S_OK;
    }
    *outObject = nullptr;
    return E_NOINTERFACE;
}

ULONG BzipFileInStream::AddRef() { return ++refCount_; }
ULONG BzipFileInStream::Release() {
    const ULONG n = --refCount_;
    if (n == 0) delete this;
    return n;
}

HRESULT BzipFileInStream::Read(void* data, UInt32 size, UInt32* processedSize) {
    if (processedSize) *processedSize = 0;
    if (fd_ < 0) return E_FAIL;
    if (size == 0) return S_OK;
    const ssize_t r = ::read(fd_, data, size);
    if (r < 0) return E_FAIL;
    if (processedSize) *processedSize = static_cast<UInt32>(r);
    return S_OK;
}

HRESULT BzipFileInStream::Seek(Int64 offset, UInt32 seekOrigin, UInt64* newPosition) {
    if (fd_ < 0) return E_FAIL;
    int whence = SEEK_SET;
    if (seekOrigin == STREAM_SEEK_CUR) whence = SEEK_CUR;
    else if (seekOrigin == STREAM_SEEK_END) whence = SEEK_END;
    else if (seekOrigin != STREAM_SEEK_SET) return STG_E_INVALIDFUNCTION;

    const off_t res = ::lseek(fd_, static_cast<off_t>(offset), whence);
    if (res < 0) return E_FAIL;
    if (newPosition) *newPosition = static_cast<UInt64>(res);
    return S_OK;
}

HRESULT BzipFileInStream::GetSize(UInt64* size) {
    if (!size) return E_INVALIDARG;
    *size = size_;
    return S_OK;
}

// ---------- BzipFileOutStream ----------
BzipFileOutStream::~BzipFileOutStream() { Close(); }

bool BzipFileOutStream::Open(const std::string& path) {
    Close();
    if (!EnsureDirectoriesExist(ParentDirOf(path))) return false;
    fd_ = ::open(path.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0644);
    return fd_ >= 0;
}

void BzipFileOutStream::Close() {
    if (fd_ >= 0) {
        ::close(fd_);
        fd_ = -1;
    }
}

HRESULT BzipFileOutStream::QueryInterface(REFGUID iid, void** outObject) {
    if (!outObject) return E_INVALIDARG;
    if (iid == IID_IUnknown || iid == IID_ISequentialOutStream) {
        *outObject = static_cast<ISequentialOutStream*>(this);
        AddRef();
        return S_OK;
    }
    *outObject = nullptr;
    return E_NOINTERFACE;
}

ULONG BzipFileOutStream::AddRef() { return ++refCount_; }
ULONG BzipFileOutStream::Release() {
    const ULONG n = --refCount_;
    if (n == 0) delete this;
    return n;
}

HRESULT BzipFileOutStream::Write(const void* data, UInt32 size, UInt32* processedSize) {
    if (processedSize) *processedSize = 0;
    if (fd_ < 0) return E_FAIL;
    const uint8_t* ptr = static_cast<const uint8_t*>(data);
    UInt32 remaining = size;
    while (remaining > 0) {
        const ssize_t w = ::write(fd_, ptr, remaining);
        if (w <= 0) {
            if (w < 0 && errno == EINTR) continue;
            return E_FAIL;
        }
        ptr += w;
        remaining -= static_cast<UInt32>(w);
    }
    if (processedSize) *processedSize = size;
    return S_OK;
}

// ---------- BzipOpenCallback ----------
BzipOpenCallback::BzipOpenCallback(std::string primaryPath, const std::string& password)
    : primaryPath_(std::move(primaryPath))
    , baseDir_(ParentDirOf(primaryPath_))
    , password_(password)
    , hasPassword_(!password.empty()) {}

HRESULT BzipOpenCallback::QueryInterface(REFGUID iid, void** outObject) {
    if (!outObject) return E_INVALIDARG;
    if (iid == IID_IUnknown || iid == IID_IArchiveOpenCallback) {
        *outObject = static_cast<IArchiveOpenCallback*>(this);
        AddRef();
        return S_OK;
    }
    if (iid == IID_IArchiveOpenVolumeCallback) {
        *outObject = static_cast<IArchiveOpenVolumeCallback*>(this);
        AddRef();
        return S_OK;
    }
    if (iid == IID_ICryptoGetTextPassword) {
        *outObject = static_cast<ICryptoGetTextPassword*>(this);
        AddRef();
        return S_OK;
    }
    *outObject = nullptr;
    return E_NOINTERFACE;
}

ULONG BzipOpenCallback::AddRef() { return ++refCount_; }
ULONG BzipOpenCallback::Release() {
    const ULONG n = --refCount_;
    if (n == 0) delete this;
    return n;
}

HRESULT BzipOpenCallback::SetTotal(const UInt64*, const UInt64*) { return S_OK; }
HRESULT BzipOpenCallback::SetCompleted(const UInt64*, const UInt64*) { return S_OK; }

HRESULT BzipOpenCallback::GetProperty(PROPID propID, PROPVARIANT* value) {
    NWindows::NCOM::CPropVariant prop;
    if (propID == kpidName) {
        prop = Utf8ToUString(FileNameOf(primaryPath_));
    } else if (propID == kpidIsDir) {
        prop = false;
    } else if (propID == kpidSize) {
        struct stat st{};
        if (::stat(primaryPath_.c_str(), &st) == 0) {
            prop = static_cast<UInt64>(st.st_size);
        }
    }
    prop.Detach(value);
    return S_OK;
}

HRESULT BzipOpenCallback::GetStream(const wchar_t* name, IInStream** inStream) {
    if (!inStream) return E_INVALIDARG;
    *inStream = nullptr;
    const std::string utfName = WidePtrToUtf8(name);
    if (utfName.empty()) return S_FALSE;
    const std::string fullPath = ResolveSiblingCaseInsensitive(baseDir_, utfName);
    if (fullPath.empty()) return S_FALSE;

    CMyComPtr<BzipFileInStream> stream(new BzipFileInStream());
    if (!stream->Open(fullPath)) return S_FALSE;
    *inStream = stream.Detach();
    return S_OK;
}

HRESULT BzipOpenCallback::CryptoGetTextPassword(BSTR* password) {
    passwordRequested_ = true;
    if (!hasPassword_) return E_ABORT;
    const UString uPass = Utf8ToUString(password_);
    return StringToBstr(uPass, password);
}

// ---------- BzipExtractCallback ----------
BzipExtractCallback::BzipExtractCallback(
    IInArchive* archive,
    ExtractMode mode,
    std::string destDir,
    std::string singleFileDestPath,
    std::string fallbackFileName,
    const std::string& password,
    std::atomic<bool>* cancelFlag,
    ProgressFn progressFn)
    : archive_(archive)
    , mode_(mode)
    , destDir_(std::move(destDir))
    , singleFileDestPath_(std::move(singleFileDestPath))
    , fallbackFileName_(std::move(fallbackFileName))
    , password_(password)
    , hasPassword_(!password.empty())
    , cancelFlag_(cancelFlag)
    , progressFn_(std::move(progressFn)) {}

HRESULT BzipExtractCallback::QueryInterface(REFGUID iid, void** outObject) {
    if (!outObject) return E_INVALIDARG;
    if (iid == IID_IUnknown || iid == IID_IProgress || iid == IID_IArchiveExtractCallback) {
        *outObject = static_cast<IArchiveExtractCallback*>(this);
        AddRef();
        return S_OK;
    }
    if (iid == IID_ICryptoGetTextPassword) {
        *outObject = static_cast<ICryptoGetTextPassword*>(this);
        AddRef();
        return S_OK;
    }
    *outObject = nullptr;
    return E_NOINTERFACE;
}

ULONG BzipExtractCallback::AddRef() { return ++refCount_; }
ULONG BzipExtractCallback::Release() {
    const ULONG n = --refCount_;
    if (n == 0) delete this;
    return n;
}

HRESULT BzipExtractCallback::SetTotal(UInt64 total) {
    totalBytes_ = total;
    return S_OK;
}

HRESULT BzipExtractCallback::SetCompleted(const UInt64* completeValue) {
    if (cancelFlag_ && cancelFlag_->load(std::memory_order_relaxed)) return E_ABORT;
    if (progressFn_ && completeValue) {
        const uint64_t cur = *completeValue;
        if (cur >= lastReportedBytes_ + 65536 || (totalBytes_ > 0 && cur >= totalBytes_)) {
            lastReportedBytes_ = cur;
            progressFn_(cur, totalBytes_);
        }
    }
    return S_OK;
}

HRESULT BzipExtractCallback::GetStream(UInt32 index, ISequentialOutStream** outStream, Int32 askExtractMode) {
    if (!outStream) return E_INVALIDARG;
    *outStream = nullptr;
    currentOut_.Release();
    if (cancelFlag_ && cancelFlag_->load(std::memory_order_relaxed)) return E_ABORT;

    if (askExtractMode != NArchive::NExtract::NAskMode::kExtract || mode_ == ExtractMode::TestOnly) {
        return S_OK;
    }

    NWindows::NCOM::CPropVariant isDirProp;
    archive_->GetProperty(index, kpidIsDir, &isDirProp);
    const bool isDir = (isDirProp.vt == VT_BOOL && isDirProp.boolVal != VARIANT_FALSE);

    std::string targetPath;
    if (mode_ == ExtractMode::SingleFileToPath) {
        if (isDir) return S_OK;
        targetPath = singleFileDestPath_;
    } else {
        NWindows::NCOM::CPropVariant pathProp;
        archive_->GetProperty(index, kpidPath, &pathProp);
        std::string rel = (pathProp.vt == VT_BSTR && pathProp.bstrVal)
            ? WidePtrToUtf8(pathProp.bstrVal)
            : fallbackFileName_;
        rel = SanitizeRelativePath(rel);
        if (rel.empty()) rel = "item_" + std::to_string(index);
        targetPath = destDir_ + "/" + rel;
        if (isDir) {
            EnsureDirectoriesExist(targetPath);
            return S_OK;
        }
    }

    CMyComPtr<BzipFileOutStream> out(new BzipFileOutStream());
    if (!out->Open(targetPath)) return E_FAIL;
    currentOut_ = out;
    *outStream = out.Detach();
    return S_OK;
}

HRESULT BzipExtractCallback::PrepareOperation(Int32) {
    return (cancelFlag_ && cancelFlag_->load(std::memory_order_relaxed)) ? E_ABORT : S_OK;
}

HRESULT BzipExtractCallback::SetOperationResult(Int32 opRes) {
    if (currentOut_) {
        currentOut_->Close();
        currentOut_.Release();
    }
    if (opRes == NArchive::NExtract::NOperationResult::kOK) {
        ++extractedCount_;
    } else if (worstOpResult_ == NArchive::NExtract::NOperationResult::kOK ||
               opRes == NArchive::NExtract::NOperationResult::kWrongPassword) {
        worstOpResult_ = opRes;
    }
    return (cancelFlag_ && cancelFlag_->load(std::memory_order_relaxed)) ? E_ABORT : S_OK;
}

HRESULT BzipExtractCallback::CryptoGetTextPassword(BSTR* password) {
    passwordRequested_ = true;
    if (!hasPassword_) return E_ABORT;
    const UString uPass = Utf8ToUString(password_);
    return StringToBstr(uPass, password);
}

} // namespace bzip
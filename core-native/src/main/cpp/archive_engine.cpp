#include "archive_engine.h"
#include "bzip_utf.h"

#include <algorithm>
#include <cctype>
#include <cstring>
#include <fcntl.h>
#include <mutex>
#include <unistd.h>

#include "Common/StringConvert.h"
#include "Windows/PropVariant.h"
#include "7zip/PropID.h"

STDAPI CreateObject(const GUID* clsid, const GUID* iid, void** outObject);
STDAPI GetNumberOfFormats(UInt32* numFormats);
STDAPI GetHandlerProperty2(UInt32 formatIndex, PROPID propID, PROPVARIANT* value);

namespace bzip {

namespace {

struct FormatDescriptor {
    std::string name;
    GUID clsid{};
    std::vector<std::string> extensions;
    std::vector<std::vector<uint8_t>> signatures;
    uint32_t sigOffset = 0;
};

std::once_flag g_FormatsOnce;
std::vector<FormatDescriptor> g_Formats;

std::string LowerAscii(std::string s) {
    for (char& c : s) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return s;
}

std::string FileExtensionLower(const std::string& path) {
    const std::string fn = FileNameOf(path);
    const size_t dot = fn.rfind('.');
    if (dot == std::string::npos || dot + 1 >= fn.size()) return {};
    return LowerAscii(fn.substr(dot + 1));
}

std::string FallbackEntryName(const std::string& archivePath) {
    const std::string fn = FileNameOf(archivePath);
    const size_t dot = fn.rfind('.');
    if (dot != std::string::npos && dot > 0) return fn.substr(0, dot);
    return fn + ".out";
}

void LoadFormatsOnce() {
    UInt32 count = 0;
    if (GetNumberOfFormats(&count) != S_OK) return;
    g_Formats.reserve(count);

    for (UInt32 i = 0; i < count; ++i) {
        FormatDescriptor desc;
        NWindows::NCOM::CPropVariant pName, pClsid, pExt, pSig, pMultiSig, pOffset;
        if (GetHandlerProperty2(i, NArchive::NHandlerPropID::kName, &pName) == S_OK && pName.vt == VT_BSTR) {
            desc.name = LowerAscii(WidePtrToUtf8(pName.bstrVal));
        }
        if (GetHandlerProperty2(i, NArchive::NHandlerPropID::kClassID, &pClsid) == S_OK &&
            pClsid.vt == VT_BSTR && SysStringByteLen(pClsid.bstrVal) == sizeof(GUID)) {
            std::memcpy(&desc.clsid, pClsid.bstrVal, sizeof(GUID));
        } else {
            continue;
        }
        if (GetHandlerProperty2(i, NArchive::NHandlerPropID::kExtension, &pExt) == S_OK && pExt.vt == VT_BSTR) {
            const std::string allExt = LowerAscii(WidePtrToUtf8(pExt.bstrVal));
            size_t start = 0;
            while (start < allExt.size()) {
                const size_t sp = allExt.find(' ', start);
                const std::string token = (sp == std::string::npos) ? allExt.substr(start) : allExt.substr(start, sp - start);
                if (!token.empty()) desc.extensions.push_back(token);
                if (sp == std::string::npos) break;
                start = sp + 1;
            }
        }
        if (GetHandlerProperty2(i, NArchive::NHandlerPropID::kSignatureOffset, &pOffset) == S_OK && pOffset.vt == VT_UI4) {
            desc.sigOffset = pOffset.ulVal;
        }
        if (GetHandlerProperty2(i, NArchive::NHandlerPropID::kSignature, &pSig) == S_OK && pSig.vt == VT_BSTR) {
            const UINT len = SysStringByteLen(pSig.bstrVal);
            if (len > 0) {
                const auto* bytes = reinterpret_cast<const uint8_t*>(pSig.bstrVal);
                desc.signatures.emplace_back(bytes, bytes + len);
            }
        }
        if (GetHandlerProperty2(i, NArchive::NHandlerPropID::kMultiSignature, &pMultiSig) == S_OK && pMultiSig.vt == VT_BSTR) {
            const UINT totalLen = SysStringByteLen(pMultiSig.bstrVal);
            const auto* bytes = reinterpret_cast<const uint8_t*>(pMultiSig.bstrVal);
            UINT pos = 0;
            while (pos < totalLen) {
                const uint8_t sigLen = bytes[pos++];
                if (sigLen == 0 || pos + sigLen > totalLen) break;
                desc.signatures.emplace_back(bytes + pos, bytes + pos + sigLen);
                pos += sigLen;
            }
        }
        g_Formats.push_back(std::move(desc));
    }
}

std::vector<size_t> BuildCandidateOrder(const std::string& path) {
    std::call_once(g_FormatsOnce, LoadFormatsOnce);
    std::vector<uint8_t> header(4096);
    size_t readLen = 0;
    const int fd = ::open(path.c_str(), O_RDONLY);
    if (fd >= 0) {
        const ssize_t r = ::read(fd, header.data(), header.size());
        if (r > 0) readLen = static_cast<size_t>(r);
        ::close(fd);
    }

    const std::string ext = FileExtensionLower(path);
    std::vector<size_t> sigMatched, extMatched, rest;

    for (size_t i = 0; i < g_Formats.size(); ++i) {
        const auto& fmt = g_Formats[i];
        bool matchedSig = false;
        for (const auto& sig : fmt.signatures) {
            if (fmt.sigOffset + sig.size() <= readLen &&
                std::memcmp(header.data() + fmt.sigOffset, sig.data(), sig.size()) == 0) {
                matchedSig = true;
                break;
            }
        }
        if (matchedSig) {
            sigMatched.push_back(i);
            continue;
        }
        bool matchedExt = (!ext.empty() && std::find(fmt.extensions.begin(), fmt.extensions.end(), ext) != fmt.extensions.end());
        if (ext == "001" && fmt.name == "split") matchedExt = true;
        if (matchedExt) extMatched.push_back(i);
        else rest.push_back(i);
    }

    std::vector<size_t> order;
    order.reserve(g_Formats.size());
    order.insert(order.end(), sigMatched.begin(), sigMatched.end());
    order.insert(order.end(), extMatched.begin(), extMatched.end());
    order.insert(order.end(), rest.begin(), rest.end());
    return order;
}

struct OpenOutcome {
    EngineStatus status = EngineStatus::Error;
    CMyComPtr<IInArchive> archive;
    std::string formatName;
    bool passwordRequested = false;
    std::string errorMessage;
};

OpenOutcome OpenArchiveAuto(const std::string& path, const std::string& password) {
    OpenOutcome out;
    const auto order = BuildCandidateOrder(path);
    if (order.empty()) {
        out.errorMessage = "No 7-Zip handlers registered";
        return out;
    }

    const UInt64 maxCheckStart = 1ULL << 20; // 1 MB SFX scan window
    bool sawPasswordRequest = false;

    for (size_t idx : order) {
        const auto& fmt = g_Formats[idx];
        CMyComPtr<IInArchive> arc;
        if (CreateObject(&fmt.clsid, &IID_IInArchive, reinterpret_cast<void**>(&arc)) != S_OK || !arc) {
            continue;
        }
        CMyComPtr<BzipFileInStream> fileStream(new BzipFileInStream());
        if (!fileStream->Open(path)) {
            out.errorMessage = "Unable to open file: " + path;
            return out;
        }
        CMyComPtr<BzipOpenCallback> openCb(new BzipOpenCallback(path, password));
        const HRESULT hr = arc->Open(fileStream, &maxCheckStart, openCb);
        if (hr == S_OK) {
            out.status = EngineStatus::Ok;
            out.archive = arc;
            out.formatName = fmt.name;
            out.passwordRequested = openCb->PasswordRequested();
            return out;
        }
        if (openCb->PasswordRequested()) {
            sawPasswordRequest = true;
            out.formatName = fmt.name;
            break;
        }
        arc->Close();
    }

    if (sawPasswordRequest) {
        out.passwordRequested = true;
        out.status = password.empty() ? EngineStatus::PasswordRequired : EngineStatus::WrongPassword;
        out.errorMessage = password.empty() ? "Archive header requires password" : "Wrong password";
    } else {
        out.status = EngineStatus::Error;
        out.errorMessage = "Unsupported or corrupted archive";
    }
    return out;
}

uint64_t PropToUInt64(const NWindows::NCOM::CPropVariant& p) {
    switch (p.vt) {
        case VT_UI1: return p.bVal;
        case VT_UI2: return p.uiVal;
        case VT_UI4: return p.ulVal;
        case VT_UI8: return p.uhVal.QuadPart;
        default: return 0;
    }
}

} // namespace

void InitializeEngineRuntime() {
    g_ForceToUTF8 = true;
    std::call_once(g_FormatsOnce, LoadFormatsOnce);
}

int32_t GetRegisteredFormatCount() {
    std::call_once(g_FormatsOnce, LoadFormatsOnce);
    return static_cast<int32_t>(g_Formats.size());
}

bool FindFormatClsidByName(const std::string& formatNameLower, GUID& outClsid) {
    InitializeEngineRuntime();
    for (const auto& fmt : g_Formats) {
        if (fmt.name == formatNameLower) {
            outClsid = fmt.clsid;
            return true;
        }
    }
    return false;
}

ListResult ListArchiveEntries(const std::string& archivePath, const std::string& password) {
    InitializeEngineRuntime();
    ListResult res;
    OpenOutcome opened = OpenArchiveAuto(archivePath, password);
    res.formatName = opened.formatName;
    res.headerEncrypted = opened.passwordRequested;
    if (opened.status != EngineStatus::Ok) {
        res.status = opened.status;
        res.errorMessage = opened.errorMessage;
        return res;
    }

    UInt32 numItems = 0;
    if (opened.archive->GetNumberOfItems(&numItems) != S_OK) {
        res.errorMessage = "Failed to query archive item count";
        return res;
    }

    res.entries.reserve(numItems);
    const std::string fallback = FallbackEntryName(archivePath);
    for (UInt32 i = 0; i < numItems; ++i) {
        NativeEntry e;
        e.index = static_cast<int32_t>(i);
        NWindows::NCOM::CPropVariant pPath, pIsDir, pSize, pPack, pMTime, pEnc, pMethod;
        if (opened.archive->GetProperty(i, kpidPath, &pPath) == S_OK && pPath.vt == VT_BSTR && pPath.bstrVal) {
            e.path = SanitizeRelativePath(WidePtrToUtf8(pPath.bstrVal));
        }
        if (e.path.empty()) e.path = fallback;
        if (opened.archive->GetProperty(i, kpidIsDir, &pIsDir) == S_OK && pIsDir.vt == VT_BOOL) {
            e.isDirectory = (pIsDir.boolVal != VARIANT_FALSE);
        }
        if (opened.archive->GetProperty(i, kpidSize, &pSize) == S_OK) {
            e.sizeBytes = static_cast<int64_t>(PropToUInt64(pSize));
        }
        if (opened.archive->GetProperty(i, kpidPackSize, &pPack) == S_OK) {
            e.packedSizeBytes = static_cast<int64_t>(PropToUInt64(pPack));
        }
        if (opened.archive->GetProperty(i, kpidMTime, &pMTime) == S_OK && pMTime.vt == VT_FILETIME) {
            e.modifiedEpochMillis = FileTimeToEpochMillis(pMTime.filetime);
        }
        if (opened.archive->GetProperty(i, kpidEncrypted, &pEnc) == S_OK && pEnc.vt == VT_BOOL) {
            e.isEncrypted = (pEnc.boolVal != VARIANT_FALSE);
        }
        if (opened.archive->GetProperty(i, kpidMethod, &pMethod) == S_OK && pMethod.vt == VT_BSTR && pMethod.bstrVal) {
            e.method = WidePtrToUtf8(pMethod.bstrVal);
        }
        res.entries.push_back(std::move(e));
    }

    opened.archive->Close();
    res.status = EngineStatus::Ok;
    return res;
}

EngineStatus TestArchivePassword(
    const std::string& archivePath,
    const std::string& password,
    std::atomic<bool>* cancelFlag) {
    InitializeEngineRuntime();
    if (cancelFlag && cancelFlag->load(std::memory_order_relaxed)) return EngineStatus::Cancelled;

    OpenOutcome opened = OpenArchiveAuto(archivePath, password);
    if (opened.status != EngineStatus::Ok) return opened.status;

    UInt32 numItems = 0;
    if (opened.archive->GetNumberOfItems(&numItems) != S_OK || numItems == 0) {
        opened.archive->Close();
        return EngineStatus::Ok;
    }

    // Pick smallest non-empty encrypted entry for fastest mobile KDF/decryption check
    int64_t bestIdx = -1;
    uint64_t bestSize = UINT64_MAX;
    int64_t fallbackEncryptedZeroIdx = -1;

    for (UInt32 i = 0; i < numItems; ++i) {
        NWindows::NCOM::CPropVariant pDir, pEnc, pSize;
        opened.archive->GetProperty(i, kpidIsDir, &pDir);
        if (pDir.vt == VT_BOOL && pDir.boolVal != VARIANT_FALSE) continue;

        opened.archive->GetProperty(i, kpidEncrypted, &pEnc);
        const bool isEnc = (pEnc.vt == VT_BOOL && pEnc.boolVal != VARIANT_FALSE);
        if (!isEnc && !opened.passwordRequested) continue;

        opened.archive->GetProperty(i, kpidSize, &pSize);
        const uint64_t sz = PropToUInt64(pSize);
        if (sz > 0 && sz < bestSize) {
            bestSize = sz;
            bestIdx = static_cast<int64_t>(i);
        } else if (sz == 0 && fallbackEncryptedZeroIdx < 0) {
            fallbackEncryptedZeroIdx = static_cast<int64_t>(i);
        }
    }

    if (bestIdx < 0) bestIdx = fallbackEncryptedZeroIdx;
    if (bestIdx < 0) {
        opened.archive->Close();
        return EngineStatus::Ok;
    }

    const UInt32 target = static_cast<UInt32>(bestIdx);
    CMyComPtr<BzipExtractCallback> cb(new BzipExtractCallback(
        opened.archive, ExtractMode::TestOnly, "", "", "", password, cancelFlag, nullptr));
    const HRESULT hr = opened.archive->Extract(&target, 1, 1 /* testMode */, cb);
    opened.archive->Close();

    if (cancelFlag && cancelFlag->load(std::memory_order_relaxed)) return EngineStatus::Cancelled;

    const int32_t op = cb->WorstOpResult();
    if (hr == S_OK && op == NArchive::NExtract::NOperationResult::kOK) return EngineStatus::Ok;
    if (op == NArchive::NExtract::NOperationResult::kWrongPassword ||
        (cb->PasswordRequested() && (op == NArchive::NExtract::NOperationResult::kCRCError ||
                                     op == NArchive::NExtract::NOperationResult::kDataError ||
                                     op == NArchive::NExtract::NOperationResult::kHeadersError ||
                                     hr == E_ABORT))) {
        return password.empty() ? EngineStatus::PasswordRequired : EngineStatus::WrongPassword;
    }
    return EngineStatus::Error;
}

ExtractResult ExtractArchiveEntries(
    const std::string& archivePath,
    const std::string& destDir,
    const std::string& password,
    const std::vector<uint32_t>& indices,
    const std::string& singleFileDestPath,
    std::atomic<bool>* cancelFlag,
    ProgressFn progressFn) {
    InitializeEngineRuntime();
    ExtractResult res;
    if (cancelFlag && cancelFlag->load(std::memory_order_relaxed)) {
        res.status = EngineStatus::Cancelled;
        return res;
    }

    OpenOutcome opened = OpenArchiveAuto(archivePath, password);
    if (opened.status != EngineStatus::Ok) {
        res.status = opened.status;
        res.errorMessage = opened.errorMessage;
        return res;
    }

    const ExtractMode mode = singleFileDestPath.empty()
        ? ExtractMode::ExtractToDir
        : ExtractMode::SingleFileToPath;

    CMyComPtr<BzipExtractCallback> cb(new BzipExtractCallback(
        opened.archive,
        mode,
        destDir,
        singleFileDestPath,
        FallbackEntryName(archivePath),
        password,
        cancelFlag,
        std::move(progressFn)));

    HRESULT hr = S_OK;
    if (indices.empty()) {
        hr = opened.archive->Extract(nullptr, static_cast<UInt32>(-1), 0, cb);
    } else {
        std::vector<UInt32> sorted(indices.begin(), indices.end());
        std::sort(sorted.begin(), sorted.end());
        sorted.erase(std::unique(sorted.begin(), sorted.end()), sorted.end());
        hr = opened.archive->Extract(sorted.data(), static_cast<UInt32>(sorted.size()), 0, cb);
    }
    opened.archive->Close();

    res.extractedCount = cb->ExtractedCount();
    if (cancelFlag && cancelFlag->load(std::memory_order_relaxed)) {
        res.status = EngineStatus::Cancelled;
        return res;
    }

    const int32_t op = cb->WorstOpResult();
    if (hr == S_OK && op == NArchive::NExtract::NOperationResult::kOK) {
        res.status = EngineStatus::Ok;
        return res;
    }
    if (op == NArchive::NExtract::NOperationResult::kWrongPassword ||
        (cb->PasswordRequested() && (op == NArchive::NExtract::NOperationResult::kCRCError ||
                                     op == NArchive::NExtract::NOperationResult::kDataError ||
                                     op == NArchive::NExtract::NOperationResult::kHeadersError ||
                                     hr == E_ABORT))) {
        res.status = password.empty() ? EngineStatus::PasswordRequired : EngineStatus::WrongPassword;
        res.errorMessage = password.empty() ? "Password required" : "Wrong password";
        return res;
    }

    res.status = EngineStatus::Error;
    res.errorMessage = "Extraction failed (opResult=" + std::to_string(op) + ")";
    return res;
}

} // namespace bzip
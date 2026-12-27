#include <jni.h>
#include <algorithm>
#include <atomic>
#include <mutex>
#include <string>
#include <sys/stat.h>
#include <unistd.h>
#include <vector>

#include "archive_engine.h"
#include "archive_writer.h"

namespace {

JavaVM* g_vm = nullptr;

std::string JStringToStd(JNIEnv* env, jstring js) {
    if (!js) return {};
    const char* chars = env->GetStringUTFChars(js, nullptr);
    if (!chars) return {};
    std::string out(chars);
    env->ReleaseStringUTFChars(js, chars);
    return out;
}

std::atomic<bool>* TokenPtr(jlong handle) {
    return (handle == 0) ? nullptr : reinterpret_cast<std::atomic<bool>*>(handle);
}

class JniProgressDispatcher {
    jobject globalCb_ = nullptr;
    jmethodID methodId_ = nullptr;
    std::mutex callMutex_;

public:
    JniProgressDispatcher(JNIEnv* env, jobject localCb) {
        if (!env || !localCb) return;
        if (!g_vm) env->GetJavaVM(&g_vm);
        jclass cls = env->GetObjectClass(localCb);
        if (!cls) return;
        jmethodID mid = env->GetMethodID(cls, "onProgress", "(JJ)V");
        env->DeleteLocalRef(cls);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            return;
        }
        if (!mid) return;
        globalCb_ = env->NewGlobalRef(localCb);
        methodId_ = mid;
    }

    ~JniProgressDispatcher() {
        if (!globalCb_ || !g_vm) return;
        JNIEnv* env = nullptr;
        bool attachedHere = false;
        const jint getRes = g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
        if (getRes == JNI_EDETACHED) {
            if (g_vm->AttachCurrentThread(&env, nullptr) == JNI_OK && env) {
                attachedHere = true;
            }
        }
        if (env) {
            env->DeleteGlobalRef(globalCb_);
        }
        if (attachedHere) {
            g_vm->DetachCurrentThread();
        }
        globalCb_ = nullptr;
    }

    JniProgressDispatcher(const JniProgressDispatcher&) = delete;
    JniProgressDispatcher& operator=(const JniProgressDispatcher&) = delete;

    bool IsValid() const {
        return globalCb_ != nullptr && methodId_ != nullptr && g_vm != nullptr;
    }

    void Dispatch(uint64_t done, uint64_t total) {
        if (!IsValid()) return;
        std::lock_guard<std::mutex> lock(callMutex_);
        if (!globalCb_ || !g_vm) return;

        JNIEnv* env = nullptr;
        bool attachedHere = false;
        const jint getRes = g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
        if (getRes == JNI_EDETACHED) {
            if (g_vm->AttachCurrentThread(&env, nullptr) != JNI_OK || !env) {
                return;
            }
            attachedHere = true;
        } else if (getRes != JNI_OK || !env) {
            return;
        }

        env->CallVoidMethod(globalCb_, methodId_, static_cast<jlong>(done), static_cast<jlong>(total));
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
        }

        if (attachedHere) {
            g_vm->DetachCurrentThread();
        }
    }
};

jobject MakeOpResult(JNIEnv* env, bzip::EngineStatus status, int32_t count, const std::string& err) {
    jclass resCls = env->FindClass("ir/brouzb/bzip/engine/NativeOpResult");
    jmethodID resCtor = env->GetMethodID(resCls, "<init>", "(IILjava/lang/String;)V");
    jstring jErr = env->NewStringUTF(err.c_str());
    jobject out = env->NewObject(resCls, resCtor, static_cast<jint>(status), static_cast<jint>(count), jErr);
    env->DeleteLocalRef(jErr);
    env->DeleteLocalRef(resCls);
    return out;
}

} // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    g_vm = vm;
    bzip::InitializeEngineRuntime();
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jstring JNICALL
Java_ir_brouzb_bzip_engine_NativeBridge_nativeEngineInfo(JNIEnv* env, jobject) {
    bzip::InitializeEngineRuntime();
    const long pageSize = ::sysconf(_SC_PAGESIZE);
    const int32_t formats = bzip::GetRegisteredFormatCount();
    const std::string info = "7-Zip 26.06 Native (" + std::to_string(formats) +
                             " formats | Page=" + std::to_string(pageSize) + "B | 16KB-Ready)";
    return env->NewStringUTF(info.c_str());
}

extern "C" JNIEXPORT jlong JNICALL
Java_ir_brouzb_bzip_engine_NativeBridge_nativeCreateCancelToken(JNIEnv*, jobject) {
    return reinterpret_cast<jlong>(new std::atomic<bool>(false));
}

extern "C" JNIEXPORT void JNICALL
Java_ir_brouzb_bzip_engine_NativeBridge_nativeCancel(JNIEnv*, jobject, jlong token) {
    if (auto* flag = TokenPtr(token)) flag->store(true, std::memory_order_relaxed);
}

extern "C" JNIEXPORT void JNICALL
Java_ir_brouzb_bzip_engine_NativeBridge_nativeDestroyCancelToken(JNIEnv*, jobject, jlong token) {
    delete TokenPtr(token);
}

extern "C" JNIEXPORT jobject JNICALL
Java_ir_brouzb_bzip_engine_NativeBridge_nativeListEntries(
    JNIEnv* env, jobject, jstring jArchivePath, jstring jPassword) {
    const bzip::ListResult res = bzip::ListArchiveEntries(JStringToStd(env, jArchivePath), JStringToStd(env, jPassword));

    jclass entryCls = env->FindClass("ir/brouzb/bzip/engine/ArchiveEntry");
    jmethodID entryCtor = env->GetMethodID(entryCls, "<init>", "(ILjava/lang/String;ZJJJZLjava/lang/String;)V");

    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(res.entries.size()), entryCls, nullptr);
    for (size_t i = 0; i < res.entries.size(); ++i) {
        const auto& e = res.entries[i];
        jstring jPath = env->NewStringUTF(e.path.c_str());
        jstring jMethod = env->NewStringUTF(e.method.c_str());
        jobject obj = env->NewObject(
            entryCls, entryCtor,
            static_cast<jint>(e.index), jPath, static_cast<jboolean>(e.isDirectory),
            static_cast<jlong>(e.sizeBytes), static_cast<jlong>(e.packedSizeBytes),
            static_cast<jlong>(e.modifiedEpochMillis), static_cast<jboolean>(e.isEncrypted), jMethod);
        env->SetObjectArrayElement(arr, static_cast<jsize>(i), obj);
        env->DeleteLocalRef(obj);
        env->DeleteLocalRef(jPath);
        env->DeleteLocalRef(jMethod);
    }

    jclass resCls = env->FindClass("ir/brouzb/bzip/engine/NativeListResult");
    jmethodID resCtor = env->GetMethodID(
        resCls, "<init>", "(ILjava/lang/String;Ljava/lang/String;Z[Lir/brouzb/bzip/engine/ArchiveEntry;)V");
    jstring jFmt = env->NewStringUTF(res.formatName.c_str());
    jstring jErr = env->NewStringUTF(res.errorMessage.c_str());
    jobject resultObj = env->NewObject(
        resCls, resCtor, static_cast<jint>(res.status), jFmt, jErr, static_cast<jboolean>(res.headerEncrypted), arr);
    env->DeleteLocalRef(jFmt);
    env->DeleteLocalRef(jErr);
    env->DeleteLocalRef(arr);
    env->DeleteLocalRef(entryCls);
    env->DeleteLocalRef(resCls);
    return resultObj;
}

extern "C" JNIEXPORT jint JNICALL
Java_ir_brouzb_bzip_engine_NativeBridge_nativeTestPassword(
    JNIEnv* env, jobject, jstring jArchivePath, jstring jPassword, jlong cancelToken) {
    const bzip::EngineStatus st = bzip::TestArchivePassword(
        JStringToStd(env, jArchivePath), JStringToStd(env, jPassword), TokenPtr(cancelToken));
    return static_cast<jint>(st);
}

extern "C" JNIEXPORT jobject JNICALL
Java_ir_brouzb_bzip_engine_NativeBridge_nativeExtract(
    JNIEnv* env, jobject, jstring jArchivePath, jstring jDestDir, jstring jPassword,
    jintArray jIndices, jstring jSingleFileDestPath, jobject jProgressCb, jlong cancelToken) {
    std::vector<uint32_t> indices;
    if (jIndices) {
        const jsize len = env->GetArrayLength(jIndices);
        jint* elems = env->GetIntArrayElements(jIndices, nullptr);
        if (elems) {
            indices.reserve(static_cast<size_t>(len));
            for (jsize i = 0; i < len; ++i) {
                if (elems[i] >= 0) indices.push_back(static_cast<uint32_t>(elems[i]));
            }
            env->ReleaseIntArrayElements(jIndices, elems, JNI_ABORT);
        }
    }

    JniProgressDispatcher dispatcher(env, jProgressCb);
    bzip::ProgressFn progressFn = nullptr;
    if (dispatcher.IsValid()) {
        progressFn = [&dispatcher](uint64_t done, uint64_t total) {
            dispatcher.Dispatch(done, total);
        };
    }

    const bzip::ExtractResult res = bzip::ExtractArchiveEntries(
        JStringToStd(env, jArchivePath), JStringToStd(env, jDestDir), JStringToStd(env, jPassword),
        indices, JStringToStd(env, jSingleFileDestPath), TokenPtr(cancelToken), std::move(progressFn));
    return MakeOpResult(env, res.status, res.extractedCount, res.errorMessage);
}

extern "C" JNIEXPORT jobject JNICALL
Java_ir_brouzb_bzip_engine_NativeBridge_nativeCreateArchive(
    JNIEnv* env, jobject, jstring jOutputPath, jstring jFormatName, jstring jPassword,
    jobjectArray jDiskPaths, jobjectArray jArchivePaths, jobject jProgressCb, jlong cancelToken) {
    const std::string outputPath = JStringToStd(env, jOutputPath);
    const std::string formatName = JStringToStd(env, jFormatName);
    const std::string password = JStringToStd(env, jPassword);

    std::vector<bzip::ArchiveInputItem> items;
    const jsize count = (jDiskPaths && jArchivePaths)
        ? std::min(env->GetArrayLength(jDiskPaths), env->GetArrayLength(jArchivePaths))
        : 0;
    items.reserve(static_cast<size_t>(count));

    for (jsize i = 0; i < count; ++i) {
        auto* jDisk = static_cast<jstring>(env->GetObjectArrayElement(jDiskPaths, i));
        auto* jRel = static_cast<jstring>(env->GetObjectArrayElement(jArchivePaths, i));
        bzip::ArchiveInputItem item;
        item.diskPath = JStringToStd(env, jDisk);
        item.archivePath = JStringToStd(env, jRel);
        if (jDisk) env->DeleteLocalRef(jDisk);
        if (jRel) env->DeleteLocalRef(jRel);

        struct stat st{};
        if (::stat(item.diskPath.c_str(), &st) == 0) {
            item.isDirectory = S_ISDIR(st.st_mode);
            item.sizeBytes = item.isDirectory ? 0ULL : static_cast<uint64_t>(st.st_size);
            item.mtimeSec = static_cast<int64_t>(st.st_mtime);
            items.push_back(std::move(item));
        }
    }

    JniProgressDispatcher dispatcher(env, jProgressCb);
    bzip::ProgressFn progressFn = nullptr;
    if (dispatcher.IsValid()) {
        progressFn = [&dispatcher](uint64_t done, uint64_t total) {
            dispatcher.Dispatch(done, total);
        };
    }

    const bzip::CreateResult res = bzip::CreateArchiveFile(
        outputPath, formatName, password, items, TokenPtr(cancelToken), std::move(progressFn));
    return MakeOpResult(env, res.status, res.writtenCount, res.errorMessage);
}
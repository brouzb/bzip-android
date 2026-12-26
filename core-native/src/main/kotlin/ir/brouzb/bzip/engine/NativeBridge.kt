package ir.brouzb.bzip.engine

internal object NativeBridge {
    init {
        System.loadLibrary("bzip_core")
    }

    external fun nativeEngineInfo(): String
    external fun nativeCreateCancelToken(): Long
    external fun nativeCancel(token: Long)
    external fun nativeDestroyCancelToken(token: Long)

    external fun nativeListEntries(archivePath: String, password: String?): NativeListResult
    external fun nativeTestPassword(archivePath: String, password: String?, cancelToken: Long): Int
    external fun nativeExtract(
        archivePath: String,
        destDir: String,
        password: String?,
        indices: IntArray?,
        singleFileDestPath: String?,
        progressCallback: NativeProgressCallback?,
        cancelToken: Long
    ): NativeOpResult

    external fun nativeCreateArchive(
        outputPath: String,
        formatName: String,
        password: String?,
        diskPaths: Array<String>,
        archivePaths: Array<String>,
        progressCallback: NativeProgressCallback?,
        cancelToken: Long
    ): NativeOpResult
}
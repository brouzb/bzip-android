package ir.brouzb.bzip.engine

import java.io.File

class NativeArchiveEngine : ArchiveEngine {

    override fun getEngineBanner(): String = NativeBridge.nativeEngineInfo()

    override fun createCancelToken(): NativeCancelToken =
        NativeCancelToken(NativeBridge.nativeCreateCancelToken())

    override fun listEntries(archiveFile: File, password: String?): ArchiveResult<ArchiveListing> {
        val raw = NativeBridge.nativeListEntries(archiveFile.absolutePath, password)
        return when (raw.statusCode) {
            NativeStatus.OK -> ArchiveResult.Success(
                ArchiveListing(
                    formatName = raw.formatName,
                    headerEncrypted = raw.headerEncrypted,
                    entries = raw.entries.toList()
                )
            )
            NativeStatus.PASSWORD_REQUIRED -> ArchiveResult.PasswordRequired
            NativeStatus.WRONG_PASSWORD -> ArchiveResult.WrongPassword
            NativeStatus.CANCELLED -> ArchiveResult.Cancelled
            else -> ArchiveResult.Error(raw.errorMessage.ifBlank { "Unable to open archive" })
        }
    }

    override fun testPassword(
        archiveFile: File,
        password: String,
        cancelToken: NativeCancelToken?
    ): ArchiveResult<Unit> {
        val code = NativeBridge.nativeTestPassword(
            archiveFile.absolutePath,
            password,
            cancelToken?.handle ?: 0L
        )
        return when (code) {
            NativeStatus.OK -> ArchiveResult.Success(Unit)
            NativeStatus.PASSWORD_REQUIRED -> ArchiveResult.PasswordRequired
            NativeStatus.WRONG_PASSWORD -> ArchiveResult.WrongPassword
            NativeStatus.CANCELLED -> ArchiveResult.Cancelled
            else -> ArchiveResult.Error("Password verification failed (code=$code)")
        }
    }

    override fun extractAll(
        archiveFile: File,
        destDir: File,
        password: String?,
        indices: IntArray?,
        cancelToken: NativeCancelToken?,
        onProgress: ((completed: Long, total: Long) -> Unit)?
    ): ArchiveResult<Int> {
        val cb = onProgress?.let { fn -> NativeProgressCallback { c, t -> fn(c, t) } }
        val raw = NativeBridge.nativeExtract(
            archivePath = archiveFile.absolutePath,
            destDir = destDir.absolutePath,
            password = password,
            indices = indices,
            singleFileDestPath = null,
            progressCallback = cb,
            cancelToken = cancelToken?.handle ?: 0L
        )
        return mapOpResult(raw, "Extraction failed")
    }

    override fun extractSingleToFile(
        archiveFile: File,
        entryIndex: Int,
        outputFile: File,
        password: String?,
        cancelToken: NativeCancelToken?,
        onProgress: ((completed: Long, total: Long) -> Unit)?
    ): ArchiveResult<File> {
        val cb = onProgress?.let { fn -> NativeProgressCallback { c, t -> fn(c, t) } }
        val raw = NativeBridge.nativeExtract(
            archivePath = archiveFile.absolutePath,
            destDir = outputFile.parentFile?.absolutePath.orEmpty(),
            password = password,
            indices = intArrayOf(entryIndex),
            singleFileDestPath = outputFile.absolutePath,
            progressCallback = cb,
            cancelToken = cancelToken?.handle ?: 0L
        )
        return when (raw.statusCode) {
            NativeStatus.OK -> ArchiveResult.Success(outputFile)
            NativeStatus.PASSWORD_REQUIRED -> ArchiveResult.PasswordRequired
            NativeStatus.WRONG_PASSWORD -> ArchiveResult.WrongPassword
            NativeStatus.CANCELLED -> ArchiveResult.Cancelled
            else -> ArchiveResult.Error(raw.errorMessage.ifBlank { "Preview extraction failed" })
        }
    }

    override fun createArchive(
        outputFile: File,
        format: OutputArchiveFormat,
        items: List<ArchiveSourceItem>,
        password: String?,
        cancelToken: NativeCancelToken?,
        onProgress: ((completed: Long, total: Long) -> Unit)?
    ): ArchiveResult<Int> {
        val cb = onProgress?.let { fn -> NativeProgressCallback { c, t -> fn(c, t) } }
        val diskPaths = Array(items.size) { items[it].diskFile.absolutePath }
        val archivePaths = Array(items.size) { items[it].archivePath }
        val raw = NativeBridge.nativeCreateArchive(
            outputPath = outputFile.absolutePath,
            formatName = format.engineName,
            password = password?.takeIf { it.isNotEmpty() },
            diskPaths = diskPaths,
            archivePaths = archivePaths,
            progressCallback = cb,
            cancelToken = cancelToken?.handle ?: 0L
        )
        return mapOpResult(raw, "Compression failed")
    }

    private fun mapOpResult(raw: NativeOpResult, fallbackError: String): ArchiveResult<Int> {
        return when (raw.statusCode) {
            NativeStatus.OK -> ArchiveResult.Success(raw.extractedCount)
            NativeStatus.PASSWORD_REQUIRED -> ArchiveResult.PasswordRequired
            NativeStatus.WRONG_PASSWORD -> ArchiveResult.WrongPassword
            NativeStatus.CANCELLED -> ArchiveResult.Cancelled
            else -> ArchiveResult.Error(raw.errorMessage.ifBlank { fallbackError })
        }
    }
}
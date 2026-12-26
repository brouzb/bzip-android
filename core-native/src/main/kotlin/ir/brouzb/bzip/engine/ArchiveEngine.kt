package ir.brouzb.bzip.engine

import java.io.Closeable
import java.io.File

data class ArchiveSourceItem(
    val diskFile: File,
    val archivePath: String
)

enum class OutputArchiveFormat(val engineName: String, val extension: String) {
    ZIP("zip", "zip"),
    SEVEN_Z("7z", "7z")
}

class NativeCancelToken internal constructor(
    internal val handle: Long
) : Closeable {
    @Volatile
    private var closed = false

    fun cancel() {
        if (!closed && handle != 0L) NativeBridge.nativeCancel(handle)
    }

    override fun close() {
        if (!closed && handle != 0L) {
            closed = true
            NativeBridge.nativeDestroyCancelToken(handle)
        }
    }
}

interface ArchiveEngine {
    fun getEngineBanner(): String
    fun createCancelToken(): NativeCancelToken
    fun listEntries(archiveFile: File, password: String? = null): ArchiveResult<ArchiveListing>
    fun testPassword(
        archiveFile: File,
        password: String,
        cancelToken: NativeCancelToken? = null
    ): ArchiveResult<Unit>

    fun extractAll(
        archiveFile: File,
        destDir: File,
        password: String? = null,
        indices: IntArray? = null,
        cancelToken: NativeCancelToken? = null,
        onProgress: ((completed: Long, total: Long) -> Unit)? = null
    ): ArchiveResult<Int>

    fun extractSingleToFile(
        archiveFile: File,
        entryIndex: Int,
        outputFile: File,
        password: String? = null,
        cancelToken: NativeCancelToken? = null,
        onProgress: ((completed: Long, total: Long) -> Unit)? = null
    ): ArchiveResult<File>

    fun createArchive(
        outputFile: File,
        format: OutputArchiveFormat,
        items: List<ArchiveSourceItem>,
        password: String? = null,
        cancelToken: NativeCancelToken? = null,
        onProgress: ((completed: Long, total: Long) -> Unit)? = null
    ): ArchiveResult<Int>
}
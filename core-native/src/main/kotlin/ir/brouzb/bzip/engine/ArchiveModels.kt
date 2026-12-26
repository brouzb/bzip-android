package ir.brouzb.bzip.engine

data class ArchiveEntry(
    val index: Int,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val packedSizeBytes: Long,
    val modifiedEpochMillis: Long,
    val isEncrypted: Boolean,
    val compressionMethod: String = ""
)

data class ArchiveListing(
    val formatName: String,
    val headerEncrypted: Boolean,
    val entries: List<ArchiveEntry>
) {
    val hasEncryptedContent: Boolean
        get() = headerEncrypted || entries.any { it.isEncrypted }
}

sealed interface ArchiveResult<out T> {
    data class Success<T>(val data: T) : ArchiveResult<T>
    data object PasswordRequired : ArchiveResult<Nothing>
    data object WrongPassword : ArchiveResult<Nothing>
    data object Cancelled : ArchiveResult<Nothing>
    data class Error(val message: String, val cause: Throwable? = null) : ArchiveResult<Nothing>
}

fun interface NativeProgressCallback {
    fun onProgress(completedBytes: Long, totalBytes: Long)
}

internal data class NativeListResult(
    val statusCode: Int,
    val formatName: String,
    val errorMessage: String,
    val headerEncrypted: Boolean,
    val entries: Array<ArchiveEntry>
)

internal data class NativeOpResult(
    val statusCode: Int,
    val extractedCount: Int,
    val errorMessage: String
)

internal object NativeStatus {
    const val OK = 0
    const val PASSWORD_REQUIRED = 1
    const val WRONG_PASSWORD = 2
    const val CANCELLED = 3
    const val ERROR = 4
}
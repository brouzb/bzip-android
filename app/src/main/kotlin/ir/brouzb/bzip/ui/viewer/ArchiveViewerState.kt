package ir.brouzb.bzip.ui.viewer

import ir.brouzb.bzip.engine.ArchiveEntry
import java.io.File

data class ExtractionProgressState(
    val destinationDir: File,
    val destinationDisplay: String,
    val completedBytes: Long = 0L,
    val totalBytes: Long = 0L
)

data class PreviewProgressState(
    val fileName: String,
    val completedBytes: Long = 0L,
    val totalBytes: Long = 0L
)

data class PendingExtractionRequest(
    val destDir: File,
    val indices: IntArray?,
    val rememberBaseDir: File?
)

data class PendingPreviewRequest(
    val entry: ArchiveEntry,
    val forceChooser: Boolean
)

data class ArchiveViewerUiState(
    val archiveFile: File,
    val formatName: String = "",
    val entries: List<ArchiveEntry> = emptyList(),
    val currentFolder: String = "",
    val isLoading: Boolean = true,
    val headerEncrypted: Boolean = false,
    val hasEncryptedContent: Boolean = false,
    val activePassword: String? = null,
    val isSolvingVault: Boolean = false,
    val vaultChecked: Int = 0,
    val vaultTotal: Int = 0,
    val showPasswordDialog: Boolean = false,
    val passwordDialogSummary: String? = null,
    val passwordDialogError: String? = null,
    val passwordErrorRevision: Int = 0,
    val isVerifyingManual: Boolean = false,
    val extractionProgress: ExtractionProgressState? = null,
    val previewProgress: PreviewProgressState? = null,
    val deletePlan: DeleteArchivePlan? = null,
    val isDeletingArchive: Boolean = false,
    val deletedArchiveMessage: String? = null,
    val nestedArchiveToOpen: File? = null,
    val lastExtractedDir: File? = null,
    val snackbarMessage: String? = null,
    val snackbarRevision: Int = 0,
    val errorMessage: String? = null
)
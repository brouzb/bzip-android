package ir.brouzb.bzip.ui.viewer

import android.os.Environment
import android.os.SystemClock
import ir.brouzb.bzip.cache.ExternalOpenOutcome
import ir.brouzb.bzip.cache.PreviewCacheManager
import ir.brouzb.bzip.engine.ArchiveEngine
import ir.brouzb.bzip.engine.ArchiveEntry
import ir.brouzb.bzip.engine.ArchiveResult
import ir.brouzb.bzip.engine.MultiPartDetector
import ir.brouzb.bzip.engine.NativeCancelToken
import ir.brouzb.bzip.ui.extract.ExtractionTargetHelper
import ir.brouzb.bzip.vault.AppPreferences
import ir.brouzb.bzip.vault.PasswordProbeOutcome
import ir.brouzb.bzip.vault.PasswordVaultRepository
import ir.brouzb.bzip.vault.SmartPasswordSolver
import ir.brouzb.bzip.vault.VaultSolveResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class ArchiveViewerController(
    private val archiveFile: File,
    private val engine: ArchiveEngine,
    private val vault: PasswordVaultRepository,
    private val solver: SmartPasswordSolver,
    private val prefs: AppPreferences,
    private val previewCache: PreviewCacheManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(ArchiveViewerUiState(archiveFile = archiveFile))
    val state: StateFlow<ArchiveViewerUiState> = _state.asStateFlow()

    private val storageRootPath = Environment.getExternalStorageDirectory().absolutePath
    private val tokenLock = Any()
    private var activeToken: NativeCancelToken? = null
    private val operationCancelled = AtomicBoolean(false)
    private var activeJob: Job? = null
    private var pendingExtraction: PendingExtractionRequest? = null
    private var pendingPreview: PendingPreviewRequest? = null
    private var externalPreviewActive = false
    private var externalLaunchElapsedMs = 0L

    init {
        openArchive()
    }

    fun openArchive() {
        activeJob?.cancel()
        activeJob = scope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val result = withContext(Dispatchers.IO) { engine.listEntries(archiveFile, password = null) }
            when (result) {
                is ArchiveResult.Success -> {
                    val listing = result.data
                    _state.update {
                        it.copy(
                            isLoading = false,
                            formatName = listing.formatName.uppercase(Locale.US),
                            entries = listing.entries,
                            headerEncrypted = listing.headerEncrypted,
                            hasEncryptedContent = listing.hasEncryptedContent
                        )
                    }
                    if (listing.hasEncryptedContent) runVaultAutoSolve(needReloadEntries = false)
                }
                ArchiveResult.PasswordRequired,
                ArchiveResult.WrongPassword -> {
                    _state.update { it.copy(isLoading = false, headerEncrypted = true, hasEncryptedContent = true) }
                    runVaultAutoSolve(needReloadEntries = true)
                }
                ArchiveResult.Cancelled -> _state.update { it.copy(isLoading = false) }
                is ArchiveResult.Error -> _state.update { it.copy(isLoading = false, errorMessage = result.message) }
            }
        }
    }

    private fun runVaultAutoSolve(needReloadEntries: Boolean) {
        operationCancelled.set(false)
        val timeoutSec = prefs.getAutoPasswordTimeoutSeconds()
        _state.update { it.copy(isSolvingVault = true, vaultChecked = 0, vaultTotal = 0) }

        activeJob = scope.launch {
            val solveResult = withContext(Dispatchers.IO) {
                val token = engine.createCancelToken()
                synchronized(tokenLock) { activeToken = token }
                try {
                    solver.solve(
                        timeoutSeconds = timeoutSec,
                        isCancelled = { operationCancelled.get() },
                        onProgress = { p -> _state.update { it.copy(vaultChecked = p.checkedCount, vaultTotal = p.totalCandidates) } },
                        probe = { candidate ->
                            when (engine.testPassword(archiveFile, candidate, token)) {
                                is ArchiveResult.Success -> PasswordProbeOutcome.MATCHED
                                ArchiveResult.Cancelled -> PasswordProbeOutcome.CANCELLED
                                ArchiveResult.WrongPassword,
                                ArchiveResult.PasswordRequired -> PasswordProbeOutcome.WRONG
                                is ArchiveResult.Error -> PasswordProbeOutcome.ERROR
                            }
                        }
                    )
                } finally {
                    releaseToken(token)
                }
            }

            when (solveResult) {
                is VaultSolveResult.Solved -> {
                    _state.update {
                        it.copy(isSolvingVault = false, activePassword = solveResult.password, showPasswordDialog = false)
                    }
                    if (needReloadEntries) reloadEntriesWithPassword(solveResult.password)
                }
                is VaultSolveResult.Exhausted -> {
                    val sec = String.format(Locale.US, "%.1fs", solveResult.elapsedMillis / 1000.0)
                    val summary = if (solveResult.timedOut) {
                        "Vault timed out after $sec (${solveResult.checkedCount}/${solveResult.totalCandidates} checked)"
                    } else {
                        "Vault checked ${solveResult.checkedCount} passwords in $sec"
                    }
                    _state.update {
                        it.copy(isSolvingVault = false, showPasswordDialog = true, passwordDialogSummary = summary)
                    }
                }
                is VaultSolveResult.Cancelled -> {
                    _state.update {
                        it.copy(isSolvingVault = false, showPasswordDialog = needReloadEntries, passwordDialogSummary = "Auto-unlock stopped")
                    }
                }
            }
        }
    }

    fun openEntryPreview(entry: ArchiveEntry, forceChooser: Boolean) {
        if (entry.isDirectory || _state.value.extractionProgress != null || _state.value.previewProgress != null) return
        val cur = _state.value
        if ((entry.isEncrypted || cur.hasEncryptedContent) && cur.activePassword == null) {
            pendingPreview = PendingPreviewRequest(entry, forceChooser)
            openPasswordDialog()
            return
        }

        val displayName = entry.path.replace('\\', '/').substringAfterLast('/')
        val openAsNestedArchive = !forceChooser && MultiPartDetector.isKnownArchiveExtension(displayName)
        operationCancelled.set(false)
        _state.update {
            it.copy(previewProgress = PreviewProgressState(displayName, 0L, entry.sizeBytes.coerceAtLeast(0L)))
        }

        activeJob = scope.launch {
            val password = _state.value.activePassword
            val extractResult = withContext(Dispatchers.IO) {
                val targetFile = previewCache.prepareSinglePreviewTarget(archiveFile, entry.path)
                val token = engine.createCancelToken()
                synchronized(tokenLock) { activeToken = token }
                try {
                    engine.extractSingleToFile(
                        archiveFile = archiveFile,
                        entryIndex = entry.index,
                        outputFile = targetFile,
                        password = password,
                        cancelToken = token,
                        onProgress = { done, total ->
                            _state.update { st ->
                                st.copy(
                                    previewProgress = st.previewProgress?.copy(
                                        completedBytes = done,
                                        totalBytes = if (total > 0L) total else st.previewProgress.totalBytes
                                    )
                                )
                            }
                        }
                    )
                } finally {
                    releaseToken(token)
                }
            }

            _state.update { it.copy(previewProgress = null) }
            when (extractResult) {
                is ArchiveResult.Success -> {
                    if (openAsNestedArchive) {
                        _state.update { it.copy(nestedArchiveToOpen = extractResult.data) }
                    } else {
                        when (val outcome = previewCache.launchExternalFile(extractResult.data, forceChooser)) {
                            ExternalOpenOutcome.Launched -> {
                                externalPreviewActive = true
                                externalLaunchElapsedMs = SystemClock.elapsedRealtime()
                            }
                            is ExternalOpenOutcome.Failed -> {
                                withContext(Dispatchers.IO) { previewCache.purgeArchiveCache(archiveFile) }
                                emitSnackbar(outcome.message)
                            }
                        }
                    }
                }
                ArchiveResult.PasswordRequired,
                ArchiveResult.WrongPassword -> {
                    withContext(Dispatchers.IO) { previewCache.purgeArchiveCache(archiveFile) }
                    pendingPreview = PendingPreviewRequest(entry, forceChooser)
                    _state.update {
                        it.copy(activePassword = null, showPasswordDialog = true, passwordDialogSummary = "Password required to open file")
                    }
                }
                ArchiveResult.Cancelled -> {
                    withContext(Dispatchers.IO) { previewCache.purgeArchiveCache(archiveFile) }
                    emitSnackbar("Opening cancelled")
                }
                is ArchiveResult.Error -> {
                    withContext(Dispatchers.IO) { previewCache.purgeArchiveCache(archiveFile) }
                    emitSnackbar("Could not open file: ${extractResult.message}")
                }
            }
        }
    }

    fun consumeNestedArchive() {
        _state.update { it.copy(nestedArchiveToOpen = null) }
    }

    fun onReturnedFromExternalApp() {
        if (!externalPreviewActive) return
        // Guard against immediate chooser bounce (<1.2s) before external player reads URI
        if (SystemClock.elapsedRealtime() - externalLaunchElapsedMs < 1200L) return
        externalPreviewActive = false
        scope.launch(Dispatchers.IO) {
            previewCache.purgeArchiveCache(archiveFile)
        }
    }

    fun startExtraction(destDir: File, indices: IntArray?, rememberBaseDir: File?) {
        if (_state.value.extractionProgress != null || _state.value.previewProgress != null) return
        val cur = _state.value
        if (cur.hasEncryptedContent && cur.activePassword == null) {
            pendingExtraction = PendingExtractionRequest(destDir, indices, rememberBaseDir)
            openPasswordDialog()
            return
        }

        val display = ExtractionTargetHelper.displayPath(destDir, storageRootPath)
        operationCancelled.set(false)
        _state.update { it.copy(extractionProgress = ExtractionProgressState(destDir, display)) }

        activeJob = scope.launch {
            val password = _state.value.activePassword
            val result = withContext(Dispatchers.IO) {
                destDir.mkdirs()
                val token = engine.createCancelToken()
                synchronized(tokenLock) { activeToken = token }
                try {
                    engine.extractAll(
                        archiveFile = archiveFile,
                        destDir = destDir,
                        password = password,
                        indices = indices,
                        cancelToken = token,
                        onProgress = { completed, total ->
                            _state.update { st ->
                                st.copy(extractionProgress = st.extractionProgress?.copy(completedBytes = completed, totalBytes = total))
                            }
                        }
                    )
                } finally {
                    releaseToken(token)
                }
            }

            _state.update { it.copy(extractionProgress = null) }
            when (result) {
                is ArchiveResult.Success -> {
                    if (rememberBaseDir != null) prefs.setLastExportDir(rememberBaseDir.absolutePath)
                    emitSnackbar("Extracted ${result.data} items to $display", extractedDir = destDir)
                }
                ArchiveResult.PasswordRequired,
                ArchiveResult.WrongPassword -> {
                    pendingExtraction = PendingExtractionRequest(destDir, indices, rememberBaseDir)
                    _state.update {
                        it.copy(activePassword = null, showPasswordDialog = true, passwordDialogSummary = "Password required to extract")
                    }
                }
                ArchiveResult.Cancelled -> emitSnackbar("Extraction cancelled")
                is ArchiveResult.Error -> emitSnackbar("Extract error: ${result.message}")
            }
        }
    }

    fun requestDeleteArchive() {
        if (_state.value.isDeletingArchive) return
        scope.launch {
            val plan = withContext(Dispatchers.IO) { ArchiveDeleteHelper.buildPlan(archiveFile, previewCache) }
            _state.update { it.copy(deletePlan = plan) }
        }
    }

    fun dismissDeleteDialog() {
        if (!_state.value.isDeletingArchive) {
            _state.update { it.copy(deletePlan = null) }
        }
    }

    fun confirmDeleteArchive() {
        val plan = _state.value.deletePlan ?: return
        if (_state.value.isDeletingArchive) return
        cancelActiveOperation()
        scope.launch {
            _state.update { it.copy(isDeletingArchive = true) }
            val outcome = withContext(Dispatchers.IO) { ArchiveDeleteHelper.executePermanentDelete(plan, previewCache) }
            externalPreviewActive = false
            if (outcome.allDeleted) {
                val msg = if (outcome.deletedCount > 1) {
                    "Deleted ${plan.primaryArchive.name} (${outcome.deletedCount} volumes) & cache"
                } else {
                    "Deleted ${plan.primaryArchive.name} & cache"
                }
                _state.update { it.copy(isDeletingArchive = false, deletePlan = null, deletedArchiveMessage = msg) }
            } else {
                _state.update { it.copy(isDeletingArchive = false, deletePlan = null) }
                emitSnackbar("Could not delete: ${outcome.failedNames.joinToString(", ")}")
            }
        }
    }

    fun cancelActiveOperation() {
        operationCancelled.set(true)
        synchronized(tokenLock) { activeToken?.cancel() }
    }

    fun submitManualPassword(password: String, saveToVault: Boolean) {
        if (_state.value.isVerifyingManual) return
        scope.launch {
            _state.update { it.copy(isVerifyingManual = true, passwordDialogError = null) }
            val result = withContext(Dispatchers.IO) { engine.testPassword(archiveFile, password, cancelToken = null) }
            when (result) {
                is ArchiveResult.Success -> {
                    if (saveToVault) withContext(Dispatchers.IO) { vault.recordSuccess(password) }
                    val needReload = _state.value.entries.isEmpty()
                    _state.update {
                        it.copy(isVerifyingManual = false, activePassword = password, showPasswordDialog = false, passwordDialogError = null)
                    }
                    if (needReload) reloadEntriesWithPassword(password)

                    val queuedPreview = pendingPreview
                    val queuedExtract = pendingExtraction
                    pendingPreview = null
                    pendingExtraction = null
                    when {
                        queuedPreview != null -> openEntryPreview(queuedPreview.entry, queuedPreview.forceChooser)
                        queuedExtract != null -> startExtraction(queuedExtract.destDir, queuedExtract.indices, queuedExtract.rememberBaseDir)
                    }
                }
                ArchiveResult.WrongPassword,
                ArchiveResult.PasswordRequired -> _state.update {
                    it.copy(isVerifyingManual = false, passwordDialogError = "Wrong password, try again", passwordErrorRevision = it.passwordErrorRevision + 1)
                }
                ArchiveResult.Cancelled -> _state.update { it.copy(isVerifyingManual = false) }
                is ArchiveResult.Error -> _state.update {
                    it.copy(isVerifyingManual = false, passwordDialogError = result.message, passwordErrorRevision = it.passwordErrorRevision + 1)
                }
            }
        }
    }

    private suspend fun reloadEntriesWithPassword(password: String) {
        _state.update { it.copy(isLoading = true) }
        val res = withContext(Dispatchers.IO) { engine.listEntries(archiveFile, password) }
        if (res is ArchiveResult.Success) {
            _state.update {
                it.copy(
                    isLoading = false,
                    formatName = res.data.formatName.uppercase(Locale.US),
                    entries = res.data.entries,
                    headerEncrypted = res.data.headerEncrypted,
                    hasEncryptedContent = res.data.hasEncryptedContent
                )
            }
        } else if (res is ArchiveResult.Error) {
            _state.update { it.copy(isLoading = false, errorMessage = res.message) }
        }
    }

    private fun releaseToken(token: NativeCancelToken) {
        synchronized(tokenLock) { if (activeToken === token) activeToken = null }
        token.close()
    }

    private fun emitSnackbar(message: String, extractedDir: File? = null) {
        _state.update {
            it.copy(
                snackbarMessage = message,
                lastExtractedDir = extractedDir,
                snackbarRevision = it.snackbarRevision + 1
            )
        }
    }

    fun openPasswordDialog() {
        _state.update { it.copy(showPasswordDialog = true, passwordDialogError = null) }
    }

    fun dismissPasswordDialog() {
        pendingExtraction = null
        pendingPreview = null
        _state.update { it.copy(showPasswordDialog = false, passwordDialogError = null) }
    }

    fun navigateToFolder(path: String) {
        _state.update { it.copy(currentFolder = path) }
    }

    fun close() {
        cancelActiveOperation()
        scope.cancel()
        thread(isDaemon = true, name = "bzip-viewer-close-purge") {
            previewCache.purgeArchiveCache(archiveFile)
        }
    }
}
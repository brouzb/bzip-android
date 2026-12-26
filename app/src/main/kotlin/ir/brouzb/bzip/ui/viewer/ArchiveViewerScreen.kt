package ir.brouzb.bzip.ui.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ir.brouzb.bzip.BzipApplication
import ir.brouzb.bzip.intent.ExternalIntentResolver
import ir.brouzb.bzip.ui.common.ArchiveTreeHelper
import ir.brouzb.bzip.ui.common.FormatUtils
import ir.brouzb.bzip.ui.common.KeepScreenOn
import ir.brouzb.bzip.ui.common.ViewerRow
import ir.brouzb.bzip.ui.dialogs.DeleteArchiveDialog
import ir.brouzb.bzip.ui.dialogs.PasswordPromptDialog
import ir.brouzb.bzip.ui.dialogs.PreviewProgressDialog
import ir.brouzb.bzip.ui.extract.ExportDestinationSheet
import ir.brouzb.bzip.ui.extract.ExtractionProgressDialog
import ir.brouzb.bzip.ui.extract.ExtractionSelection
import ir.brouzb.bzip.ui.extract.ExtractionTargetHelper
import ir.brouzb.bzip.ui.extract.FolderPickerDialog
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveViewerScreen(
    archiveFile: File,
    isExternalTempCopy: Boolean = false,
    launchedFromExternalApp: Boolean = false,
    app: BzipApplication,
    onBack: () -> Unit,
    onOpenBrowser: (targetDir: File?) -> Unit,
    onOpenNestedArchive: (File) -> Unit,
    onArchiveDeleted: (message: String) -> Unit,
    onOpenVault: () -> Unit
) {
    val controller = remember(archiveFile.absolutePath) {
        ArchiveViewerController(
            archiveFile = archiveFile,
            engine = app.engine,
            vault = app.vaultRepository,
            solver = app.passwordSolver,
            prefs = app.preferences,
            previewCache = app.previewCacheManager
        )
    }
    DisposableEffect(controller) {
        onDispose {
            controller.close()
            if (isExternalTempCopy) ExternalIntentResolver.purgeTemporaryCopy(archiveFile)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                controller.onReturnedFromExternalApp()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val state by controller.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    // Keep screen awake during active extraction or large preview unpacking
    KeepScreenOn(enabled = state.extractionProgress != null || state.previewProgress != null)

    var selectedFileIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var selectedFolderPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var exportRequest by remember { mutableStateOf<ExtractionSelection?>(null) }
    var showFolderPickerFor by remember { mutableStateOf<ExtractionSelection?>(null) }

    val selectionCount = selectedFileIndices.size + selectedFolderPaths.size
    val selectionMode = selectionCount > 0

    val rows = remember(state.entries, state.currentFolder) {
        ArchiveTreeHelper.buildRows(state.entries, state.currentFolder)
    }
    val crumbs = remember(archiveFile.name, state.currentFolder) {
        ArchiveTreeHelper.breadcrumbs(archiveFile.name, state.currentFolder)
    }

    LaunchedEffect(state.snackbarRevision) {
        val msg = state.snackbarMessage
        val extractedDir = state.lastExtractedDir
        if (state.snackbarRevision > 0 && !msg.isNullOrBlank()) {
            val res = snackbarHostState.showSnackbar(
                message = msg,
                actionLabel = if (extractedDir != null) "Open" else null,
                duration = if (extractedDir != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (res == SnackbarResult.ActionPerformed && extractedDir != null) {
                onOpenBrowser(extractedDir)
            }
        }
    }

    LaunchedEffect(state.nestedArchiveToOpen) {
        val nested = state.nestedArchiveToOpen
        if (nested != null) {
            controller.consumeNestedArchive()
            onOpenNestedArchive(nested)
        }
    }

    LaunchedEffect(state.deletedArchiveMessage) {
        val msg = state.deletedArchiveMessage
        if (msg != null) onArchiveDeleted(msg)
    }

    fun clearSelection() {
        selectedFileIndices = emptySet()
        selectedFolderPaths = emptySet()
    }

    fun toggleRowSelection(row: ViewerRow) {
        when (row) {
            is ViewerRow.FileRow -> {
                val id = row.entry.index
                selectedFileIndices = if (id in selectedFileIndices) selectedFileIndices - id else selectedFileIndices + id
            }
            is ViewerRow.FolderRow -> {
                val p = row.fullPath
                selectedFolderPaths = if (p in selectedFolderPaths) selectedFolderPaths - p else selectedFolderPaths + p
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = { Text("$selectionCount selected") },
                    navigationIcon = {
                        IconButton(onClick = { clearSelection() }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear selection")
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            selectedFileIndices = rows.filterIsInstance<ViewerRow.FileRow>().mapTo(HashSet()) { it.entry.index }
                            selectedFolderPaths = rows.filterIsInstance<ViewerRow.FolderRow>().mapTo(HashSet()) { it.fullPath }
                        }) {
                            Icon(Icons.Outlined.SelectAll, contentDescription = "Select all in folder")
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(archiveFile.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val subtitle = buildString {
                                if (state.formatName.isNotEmpty()) append("${state.formatName} • ")
                                append("${state.entries.size} items • ${FormatUtils.formatBytes(archiveFile.length())}")
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                val parent = ArchiveTreeHelper.parentFolderOf(state.currentFolder)
                                if (parent != null) controller.navigateToFolder(parent) else onBack()
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (launchedFromExternalApp) {
                            IconButton(onClick = { onOpenBrowser(archiveFile.parentFile?.takeIf { !isExternalTempCopy }) }) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = "Browse Storage")
                            }
                        }
                        if (state.hasEncryptedContent && state.activePassword == null && !state.isSolvingVault) {
                            IconButton(onClick = { controller.openPasswordDialog() }) {
                                Icon(Icons.Outlined.Lock, contentDescription = "Unlock archive")
                            }
                        }
                        IconButton(onClick = onOpenVault) {
                            Icon(Icons.Outlined.Key, contentDescription = "Password Vault")
                        }
                        if (!isExternalTempCopy) {
                            IconButton(onClick = { controller.requestDeleteArchive() }) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete Archive",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (!state.isLoading && state.entries.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = {
                        exportRequest = if (selectionMode) {
                            val idx = ExtractionTargetHelper.indicesForSelection(
                                state.entries, selectedFileIndices, selectedFolderPaths
                            )
                            ExtractionSelection("Extract $selectionCount selected items", idx)
                        } else {
                            ExtractionSelection("Extract all (${state.entries.size} items)", null)
                        }
                    },
                    icon = { Icon(Icons.Outlined.Unarchive, contentDescription = null) },
                    text = { Text(if (selectionMode) "Extract ($selectionCount)" else "Extract") }
                )
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.activePassword != null) {
                ActivePasswordBar(password = state.activePassword!!)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (state.isSolvingVault) {
                VaultSolvingBanner(
                    checked = state.vaultChecked,
                    total = state.vaultTotal,
                    onStop = { controller.cancelActiveOperation() }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (crumbs.size > 1) {
                ArchiveBreadcrumbs(crumbs = crumbs, onNavigate = {
                    clearSelection()
                    controller.navigateToFolder(it)
                })
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.errorMessage != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(state.errorMessage!!, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                }
                state.entries.isEmpty() && state.headerEncrypted && state.activePassword == null && !state.isSolvingVault -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(40.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        Text("This archive is password-protected", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { controller.openPasswordDialog() }) { Text("Enter Password") }
                    }
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(rows, key = { row ->
                        when (row) {
                            is ViewerRow.FolderRow -> "dir:${row.fullPath}"
                            is ViewerRow.FileRow -> "file:${row.entry.index}"
                        }
                    }) { row ->
                        val isSelected = when (row) {
                            is ViewerRow.FileRow -> row.entry.index in selectedFileIndices
                            is ViewerRow.FolderRow -> row.fullPath in selectedFolderPaths
                        }
                        ArchiveEntryRow(
                            row = row,
                            selectionMode = selectionMode,
                            isSelected = isSelected,
                            onClick = {
                                if (selectionMode) {
                                    toggleRowSelection(row)
                                } else when (row) {
                                    is ViewerRow.FolderRow -> controller.navigateToFolder(row.fullPath)
                                    is ViewerRow.FileRow -> controller.openEntryPreview(row.entry, forceChooser = false)
                                }
                            },
                            onLongClick = { toggleRowSelection(row) },
                            onExtractThis = {
                                exportRequest = when (row) {
                                    is ViewerRow.FileRow -> ExtractionSelection("Extract \"${row.displayName}\"", intArrayOf(row.entry.index))
                                    is ViewerRow.FolderRow -> ExtractionSelection(
                                        "Extract folder \"${row.displayName}\"",
                                        ExtractionTargetHelper.indicesForFolder(state.entries, row.fullPath)
                                    )
                                }
                            },
                            onOpenDirect = {
                                if (row is ViewerRow.FileRow) controller.openEntryPreview(row.entry, forceChooser = false)
                            },
                            onOpenWithChooser = {
                                if (row is ViewerRow.FileRow) controller.openEntryPreview(row.entry, forceChooser = true)
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 64.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                        )
                    }
                }
            }
        }
    }

    exportRequest?.let { req ->
        val allowAdjacent = !isExternalTempCopy && archiveFile.parentFile?.canWrite() == true
        ExportDestinationSheet(
            archiveFile = archiveFile,
            scopeLabel = req.label,
            lastExportDir = app.preferences.getLastExportDir(),
            allowAdjacentExport = allowAdjacent,
            onExtractHere = { dir ->
                exportRequest = null
                clearSelection()
                controller.startExtraction(dir, req.indices, rememberBaseDir = null)
            },
            onExtractToNamedFolder = { dir ->
                exportRequest = null
                clearSelection()
                controller.startExtraction(dir, req.indices, rememberBaseDir = null)
            },
            onChooseFolderInStorage = {
                exportRequest = null
                showFolderPickerFor = req
            },
            onDismiss = { exportRequest = null }
        )
    }

    showFolderPickerFor?.let { req ->
        val cleanName = remember(archiveFile) { ExtractionTargetHelper.cleanFolderName(archiveFile) }
        FolderPickerDialog(
            initialDirPath = app.preferences.getLastExportDir(),
            suggestedSubfolderName = cleanName,
            onConfirm = { chosenBaseDir, createNamedSubfolder ->
                showFolderPickerFor = null
                clearSelection()
                val finalDir = if (createNamedSubfolder) File(chosenBaseDir, cleanName) else chosenBaseDir
                controller.startExtraction(finalDir, req.indices, rememberBaseDir = chosenBaseDir)
            },
            onDismiss = { showFolderPickerFor = null }
        )
    }

    state.extractionProgress?.let { progress ->
        ExtractionProgressDialog(progress = progress, onCancel = { controller.cancelActiveOperation() })
    }

    state.previewProgress?.let { progress ->
        PreviewProgressDialog(progress = progress, onCancel = { controller.cancelActiveOperation() })
    }

    state.deletePlan?.let { plan ->
        DeleteArchiveDialog(
            plan = plan,
            isDeleting = state.isDeletingArchive,
            onConfirmDelete = { controller.confirmDeleteArchive() },
            onDismiss = { controller.dismissDeleteDialog() }
        )
    }

    if (state.showPasswordDialog) {
        PasswordPromptDialog(
            archiveName = archiveFile.name,
            vaultSummary = state.passwordDialogSummary,
            errorMessage = state.passwordDialogError,
            errorRevision = state.passwordErrorRevision,
            isVerifying = state.isVerifyingManual,
            onSubmit = { pwd, save -> controller.submitManualPassword(pwd, save) },
            onDismiss = { controller.dismissPasswordDialog() }
        )
    }
}
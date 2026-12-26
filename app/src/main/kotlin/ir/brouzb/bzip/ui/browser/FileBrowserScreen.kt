package ir.brouzb.bzip.ui.browser

import android.os.Environment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.brouzb.bzip.BzipApplication
import ir.brouzb.bzip.engine.ArchiveResult
import ir.brouzb.bzip.engine.MultiPartDetector
import ir.brouzb.bzip.engine.NativeCancelToken
import ir.brouzb.bzip.ui.common.FormatUtils
import ir.brouzb.bzip.ui.common.KeepScreenOn
import ir.brouzb.bzip.ui.compress.CompressHelper
import ir.brouzb.bzip.ui.compress.CompressProgressDialog
import ir.brouzb.bzip.ui.compress.CompressProgressState
import ir.brouzb.bzip.ui.compress.CreateArchiveDialog
import ir.brouzb.bzip.ui.compress.CreateArchiveRequest
import ir.brouzb.bzip.ui.dialogs.DefaultOpenerDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class BrowserSortMode(val label: String) {
    NEWEST("Newest first"),
    NAME("Name (A-Z)"),
    SIZE("Largest first")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen(
    app: BzipApplication,
    currentDir: File,
    hasStorageAccess: Boolean,
    isDark: Boolean,
    externalRefreshTick: Int,
    statusNotice: String?,
    onConsumeStatusNotice: () -> Unit,
    onNavigateDir: (File) -> Unit,
    onOpenArchive: (File) -> Unit,
    onOpenVault: () -> Unit,
    onOpenAbout: () -> Unit,
    onToggleTheme: () -> Unit,
    onRequestStorage: () -> Unit
) {
    val storageRoot = remember { Environment.getExternalStorageDirectory() }
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()

    var refreshTick by remember { mutableIntStateOf(0) }
    var rawEntries by remember { mutableStateOf<List<File>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    var sortMode by remember { mutableStateOf(BrowserSortMode.NEWEST) }
    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var showDefaultOpenerDialog by remember { mutableStateOf(false) }

    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var compressTargets by remember { mutableStateOf<List<File>?>(null) }
    var compressProgress by remember { mutableStateOf<CompressProgressState?>(null) }
    var activeCompressToken by remember { mutableStateOf<NativeCancelToken?>(null) }

    KeepScreenOn(enabled = compressProgress != null)

    val selectionMode = selectedPaths.isNotEmpty()

    LaunchedEffect(statusNotice) {
        if (!statusNotice.isNullOrBlank()) {
            snackbarHostState.showSnackbar(statusNotice)
            onConsumeStatusNotice()
        }
    }

    LaunchedEffect(currentDir.absolutePath, hasStorageAccess, refreshTick, externalRefreshTick) {
        selectedPaths = emptySet()
        searchQuery = ""
        searchActive = false
        if (!hasStorageAccess) {
            rawEntries = emptyList()
            return@LaunchedEffect
        }
        loading = true
        rawEntries = withContext(Dispatchers.IO) {
            currentDir.listFiles()?.filter { !it.name.startsWith(".") } ?: emptyList()
        }
        loading = false
    }

    val displayedEntries = remember(rawEntries, sortMode, searchQuery) {
        val filtered = if (searchQuery.isBlank()) rawEntries
        else rawEntries.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }

        val comparator = when (sortMode) {
            BrowserSortMode.NEWEST -> compareByDescending<File> { it.isDirectory }
                .thenByDescending { !it.isDirectory && MultiPartDetector.isKnownArchiveExtension(it.name) }
                .thenByDescending { it.lastModified() }
                .thenBy { it.name.lowercase() }
            BrowserSortMode.NAME -> compareByDescending<File> { it.isDirectory }
                .thenByDescending { !it.isDirectory && MultiPartDetector.isKnownArchiveExtension(it.name) }
                .thenBy { it.name.lowercase() }
            BrowserSortMode.SIZE -> compareByDescending<File> { it.isDirectory }
                .thenByDescending { if (it.isDirectory) 0L else it.length() }
                .thenBy { it.name.lowercase() }
        }
        filtered.sortedWith(comparator)
    }

    fun runCompression(targets: List<File>, request: CreateArchiveRequest) {
        val outputFile = CompressHelper.resolveOutputFile(currentDir, request.baseName, request.format)
        compressProgress = CompressProgressState(outputFile.name)

        uiScope.launch {
            val result = withContext(Dispatchers.IO) {
                val items = CompressHelper.collectSourceItems(targets, excludeOutputFile = outputFile)
                val totalBytes = items.sumOf { if (it.diskFile.isFile) it.diskFile.length() else 0L }
                withContext(Dispatchers.Main) {
                    compressProgress = CompressProgressState(outputFile.name, 0L, totalBytes)
                }
                val token = app.engine.createCancelToken()
                activeCompressToken = token
                try {
                    app.engine.createArchive(
                        outputFile = outputFile,
                        format = request.format,
                        items = items,
                        password = request.password.ifEmpty { null },
                        cancelToken = token,
                        onProgress = { done, total ->
                            uiScope.launch {
                                compressProgress = compressProgress?.copy(
                                    completedBytes = done,
                                    totalBytes = if (total > 0L) total else totalBytes
                                )
                            }
                        }
                    )
                } finally {
                    activeCompressToken = null
                    token.close()
                }
            }

            compressProgress = null
            selectedPaths = emptySet()
            when (result) {
                is ArchiveResult.Success -> {
                    if (request.password.isNotEmpty() && request.savePasswordToVault) {
                        withContext(Dispatchers.IO) { app.vaultRepository.recordSuccess(request.password) }
                    }
                    refreshTick++
                    snackbarHostState.showSnackbar("Created ${outputFile.name} (${FormatUtils.formatBytes(outputFile.length())})")
                }
                ArchiveResult.Cancelled -> snackbarHostState.showSnackbar("Compression cancelled")
                is ArchiveResult.Error -> snackbarHostState.showSnackbar("Compress error: ${result.message}")
                else -> snackbarHostState.showSnackbar("Compression failed")
            }
        }
    }

    val quickFolders = remember(storageRoot) {
        listOf(
            "Storage" to storageRoot,
            "Download" to File(storageRoot, Environment.DIRECTORY_DOWNLOADS),
            "Documents" to File(storageRoot, Environment.DIRECTORY_DOCUMENTS),
            "DCIM" to File(storageRoot, Environment.DIRECTORY_DCIM)
        ).filter { it.second.exists() }
    }

    val canGoUp = currentDir.absolutePath != storageRoot.absolutePath && currentDir.parentFile != null

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = { Text("${selectedPaths.size} selected") },
                    navigationIcon = {
                        IconButton(onClick = { selectedPaths = emptySet() }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear selection")
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            selectedPaths = displayedEntries.mapTo(HashSet()) { it.absolutePath }
                        }) {
                            Icon(Icons.Outlined.SelectAll, contentDescription = "Select all")
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text("bzip", maxLines = 1)
                            Text(
                                text = currentDir.absolutePath.removePrefix(storageRoot.absolutePath)
                                    .ifEmpty { "/Internal Storage" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        if (canGoUp) {
                            IconButton(onClick = { currentDir.parentFile?.let(onNavigateDir) }) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Up")
                            }
                        }
                    },
                    actions = {
                        if (hasStorageAccess) {
                            IconButton(onClick = {
                                searchActive = !searchActive
                                if (!searchActive) searchQuery = ""
                            }) {
                                Icon(
                                    imageVector = if (searchActive) Icons.Outlined.Close else Icons.Outlined.Search,
                                    contentDescription = "Search"
                                )
                            }
                            Box {
                                IconButton(onClick = { sortMenuExpanded = true }) {
                                    Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Sort")
                                }
                                DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
                                    BrowserSortMode.entries.forEach { mode ->
                                        DropdownMenuItem(
                                            text = {
                                                val prefix = if (mode == sortMode) "✓ " else "   "
                                                Text("$prefix${mode.label}")
                                            },
                                            onClick = {
                                                sortMode = mode
                                                sortMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        IconButton(onClick = onOpenVault) {
                            Icon(Icons.Outlined.Key, contentDescription = "Password Vault")
                        }
                        IconButton(onClick = onToggleTheme) {
                            Icon(
                                imageVector = if (isDark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                contentDescription = "Toggle theme"
                            )
                        }
                        Box {
                            IconButton(onClick = { overflowExpanded = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "More")
                            }
                            DropdownMenu(expanded = overflowExpanded, onDismissRequest = { overflowExpanded = false }) {
                                DropdownMenuItem(
                                    text = { Text("Refresh") },
                                    onClick = {
                                        overflowExpanded = false
                                        refreshTick++
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Set as default opener") },
                                    onClick = {
                                        overflowExpanded = false
                                        showDefaultOpenerDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("About & Licenses") },
                                    onClick = {
                                        overflowExpanded = false
                                        onOpenAbout()
                                    }
                                )
                            }
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (selectionMode) {
                ExtendedFloatingActionButton(
                    onClick = {
                        val picked = displayedEntries.filter { it.absolutePath in selectedPaths }
                        if (picked.isNotEmpty()) compressTargets = picked
                    },
                    icon = { Icon(Icons.Outlined.Archive, contentDescription = null) },
                    text = { Text("Compress (${selectedPaths.size})") }
                )
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (!hasStorageAccess) {
                StoragePermissionCard(onRequestStorage = onRequestStorage)
            } else {
                if (searchActive) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Filter files in this folder…") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickFolders.forEach { (label, dir) ->
                        FilterChip(
                            selected = currentDir.absolutePath == dir.absolutePath,
                            onClick = { onNavigateDir(dir) },
                            label = { Text(label) }
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                if (!loading && displayedEntries.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (searchQuery.isNotBlank()) "No matching files" else "This folder is empty",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        items(displayedEntries, key = { it.absolutePath }) { file ->
                            val isSelected = file.absolutePath in selectedPaths
                            FileBrowserRow(
                                file = file,
                                selectionMode = selectionMode,
                                isSelected = isSelected,
                                onClick = {
                                    if (selectionMode) {
                                        selectedPaths = if (isSelected) selectedPaths - file.absolutePath
                                        else selectedPaths + file.absolutePath
                                    } else if (file.isDirectory) {
                                        onNavigateDir(file)
                                    } else if (MultiPartDetector.isKnownArchiveExtension(file.name)) {
                                        onOpenArchive(file)
                                    }
                                },
                                onLongClick = {
                                    selectedPaths = if (isSelected) selectedPaths - file.absolutePath
                                    else selectedPaths + file.absolutePath
                                },
                                onCompressSingle = { compressTargets = listOf(file) }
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
    }

    compressTargets?.let { targets ->
        val suggested = remember(targets, currentDir) { CompressHelper.suggestBaseName(targets, currentDir) }
        CreateArchiveDialog(
            itemCount = targets.size,
            suggestedBaseName = suggested,
            onConfirm = { req ->
                compressTargets = null
                runCompression(targets, req)
            },
            onDismiss = { compressTargets = null }
        )
    }

    compressProgress?.let { prog ->
        CompressProgressDialog(progress = prog, onCancel = { activeCompressToken?.cancel() })
    }

    if (showDefaultOpenerDialog) {
        DefaultOpenerDialog(onDismiss = { showDefaultOpenerDialog = false })
    }
}

@Composable
private fun StoragePermissionCard(onRequestStorage: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(20.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Storage Access Required", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Grant All Files Access so bzip can open multi-part archives (.part1.rar / .001), extract next to original files, compress files, and permanently delete archives.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRequestStorage) { Text("Grant Access") }
        }
    }
}
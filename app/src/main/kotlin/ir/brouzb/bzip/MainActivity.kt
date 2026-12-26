package ir.brouzb.bzip

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ir.brouzb.bzip.intent.ExternalIntentResolver
import ir.brouzb.bzip.ui.about.AboutLicensesScreen
import ir.brouzb.bzip.ui.browser.FileBrowserScreen
import ir.brouzb.bzip.ui.theme.BzipTheme
import ir.brouzb.bzip.ui.vault.PasswordVaultScreen
import ir.brouzb.bzip.ui.viewer.ArchiveViewerScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private sealed interface BzipScreen {
    data object Browser : BzipScreen
    data class Viewer(
        val file: File,
        val isExternalTempCopy: Boolean = false,
        val launchedFromExternalApp: Boolean = false
    ) : BzipScreen
    data object Vault : BzipScreen
    data object About : BzipScreen
}

class MainActivity : ComponentActivity() {

    private var storagePermissionRefresh: (() -> Unit)? = null
    private var incomingUriState by mutableStateOf<Uri?>(null)
    private var incomingUriTick by mutableIntStateOf(0)

    private val legacyStorageLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        storagePermissionRefresh?.invoke()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ExternalIntentResolver.extractArchiveUri(intent)?.let { uri ->
            incomingUriState = uri
            incomingUriTick++
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        ExternalIntentResolver.extractArchiveUri(intent)?.let { uri ->
            incomingUriState = uri
            incomingUriTick++
        }

        val app = application as BzipApplication
        val storageRoot = Environment.getExternalStorageDirectory()
        val startDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            .takeIf { it.exists() } ?: storageRoot

        setContent {
            val systemDark = isSystemInDarkTheme()
            var darkOverride by remember { mutableStateOf(app.preferences.getDarkThemeOverride()) }
            val isDark = darkOverride ?: systemDark

            var hasStorage by remember { mutableStateOf(hasStorageAccess()) }
            var currentDir by remember { mutableStateOf(startDir) }
            var browserRefreshTick by remember { mutableIntStateOf(0) }
            var browserNotice by remember { mutableStateOf<String?>(null) }
            var resolvingExternal by remember { mutableStateOf(false) }
            val backStack = remember { mutableStateListOf<BzipScreen>(BzipScreen.Browser) }

            storagePermissionRefresh = { hasStorage = hasStorageAccess() }

            LaunchedEffect(incomingUriTick) {
                val uri = incomingUriState ?: return@LaunchedEffect
                incomingUriState = null
                resolvingExternal = true
                val resolved = withContext(Dispatchers.IO) {
                    ExternalIntentResolver.resolveToReadableFile(this@MainActivity, uri)
                }
                resolvingExternal = false
                if (resolved != null) {
                    backStack.add(
                        BzipScreen.Viewer(
                            file = resolved.file,
                            isExternalTempCopy = resolved.isTemporaryCopy,
                            launchedFromExternalApp = true
                        )
                    )
                } else {
                    browserNotice = "Could not open shared archive"
                }
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        hasStorage = hasStorageAccess()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            fun navigateBackFromViewer(viewer: BzipScreen.Viewer) {
                if (viewer.launchedFromExternalApp && backStack.size == 2 && backStack.first() is BzipScreen.Browser) {
                    finish()
                } else if (backStack.size > 1) {
                    backStack.removeAt(backStack.lastIndex)
                }
            }

            val topScreen = backStack.last()
            BackHandler(enabled = backStack.size > 1 || (topScreen is BzipScreen.Browser && currentDir.absolutePath != storageRoot.absolutePath)) {
                when {
                    topScreen is BzipScreen.Viewer -> navigateBackFromViewer(topScreen)
                    backStack.size > 1 -> backStack.removeAt(backStack.lastIndex)
                    currentDir.absolutePath != storageRoot.absolutePath -> currentDir.parentFile?.let { currentDir = it }
                }
            }

            BzipTheme(darkTheme = isDark) {
                if (resolvingExternal) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                } else {
                    when (topScreen) {
                        is BzipScreen.Browser -> FileBrowserScreen(
                            app = app,
                            currentDir = currentDir,
                            hasStorageAccess = hasStorage,
                            isDark = isDark,
                            externalRefreshTick = browserRefreshTick,
                            statusNotice = browserNotice,
                            onConsumeStatusNotice = { browserNotice = null },
                            onNavigateDir = { currentDir = it },
                            onOpenArchive = { file -> backStack.add(BzipScreen.Viewer(file)) },
                            onOpenVault = { backStack.add(BzipScreen.Vault) },
                            onOpenAbout = { backStack.add(BzipScreen.About) },
                            onToggleTheme = {
                                val next = !isDark
                                darkOverride = next
                                app.preferences.setDarkTheme(next)
                            },
                            onRequestStorage = { requestStorageAccess() }
                        )
                        is BzipScreen.Viewer -> ArchiveViewerScreen(
                            archiveFile = topScreen.file,
                            isExternalTempCopy = topScreen.isExternalTempCopy,
                            launchedFromExternalApp = topScreen.launchedFromExternalApp,
                            app = app,
                            onBack = { navigateBackFromViewer(topScreen) },
                            onOpenBrowser = { targetDir ->
                                if (targetDir != null && targetDir.isDirectory) currentDir = targetDir
                                browserRefreshTick++
                                backStack.clear()
                                backStack.add(BzipScreen.Browser)
                            },
                            onOpenNestedArchive = { nestedFile ->
                                backStack.add(
                                    BzipScreen.Viewer(
                                        file = nestedFile,
                                        isExternalTempCopy = true,
                                        launchedFromExternalApp = false
                                    )
                                )
                            },
                            onArchiveDeleted = { msg ->
                                if (topScreen.launchedFromExternalApp && backStack.size == 2) {
                                    finish()
                                } else {
                                    if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                                    browserRefreshTick++
                                    browserNotice = msg
                                }
                            },
                            onOpenVault = { backStack.add(BzipScreen.Vault) }
                        )
                        is BzipScreen.Vault -> PasswordVaultScreen(
                            app = app,
                            onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
                        )
                        is BzipScreen.About -> AboutLicensesScreen(
                            app = app,
                            onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
                        )
                    }
                }
            }
        }
    }

    private fun hasStorageAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } else {
            legacyStorageLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            )
        }
    }
}
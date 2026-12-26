package ir.brouzb.bzip.ui.about

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.brouzb.bzip.BuildConfig
import ir.brouzb.bzip.BzipApplication
import ir.brouzb.bzip.intent.ExternalIntentResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class LicenseNotice(
    val title: String,
    val license: String,
    val summary: String
)

private val openSourceNotices = listOf(
    LicenseNotice(
        title = "bzip for Android",
        license = "MIT License",
        summary = "Copyright (c) Behrouz Rouzbehani (brouzb). Minimalist, 100% offline archive manager with zero telemetry and zero ads."
    ),
    LicenseNotice(
        title = "7-Zip Core (26.06)",
        license = "GNU LGPL v2.1+ & BSD 3-Clause",
        summary = "Copyright (C) 1999-2026 Igor Pavlov. Dynamically linked via libbzip_core.so for ZIP, 7z, TAR, GZ, BZ2, XZ, ZST, and Split archive support."
    ),
    LicenseNotice(
        title = "unRAR Decoder (included in 7-Zip)",
        license = "unRAR License",
        summary = "Used strictly for decompressing RAR and RAR5 archives (including multi-volume sets). RAR compression is neither implemented nor recreated."
    ),
    LicenseNotice(
        title = "AndroidX, Jetpack Compose & Kotlin",
        license = "Apache License 2.0",
        summary = "Copyright (C) The Android Open Source Project & JetBrains s.r.o."
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutLicensesScreen(
    app: BzipApplication,
    onBack: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val engineBanner = remember {
        runCatching { app.engine.getEngineBanner() }.getOrDefault("7-Zip 26.06 Native")
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("About & Licenses") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "bzip v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "100% Offline • No Internet Permission • Zero Telemetry",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = engineBanner,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        app.previewCacheManager.purgeAllPreviewCache()
                                        ExternalIntentResolver.purgeAllIncomingCache(app)
                                    }
                                    snackbarHostState.showSnackbar("All temporary cache cleared")
                                }
                            }
                        ) {
                            Icon(Icons.Outlined.CleaningServices, contentDescription = null)
                            Spacer(Modifier.padding(horizontal = 4.dp))
                            Text("Clear temporary cache")
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Open Source Licenses",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            items(openSourceNotices, key = { it.title }) { item ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = item.license,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = item.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(
                    modifier = Modifier.padding(top = 10.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                )
            }
        }
    }
}
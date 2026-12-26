package ir.brouzb.bzip.intent

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class ResolvedArchiveInput(
    val file: File,
    val isTemporaryCopy: Boolean
)

object ExternalIntentResolver {

    const val INCOMING_CACHE_DIR = "bzip_incoming"

    fun extractArchiveUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
    }

    fun resolveToReadableFile(context: Context, uri: Uri): ResolvedArchiveInput? {
        // 1. Direct file:// URI
        if ("file".equals(uri.scheme, ignoreCase = true)) {
            val path = uri.path ?: return null
            val f = File(path)
            if (f.isFile && f.canRead()) {
                return ResolvedArchiveInput(file = f, isTemporaryCopy = false)
            }
        }

        // 2. Map Samsung My Files, DocumentsProvider & MediaStore URIs directly to real POSIX path
        tryResolveRealStorageFile(context, uri)?.let { realFile ->
            if (realFile.isFile && realFile.canRead()) {
                return ResolvedArchiveInput(file = realFile, isTemporaryCopy = false)
            }
        }

        // 3. Fallback for sandboxed providers (Telegram, WhatsApp, Gmail): stage in auto-cleaned cache
        val displayName = queryDisplayName(context, uri)
            ?.replace(Regex("""[\\/:*?"<>|]"""), "_")
            ?.take(140)
            ?.ifBlank { null }
            ?: "shared_archive.zip"

        val hash = sha256Prefix("${uri}|${System.currentTimeMillis()}")
        val dir = File(File(context.cacheDir, INCOMING_CACHE_DIR), hash).apply { mkdirs() }
        val stagedFile = File(dir, displayName)

        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(stagedFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: return null
            if (stagedFile.length() <= 0L) {
                dir.deleteRecursively()
                return null
            }
            ResolvedArchiveInput(file = stagedFile, isTemporaryCopy = true)
        }.onFailure {
            runCatching { dir.deleteRecursively() }
        }.getOrNull()
    }

    fun purgeAllIncomingCache(context: Context) {
        val dir = File(context.cacheDir, INCOMING_CACHE_DIR)
        if (dir.exists()) runCatching { dir.deleteRecursively() }
    }

    fun purgeTemporaryCopy(file: File) {
        runCatching {
            val parent = file.parentFile
            if (parent != null && parent.parentFile?.name == INCOMING_CACHE_DIR) {
                parent.deleteRecursively()
            } else {
                file.delete()
            }
        }
    }

    private fun tryResolveRealStorageFile(context: Context, uri: Uri): File? {
        val externalRoot = Environment.getExternalStorageDirectory()
        val authority = uri.authority.orEmpty()

        if (authority == "com.android.externalstorage.documents") {
            val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
            if (docId != null) {
                val parts = docId.split(":", limit = 2)
                if (parts.size == 2 && parts[0].equals("primary", ignoreCase = true)) {
                    val f = File(externalRoot, parts[1])
                    if (f.isFile) return f
                }
            }
        }

        val rawPath = uri.path.orEmpty()
        val directStorageIdx = rawPath.indexOf("/storage/emulated/")
        if (directStorageIdx >= 0) {
            val f = File(rawPath.substring(directStorageIdx))
            if (f.isFile) return f
        }

        val knownPrefixes = listOf(
            "/device_storage/",
            "/external_files/",
            "/external_storage_root/",
            "/external/",
            "/primary/"
        )
        for (prefix in knownPrefixes) {
            if (rawPath.startsWith(prefix)) {
                val f = File(externalRoot, rawPath.removePrefix(prefix))
                if (f.isFile) return f
            }
        }
        if (rawPath.startsWith("/root/")) {
            val f = File(rawPath.removePrefix("/root"))
            if (f.isFile) return f
        }

        // MediaStore / provider _data column fallback
        @Suppress("DEPRECATION")
        val dataCol = MediaStore.MediaColumns.DATA
        runCatching {
            context.contentResolver.query(uri, arrayOf(dataCol), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(dataCol)
                    if (idx >= 0) {
                        val p = c.getString(idx)
                        if (!p.isNullOrBlank()) {
                            val f = File(p)
                            if (f.isFile) return f
                        }
                    }
                }
            }
        }

        return null
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun sha256Prefix(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }
}
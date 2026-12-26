package ir.brouzb.bzip.cache

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest

sealed interface ExternalOpenOutcome {
    data object Launched : ExternalOpenOutcome
    data class Failed(val message: String) : ExternalOpenOutcome
}

class PreviewCacheManager(private val context: Context) {

    private val previewRoot: File
        get() = File(context.cacheDir, PREVIEW_ROOT_NAME)

    fun archiveCacheDir(archiveFile: File): File {
        val key = sha256Prefix("${archiveFile.absolutePath}|${archiveFile.length()}|${archiveFile.lastModified()}")
        return File(previewRoot, key)
    }

    fun prepareSinglePreviewTarget(archiveFile: File, entryPath: String): File {
        val dir = archiveCacheDir(archiveFile)
        // Keep only the single active preview file to minimize flash usage
        if (dir.exists()) {
            runCatching { dir.deleteRecursively() }
        }
        dir.mkdirs()

        val rawName = entryPath.replace('\\', '/').substringAfterLast('/').ifBlank { "preview_file" }
        val safeName = rawName.replace(Regex("""[\\/:*?"<>|#%?]"""), "_").take(140)
        return File(dir, safeName)
    }

    fun launchExternalFile(file: File, forceChooser: Boolean): ExternalOpenOutcome {
        if (!file.isFile) return ExternalOpenOutcome.Failed("Preview file not found")

        val authority = "${context.packageName}.fileprovider"
        val uri = runCatching {
            FileProvider.getUriForFile(context, authority, file)
        }.getOrElse {
            return ExternalOpenOutcome.Failed("Could not share preview file: ${it.message}")
        }

        val specificMime = MimeTypeResolver.resolve(file)
        val broadMime = MimeTypeResolver.broadFallbackMime(specificMime)
        val mimeAttempts = listOf(specificMime, broadMime, "*/*").distinct()

        CacheCleanupJobService.scheduleOrphanSweep(context)

        for (mime in mimeAttempts) {
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                clipData = ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launchIntent = if (forceChooser) {
                Intent.createChooser(viewIntent, "Open ${file.name} with").apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                viewIntent
            }

            try {
                context.startActivity(launchIntent)
                return ExternalOpenOutcome.Launched
            } catch (_: ActivityNotFoundException) {
                // Retry with broader MIME type
            } catch (sec: SecurityException) {
                return ExternalOpenOutcome.Failed("Permission error opening file: ${sec.message}")
            } catch (e: Exception) {
                return ExternalOpenOutcome.Failed("Failed to open file: ${e.message}")
            }
        }

        return ExternalOpenOutcome.Failed("No app found to open ${file.name}")
    }

    fun purgeArchiveCache(archiveFile: File): Boolean {
        val dir = archiveCacheDir(archiveFile)
        val ok = if (dir.exists()) runCatching { dir.deleteRecursively() }.getOrDefault(false) else true
        cleanupEmptyRootAndWorker()
        return ok
    }

    fun purgeAllPreviewCache(): Boolean {
        val root = previewRoot
        val ok = if (root.exists()) runCatching { root.deleteRecursively() }.getOrDefault(false) else true
        CacheCleanupJobService.cancelScheduledSweep(context)
        return ok
    }

    fun activeArchiveCacheBytes(archiveFile: File): Long {
        val dir = archiveCacheDir(archiveFile)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun cleanupEmptyRootAndWorker() {
        val root = previewRoot
        val remaining = root.listFiles()
        if (remaining == null || remaining.isEmpty()) {
            runCatching { root.deleteRecursively() }
            CacheCleanupJobService.cancelScheduledSweep(context)
        }
    }

    companion object {
        const val PREVIEW_ROOT_NAME = "bzip_preview"

        internal fun sha256Prefix(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
            return digest.take(8).joinToString("") { "%02x".format(it) }
        }
    }
}
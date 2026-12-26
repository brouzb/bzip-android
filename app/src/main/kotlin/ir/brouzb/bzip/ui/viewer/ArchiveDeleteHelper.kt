package ir.brouzb.bzip.ui.viewer

import ir.brouzb.bzip.cache.PreviewCacheManager
import ir.brouzb.bzip.engine.MultiPartDetector
import java.io.File

data class DeleteArchivePlan(
    val primaryArchive: File,
    val parts: List<File>,
    val totalBytes: Long,
    val cacheBytes: Long
)

data class DeleteArchiveOutcome(
    val allDeleted: Boolean,
    val deletedCount: Int,
    val failedNames: List<String>
)

object ArchiveDeleteHelper {

    fun buildPlan(archiveFile: File, cacheManager: PreviewCacheManager): DeleteArchivePlan {
        val parts = MultiPartDetector.findArchiveParts(archiveFile)
        val totalBytes = parts.sumOf { if (it.isFile) it.length() else 0L }
        val cacheBytes = cacheManager.activeArchiveCacheBytes(archiveFile)
        return DeleteArchivePlan(
            primaryArchive = archiveFile,
            parts = parts,
            totalBytes = totalBytes,
            cacheBytes = cacheBytes
        )
    }

    fun executePermanentDelete(
        plan: DeleteArchivePlan,
        cacheManager: PreviewCacheManager
    ): DeleteArchiveOutcome {
        // Always purge isolated preview cache first
        cacheManager.purgeArchiveCache(plan.primaryArchive)

        var deletedCount = 0
        val failed = mutableListOf<String>()

        for (part in plan.parts) {
            if (!part.exists()) continue
            var ok = part.delete()
            if (!ok) {
                runCatching { Thread.sleep(120L) }
                ok = !part.exists() || part.delete()
            }
            if (ok) deletedCount++ else failed.add(part.name)
        }

        return DeleteArchiveOutcome(
            allDeleted = failed.isEmpty(),
            deletedCount = deletedCount,
            failedNames = failed
        )
    }
}
package ir.brouzb.bzip.ui.compress

import ir.brouzb.bzip.engine.ArchiveSourceItem
import ir.brouzb.bzip.engine.OutputArchiveFormat
import java.io.File

object CompressHelper {

    fun resolveSourceParentDir(selectedFiles: List<File>, fallbackDir: File): File {
        val parent = selectedFiles.firstOrNull()?.parentFile
        return if (parent != null && parent.isDirectory) parent else fallbackDir
    }

    fun suggestBaseName(selectedFiles: List<File>, parentDir: File): String {
        val raw = when {
            selectedFiles.size == 1 -> {
                val f = selectedFiles.first()
                if (f.isDirectory) f.name else f.nameWithoutExtension.ifBlank { f.name }
            }
            else -> parentDir.name.ifBlank { "archive" }
        }
        val clean = raw.trim().replace(Regex("""[\\/:*?"<>|]"""), "_").trim('.')
        return clean.ifBlank { "archive" }
    }

    fun resolveOutputFile(parentDir: File, baseNameInput: String, format: OutputArchiveFormat): File {
        val extSuffix = ".${format.extension}"
        val trimmed = baseNameInput.trim().replace(Regex("""[\\/:*?"<>|]"""), "_")
        val stripped = if (trimmed.lowercase().endsWith(extSuffix)) {
            trimmed.substring(0, trimmed.length - extSuffix.length)
        } else trimmed
        val safeBase = stripped.trim('.').ifBlank { "archive" }
        return File(parentDir, "$safeBase$extSuffix")
    }

    fun resolveUniqueOutputFile(parentDir: File, baseNameInput: String, format: OutputArchiveFormat): File {
        val initial = resolveOutputFile(parentDir, baseNameInput, format)
        if (!initial.exists()) return initial
        val extSuffix = ".${format.extension}"
        val stem = initial.name.removeSuffix(extSuffix)
        for (i in 1..999) {
            val candidate = File(parentDir, "$stem ($i)$extSuffix")
            if (!candidate.exists()) return candidate
        }
        return File(parentDir, "${stem}_${System.currentTimeMillis()}$extSuffix")
    }

    fun collectSourceItems(selectedFiles: List<File>, excludeOutputFile: File? = null): List<ArchiveSourceItem> {
        val excludeCanon = excludeOutputFile?.let { runCatching { it.canonicalPath }.getOrNull() }
        val result = mutableListOf<ArchiveSourceItem>()

        fun visit(file: File, relPath: String) {
            val canon = runCatching { file.canonicalPath }.getOrNull()
            if (excludeCanon != null && canon == excludeCanon) return
            if (!file.exists()) return

            result.add(ArchiveSourceItem(diskFile = file, archivePath = relPath))
            if (file.isDirectory) {
                val children = file.listFiles()?.sortedBy { it.name.lowercase() } ?: return
                for (child in children) {
                    visit(child, "$relPath/${child.name}")
                }
            }
        }

        for (root in selectedFiles.sortedBy { it.name.lowercase() }) {
            visit(root, root.name)
        }
        return result
    }
}
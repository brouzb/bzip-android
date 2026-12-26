package ir.brouzb.bzip.ui.extract

import ir.brouzb.bzip.engine.ArchiveEntry
import ir.brouzb.bzip.engine.MultiPartDetector
import java.io.File

data class ExtractionSelection(
    val label: String,
    val indices: IntArray? // null means extract entire archive
)

object ExtractionTargetHelper {

    fun cleanFolderName(archiveFile: File): String {
        val raw = MultiPartDetector.cleanArchiveBaseName(archiveFile.name).trim()
        val safe = raw.replace(Regex("""[\\/:*?"<>|]"""), "_").trim('.')
        return safe.ifBlank { "extracted_archive" }
    }

    fun adjacentDirectory(archiveFile: File): File? = archiveFile.parentFile

    fun namedSiblingDirectory(archiveFile: File): File? {
        val parent = archiveFile.parentFile ?: return null
        return File(parent, cleanFolderName(archiveFile))
    }

    fun indicesForFolder(entries: List<ArchiveEntry>, folderPath: String): IntArray {
        val normalized = folderPath.trim('/')
        if (normalized.isEmpty()) return IntArray(0)
        val prefix = "$normalized/"
        return entries
            .filter { entry ->
                val clean = entry.path.trim('/')
                clean == normalized || clean.startsWith(prefix)
            }
            .map { it.index }
            .distinct()
            .sorted()
            .toIntArray()
    }

    fun indicesForSelection(
        entries: List<ArchiveEntry>,
        selectedFileIndices: Set<Int>,
        selectedFolderPaths: Set<String>
    ): IntArray {
        val result = linkedSetOf<Int>()
        result.addAll(selectedFileIndices)
        for (folder in selectedFolderPaths) {
            indicesForFolder(entries, folder).forEach { result.add(it) }
        }
        return result.sorted().toIntArray()
    }

    fun displayPath(file: File, storageRootPath: String): String {
        val abs = file.absolutePath
        return if (abs == storageRootPath) {
            "/Internal Storage"
        } else if (abs.startsWith(storageRootPath)) {
            abs.removePrefix(storageRootPath)
        } else {
            abs
        }
    }
}
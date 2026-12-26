package ir.brouzb.bzip.engine

import java.io.File

/**
 * Exact Kotlin port of Windows bzip BzipDeleteArchive.cpp multi-volume detection
 * plus clean folder-stem extraction for "Extract to ArchiveName/".
 */
object MultiPartDetector {

    private val knownExtensions = setOf(
        "001", "zip", "7z", "rar", "tar", "gz", "tgz", "xz", "txz",
        "bz2", "tbz2", "zst", "lz4", "cab", "iso", "wim", "arj", "lzh"
    )

    private val compoundTarExtensions = listOf(
        ".tar.gz", ".tar.xz", ".tar.bz2", ".tar.zst", ".tar.lz4"
    )

    fun isKnownArchiveExtension(fileNameOrPath: String): Boolean {
        if (fileNameOrPath.isBlank()) return false
        val dot = fileNameOrPath.lastIndexOf('.')
        if (dot < 0 || dot == fileNameOrPath.lastIndex) return false
        val ext = fileNameOrPath.substring(dot + 1).lowercase()
        return ext in knownExtensions
    }

    fun findArchiveParts(primaryFile: File): List<File> {
        val result = linkedMapOf<String, File>()
        fun addUnique(file: File) {
            result.putIfAbsent(file.absolutePath.lowercase(), file)
        }

        addUnique(primaryFile)
        val parent = primaryFile.parentFile ?: return result.values.toList()
        val siblings = parent.listFiles()?.filter { it.isFile } ?: return result.values.toList()

        val name = primaryFile.name
        val lower = name.lowercase()

        // Case 1: *.partN.rar (e.g., movie.part1.rar, movie.part01.rar)
        val partIdx = lower.lastIndexOf(".part")
        if (partIdx > 0 && lower.endsWith(".rar")) {
            val digits = lower.substring(partIdx + 5, lower.length - 4)
            if (digits.isNotEmpty() && digits.all(Char::isDigit)) {
                val stemLower = lower.substring(0, partIdx)
                siblings.forEach { f ->
                    val fl = f.name.lowercase()
                    if (fl.startsWith("$stemLower.part") && fl.endsWith(".rar")) {
                        val d = fl.substring(stemLower.length + 5, fl.length - 4)
                        if (d.isNotEmpty() && d.all(Char::isDigit)) addUnique(f)
                    }
                }
                return result.values.sortedBy { it.name.lowercase() }
            }
        }

        val dot = lower.lastIndexOf('.')
        if (dot > 0) {
            val ext = lower.substring(dot + 1)
            val stemLower = lower.substring(0, dot)

            // Case 2: *.001, *.002, ... (split 7z/zip)
            if (ext.length == 3 && ext.all(Char::isDigit)) {
                siblings.forEach { f ->
                    val fl = f.name.lowercase()
                    val d2 = fl.lastIndexOf('.')
                    if (d2 > 0 && fl.substring(0, d2) == stemLower) {
                        val e2 = fl.substring(d2 + 1)
                        if (e2.isNotEmpty() && e2.all(Char::isDigit)) addUnique(f)
                    }
                }
                return result.values.sortedBy { it.name.lowercase() }
            }

            // Case 3: legacy multi-volume .rar + .r00, .r01, ...
            if (ext == "rar") {
                siblings.forEach { f ->
                    val fl = f.name.lowercase()
                    val d2 = fl.lastIndexOf('.')
                    if (d2 > 0 && fl.substring(0, d2) == stemLower) {
                        val e2 = fl.substring(d2 + 1)
                        if (e2.length >= 2 && e2[0] == 'r' && e2.substring(1).all(Char::isDigit)) {
                            addUnique(f)
                        }
                    }
                }
            }
        }

        return result.values.sortedBy { it.name.lowercase() }
    }

    fun cleanArchiveBaseName(fileName: String): String {
        val lower = fileName.lowercase()
        val partIdx = lower.lastIndexOf(".part")
        if (partIdx > 0 && lower.endsWith(".rar")) {
            val digits = lower.substring(partIdx + 5, lower.length - 4)
            if (digits.isNotEmpty() && digits.all(Char::isDigit)) {
                return fileName.substring(0, partIdx)
            }
        }
        for (compound in compoundTarExtensions) {
            if (lower.endsWith(compound) && fileName.length > compound.length) {
                return fileName.substring(0, fileName.length - compound.length)
            }
        }
        val dot = fileName.lastIndexOf('.')
        if (dot > 0) {
            val ext = lower.substring(dot + 1)
            val stripped = fileName.substring(0, dot)
            if (ext.length == 3 && ext.all(Char::isDigit)) {
                val innerDot = stripped.lastIndexOf('.')
                if (innerDot > 0 && isKnownArchiveExtension(stripped)) {
                    return stripped.substring(0, innerDot)
                }
            }
            return stripped
        }
        return fileName
    }
}
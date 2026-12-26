package ir.brouzb.bzip.ui.common

import ir.brouzb.bzip.engine.ArchiveEntry

sealed interface ViewerRow {
    val displayName: String

    data class FolderRow(
        override val displayName: String,
        val fullPath: String,
        val directChildCount: Int,
        val isEncrypted: Boolean
    ) : ViewerRow

    data class FileRow(
        override val displayName: String,
        val entry: ArchiveEntry
    ) : ViewerRow
}

data class BreadcrumbSegment(
    val label: String,
    val path: String
)

object ArchiveTreeHelper {

    fun buildRows(entries: List<ArchiveEntry>, currentFolder: String): List<ViewerRow> {
        val normalizedFolder = currentFolder.trim('/')
        val prefix = if (normalizedFolder.isEmpty()) "" else "$normalizedFolder/"

        val folderChildren = linkedMapOf<String, MutableSet<String>>()
        val folderEncrypted = hashMapOf<String, Boolean>()
        val files = mutableListOf<ViewerRow.FileRow>()

        for (entry in entries) {
            val cleanPath = entry.path.trim('/')
            if (cleanPath.isEmpty()) continue
            if (prefix.isNotEmpty() && !cleanPath.startsWith(prefix)) continue

            val remainder = if (prefix.isEmpty()) cleanPath else cleanPath.substring(prefix.length)
            if (remainder.isEmpty()) continue

            val slashIdx = remainder.indexOf('/')
            if (slashIdx >= 0) {
                val folderName = remainder.substring(0, slashIdx)
                val nextPart = remainder.substring(slashIdx + 1).substringBefore('/')
                val set = folderChildren.getOrPut(folderName) { linkedSetOf() }
                if (nextPart.isNotEmpty()) set.add(nextPart)
                if (entry.isEncrypted) folderEncrypted[folderName] = true
            } else if (entry.isDirectory) {
                folderChildren.getOrPut(remainder) { linkedSetOf() }
                if (entry.isEncrypted) folderEncrypted[remainder] = true
            } else {
                files.add(ViewerRow.FileRow(displayName = remainder, entry = entry))
            }
        }

        val folders = folderChildren.entries.map { (name, children) ->
            val fullPath = if (normalizedFolder.isEmpty()) name else "$normalizedFolder/$name"
            ViewerRow.FolderRow(
                displayName = name,
                fullPath = fullPath,
                directChildCount = children.size,
                isEncrypted = folderEncrypted[name] == true
            )
        }.sortedBy { it.displayName.lowercase() }

        return folders + files.sortedBy { it.displayName.lowercase() }
    }

    fun breadcrumbs(rootLabel: String, currentFolder: String): List<BreadcrumbSegment> {
        val result = mutableListOf(BreadcrumbSegment(rootLabel, ""))
        val trimmed = currentFolder.trim('/')
        if (trimmed.isEmpty()) return result
        val parts = trimmed.split('/')
        var acc = ""
        for (part in parts) {
            acc = if (acc.isEmpty()) part else "$acc/$part"
            result.add(BreadcrumbSegment(part, acc))
        }
        return result
    }

    fun parentFolderOf(currentFolder: String): String? {
        val trimmed = currentFolder.trim('/')
        if (trimmed.isEmpty()) return null
        val slash = trimmed.lastIndexOf('/')
        return if (slash < 0) "" else trimmed.substring(0, slash)
    }
}
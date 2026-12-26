package ir.brouzb.bzip.ui.common

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.ui.graphics.vector.ImageVector
import ir.brouzb.bzip.engine.MultiPartDetector
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class FileVisualCategory {
    FOLDER,
    ARCHIVE,
    VIDEO,
    IMAGE,
    AUDIO,
    DOCUMENT
}

object FormatUtils {

    private val videoExts = setOf("mp4", "mkv", "avi", "mov", "webm", "m4v", "3gp", "ts", "flv", "wmv")
    private val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "svg")
    private val audioExts = setOf("mp3", "flac", "wav", "aac", "ogg", "m4a", "opus")

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.1f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatDate(epochMillis: Long): String {
        if (epochMillis <= 0L) return ""
        return SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(epochMillis))
    }

    fun extensionBadge(fileName: String): String? {
        val lower = fileName.lowercase(Locale.US)
        if (!MultiPartDetector.isKnownArchiveExtension(lower)) return null
        val dot = lower.lastIndexOf('.')
        return if (dot in 0 until lower.lastIndex) lower.substring(dot + 1).uppercase(Locale.US) else null
    }

    fun categoryFor(name: String, isDirectory: Boolean): FileVisualCategory {
        if (isDirectory) return FileVisualCategory.FOLDER
        if (MultiPartDetector.isKnownArchiveExtension(name)) return FileVisualCategory.ARCHIVE
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            in videoExts -> FileVisualCategory.VIDEO
            in imageExts -> FileVisualCategory.IMAGE
            in audioExts -> FileVisualCategory.AUDIO
            else -> FileVisualCategory.DOCUMENT
        }
    }

    fun iconFor(name: String, isDirectory: Boolean): ImageVector {
        return when (categoryFor(name, isDirectory)) {
            FileVisualCategory.FOLDER -> Icons.Rounded.Folder
            FileVisualCategory.ARCHIVE -> Icons.Rounded.FolderZip
            FileVisualCategory.VIDEO -> Icons.Rounded.Movie
            FileVisualCategory.IMAGE -> Icons.Rounded.Image
            FileVisualCategory.AUDIO -> Icons.Rounded.AudioFile
            FileVisualCategory.DOCUMENT -> Icons.Rounded.Description
        }
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}
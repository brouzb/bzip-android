package ir.brouzb.bzip.ui.common

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.ui.graphics.vector.ImageVector
import ir.brouzb.bzip.engine.MultiPartDetector
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(epochMillis))
    }

    fun extensionBadge(fileName: String): String? {
        val lower = fileName.lowercase(Locale.US)
        if (!MultiPartDetector.isKnownArchiveExtension(lower)) return null
        val dot = lower.lastIndexOf('.')
        return if (dot in 0 until lower.lastIndex) lower.substring(dot + 1).uppercase(Locale.US) else null
    }

    fun iconFor(name: String, isDirectory: Boolean): ImageVector {
        if (isDirectory) return Icons.Outlined.Folder
        if (MultiPartDetector.isKnownArchiveExtension(name)) return Icons.Outlined.FolderZip
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            in videoExts -> Icons.Outlined.Movie
            in imageExts -> Icons.Outlined.Image
            in audioExts -> Icons.Outlined.AudioFile
            else -> Icons.Outlined.Description
        }
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}
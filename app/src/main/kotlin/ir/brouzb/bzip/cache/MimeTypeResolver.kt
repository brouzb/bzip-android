package ir.brouzb.bzip.cache

import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileInputStream
import java.util.Locale

object MimeTypeResolver {

    private val exactExtMap = mapOf(
        // Video (explicit MIME ensures VLC, MX Player, Gallery recognize MKV/TS/FLV/MP4)
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
        "mkv" to "video/x-matroska",
        "webm" to "video/webm",
        "avi" to "video/x-msvideo",
        "mov" to "video/quicktime",
        "3gp" to "video/3gpp",
        "ts" to "video/mp2t",
        "m2ts" to "video/mp2t",
        "flv" to "video/x-flv",
        "wmv" to "video/x-ms-wmv",
        "mpg" to "video/mpeg",
        "mpeg" to "video/mpeg",
        // Audio
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "flac" to "audio/flac",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        // Images
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "bmp" to "image/bmp",
        "heic" to "image/heic",
        "svg" to "image/svg+xml",
        // Documents & subtitles
        "pdf" to "application/pdf",
        "txt" to "text/plain",
        "log" to "text/plain",
        "md" to "text/plain",
        "srt" to "application/x-subrip",
        "vtt" to "text/vtt",
        "ass" to "text/plain",
        "json" to "application/json",
        "xml" to "application/xml",
        "html" to "text/html",
        "htm" to "text/html",
        "csv" to "text/csv",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "epub" to "application/epub+zip",
        "apk" to "application/vnd.android.package-archive"
    )

    fun resolve(file: File): String {
        val ext = file.name.substringAfterLast('.', "").lowercase(Locale.US)
        exactExtMap[ext]?.let { return it }

        if (file.isFile && file.length() >= 4L) {
            sniffMagicBytes(file)?.let { return it }
        }

        if (ext.isNotEmpty()) {
            val sysMime = runCatching {
                MimeTypeMap.getSingleton()?.getMimeTypeFromExtension(ext)
            }.getOrNull()
            if (!sysMime.isNullOrBlank()) return sysMime
        }

        return "*/*"
    }

    fun broadFallbackMime(specificMime: String): String {
        val slash = specificMime.indexOf('/')
        if (slash <= 0) return "*/*"
        val prefix = specificMime.substring(0, slash)
        return if (prefix in setOf("video", "audio", "image", "text")) "$prefix/*" else "*/*"
    }

    private fun sniffMagicBytes(file: File): String? {
        val buf = ByteArray(16)
        val read = runCatching {
            FileInputStream(file).use { it.read(buf) }
        }.getOrDefault(0)
        if (read < 4) return null

        fun eq(offset: Int, vararg bytes: Int): Boolean {
            if (offset + bytes.size > read) return false
            for (i in bytes.indices) {
                if ((buf[offset + i].toInt() and 0xFF) != bytes[i]) return false
            }
            return true
        }

        return when {
            eq(0, 0x1A, 0x45, 0xDF, 0xA3) -> "video/x-matroska" // EBML (MKV/WEBM)
            read >= 8 && eq(4, 0x66, 0x74, 0x79, 0x70) -> "video/mp4" // ....ftyp
            eq(0, 0x25, 0x50, 0x44, 0x46) -> "application/pdf" // %PDF
            eq(0, 0x89, 0x50, 0x4E, 0x47) -> "image/png"
            eq(0, 0xFF, 0xD8, 0xFF) -> "image/jpeg"
            eq(0, 0x47, 0x49, 0x46, 0x38) -> "image/gif"
            read >= 12 && eq(0, 0x52, 0x49, 0x46, 0x46) && eq(8, 0x57, 0x45, 0x42, 0x50) -> "image/webp"
            read >= 12 && eq(0, 0x52, 0x49, 0x46, 0x46) && eq(8, 0x41, 0x56, 0x49, 0x20) -> "video/x-msvideo"
            eq(0, 0x66, 0x4C, 0x61, 0x43) -> "audio/flac" // fLaC
            eq(0, 0x4F, 0x67, 0x67, 0x53) -> "audio/ogg" // OggS
            eq(0, 0x49, 0x44, 0x33) -> "audio/mpeg" // ID3
            else -> null
        }
    }
}
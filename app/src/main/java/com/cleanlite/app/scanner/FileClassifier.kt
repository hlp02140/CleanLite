package com.cleanlite.app.scanner

import com.cleanlite.app.model.FileCategory

object FileClassifier {

    private val imageExts = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif",
        "avif", "svg", "ico", "tif", "tiff", "raw", "dng", "cr2", "nef", "arw", "jfif", "tga", "psd"
    )

    private val videoExts = setOf(
        "mp4", "mkv", "mov", "avi", "flv", "wmv", "webm", "m4v", "3gp", "3g2",
        "ts", "m2ts", "mts", "rmvb", "rm", "mpg", "mpeg", "vob", "ogv", "f4v", "m4s", "blv"
    )

    private val audioExts = setOf(
        "mp3", "flac", "wav", "aac", "m4a", "ogg", "opus", "wma", "amr",
        "ape", "alac", "mid", "midi", "aiff", "aif", "caf", "mka", "m4b",
        "ncm", "qmcflac", "qmc0", "qmc2", "qmc3", "mflac", "mgg", "kgm", "vpr", "kwm",
        "slk", "silk", "aud", "spx"
    )

    private val documentExts = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv",
        "rtf", "epub", "mobi", "azw3", "wps", "et", "dps", "odt", "ods", "odp",
        "pages", "numbers", "key", "json", "xml", "yaml", "yml", "log", "html", "htm", "chm",
        "js", "py", "java", "kt", "sh", "sql", "ini", "conf", "cfg"
    )

    private val archiveExts = setOf(
        "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "iso", "cab",
        "zst", "lz4", "lzma", "jar", "war", "deb", "rpm"
    )

    private val apkExts = setOf(
        "apk", "apks", "apkm", "xapk", "aab"
    )

    private val wrapperSuffixes = setOf("1", "2", "3", "tmp", "temp", "bak", "download", "crdownload")

    fun extractExtension(fileName: String): String {
        val lower = fileName.lowercase()
        val dot = lower.lastIndexOf('.')
        if (dot <= 0 || dot == lower.lastIndex) return ""
        val rawExt = lower.substring(dot + 1)
        // Strip trailing underscores used by QQ/WeChat caches (e.g. avatar.jpg_, img.png_)
        val cleaned = rawExt.trimEnd('_')
        if (cleaned.isNotEmpty() && cleaned != rawExt && classifyExtension(cleaned) != FileCategory.OTHER) {
            return cleaned
        }
        // Unwrap WeChat/QQ appended suffixes like app.apk.1, photo.jpg.tmp, doc.pdf.1
        if (rawExt in wrapperSuffixes) {
            val prevDot = lower.lastIndexOf('.', dot - 1)
            if (prevDot > 0) {
                val inner = lower.substring(prevDot + 1, dot).trimEnd('_')
                if (inner.isNotEmpty() && classifyExtension(inner) != FileCategory.OTHER) {
                    return inner
                }
            }
        }
        return if (rawExt.length <= 12) rawExt else ""
    }

    fun classifyExtension(extension: String): FileCategory {
        val ext = extension.lowercase()
        return when {
            ext in imageExts -> FileCategory.IMAGE
            ext in videoExts -> FileCategory.VIDEO
            ext in audioExts -> FileCategory.AUDIO
            ext in documentExts -> FileCategory.DOCUMENT
            ext in archiveExts -> FileCategory.ARCHIVE
            ext in apkExts -> FileCategory.APK
            else -> FileCategory.OTHER
        }
    }

    fun mimeTypeFor(extension: String, category: FileCategory): String {
        return when (extension.lowercase()) {
            "jpg", "jpeg", "jfif" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "heic", "heif" -> "image/heic"
            "bmp" -> "image/bmp"
            "svg" -> "image/svg+xml"
            "mp4", "m4v", "m4s" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "webm" -> "video/webm"
            "flv" -> "video/x-flv"
            "3gp" -> "video/3gpp"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "m4a", "aac" -> "audio/mp4"
            "ogg", "opus" -> "audio/ogg"
            "amr" -> "audio/amr"
            "pdf" -> "application/pdf"
            "txt", "md", "log", "csv", "json", "xml", "yaml", "yml" -> "text/plain"
            "html", "htm" -> "text/html"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "zip" -> "application/zip"
            "rar" -> "application/vnd.rar"
            "7z" -> "application/x-7z-compressed"
            "gz", "tgz" -> "application/gzip"
            "apk" -> "application/vnd.android.package-archive"
            else -> when (category) {
                FileCategory.IMAGE -> "image/*"
                FileCategory.VIDEO -> "video/*"
                FileCategory.AUDIO -> "audio/*"
                FileCategory.DOCUMENT -> "text/plain"
                FileCategory.ARCHIVE -> "application/zip"
                FileCategory.APK -> "application/vnd.android.package-archive"
                FileCategory.OTHER -> "*/*"
            }
        }
    }
}

package com.cleanlite.app.scanner

import com.cleanlite.app.model.FileCategory
import java.io.File
import java.io.FileInputStream

/**
 * Reads up to 16 header bytes on extensionless or unrecognized app cache files to identify
 * disguised images, videos, audio, voice notes, PDFs, and archives across all installed apps.
 */
object MagicSniffer {
    const val MIN_SNIFF_BYTES = 512L

    // Known non-media logs, databases, indexes, and native binaries that never hold user media
    private val skipNonMediaExtensions = setOf(
        "so", "dex", "odex", "vdex", "art", "class", "o", "a",
        "db", "db-wal", "db-shm", "db-journal", "sqlite", "sqlite3", "realm", "mmkv", "crc",
        "xlog", "qqxlog", "mmap", "mmap2", "mmap3", "idx", "journal", "lock", "lck", "pid",
        "ttf", "otf", "woff", "woff2", "pb", "proto", "vaim", "vector", "pak", "obb",
        "keystore", "jks", "pem", "p12", "pfx", "nomedia", "exe", "dll", "msi"
    )

    fun shouldSniff(extension: String, sizeBytes: Long): Boolean {
        if (sizeBytes < MIN_SNIFF_BYTES) return false
        val lower = extension.lowercase()
        if (lower.isEmpty()) return true
        if (lower in skipNonMediaExtensions) return false
        return FileClassifier.classifyExtension(lower) == FileCategory.OTHER
    }

    fun sniffFile(file: File): String? {
        val buf = ByteArray(16)
        val read = try {
            FileInputStream(file).use { it.read(buf) }
        } catch (_: Throwable) {
            return null
        }
        return if (read >= 4) detectExtension(buf, read) else null
    }

    fun detectExtension(header: ByteArray, length: Int): String? {
        if (length < 4) return null

        // JPEG: FF D8 FF
        if (header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte()) {
            return "jpg"
        }

        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (length >= 8 &&
            header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
            header[2] == 0x4E.toByte() && header[3] == 0x47.toByte() &&
            header[4] == 0x0D.toByte() && header[5] == 0x0A.toByte() &&
            header[6] == 0x1A.toByte() && header[7] == 0x0A.toByte()
        ) {
            return "png"
        }

        // GIF87a / GIF89a
        if (length >= 6 && matchesAscii(header, 0, "GIF8") &&
            (header[4] == '7'.code.toByte() || header[4] == '9'.code.toByte()) &&
            header[5] == 'a'.code.toByte()
        ) {
            return "gif"
        }

        // RIFF container: WEBP / WAVE / AVI
        if (length >= 12 && matchesAscii(header, 0, "RIFF")) {
            return when {
                matchesAscii(header, 8, "WEBP") -> "webp"
                matchesAscii(header, 8, "WAVE") -> "wav"
                matchesAscii(header, 8, "AVI ") -> "avi"
                else -> null
            }
        }

        // ISO Base Media container: ....ftyp<brand>
        if (length >= 12 && matchesAscii(header, 4, "ftyp")) {
            val brand = String(header, 8, 4, Charsets.US_ASCII)
            return when {
                brand == "M4A " || brand == "M4B " -> "m4a"
                brand.startsWith("hei") || brand.startsWith("hev") ||
                    brand == "mif1" || brand == "msf1" || brand == "avif" -> "heic"
                else -> "mp4"
            }
        }

        // EBML: MKV / WebM
        if (header[0] == 0x1A.toByte() && header[1] == 0x45.toByte() &&
            header[2] == 0xDF.toByte() && header[3] == 0xA3.toByte()
        ) {
            return "mkv"
        }

        // FLV
        if (matchesAscii(header, 0, "FLV") && header[3] == 0x01.toByte()) {
            return "flv"
        }

        // MP3 (ID3 tag or MPEG audio frame sync)
        if (matchesAscii(header, 0, "ID3") ||
            (header[0] == 0xFF.toByte() &&
                (header[1] == 0xFB.toByte() || header[1] == 0xF3.toByte() || header[1] == 0xF2.toByte()))
        ) {
            return "mp3"
        }

        // OGG / OPUS
        if (matchesAscii(header, 0, "OggS")) return "ogg"

        // FLAC
        if (matchesAscii(header, 0, "fLaC")) return "flac"

        // WeChat / QQ SILK voice messages (#!SILK_V3 or \x02#!SILK_V3)
        if (length >= 9 && (matchesAscii(header, 0, "#!SILK") ||
                (header[0] == 0x02.toByte() && matchesAscii(header, 1, "#!SILK")))
        ) {
            return "silk"
        }

        // AMR voice messages (#!AMR)
        if (length >= 5 && matchesAscii(header, 0, "#!AMR")) return "amr"

        // BMP image (BM + reserved zero bytes)
        if (length >= 10 &&
            header[0] == 'B'.code.toByte() && header[1] == 'M'.code.toByte() &&
            header[6] == 0x00.toByte() && header[7] == 0x00.toByte() &&
            header[8] == 0x00.toByte() && header[9] == 0x00.toByte()
        ) {
            return "bmp"
        }

        // PDF
        if (matchesAscii(header, 0, "%PDF")) return "pdf"

        // ZIP
        if (header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() && header[3] == 0x04.toByte()
        ) {
            return "zip"
        }

        // RAR
        if (length >= 6 && matchesAscii(header, 0, "Rar!") &&
            header[4] == 0x1A.toByte() && header[5] == 0x07.toByte()
        ) {
            return "rar"
        }

        // 7Z
        if (length >= 6 &&
            header[0] == 0x37.toByte() && header[1] == 0x7A.toByte() &&
            header[2] == 0xBC.toByte() && header[3] == 0xAF.toByte() &&
            header[4] == 0x27.toByte() && header[5] == 0x1C.toByte()
        ) {
            return "7z"
        }

        // GZIP
        if (header[0] == 0x1F.toByte() && header[1] == 0x8B.toByte() && header[2] == 0x08.toByte()) {
            return "gz"
        }

        return null
    }

    private fun matchesAscii(bytes: ByteArray, offset: Int, text: String): Boolean {
        if (offset + text.length > bytes.size) return false
        for (i in text.indices) {
            if (bytes[offset + i] != text[i].code.toByte()) return false
        }
        return true
    }
}

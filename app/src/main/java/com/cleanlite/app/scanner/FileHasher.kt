package com.cleanlite.app.scanner

import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * Fast two-stage SHA-256 hasher:
 * - Partial hash (first 8KB + last 8KB + file size) eliminates 99%+ non-duplicates in sub-millisecond I/O
 * - Full SHA-256 guarantees zero false positives before deleting any duplicate
 */
object FileHasher {
    private const val SAMPLE_BYTES = 8 * 1024
    const val FULL_READ_PARTIAL_LIMIT_BYTES = SAMPLE_BYTES * 2L
    private const val STREAM_BUFFER_BYTES = 64 * 1024

    fun compute(file: File, fullHash: Boolean): String? {
        if (!file.exists() || !file.isFile) return null
        return if (fullHash) fullHash(file) else partialHash(file)
    }

    fun partialHash(file: File): String? {
        return try {
            val length = file.length()
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(ByteBuffer.allocate(8).putLong(length).array())

            if (length <= SAMPLE_BYTES * 2L) {
                FileInputStream(file).use { input ->
                    val buf = ByteArray(SAMPLE_BYTES * 2)
                    var read: Int
                    while (input.read(buf).also { read = it } > 0) {
                        digest.update(buf, 0, read)
                    }
                }
            } else {
                RandomAccessFile(file, "r").use { raf ->
                    val buf = ByteArray(SAMPLE_BYTES)
                    val headRead = raf.read(buf)
                    if (headRead > 0) digest.update(buf, 0, headRead)
                    raf.seek((length - SAMPLE_BYTES).coerceAtLeast(0L))
                    val tailRead = raf.read(buf)
                    if (tailRead > 0) digest.update(buf, 0, tailRead)
                }
            }
            toHex(digest.digest())
        } catch (_: Throwable) {
            null
        }
    }

    fun fullHash(file: File): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(STREAM_BUFFER_BYTES)
            FileInputStream(file).use { input ->
                var read: Int
                while (input.read(buf).also { read = it } > 0) {
                    digest.update(buf, 0, read)
                }
            }
            toHex(digest.digest())
        } catch (_: Throwable) {
            null
        }
    }

    private fun toHex(bytes: ByteArray): String {
        val hexChars = CharArray(bytes.size * 2)
        val digits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hexChars[i * 2] = digits[v ushr 4]
            hexChars[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hexChars)
    }
}

package com.cleanlite.app.scanner

data class RawScannedEntry(
    val path: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val magicExtension: String
)

/**
 * Lossless, allocation-light TSV codec for streaming scanned entries from
 * Shizuku UserService through a ParcelFileDescriptor without hitting Binder's 1MB limit.
 */
object ScanLineCodec {

    fun encode(entry: RawScannedEntry): String {
        val sb = StringBuilder(entry.path.length + 32)
        sb.append(entry.sizeBytes).append('\t')
        sb.append(entry.lastModifiedMs).append('\t')
        sb.append(entry.magicExtension).append('\t')
        appendEscaped(sb, entry.path)
        return sb.toString()
    }

    fun decode(line: String): RawScannedEntry? {
        val t1 = line.indexOf('\t')
        if (t1 <= 0) return null
        val t2 = line.indexOf('\t', t1 + 1)
        if (t2 <= t1) return null
        val t3 = line.indexOf('\t', t2 + 1)
        if (t3 <= t2) return null

        val size = line.substring(0, t1).toLongOrNull() ?: return null
        val modified = line.substring(t1 + 1, t2).toLongOrNull() ?: return null
        val magicExt = line.substring(t2 + 1, t3)
        val path = unescape(line.substring(t3 + 1))
        if (path.isEmpty()) return null
        return RawScannedEntry(path, size, modified, magicExt)
    }

    private fun appendEscaped(sb: StringBuilder, text: String) {
        for (ch in text) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '\t' -> sb.append("\\t")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                else -> sb.append(ch)
            }
        }
    }

    private fun unescape(text: String): String {
        if (!text.contains('\\')) return text
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '\\' && i + 1 < text.length) {
                when (text[i + 1]) {
                    '\\' -> sb.append('\\')
                    't' -> sb.append('\t')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    else -> {
                        sb.append('\\').append(text[i + 1])
                    }
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }
}

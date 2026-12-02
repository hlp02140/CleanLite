package com.cleanlite.app

import com.cleanlite.app.scanner.RawScannedEntry
import com.cleanlite.app.scanner.ScanLineCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScanLineCodecTest {

    @Test
    fun encodeAndDecode_roundTripsSpecialCharacters() {
        val entry = RawScannedEntry(
            path = "/storage/emulated/0/Android/data/com.tencent.mm/测试\t文件\\名称\n1.mp4",
            sizeBytes = 12345678L,
            lastModifiedMs = 1730000000000L,
            magicExtension = "mp4"
        )
        val encoded = ScanLineCodec.encode(entry)
        val decoded = ScanLineCodec.decode(encoded)
        assertEquals(entry, decoded)
    }

    @Test
    fun decode_rejectsMalformedLines() {
        assertNull(ScanLineCodec.decode(""))
        assertNull(ScanLineCodec.decode("invalid_line"))
        assertNull(ScanLineCodec.decode("not_a_number\t0\t\t/a/b"))
    }
}

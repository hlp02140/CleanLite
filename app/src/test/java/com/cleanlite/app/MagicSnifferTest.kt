package com.cleanlite.app

import com.cleanlite.app.scanner.MagicSniffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MagicSnifferTest {

    @Test
    fun shouldSniff_targetsExtensionlessAndUnrecognizedCacheBlobsOnly() {
        assertTrue(MagicSniffer.shouldSniff("", 4 * 1024))
        assertTrue(MagicSniffer.shouldSniff("", 600))
        assertTrue(MagicSniffer.shouldSniff("cache", 20 * 1024))
        assertTrue(MagicSniffer.shouldSniff("1709123", 10 * 1024))
        assertTrue(MagicSniffer.shouldSniff("data2", 10 * 1024))
        assertFalse(MagicSniffer.shouldSniff("", 256))
        assertFalse(MagicSniffer.shouldSniff("mp4", 1024 * 1024))
        assertFalse(MagicSniffer.shouldSniff("xlog", 100 * 1024))
        assertFalse(MagicSniffer.shouldSniff("qqxlog", 100 * 1024))
        assertFalse(MagicSniffer.shouldSniff("db", 100 * 1024))
    }

    @Test
    fun detectExtension_recognizesCommonMediaAndArchiveHeaders() {
        assertEquals("jpg", MagicSniffer.detectExtension(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()), 4))
        assertEquals(
            "png",
            MagicSniffer.detectExtension(
                byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A),
                8
            )
        )
        assertEquals("webp", MagicSniffer.detectExtension("RIFF1234WEBP".toByteArray(), 12))
        assertEquals("mp4", MagicSniffer.detectExtension("\u0000\u0000\u0000\u0018ftypisom".toByteArray(), 12))
        assertEquals("m4a", MagicSniffer.detectExtension("\u0000\u0000\u0000\u0018ftypM4A ".toByteArray(), 12))
        assertEquals("heic", MagicSniffer.detectExtension("\u0000\u0000\u0000\u0018ftypheic".toByteArray(), 12))
        assertEquals("mp3", MagicSniffer.detectExtension("ID3\u0003\u0000".toByteArray(), 5))
        assertEquals("silk", MagicSniffer.detectExtension("\u0002#!SILK_V3".toByteArray(), 10))
        assertEquals("amr", MagicSniffer.detectExtension("#!AMR\n".toByteArray(), 6))
        assertEquals("pdf", MagicSniffer.detectExtension("%PDF-1.7".toByteArray(), 8))
        assertEquals("zip", MagicSniffer.detectExtension(byteArrayOf(0x50, 0x4B, 0x03, 0x04), 4))
        assertNull(MagicSniffer.detectExtension("hello world".toByteArray(), 11))
    }
}

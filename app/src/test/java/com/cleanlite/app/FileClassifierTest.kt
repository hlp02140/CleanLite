package com.cleanlite.app

import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.scanner.FileClassifier
import org.junit.Assert.assertEquals
import org.junit.Test

class FileClassifierTest {

    @Test
    fun extractExtension_handlesEdgeCases() {
        assertEquals("mp4", FileClassifier.extractExtension("clip.final.MP4"))
        assertEquals("", FileClassifier.extractExtension(".nomedia"))
        assertEquals("", FileClassifier.extractExtension("README"))
        assertEquals("", FileClassifier.extractExtension("trailingdot."))
        assertEquals("apk", FileClassifier.extractExtension("微信_8.0.apk"))
        assertEquals("apk", FileClassifier.extractExtension("QQ接收安装包.apk.1"))
        assertEquals("jpg", FileClassifier.extractExtension("4E681DA9BE85.jpg_"))
        assertEquals("mp4", FileClassifier.extractExtension("chat_video.mp4.tmp"))
        assertEquals("pdf", FileClassifier.extractExtension("report.pdf.1"))
    }

    @Test
    fun classifyExtension_mapsAllCoreCategories() {
        assertEquals(FileCategory.IMAGE, FileClassifier.classifyExtension("jpg"))
        assertEquals(FileCategory.IMAGE, FileClassifier.classifyExtension("heic"))
        assertEquals(FileCategory.VIDEO, FileClassifier.classifyExtension("mp4"))
        assertEquals(FileCategory.VIDEO, FileClassifier.classifyExtension("m4s"))
        assertEquals(FileCategory.AUDIO, FileClassifier.classifyExtension("mp3"))
        assertEquals(FileCategory.AUDIO, FileClassifier.classifyExtension("flac"))
        assertEquals(FileCategory.AUDIO, FileClassifier.classifyExtension("silk"))
        assertEquals(FileCategory.AUDIO, FileClassifier.classifyExtension("slk"))
        assertEquals(FileCategory.DOCUMENT, FileClassifier.classifyExtension("pdf"))
        assertEquals(FileCategory.DOCUMENT, FileClassifier.classifyExtension("docx"))
        assertEquals(FileCategory.ARCHIVE, FileClassifier.classifyExtension("zip"))
        assertEquals(FileCategory.ARCHIVE, FileClassifier.classifyExtension("7z"))
        assertEquals(FileCategory.APK, FileClassifier.classifyExtension("apk"))
        assertEquals(FileCategory.APK, FileClassifier.classifyExtension("xapk"))
        assertEquals(FileCategory.OTHER, FileClassifier.classifyExtension("weird"))
        assertEquals(FileCategory.OTHER, FileClassifier.classifyExtension(""))
    }
}

package com.cleanlite.app

import com.cleanlite.app.model.CleanAdvice
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.RiskLevel
import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.scanner.DuplicateScanner
import com.cleanlite.app.scanner.FileHasher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DuplicateAndHasherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun hasher_distinguishesMiddleByteDifferenceOnFullHash() {
        val f1 = tempFolder.newFile("a.bin")
        val f2 = tempFolder.newFile("b.bin")
        val f3 = tempFolder.newFile("c.bin")

        val data1 = ByteArray(32 * 1024) { 7 }
        val data2 = data1.copyOf()
        val data3 = data1.copyOf().also { it[16 * 1024] = 99 } // same head & tail, different middle

        f1.writeBytes(data1)
        f2.writeBytes(data2)
        f3.writeBytes(data3)

        assertEquals(FileHasher.partialHash(f1), FileHasher.partialHash(f2))
        assertEquals(FileHasher.partialHash(f1), FileHasher.partialHash(f3))

        assertEquals(FileHasher.fullHash(f1), FileHasher.fullHash(f2))
        assertNotEquals(FileHasher.fullHash(f1), FileHasher.fullHash(f3))
    }

    @Test
    fun hasher_smallFilePartialHashCoversEntireContent() {
        val f1 = tempFolder.newFile("small1.bin")
        val f2 = tempFolder.newFile("small2.bin")
        val f3 = tempFolder.newFile("small3.bin")

        val data1 = ByteArray(12 * 1024) { 42 } // <= 16KB FULL_READ_PARTIAL_LIMIT_BYTES
        val data2 = data1.copyOf()
        val data3 = data1.copyOf().also { it[6 * 1024] = 9 } // 1 byte differs in middle

        f1.writeBytes(data1)
        f2.writeBytes(data2)
        f3.writeBytes(data3)

        assertEquals(FileHasher.partialHash(f1), FileHasher.partialHash(f2))
        assertNotEquals(FileHasher.partialHash(f1), FileHasher.partialHash(f3))
    }

    @Test
    fun chooseBestKeepPath_prefersCameraOriginalOverAppCacheCopy() {
        val cacheCopy = ScannedFile(
            path = "/storage/emulated/0/Android/data/com.tencent.mobileqq/cache/img.jpg",
            name = "img.jpg",
            extension = "jpg",
            sizeBytes = 204800,
            lastModifiedMs = 1000L,
            category = FileCategory.IMAGE,
            relativeDir = "Android/data/com.tencent.mobileqq/cache",
            areaKey = "android_data:com.tencent.mobileqq",
            areaLabel = "QQ · 应用数据",
            ownerPackage = "com.tencent.mobileqq",
            ownerAppName = "QQ",
            advice = CleanAdvice(RiskLevel.SAFE_CLEAN, "缓存", "缓存"),
            requiresShizuku = true
        )
        val cameraOrig = ScannedFile(
            path = "/storage/emulated/0/DCIM/Camera/IMG_001.jpg",
            name = "IMG_001.jpg",
            extension = "jpg",
            sizeBytes = 204800,
            lastModifiedMs = 2000L,
            category = FileCategory.IMAGE,
            relativeDir = "DCIM/Camera",
            areaKey = "dir:dcim_camera",
            areaLabel = "相机拍摄 (DCIM/Camera)",
            advice = CleanAdvice(RiskLevel.HIGH_RISK, "原片", "原片"),
            requiresShizuku = false
        )

        assertEquals(
            cameraOrig.path,
            DuplicateScanner.chooseBestKeepPath(listOf(cacheCopy, cameraOrig))
        )
    }
}

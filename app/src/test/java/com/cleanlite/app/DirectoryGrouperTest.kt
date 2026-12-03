package com.cleanlite.app

import com.cleanlite.app.model.CleanAdvice
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.RiskLevel
import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.model.SortOption
import com.cleanlite.app.scanner.DirectoryGrouper
import org.junit.Assert.assertEquals
import org.junit.Test

class DirectoryGrouperTest {

    private fun fakeFile(
        path: String,
        relativeDir: String,
        sizeBytes: Long,
        lastModifiedMs: Long
    ) = ScannedFile(
        path = path,
        name = path.substringAfterLast('/'),
        extension = "jpg",
        sizeBytes = sizeBytes,
        lastModifiedMs = lastModifiedMs,
        category = FileCategory.IMAGE,
        relativeDir = relativeDir,
        areaKey = "android_data:com.tencent.mobileqq",
        areaLabel = "QQ · 应用数据",
        ownerPackage = "com.tencent.mobileqq",
        ownerAppName = "QQ",
        ownerInstalled = true,
        advice = CleanAdvice(RiskLevel.REVIEW, "聊天媒体", "测试"),
        requiresShizuku = false
    )

    @Test
    fun collapsesQqAndWechatHashShardBuckets() {
        assertEquals(
            "Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatraw",
            DirectoryGrouper.logicalGroupDir("Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatraw/e3a")
        )
        assertEquals(
            "Android/data/com.tencent.mm/MicroMsg/abc123/image2",
            DirectoryGrouper.logicalGroupDir("Android/data/com.tencent.mm/MicroMsg/abc123/image2/a1/b2")
        )
        assertEquals(
            "Android/data/com.tencent.mm/MicroMsg/abc123/textstatus",
            DirectoryGrouper.logicalGroupDir("Android/data/com.tencent.mm/MicroMsg/abc123/textstatus/v2_6064cd5f70dc8da8ef0cfcac225b4060")
        )
        assertEquals(
            "Pictures/QQ",
            DirectoryGrouper.logicalGroupDir("Pictures/QQ")
        )
    }

    @Test
    fun sortsGroupsByNewestModifiedWhenTimeDescIsSelected() {
        val newestThumb = fakeFile(
            path = "/storage/emulated/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/thumb/today.jpg",
            relativeDir = "Android/data/com.tencent.mobileqq/Tencent/MobileQQ/thumb",
            sizeBytes = 30_000L,
            lastModifiedMs = 1_796_260_000_000L
        )
        val yesterdayShardA = fakeFile(
            path = "/storage/emulated/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatraw/e3a/Cache_1",
            relativeDir = "Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatraw/e3a",
            sizeBytes = 130_000L,
            lastModifiedMs = 1_796_200_000_000L
        )
        val yesterdayShardB = fakeFile(
            path = "/storage/emulated/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatraw/cce/Cache_2",
            relativeDir = "Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatraw/cce",
            sizeBytes = 50_000L,
            lastModifiedMs = 1_796_190_000_000L
        )
        val olderLargePictures = fakeFile(
            path = "/storage/emulated/0/Pictures/QQ/nov30.jpg",
            relativeDir = "Pictures/QQ",
            sizeBytes = 95_000_000L,
            lastModifiedMs = 1_796_015_000_000L
        )

        val sortedByTime = listOf(newestThumb, yesterdayShardA, yesterdayShardB, olderLargePictures)
        val timeGroups = DirectoryGrouper.groupAndSort(sortedByTime, SortOption.TIME_DESC)

        assertEquals(3, timeGroups.size)
        assertEquals("Android/data/com.tencent.mobileqq/Tencent/MobileQQ/thumb", timeGroups[0].relativeDir)
        assertEquals("Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatraw", timeGroups[1].relativeDir)
        assertEquals(2, timeGroups[1].files.size)
        assertEquals("Pictures/QQ", timeGroups[2].relativeDir)

        val sizeGroups = DirectoryGrouper.groupAndSort(sortedByTime, SortOption.SIZE_DESC)
        assertEquals("Pictures/QQ", sizeGroups[0].relativeDir)
    }
}

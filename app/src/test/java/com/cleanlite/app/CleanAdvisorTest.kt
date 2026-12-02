package com.cleanlite.app

import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.RiskLevel
import com.cleanlite.app.scanner.CleanAdvisor
import org.junit.Assert.assertEquals
import org.junit.Test

class CleanAdvisorTest {

    @Test
    fun evaluate_marksCameraOriginalsAndDatabasesAsHighRisk() {
        val camera = CleanAdvisor.evaluate(
            relativeDir = "DCIM/Camera",
            fileName = "IMG_20260101.jpg",
            extension = "jpg",
            category = FileCategory.IMAGE,
            ownerPackage = null,
            ownerAppName = "系统相机",
            ownerInstalled = true,
            detectedByMagic = false
        )
        assertEquals(RiskLevel.HIGH_RISK, camera.level)

        val db = CleanAdvisor.evaluate(
            relativeDir = "Android/data/com.tencent.mm/MicroMsg/databases",
            fileName = "EnMicroMsg.db",
            extension = "db",
            category = FileCategory.OTHER,
            ownerPackage = "com.tencent.mm",
            ownerAppName = "微信",
            ownerInstalled = true,
            detectedByMagic = false
        )
        assertEquals(RiskLevel.HIGH_RISK, db.level)
    }

    @Test
    fun evaluate_marksCacheUninstalledResidualAndApkAsSafeClean() {
        val cache = CleanAdvisor.evaluate(
            relativeDir = "Android/data/org.telegram.messenger/cache",
            fileName = "thumb_01.jpg",
            extension = "jpg",
            category = FileCategory.IMAGE,
            ownerPackage = "org.telegram.messenger",
            ownerAppName = "Telegram",
            ownerInstalled = true,
            detectedByMagic = false
        )
        assertEquals(RiskLevel.SAFE_CLEAN, cache.level)

        val residual = CleanAdvisor.evaluate(
            relativeDir = "Android/data/com.old.removed/files/videos",
            fileName = "clip.mp4",
            extension = "mp4",
            category = FileCategory.VIDEO,
            ownerPackage = "com.old.removed",
            ownerAppName = "com.old.removed",
            ownerInstalled = false,
            detectedByMagic = false
        )
        assertEquals(RiskLevel.SAFE_CLEAN, residual.level)

        val apk = CleanAdvisor.evaluate(
            relativeDir = "Download",
            fileName = "app.apk",
            extension = "apk",
            category = FileCategory.APK,
            ownerPackage = null,
            ownerAppName = "系统下载",
            ownerInstalled = true,
            detectedByMagic = false
        )
        assertEquals(RiskLevel.SAFE_CLEAN, apk.level)
    }

    @Test
    fun evaluate_marksChatMediaAndScreenshotsAsReview() {
        val chatVideo = CleanAdvisor.evaluate(
            relativeDir = "Android/data/com.tencent.mobileqq/Tencent/QQfile_recv",
            fileName = "movie.mp4",
            extension = "mp4",
            category = FileCategory.VIDEO,
            ownerPackage = "com.tencent.mobileqq",
            ownerAppName = "QQ",
            ownerInstalled = true,
            detectedByMagic = false
        )
        assertEquals(RiskLevel.REVIEW, chatVideo.level)
    }
}

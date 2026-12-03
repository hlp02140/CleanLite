package com.cleanlite.app

import com.cleanlite.app.model.CleanAdvice
import com.cleanlite.app.model.DuplicateGroup
import com.cleanlite.app.model.DuplicateScopeSnapshot
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.RiskLevel
import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.scanner.PersistedScanSnapshot
import com.cleanlite.app.scanner.ScanSnapshotStore
import com.cleanlite.app.util.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ScanSnapshotStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleFile(
        path: String,
        size: Long = 102400L,
        category: FileCategory = FileCategory.IMAGE,
        ownerPackage: String? = "com.tencent.mobileqq",
        ownerAppName: String? = "QQ",
        userId: Int = 0,
        userLabel: String = "",
        requiresShizuku: Boolean = false,
        risk: RiskLevel = RiskLevel.REVIEW,
        isChat: Boolean = false
    ): ScannedFile {
        val name = path.substringAfterLast('/')
        val relDir = path.removePrefix("/storage/emulated/$userId/").substringBeforeLast('/', "内部存储根目录")
        return ScannedFile(
            path = path,
            name = name,
            extension = name.substringAfterLast('.', ""),
            sizeBytes = size,
            lastModifiedMs = 1_764_730_000_000L,
            category = category,
            relativeDir = relDir,
            areaKey = if (ownerPackage != null) "app:$userId:$ownerPackage" else "dir:misc",
            areaLabel = ownerAppName ?: "其他目录",
            ownerPackage = ownerPackage,
            ownerAppName = ownerAppName,
            ownerInstalled = true,
            userId = userId,
            userLabel = userLabel,
            isChatMedia = isChat,
            advice = CleanAdvice(risk, "摘要", "说明详情"),
            requiresShizuku = requiresShizuku,
            detectedByMagic = name.endsWith("_blob"),
            isHidden = relDir.contains("/.")
        )
    }

    @Test
    fun roundTrip_preservesFilesDuplicatesAndTimeNodes() {
        val storeFile = File(tempFolder.root, "scan_snapshot_v1.bin.gz")
        val store = ScanSnapshotStore(storeFile)

        val f1 = sampleFile("/storage/emulated/0/DCIM/Camera/IMG_1.jpg", ownerPackage = null, ownerAppName = null, risk = RiskLevel.HIGH_RISK)
        val f2 = sampleFile("/storage/emulated/0/Android/data/com.tencent.mobileqq/chatpic/缓存图_blob", requiresShizuku = true, isChat = true)
        val f3 = sampleFile("/storage/emulated/999/Android/data/com.tencent.mm/image/图2.jpg", ownerPackage = "com.tencent.mm", ownerAppName = "微信 (分身)", userId = 999, userLabel = "应用分身", requiresShizuku = true, isChat = true)
        val f4 = sampleFile("/storage/emulated/0/Pictures/QQ/dup_copy.jpg", isChat = true)

        val globalDup = DuplicateScopeSnapshot(
            scopeKey = ScanSnapshotStore.GLOBAL_DUPLICATE_SCOPE_KEY,
            scopeTitle = null,
            scannedAtMs = 1_764_731_000_000L,
            groups = listOf(
                DuplicateGroup(
                    hash = "hash_global_1",
                    sizeBytes = 102400L,
                    category = FileCategory.IMAGE,
                    files = listOf(f1, f2),
                    keepPath = f1.path
                )
            )
        )
        val qqDup = DuplicateScopeSnapshot(
            scopeKey = "0:com.tencent.mobileqq",
            scopeTitle = "QQ",
            scannedAtMs = 1_764_732_000_000L,
            groups = listOf(
                DuplicateGroup(
                    hash = "hash_qq_1",
                    sizeBytes = 102400L,
                    category = FileCategory.IMAGE,
                    files = listOf(f4, f2),
                    keepPath = f4.path
                )
            )
        )

        val original = PersistedScanSnapshot(
            fullScanAtMs = 1_764_730_500_000L,
            lastMutationAtMs = 1_764_733_000_000L,
            deletedSinceScanCount = 7,
            shizukuIncluded = true,
            clonedUsersScanned = 1,
            includeHidden = true,
            enableShizukuScan = true,
            files = listOf(f1, f2, f3, f4),
            duplicateSnapshots = mapOf(
                globalDup.scopeKey to globalDup,
                qqDup.scopeKey to qqDup
            )
        )

        assertTrue(store.save(original))
        assertTrue(storeFile.exists())

        val loaded = ScanSnapshotStore(storeFile).load()
        assertNotNull(loaded)
        assertEquals(original, loaded)
    }

    @Test
    fun postDeletion_pruneAndPersistReflectsDeletionsAfterColdReload() {
        val storeFile = File(tempFolder.root, "scan_snapshot_v1.bin.gz")
        val store = ScanSnapshotStore(storeFile)

        val keepCam = sampleFile("/storage/emulated/0/DCIM/Camera/a.jpg", ownerPackage = null, ownerAppName = null, risk = RiskLevel.HIGH_RISK)
        val dupPic = sampleFile("/storage/emulated/0/Pictures/QQ/a_copy1.jpg")
        val dupCache = sampleFile("/storage/emulated/0/Android/data/com.tencent.mobileqq/cache/a_copy2.jpg", requiresShizuku = true, risk = RiskLevel.SAFE_CLEAN)

        val pair1 = sampleFile("/storage/emulated/0/Download/doc1.pdf", size = 5000L, category = FileCategory.DOCUMENT, ownerPackage = null, ownerAppName = null)
        val pair2 = sampleFile("/storage/emulated/0/Download/doc1_copy.pdf", size = 5000L, category = FileCategory.DOCUMENT, ownerPackage = null, ownerAppName = null)

        val initialDup = DuplicateScopeSnapshot(
            scopeKey = ScanSnapshotStore.GLOBAL_DUPLICATE_SCOPE_KEY,
            scopeTitle = null,
            scannedAtMs = 1_764_731_000_000L,
            groups = listOf(
                DuplicateGroup("h3", 102400L, FileCategory.IMAGE, listOf(keepCam, dupPic, dupCache), keepCam.path),
                DuplicateGroup("h2", 5000L, FileCategory.DOCUMENT, listOf(pair1, pair2), pair1.path)
            )
        )

        val initialFiles = listOf(keepCam, dupPic, dupCache, pair1, pair2)
        val initialSnap = PersistedScanSnapshot(
            fullScanAtMs = 1_764_730_000_000L,
            files = initialFiles,
            duplicateSnapshots = mapOf(initialDup.scopeKey to initialDup)
        )
        assertTrue(store.save(initialSnap))

        // Delete the kept camera copy from the 3-file group AND 1 copy from the 2-file group
        val deleted = setOf(keepCam.path, pair2.path)
        val remainingFiles = initialFiles.filterNot { it.path in deleted }
        val prunedDups = ScanSnapshotStore.pruneDuplicateSnapshots(initialSnap.duplicateSnapshots, deleted)
        val afterDeleteSnap = initialSnap.copy(
            lastMutationAtMs = 1_764_735_000_000L,
            deletedSinceScanCount = deleted.size,
            files = remainingFiles,
            duplicateSnapshots = prunedDups
        )
        assertTrue(store.save(afterDeleteSnap))

        // Simulate app process kill + cold reload
        val reloaded = ScanSnapshotStore(storeFile).load()
        assertNotNull(reloaded)
        reloaded!!
        assertEquals(3, reloaded.files.size)
        assertFalse(reloaded.files.any { it.path in deleted })
        assertEquals(1_764_730_000_000L, reloaded.fullScanAtMs)
        assertEquals(1_764_735_000_000L, reloaded.lastMutationAtMs)
        assertEquals(2, reloaded.deletedSinceScanCount)

        val reloadedGlobal = reloaded.duplicateSnapshots[ScanSnapshotStore.GLOBAL_DUPLICATE_SCOPE_KEY]
        assertNotNull(reloadedGlobal)
        assertEquals(1_764_731_000_000L, reloadedGlobal!!.scannedAtMs)
        // The 2-file group should have vanished; the 3-file group should have 2 remaining with dupPic promoted to keepPath
        assertEquals(1, reloadedGlobal.groups.size)
        assertEquals(2, reloadedGlobal.groups[0].files.size)
        assertEquals(dupPic.path, reloadedGlobal.groups[0].keepPath)
    }

    @Test
    fun corruptSnapshot_returnsNullAndRemovesCorruptFile() {
        val storeFile = File(tempFolder.root, "corrupt.bin.gz")
        storeFile.writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7))
        val store = ScanSnapshotStore(storeFile)

        assertNull(store.load())
        assertFalse(storeFile.exists())
    }

    @Test
    fun formatTimeNode_formatsRelativeAndAbsoluteLabels() {
        val now = 1_764_735_000_000L
        assertEquals("尚未扫描", Formatters.formatTimeNode(0L, now))
        assertTrue(Formatters.formatTimeNode(now - 10_000L, now).endsWith("（刚刚）"))
        assertTrue(Formatters.formatTimeNode(now - 5 * 60_000L, now).endsWith("（5分钟前）"))
        assertTrue(Formatters.formatTimeNode(now - 2 * 3_600_000L, now).endsWith("（2小时前）"))
        assertTrue(Formatters.formatTimeNode(now - 3 * 86_400_000L, now).endsWith("（3天前）"))
        assertFalse(Formatters.formatTimeNode(now - 10 * 86_400_000L, now).contains("前"))
    }
}

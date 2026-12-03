package com.cleanlite.app.scanner

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.system.Os
import android.system.OsConstants
import com.cleanlite.app.model.DeleteReport
import com.cleanlite.app.model.ScanProgress
import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.model.ShizukuStatus
import com.cleanlite.app.model.StorageStats
import com.cleanlite.app.shizuku.ShizukuBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

data class DeleteExecutionResult(
    val deletedPaths: Set<String>,
    val alreadyMissingPaths: Set<String> = emptySet(),
    val report: DeleteReport
) {
    val removedPaths: Set<String>
        get() = if (alreadyMissingPaths.isEmpty()) deletedPaths else deletedPaths + alreadyMissingPaths
}

/**
 * Full-storage scanner that walks the entire external storage tree directly
 * (ignoring .nomedia and hidden-folder restrictions) and seamlessly supplements
 * Android/data & Android/obb via Shizuku when available.
 */
class StorageScanner(
    private val appContext: Context,
    private val shizukuBridge: ShizukuBridge
) {

    fun getStorageRoot(): File = Environment.getExternalStorageDirectory()

    fun getStorageStats(): StorageStats {
        return try {
            val stat = StatFs(getStorageRoot().path)
            val total = stat.totalBytes
            val free = stat.availableBytes
            StorageStats(
                totalBytes = total,
                usedBytes = (total - free).coerceAtLeast(0L),
                freeBytes = free
            )
        } catch (_: Throwable) {
            StorageStats()
        }
    }

    suspend fun scanAll(
        includeHidden: Boolean,
        enableShizukuScan: Boolean,
        onProgress: (ScanProgress) -> Unit
    ): List<ScannedFile> = withContext(Dispatchers.IO) {
        val rootDir = getStorageRoot()
        val rootPath = rootDir.absolutePath.trimEnd('/')
        val ownPackage = appContext.packageName
        val pm = appContext.packageManager
        val user0Snapshot = InstalledAppResolver.resolveUser0(
            context = appContext,
            shizukuBridge = shizukuBridge,
            allowShizuku = enableShizukuScan
        )
        val probeCache = HashMap<String, Boolean>(64)
        val isUser0Installed: (String?) -> Boolean = { pkg ->
            if (pkg == null) {
                true
            } else {
                user0Snapshot.isPackageInstalled(pkg) { target ->
                    probeCache.getOrPut(target) {
                        InstalledAppResolver.safeGetAppInfo(pm, target) != null
                    }
                }
            }
        }
        val labelCache = HashMap<String, String?>(64)
        val packageLabelResolver: (String) -> String? = { pkg ->
            labelCache.getOrPut(pkg) {
                val cachedInfo = user0Snapshot.packages[pkg]?.appInfo
                resolveInstalledAppLabel(pkg, cachedInfo)
            }
        }

        val results = ArrayList<ScannedFile>(4096)
        val seenPaths = HashSet<String>(4096)
        var scannedBytes = 0L
        var lastEmitMs = 0L

        onProgress(
            ScanProgress(
                isScanning = true,
                phaseLabel = "正在全盘扫描存储目录...",
                currentPath = rootPath,
                scannedFiles = 0,
                scannedBytes = 0L,
                shizukuIncluded = false
            )
        )

        // Phase 1: Direct full-disk traversal (ignores .nomedia and scans hidden folders)
        val stack = ArrayDeque<File>()
        if (rootDir.exists() && rootDir.isDirectory) {
            stack.addLast(rootDir)
        }

        while (stack.isNotEmpty()) {
            coroutineContext.ensureActive()
            val dir = stack.removeLast()
            val children = dir.listFiles() ?: continue

            for (child in children) {
                val name = child.name
                if (!includeHidden && name.startsWith(".")) continue

                if (child.isDirectory) {
                    if (isSymlink(child)) continue
                    // Never index our own app private dir (avoids listing temp scan/preview cache)
                    if (name == ownPackage && (dir.name == "data" || dir.name == "obb" || dir.name == "media")) {
                        continue
                    }
                    stack.addLast(child)
                } else if (child.isFile) {
                    val size = child.length()
                    if (size == 0L && name.equals(".nomedia", ignoreCase = true)) continue

                    val absPath = child.absolutePath
                    if (!seenPaths.add(absPath)) continue

                    val rawExt = FileClassifier.extractExtension(name)
                    val magicExt = if (MagicSniffer.shouldSniff(rawExt, size)) {
                        MagicSniffer.sniffFile(child)
                    } else {
                        null
                    }
                    val effectiveExt = if (!magicExt.isNullOrEmpty()) magicExt else rawExt
                    val category = FileClassifier.classifyExtension(effectiveExt)
                    val attribution = FolderMapper.attribute(absPath, rootPath, packageLabelResolver)
                    val ownerInstalled = isUser0Installed(attribution.ownerPackage)
                    val isChat = ChatMediaDetector.isChatMedia(attribution.relativeDir, attribution.ownerPackage)
                    val advice = CleanAdvisor.evaluate(
                        relativeDir = attribution.relativeDir,
                        fileName = name,
                        extension = effectiveExt,
                        category = category,
                        ownerPackage = attribution.ownerPackage,
                        ownerAppName = attribution.ownerAppName,
                        ownerInstalled = ownerInstalled,
                        detectedByMagic = !magicExt.isNullOrEmpty()
                    )

                    results.add(
                        ScannedFile(
                            path = absPath,
                            name = name,
                            extension = effectiveExt,
                            sizeBytes = size,
                            lastModifiedMs = child.lastModified(),
                            category = category,
                            relativeDir = attribution.relativeDir,
                            areaKey = attribution.areaKey,
                            areaLabel = attribution.areaLabel,
                            ownerPackage = attribution.ownerPackage,
                            ownerAppName = attribution.ownerAppName,
                            ownerInstalled = ownerInstalled,
                            userId = 0,
                            userLabel = "",
                            isChatMedia = isChat,
                            advice = advice,
                            requiresShizuku = false,
                            detectedByMagic = !magicExt.isNullOrEmpty(),
                            isHidden = attribution.isHidden
                        )
                    )
                    scannedBytes += size

                    val now = System.currentTimeMillis()
                    if (now - lastEmitMs >= 120L) {
                        lastEmitMs = now
                        onProgress(
                            ScanProgress(
                                isScanning = true,
                                phaseLabel = "正在全盘扫描存储目录...",
                                currentPath = attribution.relativeDir,
                                scannedFiles = results.size,
                                scannedBytes = scannedBytes,
                                shizukuIncluded = false
                            )
                        )
                    }
                }
            }
        }

        // Phase 2 & 3: Shizuku penetration into Android/data, Android/obb, AND App Clone spaces (e.g. /storage/emulated/999)
        var shizukuIncluded = false
        var clonedUsersScanned = 0
        if (enableShizukuScan && shizukuBridge.refreshStatus() == ShizukuStatus.READY) {
            coroutineContext.ensureActive()
            onProgress(
                ScanProgress(
                    isScanning = true,
                    phaseLabel = "正在通过 Shizuku 深度穿透 Android/data...",
                    currentPath = "Android/data & Android/obb",
                    scannedFiles = results.size,
                    scannedBytes = scannedBytes,
                    shizukuIncluded = true
                )
            )

            val protectedRoots = listOf(
                "$rootPath/Android/data",
                "$rootPath/Android/obb",
                "$rootPath/Android/media"
            )
            val needPrivilegedIo = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            shizukuBridge.scanProtectedDirsStreaming(protectedRoots, includeHidden) { entry ->
                shizukuIncluded = true
                if (!seenPaths.add(entry.path)) return@scanProtectedDirsStreaming
                val name = entry.path.substringAfterLast('/')
                val rawExt = FileClassifier.extractExtension(name)
                val effectiveExt = if (entry.magicExtension.isNotEmpty()) entry.magicExtension else rawExt
                val category = FileClassifier.classifyExtension(effectiveExt)
                val attribution = FolderMapper.attribute(entry.path, rootPath, packageLabelResolver)
                val ownerInstalled = isUser0Installed(attribution.ownerPackage)
                val isChat = ChatMediaDetector.isChatMedia(attribution.relativeDir, attribution.ownerPackage)
                val advice = CleanAdvisor.evaluate(
                    relativeDir = attribution.relativeDir,
                    fileName = name,
                    extension = effectiveExt,
                    category = category,
                    ownerPackage = attribution.ownerPackage,
                    ownerAppName = attribution.ownerAppName,
                    ownerInstalled = ownerInstalled,
                    detectedByMagic = entry.magicExtension.isNotEmpty()
                )

                results.add(
                    ScannedFile(
                        path = entry.path,
                        name = name,
                        extension = effectiveExt,
                        sizeBytes = entry.sizeBytes,
                        lastModifiedMs = entry.lastModifiedMs,
                        category = category,
                        relativeDir = attribution.relativeDir,
                        areaKey = attribution.areaKey,
                        areaLabel = attribution.areaLabel,
                        ownerPackage = attribution.ownerPackage,
                        ownerAppName = attribution.ownerAppName,
                        ownerInstalled = ownerInstalled,
                        userId = 0,
                        userLabel = "",
                        isChatMedia = isChat,
                        advice = advice,
                        requiresShizuku = needPrivilegedIo,
                        detectedByMagic = entry.magicExtension.isNotEmpty(),
                        isHidden = attribution.isHidden
                    )
                )
                scannedBytes += entry.sizeBytes

                val now = System.currentTimeMillis()
                if (now - lastEmitMs >= 120L) {
                    lastEmitMs = now
                    onProgress(
                        ScanProgress(
                            isScanning = true,
                            phaseLabel = "正在通过 Shizuku 深度穿透 Android/data...",
                            currentPath = attribution.relativeDir,
                            scannedFiles = results.size,
                            scannedBytes = scannedBytes,
                            shizukuIncluded = true
                        )
                    )
                }
            }

            // Phase 3: Full scan of accessible secondary / app-clone spaces (e.g., user 999 /storage/emulated/999)
            val secondaryUsers = shizukuBridge.listSecondaryUsers()
            for (userProfile in secondaryUsers) {
                coroutineContext.ensureActive()
                onProgress(
                    ScanProgress(
                        isScanning = true,
                        phaseLabel = "正在全量扫描「${userProfile.label}」空间 (用户 ${userProfile.userId})...",
                        currentPath = userProfile.storageRoot,
                        scannedFiles = results.size,
                        scannedBytes = scannedBytes,
                        shizukuIncluded = true,
                        clonedUsersScanned = clonedUsersScanned
                    )
                )

                val cloneRecords = shizukuBridge.listPackagesForUser(userProfile.userId)
                val cloneInstalledPkgs = if (cloneRecords.isNotEmpty()) {
                    cloneRecords.mapTo(HashSet(cloneRecords.size)) { it.packageName }
                } else {
                    shizukuBridge.listUserPackages(userProfile.userId)
                }
                var foundInClone = false
                shizukuBridge.scanProtectedDirsStreaming(
                    listOf(userProfile.storageRoot),
                    includeHidden
                ) { entry ->
                    shizukuIncluded = true
                    if (!foundInClone) {
                        foundInClone = true
                        clonedUsersScanned++
                    }
                    if (!seenPaths.add(entry.path)) return@scanProtectedDirsStreaming
                    val name = entry.path.substringAfterLast('/')
                    val rawExt = FileClassifier.extractExtension(name)
                    val effectiveExt = if (entry.magicExtension.isNotEmpty()) entry.magicExtension else rawExt
                    val category = FileClassifier.classifyExtension(effectiveExt)
                    val attribution = FolderMapper.attribute(
                        absolutePath = entry.path,
                        storageRoot = userProfile.storageRoot,
                        packageLabelResolver = packageLabelResolver,
                        userId = userProfile.userId,
                        userLabel = userProfile.label
                    )
                    val ownerInstalled = attribution.ownerPackage == null ||
                        attribution.ownerPackage in cloneInstalledPkgs ||
                        (cloneInstalledPkgs.isEmpty() && isUser0Installed(attribution.ownerPackage))
                    val isChat = ChatMediaDetector.isChatMedia(attribution.relativeDir, attribution.ownerPackage)
                    val advice = CleanAdvisor.evaluate(
                        relativeDir = attribution.relativeDir,
                        fileName = name,
                        extension = effectiveExt,
                        category = category,
                        ownerPackage = attribution.ownerPackage,
                        ownerAppName = attribution.ownerAppName,
                        ownerInstalled = ownerInstalled,
                        detectedByMagic = entry.magicExtension.isNotEmpty()
                    )

                    results.add(
                        ScannedFile(
                            path = entry.path,
                            name = name,
                            extension = effectiveExt,
                            sizeBytes = entry.sizeBytes,
                            lastModifiedMs = entry.lastModifiedMs,
                            category = category,
                            relativeDir = attribution.relativeDir,
                            areaKey = attribution.areaKey,
                            areaLabel = attribution.areaLabel,
                            ownerPackage = attribution.ownerPackage,
                            ownerAppName = attribution.ownerAppName,
                            ownerInstalled = ownerInstalled,
                            userId = userProfile.userId,
                            userLabel = userProfile.label,
                            isChatMedia = isChat,
                            advice = advice,
                            requiresShizuku = true,
                            detectedByMagic = entry.magicExtension.isNotEmpty(),
                            isHidden = attribution.isHidden
                        )
                    )
                    scannedBytes += entry.sizeBytes

                    val now = System.currentTimeMillis()
                    if (now - lastEmitMs >= 120L) {
                        lastEmitMs = now
                        onProgress(
                            ScanProgress(
                                isScanning = true,
                                phaseLabel = "正在全量扫描「${userProfile.label}」空间 (用户 ${userProfile.userId})...",
                                currentPath = attribution.relativeDir,
                                scannedFiles = results.size,
                                scannedBytes = scannedBytes,
                                shizukuIncluded = true,
                                clonedUsersScanned = clonedUsersScanned
                            )
                        )
                    }
                }
            }
        }

        results.sortByDescending { it.sizeBytes }

        onProgress(
            ScanProgress(
                isScanning = false,
                phaseLabel = "扫描完成",
                currentPath = "",
                scannedFiles = results.size,
                scannedBytes = scannedBytes,
                shizukuIncluded = shizukuIncluded,
                clonedUsersScanned = clonedUsersScanned
            )
        )
        results
    }

    suspend fun deleteFiles(targets: List<ScannedFile>): DeleteExecutionResult = withContext(Dispatchers.IO) {
        if (targets.isEmpty()) {
            return@withContext DeleteExecutionResult(
                deletedPaths = emptySet(),
                report = DeleteReport(0, 0, 0, 0L)
            )
        }

        val normalTargets = targets.filter { !it.requiresShizuku }
        val shizukuTargets = targets.filter { it.requiresShizuku }

        val deletedPaths = HashSet<String>(targets.size)
        val alreadyMissingPaths = HashSet<String>()
        val deletedNormalPaths = ArrayList<String>(normalTargets.size)
        var freedBytes = 0L

        for (item in normalTargets) {
            val file = File(item.path)
            if (!file.exists()) {
                val parent = file.parentFile
                if (parent == null || !parent.exists() || parent.canRead()) {
                    alreadyMissingPaths.add(item.path)
                }
            } else if (!file.isDirectory && file.delete()) {
                deletedPaths.add(item.path)
                deletedNormalPaths.add(item.path)
                freedBytes += item.sizeBytes
            }
        }

        // Notify MediaStore so deleted photos/videos do not leave broken thumbnails in Gallery
        if (deletedNormalPaths.isNotEmpty()) {
            try {
                MediaScannerConnection.scanFile(
                    appContext,
                    deletedNormalPaths.toTypedArray(),
                    null,
                    null
                )
            } catch (_: Throwable) {
                // Best-effort refresh
            }
        }

        if (shizukuTargets.isNotEmpty()) {
            val shizukuDeleted = shizukuBridge.deletePaths(shizukuTargets.map { it.path })
            val notDeleted = ArrayList<String>()
            for (item in shizukuTargets) {
                if (item.path in shizukuDeleted) {
                    deletedPaths.add(item.path)
                    freedBytes += item.sizeBytes
                } else {
                    notDeleted.add(item.path)
                }
            }
            if (notDeleted.isNotEmpty()) {
                alreadyMissingPaths.addAll(shizukuBridge.findMissingPaths(notDeleted))
            }
        }

        val deletedCount = deletedPaths.size
        val missingCount = alreadyMissingPaths.size
        DeleteExecutionResult(
            deletedPaths = deletedPaths,
            alreadyMissingPaths = alreadyMissingPaths,
            report = DeleteReport(
                requestedCount = targets.size,
                deletedCount = deletedCount,
                failedCount = (targets.size - deletedCount - missingCount).coerceAtLeast(0),
                freedBytes = freedBytes,
                alreadyMissingCount = missingCount
            )
        )
    }

    suspend fun deleteAppExternalDirs(
        packageName: String,
        userId: Int = 0,
        cacheOnly: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val rootPath = if (userId == 0) {
            getStorageRoot().absolutePath.trimEnd('/')
        } else {
            "/storage/emulated/$userId"
        }
        var deleted = false
        if (userId == 0) {
            val dirs = if (cacheOnly) {
                listOf(
                    File("$rootPath/Android/data/$packageName/cache"),
                    File("$rootPath/Android/data/$packageName/code_cache")
                )
            } else {
                listOf(
                    File("$rootPath/Android/data/$packageName"),
                    File("$rootPath/Android/obb/$packageName"),
                    File("$rootPath/Android/media/$packageName")
                )
            }
            for (dir in dirs) {
                if (dir.exists() && dir.deleteRecursively()) {
                    deleted = true
                }
            }
        }
        if (shizukuBridge.refreshStatus() == ShizukuStatus.READY) {
            if (shizukuBridge.deleteAppExternalDirs(rootPath, packageName, cacheOnly)) {
                deleted = true
            }
        }
        deleted
    }

    private fun resolveInstalledAppLabel(
        packageName: String,
        cachedInfo: android.content.pm.ApplicationInfo? = null
    ): String? {
        return try {
            val pm = appContext.packageManager
            val appInfo = cachedInfo ?: pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo)?.toString()?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun isSymlink(file: File): Boolean {
        return try {
            val stat = Os.lstat(file.absolutePath)
            OsConstants.S_ISLNK(stat.st_mode)
        } catch (_: Throwable) {
            false
        }
    }
}

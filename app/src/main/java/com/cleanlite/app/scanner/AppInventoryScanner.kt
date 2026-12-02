package com.cleanlite.app.scanner

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.cleanlite.app.model.AppStorageEntry
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.RiskLevel
import com.cleanlite.app.model.ScannedFile
import com.cleanlite.app.model.ShizukuStatus
import com.cleanlite.app.shizuku.ShizukuBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class AppInventoryResult(
    val entries: List<AppStorageEntry>,
    val isAppListRestricted: Boolean
)

/**
 * Scans all installed applications (user 0) AND independent cloned applications
 * in secondary user profiles (e.g. user 999) via Shizuku, correlating each app
 * with all files & chat media it generated on storage.
 */
class AppInventoryScanner(
    private val appContext: Context,
    private val shizukuBridge: ShizukuBridge
) {

    suspend fun buildAppInventory(allFiles: List<ScannedFile>): AppInventoryResult =
        withContext(Dispatchers.IO) {
            val pm = appContext.packageManager
            val filesByAppKey = allFiles
                .asSequence()
                .filter { !it.ownerAppKey.isNullOrBlank() }
                .groupBy { it.ownerAppKey!! }

            val diskOwnerPackages = allFiles
                .asSequence()
                .mapNotNull { it.ownerPackage }
                .toHashSet()

            val shizukuReady = shizukuBridge.refreshStatus() == ShizukuStatus.READY
            val user0Snapshot = InstalledAppResolver.resolveUser0(
                context = appContext,
                shizukuBridge = shizukuBridge,
                allowShizuku = shizukuReady,
                candidatePackages = diskOwnerPackages
            )
            val installedByPkg = user0Snapshot.packages

            val entries = ArrayList<AppStorageEntry>(installedByPkg.size + 32)
            val seenAppKeys = HashSet<String>(installedByPkg.size + 32)

            // 1. Main space (user 0) installed apps
            for ((pkg, meta) in installedByPkg) {
                val appKey = "0:$pkg"
                seenAppKeys.add(appKey)

                val appInfo = meta.appInfo
                val appFiles = filesByAppKey[appKey].orEmpty()
                val label = resolveLabel(pm, pkg, appInfo)
                val versionName = resolveVersion(pm, pkg)
                val apkSize = try {
                    appInfo?.sourceDir?.let { File(it).length() } ?: 0L
                } catch (_: Throwable) {
                    0L
                }

                entries.add(
                    assembleEntry(
                        packageName = pkg,
                        userId = 0,
                        userLabel = "",
                        appName = label,
                        versionName = versionName,
                        isSystemApp = meta.isSystemApp,
                        isInstalled = true,
                        apkSizeBytes = apkSize,
                        files = appFiles
                    )
                )
            }

            // 2. Cloned / Secondary User Apps (e.g. user 999 应用分身) via Shizuku
            val secondaryUserLabels = HashMap<Int, String>()
            if (shizukuReady) {
                val secondaryUsers = shizukuBridge.listSecondaryUsers()
                for (profile in secondaryUsers) {
                    secondaryUserLabels[profile.userId] = profile.label
                    val cloneRecords = shizukuBridge.listPackagesForUser(profile.userId)
                    val recordsToUse = if (cloneRecords.isNotEmpty()) {
                        cloneRecords
                    } else {
                        shizukuBridge.listUserPackages(profile.userId).map {
                            ShizukuPackageRecord(
                                packageName = it,
                                isSystemApp = installedByPkg[it]?.isSystemApp == true
                            )
                        }
                    }

                    for (rec in recordsToUse) {
                        val pkg = rec.packageName
                        val appKey = "${profile.userId}:$pkg"
                        if (!seenAppKeys.add(appKey)) continue
                        val mainMeta = installedByPkg[pkg]
                        val mainAppInfo = mainMeta?.appInfo
                        val isSystem = mainMeta?.isSystemApp ?: rec.isSystemApp
                        val cloneFiles = filesByAppKey[appKey].orEmpty()
                        // Skip system stubs inside clone profile unless they actually hold files
                        if (isSystem && cloneFiles.isEmpty()) continue

                        val baseLabel = resolveLabel(pm, pkg, mainAppInfo)
                        val versionName = resolveVersion(pm, pkg)
                        entries.add(
                            assembleEntry(
                                packageName = pkg,
                                userId = profile.userId,
                                userLabel = profile.label,
                                appName = "$baseLabel (分身)",
                                versionName = versionName,
                                isSystemApp = isSystem,
                                isInstalled = true,
                                apkSizeBytes = 0L,
                                files = cloneFiles
                            )
                        )
                    }
                }
            }

            // 3. Uninstalled residual apps (or clone folders detected during scan)
            for ((appKey, residualFiles) in filesByAppKey) {
                if (appKey in seenAppKeys) continue
                val sample = residualFiles.first()
                val pkg = sample.ownerPackage ?: continue
                val uid = sample.userId
                val uLabel = sample.userLabel.ifBlank { secondaryUserLabels[uid].orEmpty() }
                val mainMeta = installedByPkg[pkg]
                val baseName = resolveLabel(pm, pkg, mainMeta?.appInfo)
                val displayName = if (uid == 0) baseName else "$baseName (分身)"
                // Under total OEM restriction without Shizuku, avoid falsely marking user-0 apps as uninstalled residuals
                val treatInstalled = when {
                    uid != 0 -> sample.ownerInstalled
                    !user0Snapshot.canVerifyResiduals -> true
                    else -> false
                }
                entries.add(
                    assembleEntry(
                        packageName = pkg,
                        userId = uid,
                        userLabel = uLabel,
                        appName = displayName,
                        versionName = if (treatInstalled) resolveVersion(pm, pkg) else "已卸载残留",
                        isSystemApp = mainMeta?.isSystemApp == true,
                        isInstalled = treatInstalled,
                        apkSizeBytes = 0L,
                        files = residualFiles
                    )
                )
            }

            val sorted = entries.sortedWith(
                compareByDescending<AppStorageEntry> { it.totalFileBytes }
                    .thenByDescending { it.fileCount }
                    .thenByDescending { it.apkSizeBytes }
            )
            AppInventoryResult(
                entries = sorted,
                isAppListRestricted = user0Snapshot.isAppListRestricted
            )
        }

    private fun resolveLabel(pm: PackageManager, pkg: String, appInfo: ApplicationInfo?): String {
        FolderMapper.knownPackages[pkg]?.let { return it }
        val resolvedInfo = appInfo ?: InstalledAppResolver.safeGetAppInfo(pm, pkg)
        if (resolvedInfo != null) {
            try {
                pm.getApplicationLabel(resolvedInfo)?.toString()?.takeIf { it.isNotBlank() }?.let { return it }
            } catch (_: Throwable) {
            }
        }
        return pkg
    }

    private fun resolveVersion(pm: PackageManager, pkg: String): String {
        return try {
            pm.getPackageInfo(pkg, 0).versionName ?: ""
        } catch (_: Throwable) {
            ""
        }
    }

    private fun assembleEntry(
        packageName: String,
        userId: Int,
        userLabel: String,
        appName: String,
        versionName: String,
        isSystemApp: Boolean,
        isInstalled: Boolean,
        apkSizeBytes: Long,
        files: List<ScannedFile>
    ): AppStorageEntry {
        var totalBytes = 0L
        var chatCount = 0
        var chatBytes = 0L
        var safeCount = 0
        var safeBytes = 0L
        val catCounts = HashMap<FileCategory, Int>()
        var primaryDir: String? = null
        var maxDirBytes = -1L
        val dirBytes = HashMap<String, Long>()

        for (file in files) {
            totalBytes += file.sizeBytes
            if (file.isChatMedia) {
                chatCount++
                chatBytes += file.sizeBytes
            }
            if (file.advice.level == RiskLevel.SAFE_CLEAN) {
                safeCount++
                safeBytes += file.sizeBytes
            }
            catCounts[file.category] = (catCounts[file.category] ?: 0) + 1
            val acc = (dirBytes[file.relativeDir] ?: 0L) + file.sizeBytes
            dirBytes[file.relativeDir] = acc
            if (acc > maxDirBytes) {
                maxDirBytes = acc
                primaryDir = file.relativeDir
            }
        }

        val canonicalAndroidDir = if (files.any { it.relativeDir.startsWith("Android/data/$packageName", ignoreCase = true) }) {
            "Android/data/$packageName"
        } else {
            primaryDir
        }

        return AppStorageEntry(
            packageName = packageName,
            userId = userId,
            userLabel = userLabel,
            appName = appName,
            versionName = versionName,
            isSystemApp = isSystemApp,
            isInstalled = isInstalled,
            apkSizeBytes = apkSizeBytes,
            fileCount = files.size,
            totalFileBytes = totalBytes,
            chatFileCount = chatCount,
            chatFileBytes = chatBytes,
            safeCleanCount = safeCount,
            safeCleanBytes = safeBytes,
            categoryCounts = catCounts,
            primaryRelativeDir = canonicalAndroidDir,
            adviceSummary = CleanAdvisor.summarizeForApp(
                appName = appName,
                isInstalled = isInstalled,
                totalBytes = totalBytes,
                safeCleanBytes = safeBytes,
                fileCount = files.size
            )
        )
    }
}

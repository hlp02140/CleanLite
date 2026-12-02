package com.cleanlite.app.scanner

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.cleanlite.app.model.AppStorageEntry
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.RiskLevel
import com.cleanlite.app.model.ScannedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Scans all installed applications and correlates them with every scanned file on storage
 * (including uninstalled residual folders inside Android/data and Android/obb).
 */
class AppInventoryScanner(private val appContext: Context) {

    suspend fun buildAppInventory(allFiles: List<ScannedFile>): List<AppStorageEntry> =
        withContext(Dispatchers.IO) {
            val pm = appContext.packageManager
            val installedApps = try {
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
            } catch (_: Throwable) {
                emptyList()
            }

            val filesByPackage = allFiles
                .asSequence()
                .filter { !it.ownerPackage.isNullOrBlank() }
                .groupBy { it.ownerPackage!! }

            val entries = ArrayList<AppStorageEntry>(installedApps.size + 16)
            val seenPackages = HashSet<String>(installedApps.size + 16)

            for (appInfo in installedApps) {
                val pkg = appInfo.packageName
                seenPackages.add(pkg)

                // Any app residing on the system partition (including updated system apps) is a system app
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                val appFiles = filesByPackage[pkg].orEmpty()

                val label = FolderMapper.knownPackages[pkg]
                    ?: try {
                        pm.getApplicationLabel(appInfo)?.toString()?.takeIf { it.isNotBlank() }
                    } catch (_: Throwable) {
                        null
                    }
                    ?: pkg

                val versionName = try {
                    pm.getPackageInfo(pkg, 0).versionName ?: ""
                } catch (_: Throwable) {
                    ""
                }

                val apkSize = try {
                    appInfo.sourceDir?.let { File(it).length() } ?: 0L
                } catch (_: Throwable) {
                    0L
                }

                entries.add(
                    assembleEntry(
                        packageName = pkg,
                        appName = label,
                        versionName = versionName,
                        isSystemApp = isSystem,
                        isInstalled = true,
                        apkSizeBytes = apkSize,
                        files = appFiles
                    )
                )
            }

            // Include uninstalled residual apps found in Android/data, Android/obb, Android/media
            for ((pkg, residualFiles) in filesByPackage) {
                if (pkg in seenPackages) continue
                val appName = FolderMapper.knownPackages[pkg] ?: pkg
                entries.add(
                    assembleEntry(
                        packageName = pkg,
                        appName = appName,
                        versionName = "已卸载残留",
                        isSystemApp = false,
                        isInstalled = false,
                        apkSizeBytes = 0L,
                        files = residualFiles
                    )
                )
            }

            entries.sortedWith(
                compareByDescending<AppStorageEntry> { it.totalFileBytes }
                    .thenByDescending { it.fileCount }
                    .thenByDescending { it.apkSizeBytes }
            )
        }

    private fun assembleEntry(
        packageName: String,
        appName: String,
        versionName: String,
        isSystemApp: Boolean,
        isInstalled: Boolean,
        apkSizeBytes: Long,
        files: List<ScannedFile>
    ): AppStorageEntry {
        var totalBytes = 0L
        var safeCount = 0
        var safeBytes = 0L
        val catCounts = HashMap<FileCategory, Int>()
        var primaryDir: String? = null
        var maxDirBytes = -1L
        val dirBytes = HashMap<String, Long>()

        for (file in files) {
            totalBytes += file.sizeBytes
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
            appName = appName,
            versionName = versionName,
            isSystemApp = isSystemApp,
            isInstalled = isInstalled,
            apkSizeBytes = apkSizeBytes,
            fileCount = files.size,
            totalFileBytes = totalBytes,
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

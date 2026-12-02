package com.cleanlite.app.scanner

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.cleanlite.app.model.ShizukuStatus
import com.cleanlite.app.shizuku.ShizukuBridge

data class ShizukuPackageRecord(
    val packageName: String,
    val isSystemApp: Boolean
)

data class InstalledPackageMeta(
    val packageName: String,
    val isSystemApp: Boolean,
    val appInfo: ApplicationInfo? = null
)

data class InstalledAppsSnapshot(
    val packages: Map<String, InstalledPackageMeta>,
    val isBulkComplete: Boolean,
    val canVerifyResiduals: Boolean,
    val isAppListRestricted: Boolean
) {
    /**
     * Resolves whether [packageName] is installed on user 0 without false-positive
     * "uninstalled residual" flags when OEM privacy guards restrict bulk app queries.
     */
    fun isPackageInstalled(
        packageName: String,
        individualProbe: (String) -> Boolean
    ): Boolean {
        if (packageName in packages) return true
        if (isBulkComplete) return false
        if (canVerifyResiduals) return individualProbe(packageName)
        // Conservative default under total OEM lockdown: never mark active apps as safe-clean residuals
        return true
    }
}

/**
 * Multi-layer installed package resolver resistant to Chinese OEM GET_INSTALLED_APPS restrictions
 * (vivo OriginOS, Xiaomi HyperOS/MIUI, OPPO ColorOS, Huawei/Honor):
 * 1) Standard PackageManager bulk enumeration
 * 2) Shizuku privileged `pm list packages -s/-3 --user 0` bypass when bulk list is restricted
 * 3) Launcher intent + per-package getApplicationInfo probing when Shizuku is unavailable
 * 4) Safe fallback preventing false "uninstalled residual" tagging under total lockdown
 */
object InstalledAppResolver {

    const val OEM_GET_INSTALLED_APPS_PERMISSION = "com.android.permission.GET_INSTALLED_APPS"
    private const val MIN_UNRESTRICTED_PACKAGE_COUNT = 10

    fun parseShizukuPackageLine(line: String): ShizukuPackageRecord? {
        val tab = line.indexOf('\t')
        if (tab <= 0 || tab >= line.length - 1) return null
        val pkg = line.substring(0, tab).trim()
        if (pkg.isEmpty() || !pkg.contains('.')) return null
        val flag = line.substring(tab + 1).trim()
        return ShizukuPackageRecord(packageName = pkg, isSystemApp = flag == "1")
    }

    fun isSystemFlag(appInfo: ApplicationInfo): Boolean {
        return (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
            (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    }

    fun safeGetAppInfo(pm: PackageManager, packageName: String): ApplicationInfo? {
        return try {
            pm.getApplicationInfo(packageName, 0)
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun resolveUser0(
        context: Context,
        shizukuBridge: ShizukuBridge,
        allowShizuku: Boolean,
        candidatePackages: Collection<String> = emptyList()
    ): InstalledAppsSnapshot {
        val pm = context.packageManager
        val merged = LinkedHashMap<String, InstalledPackageMeta>(256)

        val pmApps = try {
            pm.getInstalledApplications(0)
        } catch (_: Throwable) {
            emptyList()
        }
        for (appInfo in pmApps) {
            merged[appInfo.packageName] = InstalledPackageMeta(
                packageName = appInfo.packageName,
                isSystemApp = isSystemFlag(appInfo),
                appInfo = appInfo
            )
        }

        if (merged.size > MIN_UNRESTRICTED_PACKAGE_COUNT) {
            return InstalledAppsSnapshot(
                packages = merged,
                isBulkComplete = true,
                canVerifyResiduals = true,
                isAppListRestricted = false
            )
        }

        // OEM blocked bulk getInstalledApplications() -> try Shizuku `pm list packages --user 0`
        if (allowShizuku && shizukuBridge.refreshStatus() == ShizukuStatus.READY) {
            val shizukuRecords = shizukuBridge.listPackagesForUser(0)
            for (rec in shizukuRecords) {
                val existing = merged[rec.packageName]
                val info = existing?.appInfo ?: safeGetAppInfo(pm, rec.packageName)
                val isSystem = if (info != null) isSystemFlag(info) else rec.isSystemApp
                merged[rec.packageName] = InstalledPackageMeta(
                    packageName = rec.packageName,
                    isSystemApp = isSystem,
                    appInfo = info
                )
            }
            if (shizukuRecords.size > MIN_UNRESTRICTED_PACKAGE_COUNT) {
                return InstalledAppsSnapshot(
                    packages = merged,
                    isBulkComplete = true,
                    canVerifyResiduals = true,
                    isAppListRestricted = false
                )
            }
        }

        // Non-Shizuku fallback: launcher activities + per-package probing
        try {
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val activities = pm.queryIntentActivities(launcherIntent, 0)
            for (ri in activities) {
                val info = ri.activityInfo?.applicationInfo ?: continue
                if (info.packageName !in merged) {
                    merged[info.packageName] = InstalledPackageMeta(
                        packageName = info.packageName,
                        isSystemApp = isSystemFlag(info),
                        appInfo = info
                    )
                }
            }
        } catch (_: Throwable) {
        }

        val baselineProbed = safeGetAppInfo(pm, "android") != null ||
            safeGetAppInfo(pm, "com.android.settings") != null

        val probeSet = LinkedHashSet<String>(candidatePackages.size + FolderMapper.knownPackages.size)
        probeSet.addAll(candidatePackages)
        probeSet.addAll(FolderMapper.knownPackages.keys)
        for (pkg in probeSet) {
            if (pkg in merged) continue
            val info = safeGetAppInfo(pm, pkg)
            if (info != null) {
                merged[pkg] = InstalledPackageMeta(
                    packageName = pkg,
                    isSystemApp = isSystemFlag(info),
                    appInfo = info
                )
            }
        }

        return evaluateAvailability(
            merged = merged,
            bulkComplete = false,
            baselineProbeSucceeded = baselineProbed
        )
    }

    internal fun evaluateAvailability(
        merged: Map<String, InstalledPackageMeta>,
        bulkComplete: Boolean,
        baselineProbeSucceeded: Boolean
    ): InstalledAppsSnapshot {
        val canVerify = bulkComplete || baselineProbeSucceeded || merged.size > MIN_UNRESTRICTED_PACKAGE_COUNT
        return InstalledAppsSnapshot(
            packages = merged,
            isBulkComplete = bulkComplete,
            canVerifyResiduals = canVerify,
            isAppListRestricted = !bulkComplete
        )
    }
}

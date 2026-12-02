package com.cleanlite.app

import com.cleanlite.app.scanner.InstalledAppResolver
import com.cleanlite.app.scanner.InstalledPackageMeta
import com.cleanlite.app.scanner.InstalledAppsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstalledAppResolverTest {

    @Test
    fun parsesShizukuPackageLinesWithSystemFlag() {
        val sys = InstalledAppResolver.parseShizukuPackageLine("com.vivo.globalsearch\t1")
        assertEquals("com.vivo.globalsearch", sys?.packageName)
        assertEquals(true, sys?.isSystemApp)

        val user = InstalledAppResolver.parseShizukuPackageLine("com.tencent.mm\t0")
        assertEquals("com.tencent.mm", user?.packageName)
        assertEquals(false, user?.isSystemApp)

        assertNull(InstalledAppResolver.parseShizukuPackageLine("invalid_line"))
        assertNull(InstalledAppResolver.parseShizukuPackageLine("nodot\t0"))
    }

    @Test
    fun unrestrictedBulkListTrustsAbsenceAsResidual() {
        val pkgs = (1..15).associate {
            "com.example.app$it" to InstalledPackageMeta("com.example.app$it", isSystemApp = false)
        }
        val snapshot = InstalledAppResolver.evaluateAvailability(
            merged = pkgs,
            bulkComplete = true,
            baselineProbeSucceeded = true
        )
        assertFalse(snapshot.isAppListRestricted)
        assertTrue(snapshot.canVerifyResiduals)
        assertTrue(snapshot.isPackageInstalled("com.example.app1") { false })
        assertFalse(snapshot.isPackageInstalled("com.uninstalled.old") { true })
    }

    @Test
    fun restrictedBulkListWithWorkingProbeStillDistinguishesInstalledVsResidual() {
        val merged = mapOf(
            "com.cleanlite.app" to InstalledPackageMeta("com.cleanlite.app", isSystemApp = false)
        )
        val snapshot = InstalledAppResolver.evaluateAvailability(
            merged = merged,
            bulkComplete = false,
            baselineProbeSucceeded = true
        )
        assertTrue(snapshot.isAppListRestricted)
        assertTrue(snapshot.canVerifyResiduals)
        // Individual getApplicationInfo probe succeeds for installed QQ, fails for truly uninstalled app
        assertTrue(snapshot.isPackageInstalled("com.tencent.mobileqq") { it == "com.tencent.mobileqq" })
        assertFalse(snapshot.isPackageInstalled("com.deleted.residual") { it == "com.tencent.mobileqq" })
    }

    @Test
    fun totalOemLockdownNeverFalselyFlagsInstalledAppsAsResiduals() {
        val merged = mapOf(
            "com.cleanlite.app" to InstalledPackageMeta("com.cleanlite.app", isSystemApp = false)
        )
        val snapshot: InstalledAppsSnapshot = InstalledAppResolver.evaluateAvailability(
            merged = merged,
            bulkComplete = false,
            baselineProbeSucceeded = false
        )
        assertTrue(snapshot.isAppListRestricted)
        assertFalse(snapshot.canVerifyResiduals)
        // Under total lockdown (bulk=1, baseline probe=false), conservatively treat as installed
        assertTrue(snapshot.isPackageInstalled("com.tencent.tmgp.sgame") { false })
        assertTrue(snapshot.isPackageInstalled("com.vivo.globalsearch") { false })
    }
}
